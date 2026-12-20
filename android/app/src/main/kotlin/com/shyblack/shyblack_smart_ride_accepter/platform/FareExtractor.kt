package com.shyblack.shyblack_smart_ride_accepter.platform

enum class Eligibility(val wireName: String) {
    ELIGIBLE("eligible"),
    IGNORED("ignored"),
    REJECTED("rejected"),
    MANUAL_REVIEW("manualReview"),
}

data class FareReading(
    val fare: Double?,
    val confidence: Double,
    val reason: String,
    val ambiguous: Boolean = false,
    val farePaise: Long? = null,
)

object FareExtractor {
    private val primaryFareKeywords = listOf(
        "total fare",
        "trip fare",
        "ride fare",
        "மொத்த கட்டணம்",
        "பயணக் கட்டணம்",
    )

    private val currencyBefore = Regex(
        """(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val addOnJoiner = Regex("""\s*\+\s*""")
    private val currencyAfter = Regex(
        """([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)""",
        RegexOption.IGNORE_CASE,
    )
    private val currencyMarker = Regex(
        """(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)""",
        RegexOption.IGNORE_CASE,
    )

    private val negativeKeywords = listOf(
        "off",
        "cashback",
        "wallet",
        "balance",
        "bonus",
        "referral",
        "discount",
        "coupon",
        "promo",
        "saved",
        "per km",
        "/km",
        "rate card",
        "coins",
        "pickup charge",
        "surge charge",
        "toll",
        "tax",
        "தள்ளுபடி",
        "கேஷ்பேக்",
        "வாலட்",
        "போனஸ்",
        "ஒரு கி.மீ",
        "/கி.மீ",
    )

    private val offerControlKeywords = listOf(
        "accept",
        "decline",
        "skip",
        "reject",
        "ஏற்றுக்கொள்",
        "வேண்டாம்",
        "தவிர்",
    )

    private val expiredKeywords = listOf(
        "offer expired",
        "request expired",
        "ride expired",
        "no longer available",
        "சவாரி காலாவதியானது",
        "கோரிக்கை காலாவதியானது",
    )

    private data class Candidate(
        val farePaise: Long,
        val start: Int,
        val end: Int,
        var score: Int = 0,
    ) {
        val fare: Double
            get() = farePaise / 100.0
    }

    fun hasCurrencyMarker(text: String): Boolean = currencyMarker.containsMatchIn(text)

    fun hasExpiredSignal(text: String): Boolean {
        val lower = text.lowercase()
        return expiredKeywords.any { containsPhrase(lower, it) }
    }

    fun looksLikeOffer(text: String, platform: RidePlatform): Boolean {
        if (hasExpiredSignal(text)) return false

        val lower = text.lowercase()
        val strongSignal = platform.strongOfferKeywords.any { containsPhrase(lower, it) }
        val indicatorCount = platform.indicatorKeywords.count { containsPhrase(lower, it) }
        val hasControl = offerControlKeywords.any { containsPhrase(lower, it) }
        val currencySignal = hasCurrencyMarker(text)
        val hasMoneySignal = currencySignal ||
            lower.contains("fare") ||
            lower.contains("earn") ||
            lower.contains("கட்டணம்") ||
            lower.contains("வருமானம்")
        return hasMoneySignal &&
            (strongSignal || (hasControl && (indicatorCount >= 2 || currencySignal)))
    }

    fun extract(text: String): FareReading = extract(text, fareKeywords = emptyList())

    /**
     * [allowMisreadRecovery] (M2): the "7 NNN" rupee-glyph recovery is an OCR
     * correction. Accessibility-tree text carries the real "₹" character, so
     * the accessibility path disables recovery and a literal 7 is never
     * reinterpreted as a currency glyph.
     */
    fun extract(
        text: String,
        platform: RidePlatform,
        allowMisreadRecovery: Boolean = true,
    ): FareReading = extract(
        text,
        platform.fareKeywords,
        allowMisreadRecovery,
        rejectMeasureAfterLineBreak = platform == RidePlatform.RAPIDO,
        rateOnlyWhenAttached = platform == RidePlatform.OLA,
    )

    /**
     * OLA-1 (2026-12-15, real Ola card "₹149 | ₹31/km"): the ±14-char negative
     * window around ₹149 reached the "/km" of the neighbouring rate, so both
     * amounts scored negative and the offer was rejected ("—", 15%). With
     * [rateOnlyWhenAttached] the rate keywords "/km" and "per km" penalise an
     * amount only when the rate directly follows THAT amount. Every other
     * negative keyword and the window are unchanged. Ola only, so Rapido and
     * the generic extraction keep their exact behaviour.
     */
    private val rateKeywords = setOf("per km", "/km")
    private val attachedRate = Regex("""^\s*(?:/|per)\s*(?:km|kms)\b""")

    /**
     * R2 (RAPIDO FIRST, 2026-12-12): on a Rapido card whose fare digits are
     * missing (exit frame, partial OCR), "₹" at the end of one line followed
     * by "1.4 km" on the next was read as a ₹1.40 fare. With
     * [rejectMeasureAfterLineBreak], a symbol-then-number match is dropped
     * when a line break separates them AND the number is a distance or time
     * ("km", "m", "min", "hr"). "₹⏎50" still reads as ₹50. Rapido only, so
     * Ola's shared extraction is unchanged.
     */
    fun isMeasureAcrossLineBreak(text: String, match: MatchResult): Boolean {
        val number = match.groups[1] ?: return false
        val gap = text.substring(match.range.first, number.range.first)
        if ('\n' !in gap) return false
        val after = text.substring(number.range.last + 1).trimStart(' ', '\t')
        return measureUnit.containsMatchIn(after.take(6))
    }

    private val measureUnit = Regex("""^(?:km|kms|m|min|mins|hr|hrs)\b""", RegexOption.IGNORE_CASE)

    fun extract(
        text: String,
        fareKeywords: List<String>,
        allowMisreadRecovery: Boolean = true,
        rejectMeasureAfterLineBreak: Boolean = false,
        rateOnlyWhenAttached: Boolean = false,
    ): FareReading {
        if (text.isBlank()) {
            return FareReading(null, 0.0, "Empty screen text")
        }

        val normalized = text.replace('\u00A0', ' ')
        val lower = normalized.lowercase()
        val candidates = mutableListOf<Candidate>()
        val occupied = mutableSetOf<Int>()
        val markedRanges = mutableListOf<IntRange>()

        for (match in currencyBefore.findAll(normalized)) {
            markedRanges.add(match.range)
            if (rejectMeasureAfterLineBreak && isMeasureAcrossLineBreak(normalized, match)) continue
            val farePaise = parseAmountPaise(match.groupValues[1]) ?: continue
            if (occupied.add(match.range.first)) {
                candidates.add(
                    Candidate(
                        farePaise = farePaise,
                        start = match.range.first,
                        end = match.range.last + 1,
                    ),
                )
            }
        }
        for (match in currencyAfter.findAll(normalized)) {
            markedRanges.add(match.range)
            val farePaise = parseAmountPaise(match.groupValues[1]) ?: continue
            if (occupied.add(match.range.first)) {
                candidates.add(
                    Candidate(
                        farePaise = farePaise,
                        start = match.range.first,
                        end = match.range.last + 1,
                    ),
                )
            }
        }

        val markedPaise = candidates.map { it.farePaise }.toSet()
        val recovery = if (allowMisreadRecovery) {
            RupeeMisreadRecovery.analyze(normalized, markedPaise, markedRanges)
        } else {
            RupeeMisreadRecovery.Result.EMPTY
        }
        for (recovered in recovery.recovered) {
            if (occupied.add(recovered.range.first)) {
                candidates.add(
                    Candidate(
                        farePaise = recovered.paise,
                        start = recovered.range.first,
                        end = recovered.range.last + 1,
                    ),
                )
            }
        }

        if (candidates.isEmpty()) {
            return FareReading(
                null,
                0.0,
                if (recovery.hasUncorroborated) {
                    "Unverified rupee-glyph amount; manual review required"
                } else {
                    "No currency-denominated fare found"
                },
            )
        }

        for (candidate in candidates) {
            val beforeStart = (candidate.start - 24).coerceAtLeast(0)
            val beforeContext = lower.substring(beforeStart, candidate.start)
            val afterEnd = (candidate.end + 24).coerceAtMost(lower.length)
            val afterContext = lower.substring(candidate.end, afterEnd)
            val farStart = (candidate.start - 80).coerceAtLeast(0)
            val farEnd = (candidate.end + 80).coerceAtMost(lower.length)
            val farContext = lower.substring(farStart, farEnd)
            // Fix 4 (2026-12-20): the ±14-char window stops at line breaks, so
            // "Bonus ₹50" on the next line no longer disqualifies "₹600", and
            // harmless phrases ("Drop off", "incl. tax") are neutralised.
            val negativeStart = maxOf(
                (candidate.start - 14).coerceAtLeast(0),
                lineStartOf(lower, candidate.start),
            )
            val negativeEnd = minOf(
                (candidate.end + 14).coerceAtMost(lower.length),
                lineEndOf(lower, candidate.end),
            )
            val negativeContext = neutralNegativePhrases.replace(
                lower.substring(negativeStart, negativeEnd),
                " ",
            )

            val hasFareBefore = fareKeywords.any { containsPhrase(beforeContext, it) }
            val hasFareAfter = fareKeywords.any { containsPhrase(afterContext, it) }
            val hasFareFar = fareKeywords.any { containsPhrase(farContext, it) }
            val hasPrimaryBefore = primaryFareKeywords.any {
                containsPhrase(beforeContext, it)
            }
            val hasPrimaryAfter = primaryFareKeywords.any {
                containsPhrase(afterContext, it)
            }
            val hasPrimaryFar = primaryFareKeywords.any { containsPhrase(farContext, it) }

            var score = 1
            when {
                hasFareBefore -> score += 4
                hasFareAfter -> score += 2
                hasFareFar -> score += 1
            }
            when {
                hasPrimaryBefore -> score += 6
                hasPrimaryAfter -> score += 4
                hasPrimaryFar -> score += 1
            }
            if (!hasFareBefore && (
                    containsPhrase(beforeContext, "total") ||
                        containsPhrase(beforeContext, "amount") ||
                        containsPhrase(beforeContext, "pay")
                    )
            ) {
                score += 1
            }
            val negativeHit = negativeKeywords.any { keyword ->
                if (rateOnlyWhenAttached && keyword in rateKeywords) {
                    false
                } else {
                    containsNegative(negativeContext, keyword)
                }
            } || (rateOnlyWhenAttached && attachedRate.containsMatchIn(afterContext))
            if (negativeHit) {
                score -= 6
            }
            if (candidate.fare > 200000) {
                score -= 2
            }
            candidate.score = score
        }

        // "₹50 + ₹25": an amount joined to the previous one by "+" is an
        // add-on (bonus/incentive), not a competing fare. Only the base is
        // compared with the minimum, which can never raise a fare above it.
        val ordered = candidates.sortedBy { it.start }
        val joinedAddOns = ordered.zipWithNext()
            .filter { (base, addOn) ->
                addOn.start >= base.end &&
                    addOnJoiner.matches(normalized.substring(base.end, addOn.start))
            }
            .map { it.second.start }
        // Fix 5 (2026-12-20): "Tip ₹20", "Extra ₹15", "+₹40 included" on their
        // own line are add-ons too and are never the fare (an add-on alone
        // leaves no fare: fail closed); the base is compared with the minimum.
        val lineAddOns = candidates.filter { isAddOnLine(lower, it) }.map { it.start }
        val addOnStarts = (joinedAddOns + lineAddOns).toSet()
        val usable = candidates
            .filter { it.start !in addOnStarts }
            .filter { it.score > 0 }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.fare })

        if (usable.isEmpty()) {
            return FareReading(
                null,
                0.15,
                "Fare-like amounts were promotional or out of range",
            )
        }

        val best = usable.first()
        val competing = usable.filter {
            it.score == best.score && kotlin.math.abs(it.fare - best.fare) >= 0.01
        }
        if (competing.isNotEmpty()) {
            return FareReading(
                fare = null,
                confidence = 0.32,
                reason = "Multiple conflicting fare amounts; manual review required",
                ambiguous = true,
            )
        }

        val sameValue = usable.count { kotlin.math.abs(it.fare - best.fare) < 0.01 }
        var confidence = when {
            best.score >= 5 -> 0.93
            best.score >= 2 -> 0.82
            else -> 0.7
        }
        if (sameValue > 1) confidence += 0.03
        confidence = confidence.coerceIn(0.0, 1.0)

        return FareReading(
            fare = best.fare,
            confidence = confidence,
            reason = if (best.score >= 5) {
                "Fare found near a fare keyword"
            } else {
                "Single currency amount found"
            },
            farePaise = best.farePaise,
        )
    }

    fun decide(
        fare: Double?,
        confidence: Double,
        minimumFare: Double,
        ambiguous: Boolean = false,
        confidenceThreshold: Double = 0.6,
    ): Eligibility {
        return decide(
            farePaise = fare?.let { rupeesToPaise(it) },
            confidence = confidence,
            minimumFarePaise = rupeesToPaise(minimumFare),
            ambiguous = ambiguous,
            confidenceThreshold = confidenceThreshold,
        )
    }

    fun decide(
        farePaise: Long?,
        confidence: Double,
        minimumFarePaise: Long,
        ambiguous: Boolean = false,
        confidenceThreshold: Double = 0.6,
    ): Eligibility {
        if (minimumFarePaise <= 0L) return Eligibility.REJECTED
        if (farePaise == null || farePaise <= 0L) return Eligibility.REJECTED
        if (ambiguous || confidence < confidenceThreshold) return Eligibility.REJECTED
        return if (farePaise < minimumFarePaise) Eligibility.IGNORED else Eligibility.ELIGIBLE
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

    private val neutralNegativePhrases = Regex(
        """\bdrop[\s-]*off\b|\b(?:incl\.?|including|inclusive\s+of)\s*(?:all\s+)?tax(?:es)?\b""",
    )
    private val addOnLineRegex = Regex(
        """^\s*\+|\b(?:tips?|extra|incentives?|included)\b""",
    )

    private fun lineStartOf(text: String, index: Int): Int =
        text.lastIndexOf('\n', (index - 1).coerceAtLeast(0)).let { if (it < 0 || it >= index) 0 else it + 1 }

    private fun lineEndOf(text: String, index: Int): Int =
        text.indexOf('\n', index).let { if (it < 0) text.length else it }

    /** Fix 5: the amount's own line marks it as an add-on. */
    private fun isAddOnLine(lower: String, candidate: Candidate): Boolean {
        val start = lineStartOf(lower, candidate.start)
        val before = lower.substring(start, candidate.start)
        val after = lower.substring(candidate.end, lineEndOf(lower, candidate.end))
        return addOnLineRegex.containsMatchIn(before) ||
            Regex("""\b(?:extra|included)\b""").containsMatchIn(after)
    }

    private fun rupeesToPaise(value: Double): Long =
        kotlin.math.round(value * 100.0).toLong()

    private val phrasePatterns = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun phrasePattern(phrase: String): Regex {
        val normalized = phrase.lowercase()
        return phrasePatterns.computeIfAbsent(normalized) {
            val escaped = Regex.escape(normalized)
            Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|\\s|$)")
        }
    }

    private fun containsPhrase(context: String, phrase: String): Boolean {
        return phrasePattern(phrase).containsMatchIn(context)
    }

    private fun containsNegative(context: String, keyword: String): Boolean {
        val normalized = keyword.lowercase()
        if (normalized.contains('/')) {
            return context.contains(normalized)
        }
        return containsPhrase(context, normalized)
    }
}
