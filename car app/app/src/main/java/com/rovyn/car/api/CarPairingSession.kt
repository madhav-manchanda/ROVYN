package com.rovyn.car.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.rovyn.car.data.db.TrustedOwnerDao
import com.rovyn.car.data.db.TrustedOwnerEntity
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PairingDisplay(
    val code: String,
    val address: String?,
    val certificateFingerprint: String,
    val expiresAtMillis: Long
)

/** The Car App owns one short-lived, single-use, 6-digit pairing code. */
class CarPairingSession(
    private val context: Context,
    private val trustedOwners: TrustedOwnerDao,
    val identity: CarServerIdentity = CarServerIdentity(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val random = SecureRandom()
    private var currentCode: String = nextCode()
    private var expiry: Long = clock() + CODE_TTL_MILLIS
    private val _display = MutableStateFlow(displayValue())
    val display: StateFlow<PairingDisplay> = _display.asStateFlow()
    private var failedAttempts = 0
    private var lockedUntil = 0L
    private val acceptMutex = Mutex()

    @Synchronized
    fun regenerate(): PairingDisplay {
        currentCode = nextCode()
        expiry = clock() + CODE_TTL_MILLIS
        failedAttempts = 0
        _display.value = displayValue()
        return _display.value
    }

    suspend fun accept(code: String, ownerId: String, displayName: String, keyId: String, ownerKey: ByteArray): Boolean = acceptMutex.withLock {
        val now = clock()
        if (now < lockedUntil || now > expiry || code != currentCode || ownerKey.size != OWNER_KEY_BYTES ||
            ownerId.length !in 1..80 || keyId.length !in 1..80 || displayName.length !in 1..80
        ) {
            failedAttempts += 1
            if (failedAttempts >= MAX_FAILED_ATTEMPTS) lockedUntil = now + LOCKOUT_MILLIS
            return@withLock false
        }
        trustedOwners.upsert(
            TrustedOwnerEntity(
                ownerId = ownerId,
                displayName = displayName,
                keyId = keyId,
                hmacKeyB64 = AndroidSecretVault.encrypt(ownerKey),
                pairedAtMillis = now,
                revoked = false
            )
        )
        currentCode = ""
        expiry = 0L
        _display.value = displayValue()
        true
    }

    private fun displayValue() = PairingDisplay(
        code = currentCode,
        address = wifiAddress()?.let { "https://$it:$PORT" },
        certificateFingerprint = identity.fingerprint(),
        expiresAtMillis = expiry
    )

    private fun wifiAddress(): String? = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        val capabilities = manager.getNetworkCapabilities(network) ?: return null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val interfaceName = manager.getLinkProperties(network)?.interfaceName ?: return null
        val networkInterface = NetworkInterface.getByName(interfaceName) ?: return null
        Collections.list(networkInterface.inetAddresses)
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun nextCode(): String = String.format(Locale.US, "%06d", random.nextInt(1_000_000))

    companion object {
        const val PORT = 8443
        const val CODE_TTL_MILLIS = 3 * 60 * 1000L
        const val OWNER_KEY_BYTES = 32
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_MILLIS = 5 * 60 * 1000L
    }
}
