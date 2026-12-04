package com.shyblack.shyblack_smart_ride_accepter.platform

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Recovers fares that ML Kit OCR corrupted by rendering the rupee glyph (₹)
 * as the digit "7".
 *
 * Two corruption shapes are handled conservatively:
 *  - spaced: "₹58" -> "7 58" (the space between the 7 and the digits is a
 *    strong signal and is accepted as a fare candidate).
 *  - glued: "₹61.91" -> "761.91" / "₹50" -> "750". These are only accepted
 *    when an independent signal (a per-km estimate or an equal marked amount)
 *    corroborates the stripped amount. Without corroboration the corrupt
 *    amount is withheld entirely so a misread can never become a fake fare.
 *
 * Amounts that already sit next to a real currency marker are never stripped.
 */
object RupeeMisreadRecovery {
    private const val MIN_FARE_PAISE = 1000L
    private const val MIN_TOLERANCE_PAISE = 200L

    data class Recovered(
        val paise: Long,
        val range: IntRange,
        val spaced: Boolean,
    )

    data class Result(
        val recovered: List<Recovered>,
        val uncorroboratedRanges: List<IntRange>,
    ) {
        val hasUncorroborated: Boolean get() = uncorroboratedRanges.isNotEmpty()

        val excludedRanges: List<IntRange>
            get() = recovered.map { it.range } + uncorroboratedRanges
    }

    private val spaced = Regex(
        """(?<![\d.,])7[ \t\u00A0]+(\d{2,6}(?:\.\d{1,2})?)(?![\d])""",
    )
    private val gluedDecimal = Regex("""(?<![\d.,])7(\d{2,6}\.\d{2})(?![\d])""")
    private val gluedInteger = Regex("""(?<![\d.,])7(\d{2,6})(?![\d])""")

    /**
     * @param markedPaise amounts already confirmed by a currency marker.
     * @param excludeRanges source ranges occupied by marked amounts; these are
     *   never inspected for a misread.
     */
    fun analyze(
        text: String,
        markedPaise: Set<Long>,
        excludeRanges: List<IntRange> = emptyList(),
    ): Result {
        if (text.isBlank()) return Result(emptyList(), emptyList())
        val estimate = estimateTripFarePaise(text)
        val recovered = mutableListOf<Recovered>()
        val uncorroborated = mutableListOf<IntRange>()
        val consumed = mutableListOf<IntRange>()

        fun excluded(range: IntRange): Boolean = excludeRanges.any {
            range.first <= it.last && it.first <= range.last
        }

        for (match in spaced.findAll(text)) {
            if (excluded(match.range)) continue
            val paise = parsePaise(match.groupValues[1]) ?: continue
            if (paise < MIN_FARE_PAISE) continue
            recovered.add(Recovered(paise, match.range, spaced = true))
            consumed.add(match.range)
        }

        for (regex in listOf(gluedDecimal, gluedInteger)) {
            for (match in regex.findAll(text)) {
                if (excluded(match.range)) continue
                if (consumed.any { match.range.first <= it.last && it.first <= match.range.last }) {
                    continue
                }
                val stripped = parsePaise(match.groupValues[1]) ?: continue
                val raw = parsePaise(match.value) ?: continue
                if (stripped < MIN_FARE_PAISE) continue
                when {
                    stripped in markedPaise -> recovered.add(
                        Recovered(stripped, match.range, spaced = false),
                    )
                    corroborates(raw, estimate) -> Unit // Likely a real 7xx fare.
                    corroborates(stripped, estimate) -> recovered.add(
                        Recovered(stripped, match.range, spaced = false),
                    )
                    else -> uncorroborated.add(match.range)
                }
                if (recovered.lastOrNull()?.range == match.range) {
                    consumed.add(match.range)
                }
            }
        }

        return Result(recovered, uncorroborated)
    }

    fun estimateTripFarePaise(text: String): Long? {
        val perKm = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(?:/km|per\s*km)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        val maxKm = Regex("""([0-9]+(?:\.[0-9]+)?)\s*km""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .maxOrNull() ?: return null
        val estimate = (perKm * maxKm * 100).roundToLong()
        return estimate.takeIf { it > 0 }
    }

    private fun corroborates(paise: Long, estimate: Long?): Boolean {
        if (estimate == null || estimate <= 0L) return false
        val tolerance = max(estimate / 5, MIN_TOLERANCE_PAISE)
        return abs(paise - estimate) <= tolerance
    }

    private fun parsePaise(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val cleaned = value.replace(",", "").trim()
        val match = Regex("""^(\d+)(?:\.(\d{1,2}))?$""").matchEntire(cleaned) ?: return null
        val rupees = match.groupValues[1].toLongOrNull() ?: return null
        val fraction = match.groupValues[2].padEnd(2, '0').toLongOrNull() ?: 0L
        val total = rupees * 100L + fraction
        return total.takeIf { it > 0L }
    }
}
