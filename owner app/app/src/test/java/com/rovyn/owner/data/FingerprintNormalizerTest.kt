package com.rovyn.owner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FingerprintNormalizerTest {
    private val pin = (0..31).joinToString("") { "%02X".format(it) }

    @Test
    fun acceptsRawFingerprintCopiedFromCarApp() {
        assertEquals(pin, FingerprintNormalizer.normalize(pin))
    }

    @Test
    fun acceptsLabeledColonSeparatedFingerprint() {
        val display = "TLS SHA-256 Fingerprint: ${pin.chunked(2).joinToString(":")}"
        assertEquals(pin, FingerprintNormalizer.normalize(display))
    }

    @Test
    fun acceptsWhitespaceSeparatedBytesAndInvisibleClipboardCharacters() {
        val display = "Fingerprint (SHA-256): ${pin.chunked(2).joinToString(" ")}\u200B"
        assertEquals(pin, FingerprintNormalizer.normalize(display))
    }

    @Test
    fun rejectsLongUnseparatedHexInsteadOfSilentlyTruncatingIt() {
        assertThrows(IllegalArgumentException::class.java) {
            FingerprintNormalizer.normalize(pin + pin.take(41))
        }
    }

    @Test
    fun rejectsMultipleDifferentFingerprintCandidates() {
        val otherPin = "F" + pin.drop(1)
        assertThrows(IllegalArgumentException::class.java) {
            FingerprintNormalizer.normalize("$pin $otherPin")
        }
    }
}
