package com.rovyn.car.api

import android.content.Context
import android.util.Base64
import com.rovyn.car.platform.LocationTrackingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.HttpURLConnection
import java.net.Socket
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Public relay client. The relay only forwards the nested Car HTTPS/TLS byte stream. */
class CarRelayClient(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val httpClient = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var tunnel: Socket? = null
    @Volatile private var active = false
    @Volatile var ownerConnected: Boolean = false
        private set
    @Volatile var state: String = "Relay not configured"
        private set

    val baseUrl: String? get() = prefs.getString(KEY_BASE, null)
    val deviceId: String? get() = prefs.getString(KEY_DEVICE_ID, null)
    val registered: Boolean get() = deviceId != null && prefs.getString(KEY_DEVICE_TOKEN, null) != null

    suspend fun register(server: String): String = withContext(Dispatchers.IO) {
        val normalized = normalizeServer(server)
        if (normalized != baseUrl || !registered) {
            val connection = (URL("$normalized/v1/devices/register").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 10_000; requestMethod = "POST"; doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                connection.outputStream.use { it.write("{}".toByteArray()) }
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                require(code in 200..299) { JSONObject(response).optString("error", "Relay registration failed ($code)") }
                val json = JSONObject(response)
                require(json.optInt("version") == 1) { "Relay protocol version is not supported" }
                val deviceId = json.getString("deviceId")
                val token = json.getString("deviceToken")
                prefs.edit().putString(KEY_BASE, normalized).putString(KEY_DEVICE_ID, deviceId)
                    .putString(KEY_DEVICE_TOKEN, AndroidSecretVault.encrypt(token.toByteArray())).apply()
            } finally { connection.disconnect() }
        }
        state = "Registered · waiting for network"
        requireNotNull(deviceId)
    }

    fun start(scope: CoroutineScope) {
        if (active || !registered) return
        active = true
        scope.launch(Dispatchers.IO) {
            var backoff = 2_000L
            while (isActive && active) {
                val base = baseUrl
                val id = deviceId
                val encrypted = prefs.getString(KEY_DEVICE_TOKEN, null)
                if (base == null || id == null || encrypted == null) { state = "Relay not configured"; delay(10_000); continue }
                val disconnected = kotlinx.coroutines.CompletableDeferred<Unit>()
                try {
                    state = "Connecting to relay"
                    val request = Request.Builder().url(base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/v1/devices/$id/car")
                        .header("Authorization", "Bearer ${String(AndroidSecretVault.decrypt(encrypted))}").build()
                    socket = httpClient.newWebSocket(request, object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) { state = "Connected to relay"; backoff = 2_000L }
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if (text.contains("owner_connected")) { ownerConnected = true; openLocalTunnel(webSocket) }
                            if (text.contains("owner_disconnected")) {
                                ownerConnected = false
                                closeTunnel()
                                // The relay WebSocket remains healthy when an Owner leaves.
                                // Clear any prior tunnel error so Settings reports the current
                                // relay connection rather than a stale failed Owner session.
                                if (socket === webSocket) state = "Connected to relay"
                            }
                        }
                        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                            runCatching { tunnel?.getOutputStream()?.write(bytes.toByteArray()) }.onFailure { closeTunnel() }
                        }
                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closeTunnel(); webSocket.close(code, reason) }
                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { ownerConnected = false; state = "Relay disconnected"; disconnected.complete(Unit) }
                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { ownerConnected = false; closeTunnel(); state = "Relay unavailable"; disconnected.complete(Unit) }
                    })
                    disconnected.await()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Local key decryption, malformed persisted configuration, and request
                    // construction can fail before OkHttp invokes a listener. Keep the durable
                    // service alive and retry instead of silently killing relay reconnection.
                    state = "Relay unavailable"
                } finally {
                    socket?.cancel()
                    socket = null
                    closeTunnel()
                }
                if (active) { delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L) }
            }
        }
    }

    fun stop() {
        active = false
        ownerConnected = false
        closeTunnel()
        socket?.close(1000, "tracking stopped")
        socket = null
        state = if (registered) "Registered · disconnected" else "Relay not configured"
    }

    suspend fun registerOwner(ownerKey: ByteArray) = withContext(Dispatchers.IO) {
        val id = requireNotNull(deviceId) { "Register this Car App with the relay first" }
        val base = requireNotNull(baseUrl)
        val encrypted = requireNotNull(prefs.getString(KEY_DEVICE_TOKEN, null))
        val ownerToken = ownerRelayToken(ownerKey)
        val tokenHash = MessageDigest.getInstance("SHA-256").digest(ownerToken.toByteArray()).joinToString("") { "%02x".format(it) }
        val connection = (URL("$base/v1/devices/$id/owners").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000; requestMethod = "POST"; doOutput = true
            setRequestProperty("Authorization", "Bearer ${String(AndroidSecretVault.decrypt(encrypted))}")
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            connection.outputStream.use { it.write(JSONObject().put("ownerTokenHash", tokenHash).toString().toByteArray()) }
            val code = connection.responseCode
            require(code in 200..299) { "Relay could not register trusted Owner ($code)" }
        } finally { connection.disconnect() }
    }

    suspend fun removeOwner(ownerKey: ByteArray) = withContext(Dispatchers.IO) {
        if (!registered) return@withContext
        val id = requireNotNull(deviceId)
        val base = requireNotNull(baseUrl)
        val encrypted = requireNotNull(prefs.getString(KEY_DEVICE_TOKEN, null))
        val ownerToken = ownerRelayToken(ownerKey)
        val ownerHash = MessageDigest.getInstance("SHA-256").digest(ownerToken.toByteArray()).joinToString("") { "%02x".format(it) }
        val connection = (URL("$base/v1/devices/$id/owners/$ownerHash").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000; readTimeout = 5_000; requestMethod = "DELETE"
            setRequestProperty("Authorization", "Bearer ${String(AndroidSecretVault.decrypt(encrypted))}")
        }
        try { require(connection.responseCode in 200..299) { "Relay could not revoke this Owner" } }
        finally { connection.disconnect() }
    }

    suspend fun publishPairingCode(code: String, expiry: Long) = withContext(Dispatchers.IO) {
        if (!registered) return@withContext
        val id = requireNotNull(deviceId); val base = requireNotNull(baseUrl)
        val encrypted = requireNotNull(prefs.getString(KEY_DEVICE_TOKEN, null))
        val body = JSONObject().put("code", code).put("expiresAtMillis", expiry).toString()
        val connection = (URL("$base/v1/devices/$id/pair-code").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000; readTimeout = 5_000; requestMethod = "POST"; doOutput = true
            setRequestProperty("Authorization", "Bearer ${String(AndroidSecretVault.decrypt(encrypted))}")
            setRequestProperty("Content-Type", "application/json")
        }
        try { connection.outputStream.use { it.write(body.toByteArray()) }; require(connection.responseCode in 200..299) }
        finally { connection.disconnect() }
    }

    private fun openLocalTunnel(webSocket: WebSocket) {
        closeTunnel()
        runCatching {
            val local = Socket().also { it.connect(java.net.InetSocketAddress("127.0.0.1", CarPairingSession.PORT), 3_000); tunnel = it }
            if (socket === webSocket) state = "Connected to relay"
            Thread {
                runCatching {
                val input = local.getInputStream()
                val buffer = ByteArray(16 * 1024)
                while (active && !local.isClosed) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (!webSocket.send(ByteString.of(*buffer.copyOf(read)))) break
                }
                }.onFailure { state = "Relay tunnel failed" }.also { closeTunnel() }
            }.apply { name = "rovyn-relay-tunnel"; isDaemon = true }.start()
        }.onFailure { state = "Relay tunnel failed"; closeTunnel() }
    }

    private fun closeTunnel() { runCatching { tunnel?.close() }; tunnel = null }

    private fun normalizeServer(input: String): String {
        val cleaned = input.trim().removeSurrounding("<", ">")
            .filterNot { it.isWhitespace() || it == '\u200B' || it == '\uFEFF' }
        val value = if (cleaned.startsWith("https://", true) || cleaned.startsWith("http://", true)) cleaned else "https://$cleaned"
        val uri = URI(value)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.path.orEmpty().all { it == '/' } && uri.query == null && uri.fragment == null) {
            "Enter the public HTTPS URL of your ROVYN relay"
        }
        return "https://${uri.host}${if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"}"
    }

    private fun ownerRelayToken(key: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return Base64.encodeToString(mac.doFinal("rovyn-relay-owner-v1".toByteArray()), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun openAudio(sessionId: String, ownerKey: ByteArray): CarAudioSocket {
        check(registered) { "Configure the public relay to use live audio" }
        val id = requireNotNull(deviceId)
        val base = requireNotNull(baseUrl)
        val token = prefs.getString(KEY_DEVICE_TOKEN, null)?.let { String(AndroidSecretVault.decrypt(it)) }
            ?: error("Relay device credentials are unavailable")
        val audio = CarAudioSocket(httpClient, "$base/v1/devices/$id/audio/car", token, sessionId, ownerKey)
        audio.connect()
        return audio
    }

    companion object {
        private const val PREFERENCES = "rovyn_relay"
        private const val KEY_BASE = "base"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_TOKEN = "device_token_enc"
    }
}

class CarAudioSocket internal constructor(
    private val client: OkHttpClient, private val url: String, private val token: String,
    private val sessionId: String, ownerKey: ByteArray
) : AutoCloseable {
    private val socketReady = CountDownLatch(1)
    private val ownerReady = CountDownLatch(1)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var open = false
    private val key = audioKey(ownerKey, sessionId)
    private val noncePrefix = ByteArray(4).also(java.security.SecureRandom()::nextBytes)
    private var sequence = 0L

    fun connect() {
        val request = Request.Builder().url(url.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://"))
            .header("Authorization", "Bearer $token").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { open = true; socketReady.countDown(); webSocket.send("audio:$sessionId") }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == "audio_peer_connected") { ownerReady.countDown(); webSocket.send("audio:$sessionId") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { open = false; socketReady.countDown() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { open = false; socketReady.countDown() }
        })
        check(socketReady.await(10, TimeUnit.SECONDS) && open) { "Live audio relay could not connect" }
        check(ownerReady.await(30, TimeUnit.SECONDS) && open) { "Owner App did not connect to the audio session" }
    }

    @Synchronized fun sendPcm(bytes: ByteArray) {
        check(open) { "Live audio connection ended" }
        val iv = ByteBuffer.allocate(12).put(noncePrefix).putLong(sequence++).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(sessionId.toByteArray())
        check(socket?.send(ByteString.of(*(iv + cipher.doFinal(bytes)))) == true) { "Audio frames could not be sent" }
    }

    override fun close() { open = false; socket?.close(1000, "audio stopped"); socket = null }

    companion object {
        fun audioKey(ownerKey: ByteArray, sessionId: String): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(ownerKey, "HmacSHA256"))
            return mac.doFinal("rovyn-audio-v1:$sessionId".toByteArray())
        }
    }
}
