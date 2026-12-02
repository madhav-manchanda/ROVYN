package com.rovyn.owner.data

/** Parses the Car App's SHA-256 certificate pin without accepting a truncated or ambiguous value. */
internal object FingerprintNormalizer {
    private val displayLabels = Regex("(?i)\\b(?:SHA\\s*[- ]?\\s*256|fingerprint|certificate|cert|TLS)\\b")
    private val byteSeparatedFingerprint = Regex("(?i)(?<![0-9a-f])(?:[0-9a-f]{2}[\\s:-]*){31}[0-9a-f]{2}(?![0-9a-f])")
    private val invisibleSeparators = Regex("[\\u200B-\\u200D\\u2060\\uFEFF]")

    fun normalize(value: String): String {
        // Labels are removed before hex extraction so "SHA-256" cannot be mistaken for part of
        // the pin. The candidate pattern accepts raw, colon-separated, or byte-spaced displays.
        val withoutLabels = value.replace(invisibleSeparators, "").replace(displayLabels, "")
        val candidates = byteSeparatedFingerprint.findAll(withoutLabels)
            .map { match -> match.value.hexDigits() }
            .distinct()
            .toList()
        val compact = withoutLabels.hexDigits()
        val normalized = candidates.singleOrNull() ?: compact.takeIf { candidates.isEmpty() && it.length == 64 }
        require(normalized != null) {
            val reason = if (candidates.size > 1) "found multiple 64-character fingerprints" else "found ${compact.length} hexadecimal characters"
            "Fingerprint needs one unambiguous SHA-256 value (64 hexadecimal characters); $reason. On the Car App, tap ‘Copy full fingerprint’ and paste it here."
        }
        return normalized
    }

    private fun String.hexDigits(): String = filter { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }.uppercase()
}
