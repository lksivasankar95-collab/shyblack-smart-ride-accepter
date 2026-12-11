package com.shyblack.shyblack_smart_ride_accepter.platform

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Recovers fares that ML Kit OCR corrupted by rendering the rupee glyph (₹)
 * as the digit "7".
 *
 * Two corruption shapes are handled conservatively:
 *  - spaced: "₹58" -> "7 58". Accepted only with supporting context (M2):
 *    the amount is alone on its line, a fare label is on the same or previous
 *    line, or a per-km estimate corroborates it. Street numbers, durations
 *    and distances ("7 100 Feet Road", "7 12 min") are never recovered.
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

        companion object {
            val EMPTY = Result(emptyList(), emptyList())
        }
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
            // M2: a spaced "7 NNN" is only a misread fare with supporting
            // context. Street numbers ("7 100 Feet Road"), durations and
            // distances never qualify.
            if (looksLikeAddressOrMeasure(text, match.range)) {
                uncorroborated.add(match.range)
                consumed.add(match.range)
                continue
            }
            val supported = isAmountOnlyLine(text, match.range) ||
                hasFareLabelNearby(text, match.range) ||
                corroborates(paise, estimate)
            if (!supported) {
                uncorroborated.add(match.range)
                consumed.add(match.range)
                continue
            }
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

    private val addressOrMeasureAfter = Regex(
        """^\s*(?:feet|ft|road|rd|street|st|main|cross|nagar|layout|block|sector|phase|stage|floor|lane|avenue|colony|apartments?|km|kms|kilomet\w*|m|min|mins|minutes?|sec|hrs?|hours?|%)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val addressBefore = Regex(
        """(?:\bno\.?|#|\bdoor|\bplot|\bflat|\bhouse|\bshop|\bgate)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val fareLabel = Regex(
        """\b(?:fare|total|earn|earnings|payout|amount|you get|price)\b|கட்டணம்|வருமானம்""",
        RegexOption.IGNORE_CASE,
    )

    private fun lineBounds(text: String, range: IntRange): IntRange {
        val start = text.lastIndexOf('\n', (range.first - 1).coerceAtLeast(0))
            .let { if (it < 0 || range.first == 0) 0 else it + 1 }
        val end = text.indexOf('\n', range.last + 1).let { if (it < 0) text.length else it }
        return start until end
    }

    private fun looksLikeAddressOrMeasure(text: String, range: IntRange): Boolean {
        val line = lineBounds(text, range)
        val after = text.substring(range.last + 1, line.last + 1)
        val before = text.substring(line.first, range.first)
        return addressOrMeasureAfter.containsMatchIn(after) || addressBefore.containsMatchIn(before)
    }

    private fun isAmountOnlyLine(text: String, range: IntRange): Boolean {
        val line = lineBounds(text, range)
        return text.substring(line.first, line.last + 1).trim() == text.substring(range).trim()
    }

    private fun hasFareLabelNearby(text: String, range: IntRange): Boolean {
        val line = lineBounds(text, range)
        val sameLine = text.substring(line.first, line.last + 1)
        if (fareLabel.containsMatchIn(sameLine)) return true
        if (line.first <= 1) return false
        val previous = lineBounds(text, (line.first - 2).coerceAtLeast(0)..(line.first - 2).coerceAtLeast(0))
        return fareLabel.containsMatchIn(text.substring(previous.first, previous.last + 1))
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
