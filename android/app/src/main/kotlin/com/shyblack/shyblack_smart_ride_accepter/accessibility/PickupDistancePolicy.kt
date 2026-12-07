package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Shared, platform-agnostic pickup-distance gate.
 *
 * Uber's engine already extracts a pickup distance string (for example
 * "0.6 km"). Rapido and Ola do not have a dedicated extractor, so the same
 * configured limit is applied by reading the pickup distance from the offer
 * text. When no reliable distance can be read the gate stays open, preserving
 * the existing safe handling of offers whose distance is not visible.
 */
object PickupDistancePolicy {
    private val valueRegex = Regex(
        """([0-9]+(?:[.,][0-9]+)?)\s*(?:kms?|kilometres?|kilometers?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val pickupRegex = Regex(
        """(?:pickup|pick\s*up|pick-up)[^\n]{0,60}?""" +
            """([0-9]+(?:[.,][0-9]+)?)\s*(?:kms?|kilometres?|kilometers?)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parseKm(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        val match = valueRegex.find(value) ?: return null
        return toPositiveKm(match.groupValues[1])
    }

    fun fromText(text: String): Double? {
        if (text.isBlank()) return null
        val match = pickupRegex.find(text) ?: return null
        return toPositiveKm(match.groupValues[1])
    }

    fun resolve(text: String, extractedPickupDistance: String?): Double? =
        parseKm(extractedPickupDistance) ?: fromText(text)

    fun exceedsLimit(distanceKm: Double?, maxKm: Double?): Boolean {
        if (distanceKm == null || maxKm == null) return false
        if (!distanceKm.isFinite() || !maxKm.isFinite() || maxKm <= 0.0) return false
        return distanceKm > maxKm
    }

    fun formatKm(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

    private fun toPositiveKm(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val parsed = raw.replace(',', '.').toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed <= 0.0) return null
        return parsed
    }
}
