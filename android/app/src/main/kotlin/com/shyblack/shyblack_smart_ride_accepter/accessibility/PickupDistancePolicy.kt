package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Explicit outcome of a pickup-distance extraction attempt.
 *
 * The pipeline must never coerce a missing reading to zero, reuse the trip
 * (drop) distance, or treat a per-kilometre earning rate as the pickup
 * distance. Callers use [PickupDistanceResult] to distinguish "no distance on
 * screen" from "a distance was visible but could not be parsed", and keep the
 * pickup-radius gate fail-safe.
 */
enum class PickupDistanceStatus(val wireName: String) {
    KNOWN_DISTANCE("KNOWN_DISTANCE"),
    DISTANCE_NOT_VISIBLE("DISTANCE_NOT_VISIBLE"),
    EXTRACTION_FAILED("EXTRACTION_FAILED"),
    INVALID_DISTANCE("INVALID_DISTANCE"),
}

data class PickupDistanceResult(
    val distanceKm: Double?,
    val status: PickupDistanceStatus,
    val source: String,
) {
    val hasKnownDistance: Boolean
        get() = status == PickupDistanceStatus.KNOWN_DISTANCE && distanceKm != null
}

/**
 * Shared, platform-agnostic pickup-distance gate.
 *
 * Uber's engine already extracts a pickup distance string (for example
 * "0.6 km"). Rapido and Ola do not have a dedicated extractor, so the same
 * configured limit is applied by reading the pickup distance from the offer
 * text. General eligibility keeps the gate open when no reliable distance can
 * be read, but automatic acceptance separately requires a valid distance.
 */
object PickupDistancePolicy {
    // Latin and Tamil ("கி.மீ" / "கிலோமீட்டர்") kilometre units.
    private const val UNIT =
        """(?:kms?|kilometres?|kilometers?|கி\.?\s*மீ\.?|கிலோ\s*மீட்டர்)"""
    private const val AMOUNT = """([0-9]+(?:[.,][0-9]+)?)"""

    private val valueRegex = Regex("""$AMOUNT\s*$UNIT""", RegexOption.IGNORE_CASE)
    private val distanceTokenRegex = Regex(
        """[0-9]+(?:[.,][0-9]+)?\s*$UNIT""",
        RegexOption.IGNORE_CASE,
    )
    private val pickupLabelRegex = Regex(
        """(?:pickup|pick\s*up|pick-up)""",
        RegexOption.IGNORE_CASE,
    )
    private val pickupRegex = Regex(
        """(?:pickup|pick\s*up|pick-up)[^\n]{0,60}?$AMOUNT\s*$UNIT""",
        RegexOption.IGNORE_CASE,
    )
    private val rateSuffixRegex = Regex("""^\s*(?:/|per\b)""", RegexOption.IGNORE_CASE)

    fun parseKm(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        var match = valueRegex.find(value)
        while (match != null) {
            if (!isPerKmRate(value, match.range.last + 1)) {
                toPositiveKm(match.groupValues[1])?.let { return it }
            }
            match = valueRegex.find(value, match.range.last + 1)
        }
        return null
    }

    fun fromText(text: String): Double? =
        resolveResult(text, extractedPickupDistance = null).distanceKm

    fun resolve(text: String, extractedPickupDistance: String?): Double? =
        resolveResult(text, extractedPickupDistance).distanceKm

    /**
     * Resolves the pickup distance with an explicit, non-throwing status.
     * [extractedPickupDistance] is the platform engine's own pickup field;
     * [text] is the cleaned offer text that reached the pipeline.
     */
    fun resolveResult(
        text: String,
        extractedPickupDistance: String?,
    ): PickupDistanceResult {
        val extracted = extractedPickupDistance?.trim()
        if (!extracted.isNullOrEmpty()) {
            val parsed = parseKm(extracted)
            return when {
                parsed != null -> PickupDistanceResult(
                    distanceKm = parsed,
                    status = PickupDistanceStatus.KNOWN_DISTANCE,
                    source = "extracted",
                )
                distanceTokenRegex.containsMatchIn(extracted) -> PickupDistanceResult(
                    distanceKm = null,
                    status = PickupDistanceStatus.INVALID_DISTANCE,
                    source = "extracted",
                )
                else -> PickupDistanceResult(
                    distanceKm = null,
                    status = PickupDistanceStatus.EXTRACTION_FAILED,
                    source = "extracted",
                )
            }
        }

        val match = findLabeledPickup(text)
        if (match == null) {
            val status = if (pickupLabelRegex.containsMatchIn(text)) {
                PickupDistanceStatus.EXTRACTION_FAILED
            } else {
                PickupDistanceStatus.DISTANCE_NOT_VISIBLE
            }
            return PickupDistanceResult(
                distanceKm = null,
                status = status,
                source = "none",
            )
        }
        val parsed = toPositiveKm(match.groupValues[1])
        return if (parsed != null) {
            PickupDistanceResult(
                distanceKm = parsed,
                status = PickupDistanceStatus.KNOWN_DISTANCE,
                source = "text",
            )
        } else {
            PickupDistanceResult(
                distanceKm = null,
                status = PickupDistanceStatus.INVALID_DISTANCE,
                source = "text",
            )
        }
    }

    fun exceedsLimit(distanceKm: Double?, maxKm: Double?): Boolean {
        if (distanceKm == null || maxKm == null) return false
        if (!distanceKm.isFinite() || !maxKm.isFinite() || maxKm <= 0.0) return false
        return distanceKm > maxKm
    }

    fun formatKm(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

    private fun findLabeledPickup(text: String): MatchResult? {
        var match = pickupRegex.find(text)
        while (match != null) {
            if (!isPerKmRate(text, match.range.last + 1)) return match
            match = pickupRegex.find(text, match.range.last + 1)
        }
        return null
    }

    private fun isPerKmRate(text: String, fromIndex: Int): Boolean {
        val end = (fromIndex + 8).coerceAtMost(text.length)
        return rateSuffixRegex.containsMatchIn(text.substring(fromIndex, end))
    }

    private fun toPositiveKm(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val parsed = raw.replace(',', '.').toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed <= 0.0) return null
        return parsed
    }
}
