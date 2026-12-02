package com.rovyn.car.api

import android.content.Context
import android.util.Base64
import com.rovyn.car.RovynServiceLocator
import com.rovyn.car.data.db.TrustedOwnerDao
import com.rovyn.car.platform.DeviceHealth
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpHeaders
import io.ktor.server.application.call
import io.ktor.server.netty.Netty
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.applicationEngineEnvironment
import io.ktor.server.engine.sslConnector
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.net.InetAddress
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

data class AudioConsentRequest(val sessionId: String, val ownerId: String, val ownerName: String, val expiresAtMillis: Long, val status: String, val ownerKey: ByteArray)

/** TLS-only Car App API. The relay forwards an opaque nested TLS stream to this endpoint. */
class CarApiServer(context: Context) {
    private val appContext = context.applicationContext
    private val services = RovynServiceLocator.get(appContext)
    private val pairing = CarPairingSession(appContext, services.trustedOwners)
    private val nonceCache = RequestAuth.NonceCache()
    private val running = AtomicBoolean(false)
    @Volatile private var lastAuthenticatedOwnerRequestMillis: Long = 0L
    val ownerRecentlyActive: Boolean
        get() = System.currentTimeMillis() - lastAuthenticatedOwnerRequestMillis in 0..OWNER_ACTIVE_WINDOW_MILLIS
    private val mutableAudioRequest = MutableStateFlow<AudioConsentRequest?>(null)
    val audioRequest = mutableAudioRequest.asStateFlow()
    private val audioConsentPrefs = appContext.getSharedPreferences(AUDIO_CONSENT_PREFS, Context.MODE_PRIVATE)
    @Volatile private var server: io.ktor.server.engine.ApplicationEngine? = null

    val pairingDisplay = pairing.display
    val certificateFingerprint: String get() = pairing.identity.fingerprint()

    fun audioAllowedOwnerIds(): Set<String> = audioConsentPrefs.getStringSet(KEY_AUDIO_ALLOWED_OWNER_IDS, emptySet()).orEmpty().toSet()

    fun allowAudioForOwner(ownerId: String) {
        val allowed = audioAllowedOwnerIds() + ownerId
        audioConsentPrefs.edit().putStringSet(KEY_AUDIO_ALLOWED_OWNER_IDS, allowed).apply()
    }

    fun revokeAudioConsent(ownerId: String) {
        val allowed = audioAllowedOwnerIds() - ownerId
        audioConsentPrefs.edit().putStringSet(KEY_AUDIO_ALLOWED_OWNER_IDS, allowed).apply()
        val current = mutableAudioRequest.value
        if (current?.ownerId == ownerId && current.status in setOf("pending_approval", "approved", "active")) {
            mutableAudioRequest.value = current.copy(status = "stopped")
            appContext.startService(android.content.Intent(appContext, com.rovyn.car.platform.LocationTrackingService::class.java)
                .setAction(com.rovyn.car.platform.LocationTrackingService.ACTION_AUDIO_STOP))
        }
    }

    fun refreshPairingCode(): PairingDisplay {
        val display = pairing.regenerate()
        if (services.relay.registered) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { services.relay.publishPairingCode(display.code, display.expiresAtMillis) }
        }
        return display
    }

    @Synchronized
    fun start(): Boolean {
        if (running.get()) return true
        val display = pairing.display.value
        if (display.expiresAtMillis <= System.currentTimeMillis()) pairing.regenerate()
        return runCatching {
            val keyStore: KeyStore = pairing.identity.keyStore()
            val environment = applicationEngineEnvironment {
                sslConnector(
                    keyStore = keyStore,
                    keyAlias = pairing.identity.alias,
                    keyStorePassword = { CharArray(0) },
                    privateKeyPassword = { CharArray(0) }
                ) {
                    host = "0.0.0.0"
                    port = CarPairingSession.PORT
                    // Android Keystore identity currently authorizes RSA PKCS#1 signing. Restrict
                    // the listener to TLS 1.2 so TLS 1.3's RSA-PSS handshake cannot terminate
                    // pairing with an opaque "connection closed" on devices with this key.
                    enabledProtocols = listOf("TLSv1.2")
                }
                module {
                  routing {
                    post("/v1/pair") {
                        val raw = call.receiveText()
                        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BODY_BYTES) {
                            call.respondText("{\"error\":\"request too large\"}", ContentType.Application.Json, HttpStatusCode.PayloadTooLarge)
                            return@post
                        }
                        val body = runCatching { JSONObject(raw) }.getOrElse {
                            call.respondText("{\"error\":\"invalid JSON\"}", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        val accepted = runCatching {
                            pairing.accept(
                                code = body.optString("code"),
                                ownerId = body.optString("ownerId"),
                                displayName = body.optString("displayName"),
                                keyId = body.optString("keyId"),
                                ownerKey = Base64.decode(body.optString("ownerKey"), Base64.NO_WRAP)
                            )
                        }.getOrDefault(false)
                        if (!accepted) {
                            call.respondText("{\"error\":\"pairing rejected or expired\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                        } else {
                            val relayReady = runCatching {
                                services.relay.registerOwner(Base64.decode(body.optString("ownerKey"), Base64.NO_WRAP))
                                services.relay.publishPairingCode("", 0L)
                                true
                            }.getOrDefault(false)
                            val payload = JSONObject().put("paired", true).put("relayReady", relayReady)
                            services.relay.deviceId?.let { payload.put("relayDeviceId", it) }
                            services.relay.baseUrl?.let { payload.put("relayBaseUrl", it) }
                            call.respondText(payload.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                        }
                    }

                    get("/v1/snapshot") {
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        if (owner == null) {
                            call.respondText("{\"error\":\"untrusted device\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        val timestamp = call.request.headers[RequestAuth.HEADER_TIMESTAMP].orEmpty()
                        val nonce = call.request.headers[RequestAuth.HEADER_NONCE].orEmpty()
                        val signature = call.request.headers[RequestAuth.HEADER_SIGNATURE].orEmpty()
                        val now = System.currentTimeMillis()
                        val signedAt = timestamp.toLongOrNull()
                        val canonical = RequestAuth.canonical("GET", "/v1/snapshot", timestamp, nonce, ByteArray(0))
                        val key = runCatching { AndroidSecretVault.decrypt(owner.hmacKeyB64) }.getOrNull()
                        val valid = signedAt != null && kotlin.math.abs(now - signedAt) <= RequestAuth.MAX_SKEW_MILLIS &&
                            nonce.length in 16..128 && key != null && RequestAuth.verify(key, canonical, signature)
                        if (!valid || !nonceCache.accept(nonce, now)) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        lastAuthenticatedOwnerRequestMillis = now
                        val payload = currentSnapshotPayload()
                        call.respondText(payload.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                    }

                    get("/v1/live/location") {
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        if (owner == null || !authenticate(owner, call, "GET", "/v1/live/location", ByteArray(0))) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        call.response.headers.append(HttpHeaders.CacheControl, "no-cache, no-transform")
                        call.response.headers.append("X-Accel-Buffering", "no")
                        call.respondTextWriter(ContentType.Text.EventStream, HttpStatusCode.OK) {
                            write(": connected\n\n")
                            flush()
                            val fixes = services.database.locationDao().latest()
                            var lastSent = Long.MIN_VALUE
                            var lastHeartbeat = System.currentTimeMillis()
                            var lastSnapshotSent = 0L
                            while (true) {
                                // Long-lived streams remain authorized only while the device is trusted.
                                if (services.trustedOwners.byKeyId(owner.keyId) == null) break
                                val point = withTimeoutOrNull(10_000L) { fixes.first { it != null && it.timeMillis != lastSent } }
                                if (point != null && point.timeMillis != lastSent) {
                                    val payload = JSONObject().apply {
                                        put("latitude", point.latitude)
                                        put("longitude", point.longitude)
                                        put("accuracyMeters", point.accuracyMeters.toDouble())
                                        put("timeMillis", point.timeMillis)
                                        put("speedMps", point.speedMps ?: JSONObject.NULL)
                                        put("altitudeMeters", point.altitudeMeters ?: JSONObject.NULL)
                                    }
                                    write("event: location\ndata: $payload\n\n")
                                    flush()
                                    lastSent = point.timeMillis
                                    lastAuthenticatedOwnerRequestMillis = System.currentTimeMillis()
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastSnapshotSent >= LIVE_SNAPSHOT_INTERVAL_MILLIS) {
                                    val snapshot = currentSnapshotPayload()
                                    write("event: snapshot\ndata: $snapshot\n\n")
                                    flush()
                                    lastSnapshotSent = now
                                } else if (now - lastHeartbeat >= 10_000L) {
                                    write(": keepalive\n\n")
                                    flush()
                                    lastHeartbeat = System.currentTimeMillis()
                                    lastAuthenticatedOwnerRequestMillis = lastHeartbeat
                                }
                            }
                        }
                    }

                    get("/v1/trips/{start}/route") {
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        val start = call.parameters["start"]?.toLongOrNull()
                        if (owner == null || start == null) {
                            call.respondText("{\"error\":\"untrusted device or invalid trip\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        val path = "/v1/trips/$start/route"
                        val timestamp = call.request.headers[RequestAuth.HEADER_TIMESTAMP].orEmpty()
                        val nonce = call.request.headers[RequestAuth.HEADER_NONCE].orEmpty()
                        val signature = call.request.headers[RequestAuth.HEADER_SIGNATURE].orEmpty()
                        val now = System.currentTimeMillis()
                        val signedAt = timestamp.toLongOrNull()
                        val key = runCatching { AndroidSecretVault.decrypt(owner.hmacKeyB64) }.getOrNull()
                        val valid = signedAt != null && kotlin.math.abs(now - signedAt) <= RequestAuth.MAX_SKEW_MILLIS &&
                            nonce.length in 16..128 && key != null &&
                            RequestAuth.verify(key, RequestAuth.canonical("GET", path, timestamp, nonce, ByteArray(0)), signature)
                        if (!valid || !nonceCache.accept(nonce, now)) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        lastAuthenticatedOwnerRequestMillis = now
                        val points = services.database.tripDao().points(start)
                        call.respondText(JSONObject().apply {
                            put("version", 1)
                            put("tripStartMillis", start)
                            put("points", JSONArray().apply {
                                points.forEach { point -> put(JSONObject().apply {
                                    put("timeMillis", point.timeMillis)
                                    put("latitude", point.latitude)
                                    put("longitude", point.longitude)
                                    put("accuracyMeters", point.accuracyMeters.toDouble())
                                    put("speedMps", point.speedMps ?: JSONObject.NULL)
                                    put("altitudeMeters", point.altitudeMeters ?: JSONObject.NULL)
                                }) }
                            })
                        }.toString(), ContentType.Application.Json, HttpStatusCode.OK)
                    }

                    get("/v1/audio/status/{sessionId}") {
                        val sessionId = call.parameters["sessionId"].orEmpty()
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        val path = "/v1/audio/status/$sessionId"
                        if (owner == null || !authenticate(owner, call, "GET", path, ByteArray(0))) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@get
                        }
                        val current = mutableAudioRequest.value
                        if (current == null || current.sessionId != sessionId || current.ownerId != owner.ownerId) {
                            call.respondText("{\"status\":\"unavailable\"}", ContentType.Application.Json, HttpStatusCode.NotFound)
                            return@get
                        }
                        if (current.expiresAtMillis < System.currentTimeMillis() && current.status == "pending_approval") {
                            mutableAudioRequest.value = current.copy(status = "expired")
                        }
                        val value = mutableAudioRequest.value!!
                        call.respondText(JSONObject().put("sessionId", value.sessionId).put("status", value.status)
                            .put("expiresAtMillis", value.expiresAtMillis).toString(), ContentType.Application.Json, HttpStatusCode.OK)
                    }

                    post("/v1/commands") {
                        val raw = call.receiveText()
                        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BODY_BYTES) {
                            call.respondText("{\"error\":\"request too large\"}", ContentType.Application.Json, HttpStatusCode.PayloadTooLarge)
                            return@post
                        }
                        val body = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                        val commandId = body.optString("commandId")
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        if (owner == null || !commandId.matches(Regex("[A-Za-z0-9-]{16,80}"))) {
                            call.respondText("{\"error\":\"invalid command or untrusted device\"}", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        if (!authenticate(owner, call, "POST", "/v1/commands", raw.toByteArray())) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@post
                        }
                        val now = System.currentTimeMillis()
                        val expiry = body.optLong("expiresAtMillis")
                        if (expiry <= now || expiry > now + 5 * 60_000) {
                            call.respondText("{\"error\":\"command expired or expiry too far away\"}", ContentType.Application.Json, HttpStatusCode.BadRequest)
                            return@post
                        }
                        val resultDao = services.database.commandResultDao()
                        val prior = resultDao.byId(commandId)
                        if (prior != null) {
                            if (prior.ownerId != owner.ownerId) {
                                call.respondText("{\"error\":\"command id already used\"}", ContentType.Application.Json, HttpStatusCode.Conflict)
                                return@post
                            }
                            call.respondText(prior.resultJson, ContentType.Application.Json, HttpStatusCode.OK)
                            return@post
                        }
                        val result = runCatching {
                            when (body.optString("type")) {
                                "request_audio" -> {
                                    require(expiry <= now + 90_000) { "audio request expiry is too long" }
                                    val existing = mutableAudioRequest.value
                                    require(existing == null || existing.status in setOf("declined", "stopped", "expired", "complete") || existing.expiresAtMillis < now) {
                                        "another live audio request is already pending or active"
                                    }
                                    val hasMicrophonePermission = androidx.core.content.ContextCompat.checkSelfPermission(
                                        appContext, android.Manifest.permission.RECORD_AUDIO
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    // Android 14+ restricts starting microphone foreground work
                                    // while the app is backgrounded. Keep the request pending so
                                    // it can start when the Car App is visible to the user.
                                    val carAppVisible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                                    val autoApproved = owner.ownerId in audioAllowedOwnerIds() && hasMicrophonePermission && carAppVisible
                                    val request = AudioConsentRequest(
                                        sessionId = commandId,
                                        ownerId = owner.ownerId,
                                        ownerName = owner.displayName.take(60),
                                        expiresAtMillis = minOf(expiry, now + 60_000),
                                        status = if (autoApproved) "approved" else "pending_approval",
                                        ownerKey = AndroidSecretVault.decrypt(owner.hmacKeyB64)
                                    )
                                    mutableAudioRequest.value = request
                                    if (autoApproved) {
                                        runCatching {
                                            appContext.startService(android.content.Intent(appContext, com.rovyn.car.platform.LocationTrackingService::class.java)
                                                .setAction(com.rovyn.car.platform.LocationTrackingService.ACTION_AUDIO_START)
                                                .putExtra(com.rovyn.car.platform.LocationTrackingService.EXTRA_AUDIO_SESSION, commandId))
                                        }.onFailure { mutableAudioRequest.value = request.copy(status = "failed") }
                                    }
                                    val currentStatus = mutableAudioRequest.value?.status ?: "failed"
                                    JSONObject().put("commandId", commandId).put("status", currentStatus)
                                        .put("sessionId", commandId).put("expiresAtMillis", request.expiresAtMillis)
                                        .put("result", if (currentStatus == "approved") "Starting under saved in-car consent" else "Waiting for someone in the vehicle to approve live audio")
                                }
                                "stop_audio" -> {
                                    val sessionId = body.optString("sessionId")
                                    val current = mutableAudioRequest.value
                                    require(current != null && current.sessionId == sessionId && current.ownerId == owner.ownerId && current.status in setOf("pending_approval", "approved", "active")) {
                                        "audio session is not active for this Owner device"
                                    }
                                    mutableAudioRequest.value = current.copy(status = "stopped")
                                    appContext.startService(android.content.Intent(appContext, com.rovyn.car.platform.LocationTrackingService::class.java).setAction(com.rovyn.car.platform.LocationTrackingService.ACTION_AUDIO_STOP))
                                    "Live audio stopped"
                                }
                                "request_location_refresh" -> {
                                    val fix = com.rovyn.car.platform.refreshLocationOnce(appContext)
                                    "Fresh GPS location recorded at ${fix.timeMillis}"
                                }
                                "set_tracking_profile" -> {
                                    val profile = body.optString("profile")
                                    require(profile in setOf("Parked", "Driving", "Low power")) { "unsupported tracking profile" }
                                    appContext.getSharedPreferences(com.rovyn.car.platform.LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
                                        .edit().putString(com.rovyn.car.platform.LocationTrackingService.TRACKING_PROFILE, profile).apply()
                                    if (com.rovyn.car.platform.LocationTrackingService.isRunning) {
                                        appContext.startService(android.content.Intent(appContext, com.rovyn.car.platform.LocationTrackingService::class.java).setAction(com.rovyn.car.platform.LocationTrackingService.ACTION_RECONFIGURE))
                                    }
                                    "Tracking profile changed to $profile"
                                }
                                "set_auto_trip_detection" -> {
                                    require(body.has("enabled")) { "enabled is required" }
                                    appContext.getSharedPreferences(com.rovyn.car.platform.LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
                                        .edit().putBoolean(com.rovyn.car.platform.LocationTrackingService.AUTO_TRIPS, body.getBoolean("enabled")).apply()
                                    "Automatic trip detection ${if (body.getBoolean("enabled")) "enabled" else "disabled"}"
                                }
                                "upsert_geofence" -> {
                                    val fence = com.rovyn.car.data.db.GeofenceEntity(
                                        id = body.optString("geofenceId").also { require(it.matches(Regex("[A-Za-z0-9-]{8,80}"))) { "invalid geofence id" } },
                                        name = body.optString("name").also { require(it.length in 1..60) { "invalid name" } },
                                        latitude = body.getDouble("latitude").also { require(it.isFinite() && it in -90.0..90.0) },
                                        longitude = body.getDouble("longitude").also { require(it.isFinite() && it in -180.0..180.0) },
                                        radiusMeters = body.getDouble("radiusMeters").also { require(it.isFinite() && it in 50.0..5000.0) },
                                        active = body.optBoolean("active", true),
                                        inside = null
                                    )
                                    services.security.upsertFence(fence)
                                    "Geofence saved; entry and exit are inferred from GPS fixes"
                                }
                                "delete_geofence" -> {
                                    val id = body.optString("geofenceId")
                                    require(id.matches(Regex("[A-Za-z0-9-]{8,80}"))) { "invalid geofence id" }
                                    require(services.security.deleteFence(id) > 0) { "geofence does not exist" }
                                    "Geofence removed"
                                }
                                else -> error("unsupported command")
                            }
                        }.fold({ value ->
                            // Some commands (for example request_audio) have an intermediate
                            // state the Owner must act on, rather than a final acknowledgement.
                            if (value is JSONObject) value.put("commandId", commandId)
                            else JSONObject().put("commandId", commandId).put("status", "acknowledged").put("result", value)
                                .put("completedAtMillis", System.currentTimeMillis())
                        }, { JSONObject().put("commandId", commandId).put("status", "failed").put("error", it.message ?: "command failed").put("completedAtMillis", System.currentTimeMillis()) })
                        val resultJson = result.toString()
                        resultDao.insert(com.rovyn.car.data.db.CommandResultEntity(commandId, owner.ownerId, resultJson, System.currentTimeMillis()))
                        resultDao.deleteBefore(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
                        call.respondText(resultJson, ContentType.Application.Json, HttpStatusCode.OK)
                    }

                    post("/v1/trusted/revoke-self") {
                        val owner = services.trustedOwners.byKeyId(call.request.headers[RequestAuth.HEADER_KEY_ID].orEmpty())
                        if (owner == null || !authenticate(owner, call, "POST", "/v1/trusted/revoke-self", ByteArray(0))) {
                            call.respondText("{\"error\":\"authentication failed\"}", ContentType.Application.Json, HttpStatusCode.Unauthorized)
                            return@post
                        }
                        services.trustedOwners.revoke(owner.ownerId)
                        revokeAudioConsent(owner.ownerId)
                        runCatching { services.relay.removeOwner(AndroidSecretVault.decrypt(owner.hmacKeyB64)) }
                        call.respondText("{\"revoked\":true}", ContentType.Application.Json, HttpStatusCode.OK)
                    }
                  }
                }
            }
            server = embeddedServer(Netty, environment = environment).start(wait = false)
            running.set(true)
            true
        }.getOrElse {
            server?.stop(0, 0)
            server = null
            running.set(false)
            false
        }
    }

    @Synchronized
    fun stop() {
        server?.stop(gracePeriodMillis = 250, timeoutMillis = 500)
        server = null
        running.set(false)
    }

    fun isRunning(): Boolean = running.get()

    fun approveAudio(sessionId: String): Boolean {
        val current = mutableAudioRequest.value ?: return false
        if (current.sessionId != sessionId || current.status != "pending_approval" || current.expiresAtMillis < System.currentTimeMillis()) return false
        mutableAudioRequest.value = current.copy(status = "approved")
        return true
    }

    fun declineAudio(sessionId: String): Boolean {
        val current = mutableAudioRequest.value ?: return false
        if (current.sessionId != sessionId || current.status != "pending_approval") return false
        mutableAudioRequest.value = current.copy(status = "declined")
        return true
    }

    fun stopAudio(sessionId: String? = null) {
        val current = mutableAudioRequest.value ?: return
        if (sessionId == null || current.sessionId == sessionId) mutableAudioRequest.value = current.copy(status = "stopped")
    }

    fun setAudioStatus(sessionId: String, status: String) {
        val current = mutableAudioRequest.value ?: return
        if (current.sessionId == sessionId && status in setOf("active", "complete", "failed", "stopped")) {
            mutableAudioRequest.value = current.copy(status = status)
        }
    }

    private suspend fun authenticate(owner: com.rovyn.car.data.db.TrustedOwnerEntity, call: io.ktor.server.application.ApplicationCall, method: String, path: String, body: ByteArray): Boolean {
        val timestamp = call.request.headers[RequestAuth.HEADER_TIMESTAMP].orEmpty()
        val nonce = call.request.headers[RequestAuth.HEADER_NONCE].orEmpty()
        val signature = call.request.headers[RequestAuth.HEADER_SIGNATURE].orEmpty()
        val now = System.currentTimeMillis()
        val signedAt = timestamp.toLongOrNull() ?: return false
        val key = runCatching { AndroidSecretVault.decrypt(owner.hmacKeyB64) }.getOrNull() ?: return false
        val valid = kotlin.math.abs(now - signedAt) <= RequestAuth.MAX_SKEW_MILLIS && nonce.length in 16..128 &&
            RequestAuth.verify(key, RequestAuth.canonical(method, path, timestamp, nonce, body), signature)
        val accepted = valid && nonceCache.accept(nonce, now)
        if (accepted) lastAuthenticatedOwnerRequestMillis = now
        return accepted
    }

    private suspend fun currentSnapshotPayload(): JSONObject {
        val point = services.database.locationDao().latestOnce()
        val trips = services.database.tripDao().latestTrips()
        val tripSpeeds = if (trips.isEmpty()) emptyMap() else
            services.database.tripDao().minimumSpeeds(trips.map { it.startTimeMillis })
                .associate { it.tripStartMillis to it.minSpeedMps }
        val fences = services.security.fences()
        val events = services.security.recentEvents()
        val trackingPrefs = appContext.getSharedPreferences(com.rovyn.car.platform.LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
        return snapshotJson(point, trips, tripSpeeds, services.health.snapshot(), fences, events,
            trackingPrefs.getString(com.rovyn.car.platform.LocationTrackingService.TRACKING_PROFILE, "Parked") ?: "Parked",
            trackingPrefs.getBoolean(com.rovyn.car.platform.LocationTrackingService.AUTO_TRIPS, true))
    }

    private fun snapshotJson(point: com.rovyn.car.data.db.LocationPointEntity?, trips: List<com.rovyn.car.data.db.TripEntity>, tripSpeeds: Map<Long, Double?>, health: DeviceHealth,
                             fences: List<com.rovyn.car.data.db.GeofenceEntity>, events: List<com.rovyn.car.data.db.SecurityEventEntity>, profile: String, autoTrips: Boolean) = JSONObject().apply {
        put("version", 1)
        put("generatedAtMillis", System.currentTimeMillis())
        put("vehicleName", appContext.getSharedPreferences(com.rovyn.car.platform.LocationTrackingService.PREFERENCES, Context.MODE_PRIVATE)
            .getString(com.rovyn.car.platform.LocationTrackingService.VEHICLE_NAME, "My vehicle") ?: "My vehicle")
        put("trackingProfile", profile)
        put("automaticTripDetection", autoTrips)
        put("location", point?.let {
            JSONObject().apply {
                put("timeMillis", it.timeMillis)
                put("latitude", it.latitude)
                put("longitude", it.longitude)
                put("accuracyMeters", it.accuracyMeters.toDouble())
                put("speedMps", it.speedMps ?: JSONObject.NULL)
                put("altitudeMeters", it.altitudeMeters ?: JSONObject.NULL)
            }
        } ?: JSONObject.NULL)
        put("trips", JSONArray().apply {
            trips.forEach { trip ->
                put(JSONObject().apply {
                    put("startTimeMillis", trip.startTimeMillis)
                    put("endTimeMillis", trip.endTimeMillis)
                    put("distanceMeters", trip.distanceMeters)
                    put("durationMillis", trip.durationMillis)
                    put("movingMillis", trip.movingMillis)
                    put("maxSpeedMps", trip.maxSpeedMps)
                    put("minSpeedMps", tripSpeeds[trip.startTimeMillis] ?: JSONObject.NULL)
                    put("pointCount", trip.pointCount)
                    put("startUncertain", trip.startUncertain)
                    put("endUncertain", trip.endUncertain)
                })
            }
        })
        put("geofences", JSONArray().apply {
            fences.forEach { fence -> put(JSONObject().apply {
                put("id", fence.id); put("name", fence.name); put("latitude", fence.latitude); put("longitude", fence.longitude)
                put("radiusMeters", fence.radiusMeters); put("active", fence.active); put("inside", fence.inside ?: JSONObject.NULL)
            }) }
        })
        put("securityEvents", JSONArray().apply {
            events.forEach { event -> put(JSONObject().apply {
                put("kind", event.kind); put("geofenceId", event.geofenceId); put("timeMillis", event.timeMillis)
                put("latitude", event.latitude); put("longitude", event.longitude); put("observed", event.observed)
                put("geofenceName", fences.firstOrNull { it.id == event.geofenceId }?.name ?: "Geofence")
            }) }
        })
        put("health", JSONObject().apply {
            put("batteryPercent", health.batteryPercent ?: JSONObject.NULL)
            put("charging", health.charging ?: JSONObject.NULL)
            put("gpsEnabled", health.gpsEnabled ?: JSONObject.NULL)
            put("lastFixMillis", health.lastFixMillis ?: JSONObject.NULL)
            put("storageFreeBytes", health.storageFreeBytes ?: JSONObject.NULL)
            put("temperatureCelsius", health.temperatureCelsius ?: JSONObject.NULL)
        })
    }

    companion object {
        private const val MAX_BODY_BYTES = 8 * 1024
        private const val LIVE_SNAPSHOT_INTERVAL_MILLIS = 30_000L
        private const val OWNER_ACTIVE_WINDOW_MILLIS = 45_000L
        private const val AUDIO_CONSENT_PREFS = "rovyn_audio_consent"
        private const val KEY_AUDIO_ALLOWED_OWNER_IDS = "allowed_owner_ids"
    }
}
