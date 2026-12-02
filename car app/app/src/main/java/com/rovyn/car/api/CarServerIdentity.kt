package com.rovyn.car.api

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

/** Stable, device-bound TLS server identity. Its SHA-256 fingerprint is shown on the Car App for pin verification. */
class CarServerIdentity {
    // v2 enables raw RSA operations required by Android's TLS provider for server signatures.
    // A key's Keystore authorizations cannot be widened after creation, so keep the old alias
    // intact and create a new certificate with TLS-compatible padding permissions.
    val alias = "rovyn-car-api-tls-v2"

    init {
        val store = keyStore()
        if (!store.containsAlias(alias)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            generator.initialize(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT
                )
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE, KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setCertificateSubject(X500Principal("CN=ROVYN Car API"))
                    .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                    .setCertificateNotBefore(Date(System.currentTimeMillis() - DAY_MILLIS))
                    .setCertificateNotAfter(Date(System.currentTimeMillis() + CERTIFICATE_VALIDITY_MILLIS))
                    .build()
            )
            generator.generateKeyPair()
        }
    }

    fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun certificate(): X509Certificate = keyStore().getCertificate(alias) as X509Certificate

    fun privateKey(): PrivateKey = keyStore().getKey(alias, null) as PrivateKey

    fun fingerprint(): String = MessageDigest.getInstance("SHA-256")
        .digest(certificate().encoded)
        .joinToString("") { "%02X".format(it) }

    companion object {
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000
        private const val CERTIFICATE_VALIDITY_MILLIS = 10L * 365 * DAY_MILLIS
    }
}
