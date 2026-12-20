package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.FareReading
import com.shyblack.shyblack_smart_ride_accepter.platform.RupeeMisreadRecovery

data class UberOrderDetails(
    val fare: Double?,
    val farePaise: Long?,
    val category: String?,
    val taxPercent: String?,
    val earningPerKm: String?,
    val paymentType: String?,
    val riderRating: Double?,
    val pickupTime: String?,
    val pickupDistance: String?,
    val pickupAddress: String?,
    val dropTime: String?,
    val dropDistance: String?,
    val dropAddress: String?,
    val premiumAmount: String?,
    val actionLabel: String?,
    val confirmAvailable: Boolean,
)

data class FareSelection(
    val farePaise: Long?,
    val ambiguous: Boolean,
    val reason: String,
    val confidence: Double,
)

object UberOrderDetectionEngine {
    private val currencyRegex = Regex(
        """(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )

    // ML Kit's Latin recogniser frequently renders the rupee glyph (₹) as a
    // digit such as "7" (e.g. "₹58" -> "7 58", "₹116.93" -> "7 116.93"). When
    // no currency-marked amount is found, fall back to bare decimal amounts
    // that are plausible fares so a genuine offer is not dropped.
    private val looseAmountRegex = Regex("""(?<![0-9.])([0-9]{1,6}\.[0-9]{2})(?![0-9])""")
    private const val MIN_LOOSE_FARE_PAISE = 1000L

    // An Uber offer card always shows two legs as "<eta> min (<dist> km)" —
    // the pickup leg and the trip leg — e.g. "7 min (1.3 km)" and
    // "21 mins (10.5 km)". OCR 'l'/'I'/'|'->1, 'O'/'o'->0 are tolerated. Two or
    // more such legs are a category-independent offer signature, so a Parcel (or
    // any product) is recognised even when its badge word is not OCR-read.
    private val routeLegRegex = Regex(
        """[<]?\s*[0-9IloO|]{1,3}\s*mins?\b[\s(]{0,4}[0-9.,IloO]{1,6}\s*km""",
        RegexOption.IGNORE_CASE,
    )

    /** True when the text has at least two pickup/trip route legs (see above). */
    fun hasOfferRouteShape(text: String): Boolean =
        routeLegRegex.findAll(text).take(2).count() >= 2
    private const val UNIT_LOOKAHEAD = 12
    private val unitSuffixRegex = Regex(
        """^\s*(?:kms?\b|kilomet|mins?\b|minutes?\b|hrs?\b|%|/|x\b|per\b|stars?\b|★)""",
        RegexOption.IGNORE_CASE,
    )
    private val durationRegex = Regex(
        """\b[0-9]+\s*(?:mins?|minutes?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val valueAfterLabel = Regex(
        """(?is)(pickup|drop|trip).{0,40}?([0-9]+(?:\.[0-9]+)?\s*(?:min(?:ute)?s?|km))""",
    )
    private val ratingRegex = Regex(
        """(?:rating|★)\s*:?\s*([0-5](?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val taxRegex = Regex("""([0-9]+(?:\.[0-9]+)?%\s*tax)""", RegexOption.IGNORE_CASE)
    private val earningRegex = Regex(
        """(?:₹|rs\.?|inr)?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*(?:per\s*(?:km|kilometre)|/km)""",
        RegexOption.IGNORE_CASE,
    )
    private val addressAfterLabel = Regex(
        """(?is)(?:pickup|drop(?:\s*off)?).{0,180}?([A-Za-z][^\n]{8,100})""",
    )
    private val premiumRegex = Regex(
        """(?:premium|bonus)\s*:?\s*(?:₹|rs\.?|inr)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val extraRegex = Regex(
        """(?:₹|rs\.?|inr)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:extra|premium|bonus)""",
        RegexOption.IGNORE_CASE,
    )

    private val fareLabels = listOf(
        "total fare",
        "trip fare",
        "ride fare",
        "fare",
        "you earn",
        "your earnings",
        "earn",
        "payout",
        "கட்டணம்",
        "வருமானம்",
    )

    /**
     * Amounts that sit next to these words are not the trip fare. This is what
     * keeps ₹14.76/km and the ₹10 extra from being recorded as the fare.
     */
    private val nonFareKeywords = listOf(
        "/km",
        "per km",
        "/கி.மீ",
        "ஒரு கி.மீ",
        "extra",
        "bonus",
        "premium",
        "min",
        "minimum",
        "tax",
        "surge",
        "toll",
        "cashback",
        "wallet",
        "off",
        "coupon",
        "discount",
        "saved",
        "balance",
        "credit",
        "coins",
        "rate card",
        "pickup charge",
        "%",
    )

    fun selectFare(text: String, allowMisreadRecovery: Boolean = true): FareSelection {
        if (text.isBlank()) {
            return FareSelection(null, false, "Empty offer text", 0.0)
        }
        val normalized = text.replace('\u00A0', ' ')
        val candidates = mutableListOf<Pair<Long, IntRange>>()
        val currencyRanges = mutableListOf<IntRange>()
        for (match in currencyRegex.findAll(normalized)) {
            val paise = parseAmountPaise(match.groupValues[1]) ?: continue
            candidates.add(paise to match.range)
            currencyRanges.add(match.range)
        }
        val markedPaise = candidates.map { it.first }.toSet()
        val recovery = if (allowMisreadRecovery) {
            RupeeMisreadRecovery.analyze(normalized, markedPaise, currencyRanges)
        } else {
            RupeeMisreadRecovery.Result.EMPTY
        }
        for (recovered in recovery.recovered) {
            candidates.add(recovered.paise to recovered.range)
        }
        for (match in looseAmountRegex.findAll(normalized)) {
            if (currencyRanges.any { match.range.first >= it.first && match.range.last <= it.last }) {
                continue
            }
            if (recovery.excludedRanges.any {
                    match.range.first >= it.first && match.range.last <= it.last
                }
            ) {
                continue
            }
            val paise = parseAmountPaise(match.groupValues[1]) ?: continue
            if (paise < MIN_LOOSE_FARE_PAISE) continue
            // M2: a bare decimal followed by a unit is a distance, duration,
            // rate or percentage, never a fare.
            val tail = normalized.substring(
                match.range.last + 1,
                (match.range.last + 1 + UNIT_LOOKAHEAD).coerceAtMost(normalized.length),
            )
            if (unitSuffixRegex.containsMatchIn(tail)) continue
            candidates.add(paise to match.range)
        }
        if (candidates.isEmpty()) {
            return FareSelection(
                null,
                false,
                if (recovery.hasUncorroborated) {
                    "Unverified rupee-glyph amount; manual review required"
                } else {
                    "No currency-denominated fare found"
                },
                0.0,
            )
        }

        data class Scored(val farePaise: Long, val score: Int)
        val scored = mutableListOf<Scored>()
        // Fix 3 (2026-12-20): "+₹40.00 included", "Tip ₹20" lines are add-ons,
        // not competing fares, and never the fare themselves (fail closed).
        for ((paise, range) in candidates) {
            if (isAddOnLine(normalized, range)) continue
            val lineStart = normalized.lastIndexOf('\n', (range.first - 1).coerceAtLeast(0))
                .let { if (it < 0) 0 else it + 1 }
            val lineEnd = normalized.indexOf('\n', range.last + 1)
                .let { if (it < 0) normalized.length else it }
            val before = normalized.substring(lineStart, range.first).lowercase()
            val after = normalized.substring(range.last + 1, lineEnd).lowercase()
            val previousLineStart = normalized.lastIndexOf(
                '\n',
                (lineStart - 2).coerceAtLeast(0),
            ).let { if (it < 0) 0 else it + 1 }
            val previousLine = normalized
                .substring(previousLineStart, (lineStart - 1).coerceAtLeast(previousLineStart))
                .lowercase()
            // Non-fare words only exclude an amount on the same line, so a
            // "0% Tax" badge on a previous line cannot hide the real fare.
            // M2: durations such as "7 min" share a line with the fare on
            // compact cards; strip them so only a real "min"/"minimum" fare
            // label (e.g. "Minimum fare ₹50") excludes the amount.
            val beforeCtx = before.replace(durationRegex, " ")
            val afterCtx = after.replace(durationRegex, " ")
            if (nonFareKeywords.any { containsKeyword(beforeCtx, it) || containsKeyword(afterCtx, it) }) {
                continue
            }
            var score = 1
            val labelContext = "$before $previousLine $after"
            if (fareLabels.any { containsKeyword(labelContext, it) }) {
                score += 4
            }
            if (containsKeyword(before, "total") || containsKeyword(after, "total")) {
                score += 2
            }
            scored.add(Scored(paise, score))
        }

        if (scored.isEmpty()) {
            return FareSelection(
                null,
                false,
                "Only promotional or non-fare amounts were visible",
                0.2,
            )
        }

        val bestScore = scored.maxOf { it.score }
        val top = scored.filter { it.score == bestScore }
        val distinct = top.map { it.farePaise }.distinct()
        if (distinct.size > 1) {
            return FareSelection(
                null,
                true,
                "Multiple conflicting fare amounts; manual review required",
                0.32,
            )
        }
        return FareSelection(
            farePaise = distinct.single(),
            ambiguous = false,
            reason = "Total fare selected from a unique non-promotional amount",
            confidence = 0.9,
        )
    }

    fun toFareReading(text: String, allowMisreadRecovery: Boolean = true): FareReading {
        val selection = selectFare(text, allowMisreadRecovery)
        return FareReading(
            fare = selection.farePaise?.div(100.0),
            confidence = selection.confidence,
            reason = selection.reason,
            ambiguous = selection.ambiguous,
            farePaise = selection.farePaise,
        )
    }

    fun extract(
        text: String,
        confirmAvailable: Boolean,
        actionLabel: String? = null,
        allowMisreadRecovery: Boolean = true,
    ): UberOrderDetails {
        val selection = selectFare(text, allowMisreadRecovery)
        val farePaise = selection.farePaise
        val pickup = findPickup(text)
        val drop = findDrop(text)
        val rating = ratingRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val lower = text.lowercase()
        val payment = when {
            lower.contains("cash") -> "Cash"
            lower.contains("upi") -> "UPI"
            lower.contains("wallet") -> "Wallet"
            lower.contains("card") -> "Card"
            else -> null
        }
        val category = when {
            lower.contains("parcel") -> "Parcel"
            lower.contains("saver") -> "Saver"
            lower.contains("bike") -> "Bike"
            else -> null
        }
        val pickupAddress = extractAddress(text, "pickup")
        val dropAddress = extractAddress(text, "drop")
        val premium = premiumRegex.find(text)?.groupValues?.get(1)?.let { "₹$it" }
        val extra = extraRegex.find(text)?.groupValues?.get(1)?.let { "₹$it" }

        return UberOrderDetails(
            fare = farePaise?.div(100.0),
            farePaise = farePaise,
            category = category,
            taxPercent = taxRegex.find(text)?.groupValues?.get(1),
            earningPerKm = earningRegex.find(text)?.value?.trim(),
            paymentType = payment,
            riderRating = rating,
            pickupTime = pickup?.first,
            pickupDistance = pickup?.second,
            pickupAddress = pickupAddress,
            dropTime = drop?.first,
            dropDistance = drop?.second,
            dropAddress = dropAddress,
            premiumAmount = premium ?: extra,
            actionLabel = actionLabel,
            confirmAvailable = confirmAvailable,
        )
    }

    fun isUberOrderText(text: String, actionAvailable: Boolean): Boolean {
        if (!actionAvailable) return false
        val lower = text.lowercase()
        val hasRoute = lower.contains("pickup") && lower.contains("drop")
        val hasCategory = lower.contains("bike") ||
            lower.contains("parcel") ||
            lower.contains("saver")
        val hasUberSignal = lower.contains("uber") ||
            lower.contains("trip request") ||
            lower.contains("new request") ||
            lower.contains("new trip")
        val hasRouteShape = hasOfferRouteShape(text)
        if (!hasRoute && !hasCategory && !hasUberSignal && !hasRouteShape) return false
        val selection = selectFare(text)
        if (selection.farePaise == null) return false
        return hasRoute || hasCategory || hasUberSignal || hasRouteShape
    }

    private fun findPickup(text: String): Pair<String?, String?>? {
        val normalized = text.lowercase()
        val time = Regex("""pickup.{0,30}?([0-9]+\s*(?:min(?:ute)?s?|mins))""")
            .find(normalized)?.groupValues?.get(1)
        val distance = Regex("""pickup.{0,30}?([0-9]+(?:\.[0-9]+)?\s*km)""")
            .find(normalized)?.groupValues?.get(1)
        return if (time != null || distance != null) time to distance else null
    }

    private fun findDrop(text: String): Pair<String?, String?>? {
        val normalized = text.lowercase()
        val time = Regex("""(?:drop|dropoff|drop off).{0,30}?([0-9]+\s*(?:min(?:ute)?s?|mins))""")
            .find(normalized)?.groupValues?.get(1)
        val distance = Regex("""(?:drop|dropoff|drop off).{0,30}?([0-9]+(?:\.[0-9]+)?\s*km)""")
            .find(normalized)?.groupValues?.get(1)
        return if (time != null || distance != null) time to distance else null
    }

    private fun extractAddress(text: String, label: String): String? {
        val pattern = Regex(
            """(?is)$label.{0,240}?(?:\n\s*)([A-Za-z][^\n]{5,120})""",
        )
        return pattern.find(text)?.groupValues?.get(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseAmountPaise(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val cleaned = value.replace(",", "").trim()
        val match = Regex("""^(\d+)(?:\.(\d{1,2}))?$""").matchEntire(cleaned) ?: return null
        val rupees = match.groupValues[1].toLongOrNull() ?: return null
        val fraction = match.groupValues[2].padEnd(2, '0').toLongOrNull() ?: 0L
        val total = rupees * 100L + fraction
        return total.takeIf { it > 0L }
    }

    private val addOnBeforeRegex = Regex("""^\s*\+|\b(?:tips?|extra|incentives?)\b""", RegexOption.IGNORE_CASE)
    private val addOnAfterRegex = Regex("""\b(?:included|extra)\b""", RegexOption.IGNORE_CASE)

    private fun isAddOnLine(text: String, range: IntRange): Boolean {
        val lineStart = text.lastIndexOf('\n', (range.first - 1).coerceAtLeast(0))
            .let { if (it < 0 || it >= range.first) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', range.last + 1).let { if (it < 0) text.length else it }
        return addOnBeforeRegex.containsMatchIn(text.substring(lineStart, range.first)) ||
            addOnAfterRegex.containsMatchIn(text.substring(range.last + 1, lineEnd))
    }

    private val phrasePatterns = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun containsKeyword(context: String, keyword: String): Boolean {
        val normalized = keyword.lowercase()
        if (normalized.any { !it.isLetterOrDigit() }) {
            return context.contains(normalized)
        }
        val pattern = phrasePatterns.computeIfAbsent(normalized) {
            val escaped = Regex.escape(normalized)
            Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|$)")
        }
        return pattern.containsMatchIn(context)
    }
}
