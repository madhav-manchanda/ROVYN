package com.rovyn.owner.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

internal data class RelayTunnel(val baseUrl: String, val deviceId: String, val credential: String, val pairCode: Boolean)

/** Wraps an inner Car TLS connection in opaque binary WebSocket frames to the public relay. */
internal class RelayTlsSocketFactory(
    private val delegate: SSLSocketFactory,
    private val relay: RelayTunnel
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites() = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites() = delegate.supportedCipherSuites
    override fun createSocket(): Socket = wrap()
    override fun createSocket(host: String, port: Int): Socket = wrap(host, port)
    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = wrap(host, port)
    override fun createSocket(host: InetAddress, port: Int): Socket = wrap(host.hostAddress ?: "localhost", port)
    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = wrap(address.hostAddress ?: "localhost", port)
    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        // HttpsURLConnection may create/connect a plain socket first, then ask the SSL
        // factory to layer TLS over it. Passing that socket to the delegate bypasses our
        // WebSocket relay and makes the peer certificate be Cloudflare's, not the Car's.
        // Only an already-established RelaySocket is safe to layer directly. Discard the
        // unused direct socket and build the authenticated relay tunnel for every other case.
        if (socket !is RelaySocket) {
            runCatching { socket.close() }
            return wrap(host, port)
        }
        return delegate.createSocket(socket, host, port, autoClose)
    }

    private fun wrap(host: String = "localhost", port: Int = 8443): Socket {
        val relaySocket = RelaySocket(relay)
        relaySocket.connect(java.net.InetSocketAddress(host, port), 5_000)
        return delegate.createSocket(relaySocket, host, port, true)
    }
}

private class RelaySocket(private val relay: RelayTunnel) : Socket() {
    private val opened = CountDownLatch(1)
    private val incoming = LinkedBlockingQueue<ByteArray>()
    private val closed = byteArrayOf()
    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var connected = false
    @Volatile private var closedFlag = false
    @Volatile private var timeoutMillis = 0
    private val input = RelayInputStream(incoming, closed) { timeoutMillis }
    private val output = object : OutputStream() {
        override fun write(value: Int) = write(byteArrayOf(value.toByte()))
        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (closedFlag) throw IOException("relay tunnel is closed")
            var cursor = offset
            val end = offset + length
            while (cursor < end) {
                val count = minOf(16 * 1024, end - cursor)
                val sent = webSocket?.send(ByteString.of(*buffer.copyOfRange(cursor, cursor + count))) ?: false
                if (!sent) throw IOException("relay connection closed")
                cursor += count
            }
        }
    }

    override fun connect(endpoint: SocketAddress?, timeout: Int) {
        if (endpoint == null) throw IOException("relay endpoint missing")
        val path = if (relay.pairCode) "/v1/devices/${relay.deviceId}/owner" else "/v1/devices/${relay.deviceId}/owner"
        val wsUrl = relay.baseUrl.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + path
        val request = Request.Builder().url(wsUrl).apply {
            if (relay.pairCode) header("X-Rovyn-Pair-Code", relay.credential) else header("Authorization", "Bearer ${relay.credential}")
        }.build()
        val client = RELAY_SOCKET_CLIENT
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { connected = true; opened.countDown() }
            override fun onMessage(webSocket: WebSocket, text: String) { /* Relay control frames are metadata, never application data. */ }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { incoming.offer(bytes.toByteArray()) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { connected = false; incoming.offer(closed) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { connected = false; incoming.offer(closed); opened.countDown() }
        })
        if (!opened.await(timeout.coerceAtLeast(1).toLong(), TimeUnit.MILLISECONDS) || !connected) {
            webSocket?.cancel()
            throw IOException("Car App is offline or relay pairing is unavailable")
        }
    }

    override fun getInputStream(): InputStream = input
    override fun getOutputStream(): OutputStream = output
    override fun isConnected(): Boolean = connected
    override fun isClosed(): Boolean = closedFlag
    override fun setSoTimeout(timeout: Int) { timeoutMillis = timeout }
    override fun close() {
        if (closedFlag) return
        closedFlag = true
        connected = false
        incoming.offer(closed)
        webSocket?.close(1000, "request complete")
        super.close()
    }
}

private val RELAY_SOCKET_CLIENT by lazy {
    OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
}

private class RelayInputStream(private val queue: LinkedBlockingQueue<ByteArray>, private val closed: ByteArray, private val timeout: () -> Int) : InputStream() {
    private var current = ByteArray(0)
    private var position = 0
    override fun read(): Int {
        val one = ByteArray(1)
        val count = read(one, 0, 1)
        return if (count < 0) -1 else one[0].toInt() and 0xff
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (position >= current.size) {
            current = try {
                val timeoutMillis = timeout()
                if (timeoutMillis > 0) queue.poll(timeoutMillis.toLong(), TimeUnit.MILLISECONDS) ?: throw java.net.SocketTimeoutException()
                else queue.take()
            } catch (error: InterruptedException) { Thread.currentThread().interrupt(); throw IOException(error) }
            position = 0
            if (current === closed || current.isEmpty()) return -1
        }
        val count = minOf(length, current.size - position)
        current.copyInto(buffer, offset, position, position + count)
        position += count
        return count
    }
}
