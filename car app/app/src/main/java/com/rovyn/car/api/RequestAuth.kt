package com.rovyn.car.api

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Request authentication for the embedded API.
 *
 * Canonical string = "METHOD\nPATH\nTIMESTAMP\nNONCE\nSHA256(BODY)"; signature = base64(HMAC-SHA256(key, canonical)).
 * Timestamps outside [MAX_SKEW_MILLIS] are rejected; nonces are remembered for the skew window to block replay.
 */
object RequestAuth {
    const val HEADER_KEY_ID = "X-Rovyn-Key-Id"
    const val HEADER_TIMESTAMP = "X-Rovyn-Timestamp"
    const val HEADER_NONCE = "X-Rovyn-Nonce"
    const val HEADER_SIGNATURE = "X-Rovyn-Signature"
    const val MAX_SKEW_MILLIS = 60_000L

    fun canonical(method: String, path: String, timestamp: String, nonce: String, body: ByteArray): String {
        val bodyHash = sha256Hex(body)
        return listOf(method.uppercase(), path, timestamp, nonce, bodyHash).joinToString("\n")
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun sign(key: ByteArray, canonical: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return Base64.encode(mac.doFinal(canonical.toByteArray(Charsets.UTF_8)))
    }

    /** Constant-time comparison of the presented signature against the expected one. */
    fun verify(key: ByteArray, canonical: String, presented: String): Boolean {
        val expected = sign(key, canonical).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(expected, presented.toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    fun randomToken(bytes: Int = 32): String {
        val buf = ByteArray(bytes)
        SecureRandom().nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    /** Replay guard: remembers nonces for the skew window and rejects reuse. */
    class NonceCache(private val windowMillis: Long = MAX_SKEW_MILLIS * 2) {
        private val seen = LinkedHashMap<String, Long>()

        @Synchronized
        fun accept(nonce: String, nowMillis: Long): Boolean {
            seen.entries.removeAll { nowMillis - it.value > windowMillis }
            if (seen.containsKey(nonce)) return false
            seen[nonce] = nowMillis
            return true
        }
    }
}
