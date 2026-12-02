package com.rovyn.owner.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.InetAddress
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.json.JSONObject
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Response
import okio.ByteString
import android.media.AudioTrack
import android.media.AudioAttributes
import android.media.AudioFormat
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

data class OwnerVehicleSnapshot(
    val generatedAtMillis: Long,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val locationTimeMillis: Long?,
    val trips: List<Trip>,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val gpsEnabled: Boolean?,
    val storageFreeBytes: Long?,
    val temperatureCelsius: Double?,
    val securityEvents: List<SecurityEvent> = emptyList(),
    val geofences: List<Geofence> = emptyList(),
    val trackingProfile: String? = null,
    val automaticTripDetection: Boolean? = null,
    val vehicleName: String = "My vehicle",
    val currentSpeedMps: Double? = null
)

data class LiveLocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val timeMillis: Long,
    val speedMps: Double?,
    val altitudeMeters: Double?
)

data class LiveVehicleUpdate(
    val connected: Boolean = false,
    val fix: LiveLocationFix? = null,
    val snapshot: OwnerVehicleSnapshot? = null
)

/** Pairing and snapshot client for pinned Car TLS connections over LAN or the configured relay. */
class OwnerPairingClient(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("rovyn_owner_connection", Context.MODE_PRIVATE)
    private val vault = OwnerCredentialVault(appContext)
    @Volatile private var audioSocket: WebSocket? = null
    @Volatile private var audioTrack: AudioTrack? = null

    val paired: Boolean get() = prefs.getBoolean(KEY_PAIRED, false)
    val endpoint: String? get() = prefs.getString(KEY_ENDPOINT, null)
    val relayServerUrl: String? get() = prefs.getString(KEY_RELAY_BASE, null)
    val relayDeviceId: String? get() = prefs.getString(KEY_RELAY_DEVICE_ID, null)

    suspend fun pair(endpointInput: String, codeInput: String, fingerprintInput: String, relayServerInput: String = "", relayDeviceInput: String = ""): OwnerVehicleSnapshot =
        withContext(Dispatchers.IO) {
            val remoteTunnel = if (relayServerInput.isNotBlank() && relayDeviceInput.isNotBlank())
                RelayTunnel(normalizeRelayUrl(relayServerInput), relayDeviceInput.trim(), codeInput.filter(Char::isDigit), true) else null
            // Use the real relay authority in the URL. HttpsURLConnection may resolve the URL host
            // before asking the custom socket factory for a socket, so a synthetic .invalid host
            // breaks before RelayTlsSocketFactory can establish the WebSocket tunnel.
            val endpoint = if (endpointInput.isBlank() && remoteTunnel != null) remoteTunnel.baseUrl else validateEndpoint(endpointInput)
            val code = codeInput.filter(Char::isDigit)
            require(code.length == 6) { "Enter the six-digit code shown in the Car App" }
            val pin = FingerprintNormalizer.normalize(fingerprintInput)
            val ownerId = prefs.getString(KEY_OWNER_ID, null) ?: java.util.UUID.randomUUID().toString()
            val keyId = java.util.UUID.randomUUID().toString()
            val ownerKey = ByteArray(32).also(SecureRandom()::nextBytes)
            val body = JSONObject().apply {
                put("code", code)
                put("ownerId", ownerId)
                put("keyId", keyId)
                put("displayName", Build.MODEL.take(80))
                put("ownerKey", Base64.encodeToString(ownerKey, Base64.NO_WRAP))
            }
            val response = request(endpoint, pin, "POST", "/v1/pair", body.toString(), null, remoteTunnel)
            require(response.optBoolean("paired")) { response.optString("error", "Pairing was rejected") }
            val relayBase = response.optString("relayBaseUrl").ifBlank { remoteTunnel?.baseUrl.orEmpty() }
            val relayDeviceId = response.optString("relayDeviceId").ifBlank { remoteTunnel?.deviceId.orEmpty() }
            prefs.edit()
                .putString(KEY_OWNER_ID, ownerId)
                .putString(KEY_ENDPOINT, endpoint)
                .putString(KEY_PIN, pin)
                .putString(KEY_KEY_ID, keyId)
                .putString(KEY_SECRET, vault.encrypt(ownerKey))
                .putBoolean(KEY_PAIRED, true)
                .putString(KEY_RELAY_BASE, relayBase.takeIf { it.isNotBlank() })
                .putString(KEY_RELAY_DEVICE_ID, relayDeviceId.takeIf { it.isNotBlank() })
                .apply()
            val snapshot = request(endpoint, pin, "GET", "/v1/snapshot", "", ownerKey to keyId)
            saveCachedSnapshot(snapshot)
            snapshotFrom(snapshot)
        }

    suspend fun refresh(): OwnerVehicleSnapshot = withContext(Dispatchers.IO) {
        check(paired) { "Pair with a Car App first" }
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        val snapshot = request(endpoint, pin, "GET", "/v1/snapshot", "", secret to keyId)
        saveCachedSnapshot(snapshot)
        snapshotFrom(snapshot)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun liveLocationUpdates(): Flow<LiveVehicleUpdate> = callbackFlow {
        if (!paired) {
            close(IllegalStateException("Pair with a Car App first"))
            return@callbackFlow
        }
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        val relayBase = prefs.getString(KEY_RELAY_BASE, null)
        val relayDeviceId = prefs.getString(KEY_RELAY_DEVICE_ID, null)
        val tunnel = if (relayBase != null && relayDeviceId != null)
            RelayTunnel(relayBase, relayDeviceId, ownerRelayToken(secret), false) else null
        val connectionRef = java.util.concurrent.atomic.AtomicReference<HttpsURLConnection?>()
        val reader = launch(Dispatchers.IO) {
            try {
                val url = URL(endpoint.trimEnd('/') + "/v1/live/location")
                val connection = (url.openConnection() as HttpsURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = 30_000
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    sslSocketFactory = if (tunnel != null) RelayTlsSocketFactory(pinnedSslContext(pin).socketFactory, tunnel)
                        else pinnedSslContext(pin).socketFactory
                    hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
                    setRequestProperty("Accept", "text/event-stream")
                    val timestamp = System.currentTimeMillis().toString()
                    val nonce = ByteArray(24).also(SecureRandom()::nextBytes).let { Base64.encodeToString(it, Base64.NO_WRAP) }
                    val emptyHash = MessageDigest.getInstance("SHA-256").digest(ByteArray(0)).joinToString("") { "%02x".format(it) }
                    val canonical = listOf("GET", "/v1/live/location", timestamp, nonce, emptyHash).joinToString("\n")
                    setRequestProperty("X-Rovyn-Key-Id", keyId)
                    setRequestProperty("X-Rovyn-Timestamp", timestamp)
                    setRequestProperty("X-Rovyn-Nonce", nonce)
                    setRequestProperty("X-Rovyn-Signature", hmac(secret, canonical))
                }
                connectionRef.set(connection)
                val status = connection.responseCode
                if (status !in 200..299) {
                    val error = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    throw IllegalStateException(runCatching { JSONObject(error).optString("error") }.getOrNull().orEmpty().ifBlank { "Car App returned HTTP $status" })
                }
                trySend(LiveVehicleUpdate(connected = true))
                var eventName = "message"
                connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (line.startsWith("event:")) {
                            eventName = line.removePrefix("event:").trim()
                        } else if (line.startsWith("data:")) {
                            val json = JSONObject(line.removePrefix("data:").trim())
                            if (eventName == "snapshot") {
                                val snapshot = snapshotFrom(json)
                                saveCachedSnapshot(json)
                                trySend(LiveVehicleUpdate(snapshot = snapshot))
                            } else {
                                val latitude = json.optDouble("latitude", Double.NaN)
                                val longitude = json.optDouble("longitude", Double.NaN)
                                val time = json.optLong("timeMillis", 0L)
                                if (latitude.isFinite() && latitude in -90.0..90.0 && longitude.isFinite() && longitude in -180.0..180.0 && time > 0) {
                                    trySend(LiveVehicleUpdate(fix = LiveLocationFix(latitude, longitude,
                                        json.optDouble("accuracyMeters").takeIf { it.isFinite() }?.toFloat(), time,
                                        json.optDouble("speedMps").takeIf { it.isFinite() && it >= 0.0 },
                                        json.optDouble("altitudeMeters").takeIf { it.isFinite() })))
                                }
                            }
                            eventName = "message"
                        } else if (line.isEmpty()) eventName = "message"
                    }
                }
            } catch (error: Exception) {
                close(error)
            } finally {
                connectionRef.getAndSet(null)?.disconnect()
            }
        }
        awaitClose {
            reader.cancel()
            connectionRef.getAndSet(null)?.disconnect()
        }
    }

    suspend fun tripRoute(startMillis: Long): List<TripRoutePoint> = withContext(Dispatchers.IO) {
        check(paired) { "Pair with a Car App first" }
        require(startMillis > 0) { "Invalid trip identifier" }
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        val path = "/v1/trips/$startMillis/route"
        val routeKey = "route_cache_$startMillis"
        val fresh = runCatching {
            val response = request(endpoint, pin, "GET", path, "", secret to keyId)
            require(response.optInt("version") == 1) { "Car App route version is not supported" }
            parseRoutePoints(response.optJSONArray("points") ?: org.json.JSONArray())
        }
        if (fresh.isSuccess) {
            val route = fresh.getOrThrow()
            val stride = (route.size / MAX_CACHED_ROUTE_POINTS).coerceAtLeast(1)
            val sampled = route.filterIndexed { i, _ -> i % stride == 0 || i == route.lastIndex }
            val encoded = org.json.JSONArray().apply { sampled.forEach { point -> put(JSONObject().apply {
                put("latitude", point.latitude); put("longitude", point.longitude); put("timeMillis", point.timeMillis)
                put("speedMps", point.speedMps ?: JSONObject.NULL); put("altitudeMeters", point.altitudeMeters ?: JSONObject.NULL)
            }) } }.toString()
            prefs.edit().putString(routeKey, vault.encrypt(encoded.toByteArray(Charsets.UTF_8))).apply()
            val keys = prefs.all.keys.filter { it.startsWith("route_cache_") }
            if (keys.size > MAX_CACHED_ROUTES) prefs.edit().remove(keys.first { it != routeKey }).apply()
            return@withContext route
        }
        val cached = prefs.getString(routeKey, null) ?: throw fresh.exceptionOrNull()!!
        val points = org.json.JSONArray(String(vault.decrypt(cached), Charsets.UTF_8))
        parseRoutePoints(points)
    }

    suspend fun sendCommand(type: String, values: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        check(paired) { "Pair with a Car App first" }
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        val body = JSONObject(values.toString()).put("commandId", java.util.UUID.randomUUID().toString()).put("type", type).put("expiresAtMillis", System.currentTimeMillis() + 60_000)
        request(endpoint, pin, "POST", "/v1/commands", body.toString(), secret to keyId)
    }

    suspend fun audioStatus(sessionId: String): JSONObject = withContext(Dispatchers.IO) {
        require(sessionId.matches(Regex("[A-Za-z0-9-]{16,80}")))
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        request(endpoint, pin, "GET", "/v1/audio/status/$sessionId", "", secret to keyId)
    }

    fun openAudio(sessionId: String, onState: (String) -> Unit) {
        check(paired) { "Pair with the Car App first" }
        stopAudio()
        val base = requireNotNull(prefs.getString(KEY_RELAY_BASE, null)) { "Live audio requires the configured public relay" }
        val deviceId = requireNotNull(prefs.getString(KEY_RELAY_DEVICE_ID, null)) { "Car relay device ID is unavailable" }
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        val key = audioKey(secret, sessionId)
        val expectedSession = "audio:$sessionId"
        var authorizedSession = false
        var lastSequence = -1L
        val client = okhttp3.OkHttpClient.Builder().pingInterval(15, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
        val url = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/v1/devices/$deviceId/audio/owner"
        val request = okhttp3.Request.Builder().url(url).header("Authorization", "Bearer ${ownerRelayToken(secret)}").build()
        audioSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { onState("Waiting for live audio") }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == expectedSession) {
                    authorizedSession = true
                    val min = AudioTrack.getMinBufferSize(AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    if (min <= 0) { onState("Playback unavailable"); stopAudio(); return }
                    audioTrack = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(AUDIO_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(maxOf(min, 640 * 8)).setTransferMode(AudioTrack.MODE_STREAM).build().also { it.play() }
                    onState("Listening live")
                }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (!authorizedSession || bytes.size < 28) return
                runCatching {
                    val frame = bytes.toByteArray()
                    val iv = frame.copyOfRange(0, 12)
                    val seq = ByteBuffer.wrap(iv, 4, 8).long
                    require(seq > lastSequence) { "replayed audio frame" }
                    lastSequence = seq
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                    cipher.updateAAD(sessionId.toByteArray())
                    val pcm = cipher.doFinal(frame.copyOfRange(12, frame.size))
                    audioTrack?.write(pcm, 0, pcm.size)
                }.onFailure { onState("Audio stream ended") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { audioTrack?.release(); audioTrack = null; onState("Audio ended") }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { audioTrack?.release(); audioTrack = null; onState("Audio connection failed") }
        })
    }

    fun stopAudio() {
        audioSocket?.close(1000, "owner stopped audio")
        audioSocket = null
        runCatching { audioTrack?.pause(); audioTrack?.flush(); audioTrack?.release() }
        audioTrack = null
    }

    private fun audioKey(ownerKey: ByteArray, sessionId: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ownerKey, "HmacSHA256"))
        return mac.doFinal("rovyn-audio-v1:$sessionId".toByteArray())
    }

    suspend fun revokeTrustedDevice(): Boolean = withContext(Dispatchers.IO) {
        check(paired) { "Pair with a Car App first" }
        val endpoint = requireNotNull(prefs.getString(KEY_ENDPOINT, null))
        val pin = requireNotNull(prefs.getString(KEY_PIN, null))
        val keyId = requireNotNull(prefs.getString(KEY_KEY_ID, null))
        val secret = vault.decrypt(requireNotNull(prefs.getString(KEY_SECRET, null)))
        request(endpoint, pin, "POST", "/v1/trusted/revoke-self", "", secret to keyId).optBoolean("revoked")
    }

    /** Last authenticated server snapshot, encrypted with the Owner App Keystore key. */
    suspend fun cachedSnapshot(): OwnerVehicleSnapshot? = withContext(Dispatchers.IO) {
        val encoded = prefs.getString(KEY_CACHED_SNAPSHOT, null) ?: return@withContext null
        runCatching { snapshotFrom(JSONObject(String(vault.decrypt(encoded), Charsets.UTF_8))) }.getOrNull()
    }

    private fun saveCachedSnapshot(snapshot: JSONObject) {
        prefs.edit().putString(KEY_CACHED_SNAPSHOT, vault.encrypt(snapshot.toString().toByteArray(Charsets.UTF_8))).apply()
    }

    fun disconnect() {
        stopAudio()
        val edit = prefs.edit().remove(KEY_ENDPOINT).remove(KEY_PIN).remove(KEY_KEY_ID).remove(KEY_SECRET).remove(KEY_CACHED_SNAPSHOT)
            .remove(KEY_RELAY_BASE).remove(KEY_RELAY_DEVICE_ID).putBoolean(KEY_PAIRED, false)
        prefs.all.keys.filter { it.startsWith("route_cache_") }.forEach(edit::remove)
        edit.apply()
    }

    private fun request(
        endpoint: String,
        fingerprint: String,
        method: String,
        path: String,
        body: String,
        credentials: Pair<ByteArray, String>?,
        explicitTunnel: RelayTunnel? = null
    ): JSONObject {
        val tunnel = explicitTunnel ?: credentials?.let { (secret, _) ->
            val relayBase = prefs.getString(KEY_RELAY_BASE, null)
            val relayDeviceId = prefs.getString(KEY_RELAY_DEVICE_ID, null)
            if (relayBase != null && relayDeviceId != null) RelayTunnel(relayBase, relayDeviceId, ownerRelayToken(secret), false) else null
        }
        if (tunnel == null) return requestOnce(endpoint, fingerprint, method, path, body, credentials, null)
        // Tunnel failures must stay failures: falling back to a direct request bypasses the
        // intended Car tunnel and can send authenticated API traffic to the relay HTTP endpoint.
        return requestOnce(endpoint, fingerprint, method, path, body, credentials, tunnel)
    }

    private fun requestOnce(
        endpoint: String,
        fingerprint: String,
        method: String,
        path: String,
        body: String,
        credentials: Pair<ByteArray, String>?,
        tunnel: RelayTunnel?
    ): JSONObject {
        val url = URL(endpoint.trimEnd('/') + path)
        val connection = (url.openConnection() as HttpsURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = method
            instanceFollowRedirects = false
            val pinnedFactory = pinnedSslContext(fingerprint).socketFactory
            sslSocketFactory = if (tunnel != null) RelayTlsSocketFactory(pinnedFactory, tunnel) else pinnedFactory
            // The server certificate fingerprint is checked in X509TrustManager; the address is a changing private IP.
            hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            setRequestProperty("Accept", "application/json")
            if (credentials != null) {
                val (secret, keyId) = credentials
                val timestamp = System.currentTimeMillis().toString()
                val nonce = ByteArray(24).also(SecureRandom()::nextBytes).let { Base64.encodeToString(it, Base64.NO_WRAP) }
                val bodyBytes = body.toByteArray(Charsets.UTF_8)
                val bodyHash = MessageDigest.getInstance("SHA-256").digest(bodyBytes).joinToString("") { "%02x".format(it) }
                val canonical = listOf(method, path, timestamp, nonce, bodyHash).joinToString("\n")
                setRequestProperty("X-Rovyn-Key-Id", keyId)
                setRequestProperty("X-Rovyn-Timestamp", timestamp)
                setRequestProperty("X-Rovyn-Nonce", nonce)
                setRequestProperty("X-Rovyn-Signature", hmac(secret, canonical))
            }
            if (method == "POST") {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (method == "POST") connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (status !in 200..299) throw IllegalStateException(json.optString("error").ifBlank { "Car App returned HTTP $status" })
            return json
        } finally {
            connection.disconnect()
        }
    }

    private fun pinnedSslContext(pin: String): SSLContext {
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw java.security.cert.CertificateException("Server sent no certificate")
                val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded).toHex()
                if (!MessageDigest.isEqual(actual.toByteArray(), pin.toByteArray())) {
                    // A mismatch means the peer presented a different TLS identity than the
                    // value copied from the Car App. Include the observed public certificate pin
                    // so pairing diagnostics can distinguish a stale Car identity from a relay
                    // endpoint/configuration mistake. This is public certificate metadata, never
                    // a credential or private key.
                    throw java.security.cert.CertificateException(
                        "TLS certificate mismatch. The connected endpoint presented $actual; " +
                            "the Car App shows $pin. Copy the fingerprint again from the Car App " +
                            "currently hosting the API, then retry."
                    )
                }
            }
        }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trust), SecureRandom()) }
    }

    private fun snapshotFrom(json: JSONObject): OwnerVehicleSnapshot {
        require(json.optInt("version") == 1) { "Car App API version is not supported" }
        val location = json.optJSONObject("location")
        val health = json.optJSONObject("health") ?: JSONObject()
        val trips = json.optJSONArray("trips") ?: org.json.JSONArray()
        val events = json.optJSONArray("securityEvents") ?: org.json.JSONArray()
        val fences = json.optJSONArray("geofences") ?: org.json.JSONArray()
        val date = java.text.SimpleDateFormat("EEE · d MMM", java.util.Locale.getDefault())
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val parsedTrips = (0 until trips.length()).mapNotNull { index ->
            val row = trips.optJSONObject(index) ?: return@mapNotNull null
            val start = row.optLong("startTimeMillis")
            val end = row.optLong("endTimeMillis")
            val durationMillis = row.optLong("durationMillis")
            val distanceMeters = row.optDouble("distanceMeters")
            val speedMax = row.optDouble("maxSpeedMps")
            val speedMin = row.optDouble("minSpeedMps", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            val startDate = java.util.Date(start)
            val endDate = java.util.Date(end)
            Trip(
                id = start.toString(),
                title = "Recorded trip",
                dayGroup = date.format(startDate),
                dateLabel = "${date.format(startDate)} · ${time.format(startDate)} – ${time.format(endDate)}",
                timeRange = "${time.format(startDate)} – ${time.format(endDate)}",
                from = "Recorded start",
                to = if (row.optBoolean("endUncertain")) "End uncertain" else "Recorded end",
                distanceKm = distanceMeters / 1000.0,
                durationMinutes = (durationMillis / 60_000L).toInt(),
                avgSpeed = if (durationMillis > 0L) (distanceMeters / (durationMillis / 1000.0) * 3.6).toInt() else 0,
                maxSpeed = (speedMax * 3.6).toInt(),
                timeline = listOf(
                    TripTimeline("Trip started", if (row.optBoolean("startUncertain")) "Start boundary uncertain" else "Start observed", time.format(startDate)),
                    TripTimeline("Trip ended", if (row.optBoolean("endUncertain")) "End boundary uncertain" else "Stationary boundary observed", time.format(endDate), true)
                ),
                movingTime = "${row.optLong("movingMillis") / 60_000L} min",
                gpsSamples = row.optInt("pointCount"),
                minSpeed = speedMin?.let { (it * 3.6).toInt() }
            )
        }
        val timeMillis = location?.optLong("timeMillis")?.takeIf { it > 0 }
        val parsedEvents = (0 until events.length()).mapNotNull { i -> events.optJSONObject(i)?.let { row ->
            val kind = row.optString("kind")
            SecurityEvent(kind.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase),
                "${if (row.optBoolean("observed")) "Observed" else "Inferred from GPS"} · ${row.optString("geofenceName", "Geofence")}",
                java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.optLong("timeMillis"))),
                if (kind.endsWith("ENTER")) "Entered" else "Exited",
                if (kind.endsWith("ENTER")) EventSeverity.Warning else EventSeverity.Info)
        } }
        val parsedFences = (0 until fences.length()).mapNotNull { i -> fences.optJSONObject(i)?.let { row ->
            Geofence(row.optString("name"), "${row.optDouble("radiusMeters").toInt()} m radius · ${if (row.isNull("inside")) "waiting for first fix" else if (row.optBoolean("inside")) "vehicle inside" else "vehicle outside"}", row.optBoolean("active"), row.optString("id"), row.optDouble("latitude"), row.optDouble("longitude"), row.optDouble("radiusMeters"))
        } }
        return OwnerVehicleSnapshot(
            generatedAtMillis = json.optLong("generatedAtMillis"),
            latitude = location?.optDouble("latitude")?.takeIf { location.has("latitude") },
            longitude = location?.optDouble("longitude")?.takeIf { location.has("longitude") },
            accuracyMeters = location?.optDouble("accuracyMeters")?.toFloat()?.takeIf { location.has("accuracyMeters") },
            locationTimeMillis = timeMillis,
            trips = parsedTrips,
            batteryPercent = health.optInt("batteryPercent").takeIf { health.has("batteryPercent") && !health.isNull("batteryPercent") },
            charging = health.optBoolean("charging").takeIf { health.has("charging") && !health.isNull("charging") },
            gpsEnabled = health.optBoolean("gpsEnabled").takeIf { health.has("gpsEnabled") && !health.isNull("gpsEnabled") },
            storageFreeBytes = health.optLong("storageFreeBytes").takeIf { health.has("storageFreeBytes") && !health.isNull("storageFreeBytes") },
            temperatureCelsius = health.optDouble("temperatureCelsius").takeIf { health.has("temperatureCelsius") && !health.isNull("temperatureCelsius") },
            securityEvents = parsedEvents,
            geofences = parsedFences,
            trackingProfile = json.optString("trackingProfile").takeIf { it.isNotBlank() },
            automaticTripDetection = json.has("automaticTripDetection") && !json.isNull("automaticTripDetection") && json.optBoolean("automaticTripDetection"),
            vehicleName = json.optString("vehicleName", "My vehicle").trim().take(40).ifBlank { "My vehicle" },
            currentSpeedMps = location?.optDouble("speedMps")?.takeIf { location.has("speedMps") && !location.isNull("speedMps") && it.isFinite() && it >= 0.0 }
        )
    }

    private fun parseRoutePoints(points: org.json.JSONArray): List<TripRoutePoint> = (0 until points.length()).mapNotNull { index ->
        val value = points.opt(index)
        val row = value as? JSONObject
        val legacy = value as? org.json.JSONArray
        val lat = row?.optDouble("latitude", Double.NaN) ?: legacy?.optDouble(0, Double.NaN) ?: Double.NaN
        val lon = row?.optDouble("longitude", Double.NaN) ?: legacy?.optDouble(1, Double.NaN) ?: Double.NaN
        if (!lat.isFinite() || lat !in -90.0..90.0 || !lon.isFinite() || lon !in -180.0..180.0) return@mapNotNull null
        val time = row?.optLong("timeMillis", 0L) ?: 0L
        val speed = row?.optDouble("speedMps")?.takeIf { row.has("speedMps") && !row.isNull("speedMps") && it.isFinite() && it >= 0.0 }
        val altitude = row?.optDouble("altitudeMeters")?.takeIf { row.has("altitudeMeters") && !row.isNull("altitudeMeters") && it.isFinite() }
        TripRoutePoint(lat, lon, time, speed, altitude)
    }

    private fun validateEndpoint(input: String): String {
        val normalized = if (input.startsWith("https://", true)) input else "https://$input"
        val uri = URI(normalized)
        require(uri.scheme == "https" && uri.host != null && uri.port in 1..65535 && uri.path.orEmpty().isEmpty()) {
            "Enter the HTTPS Car App address shown on the Car App"
        }
        val address = InetAddress.getByName(uri.host)
        require(address.isSiteLocalAddress || address.isLoopbackAddress) { "Pairing is limited to a private local network" }
        return "https://${uri.host}:${uri.port}"
    }

    private fun normalizeRelayUrl(input: String): String {
        val cleaned = input.trim().removeSurrounding("<", ">")
            .filterNot { it.isWhitespace() || it == '\u200B' || it == '\uFEFF' }
        val normalized = if (cleaned.startsWith("https://", true)) cleaned else "https://$cleaned"
        val uri = URI(normalized)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.path.orEmpty().all { it == '/' } && uri.query == null && uri.fragment == null) {
            "Enter your public HTTPS relay address"
        }
        return "https://${uri.host}${if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"}"
    }

    private fun hmac(key: ByteArray, input: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return Base64.encodeToString(mac.doFinal(input.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun ownerRelayToken(key: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return Base64.encodeToString(mac.doFinal("rovyn-relay-owner-v1".toByteArray()), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun ByteArray.toHex() = joinToString("") { "%02X".format(it) }

    private class OwnerCredentialVault(context: Context) {
        private val alias = "rovyn-owner-credentials-v1"
        private val app = context.applicationContext

        private fun key(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(alias, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build())
                generateKey()
            }
        }

        fun encrypt(value: ByteArray): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            return Base64.encodeToString(cipher.iv + cipher.doFinal(value), Base64.NO_WRAP)
        }

        fun decrypt(encoded: String): ByteArray {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            return cipher.doFinal(bytes.copyOfRange(12, bytes.size))
        }
    }

    companion object {
        private const val KEY_PAIRED = "paired"
        private const val KEY_ENDPOINT = "endpoint"
        private const val KEY_PIN = "pin"
        private const val KEY_OWNER_ID = "owner_id"
        private const val KEY_KEY_ID = "key_id"
        private const val KEY_SECRET = "secret_enc"
        private const val KEY_CACHED_SNAPSHOT = "snapshot_cache_enc"
        private const val KEY_RELAY_BASE = "relay_base"
        private const val KEY_RELAY_DEVICE_ID = "relay_device_id"
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val AUDIO_RATE = 16_000
        private const val MAX_CACHED_ROUTES = 10
        private const val MAX_CACHED_ROUTE_POINTS = 1500
    }
}
