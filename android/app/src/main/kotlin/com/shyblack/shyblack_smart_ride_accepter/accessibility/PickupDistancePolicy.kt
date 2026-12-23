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
    NOT_REQUIRED("NOT_REQUIRED"),
}

data class PickupDistanceResult(
    val distanceKm: Double?,
    val status: PickupDistanceStatus,
    val source: String,
    val rawText: String? = null,
    val parseError: String? = null,
) {
    val hasKnownDistance: Boolean
        get() = status == PickupDistanceStatus.KNOWN_DISTANCE && distanceKm != null

    /**
     * Diagnostic label used by telemetry. It mirrors the phase wording while
     * keeping the existing status enum stable for callers and tests.
     */
    val diagnosticStatus: String
        get() = when (status) {
            PickupDistanceStatus.KNOWN_DISTANCE -> "VALID_DISTANCE"
            PickupDistanceStatus.DISTANCE_NOT_VISIBLE -> "DISTANCE_UNAVAILABLE"
            PickupDistanceStatus.EXTRACTION_FAILED -> "PARSE_FAILED"
            PickupDistanceStatus.INVALID_DISTANCE -> "PARSE_FAILED"
            PickupDistanceStatus.NOT_REQUIRED -> "NOT_REQUIRED"
        }
}

/**
 * Shared, platform-agnostic pickup-distance gate.
 *
 * Uber's engine extracts a pickup distance when the label is present (for
 * example "Pickup: 7 min (0.6 km)"). Real offer cards sometimes render the two
 * route rows as unlabelled "3 min (0.4 km)" / "18 min (8.1 km)" pairs, so the
 * policy can optionally infer the pickup row by order while always excluding
 * explicitly drop/trip-labelled distances and per-kilometre earning rates.
 */
object PickupDistancePolicy {
    // Latin and Tamil ("கி.மீ" / "கிலோமீட்டர்") kilometre units.
    private const val UNIT =
        """(?:kms?|kilometres?|kilometers?|கி\.?\s*மீ\.?|கிலோ\s*மீட்டர்)"""
    private const val AMOUNT = """([0-9]+(?:[.,][0-9]+)?)"""

    /**
     * Fix 6 (2026-12-20): metre units ("950 m", "800 mtrs", "120 metres").
     * Captured as group 2 so the value is converted to km. A bare "m" is a
     * metre only from [BARE_METRE_MIN] up: "4m" can mean four minutes, and a
     * minute misread as metres would make a far pickup look near (fail open).
     */
    private const val METRE_UNIT = """(m|mtrs?|metres?|meters?)(?![a-z])"""
    private const val DIST_UNIT = """(?:$UNIT|$METRE_UNIT)"""
    const val BARE_METRE_MIN = 100.0

    private val valueRegex = Regex("""$AMOUNT\s*$DIST_UNIT""", RegexOption.IGNORE_CASE)
    private val distanceTokenRegex = Regex(
        """[0-9]+(?:[.,][0-9]+)?\s*$DIST_UNIT""",
        RegexOption.IGNORE_CASE,
    )
    private val pickupLabelRegex = Regex(
        """\b(?:pickup|pick\s*up|pick-up)\b""",
        RegexOption.IGNORE_CASE,
    )
    // Word-bounded (M5): "trip" inside "Trip request" / "New trip" headers or
    // "Trip fare" is not a route label and is stripped before matching.
    private val dropLabelRegex = Regex(
        """\b(?:drop\s*off|dropoff|drop|trip)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val nonRouteTripPhrases = Regex(
        """\b(?:trip\s+request|new\s+trip|trip\s+offer|trip\s+fare|trip\s+earnings?|trip\s+radar)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val awayRegex = Regex("""\baway\b""", RegexOption.IGNORE_CASE)
    private val pickupRegex = Regex(
        """(?:pickup|pick\s*up|pick-up)[^\n]{0,60}?$AMOUNT\s*$DIST_UNIT""",
        RegexOption.IGNORE_CASE,
    )
    private val rateSuffixRegex = Regex("""^\s*(?:/|per\b)""", RegexOption.IGNORE_CASE)

    /**
     * Fix 2 (2026-12-20): "1 km / 3 min" is a pickup row, not a per-km rate.
     * A "/" or "per" after a distance makes it a rate only when a currency
     * mark is attached to the number ("₹13 per km"-style), or when it is a
     * speed ("30 km/h").
     */
    private val currencyBeforeRegex = Regex("""(?:₹|rs\.?|inr)\s*$""", RegexOption.IGNORE_CASE)
    private val speedSuffixRegex = Regex("""^\s*/\s*h(?:r|our)?s?\b""", RegexOption.IGNORE_CASE)
    /** "13.01 km / km": a rate whose currency mark was lost. */
    private val perKmSuffixRegex = Regex("""^\s*(?:/|per)\s*(?:kms?\b|kilomet)""", RegexOption.IGNORE_CASE)
    private val whitespaceRegex = Regex("""\s+""")
    // "2 min (" immediately before a distance on the same row.
    private val etaBeforeRegex = Regex(
        """(?<![0-9])([0-9]{1,2})\s*(?:min(?:ute)?s?|mins)\s*\(?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Longest pickup ETA (minutes) for which a displayed "0 km" is trusted as a
     * real zero-distance pickup. Uber rounds pickups under 50 m to "0 km"
     * ("2 min (0 km)"). A bare or OCR-misread zero ("8 km" read as "0 km")
     * without a short ETA on the same row stays invalid (fail closed).
     */
    const val ZERO_KM_MAX_ETA_MIN = 3

    /**
     * OLA-2 (2026-12-15): Ola prints the ETA after the distance on the same
     * row ("0 km · 1 mins"). allowZeroWithEtaAfter (Ola only) also limits pair
     * inference to such rows. With it a zero is trusted when
     * that row shows an ETA of at most [ZERO_KM_MAX_ETA_MIN] minutes right after
     * the unit. Negative, unparsable or bare zeros stay invalid (fail closed).
     */
    private val etaAfterRegex = Regex(
        """^\s*[·•|,\-–/]?\s*\(?\s*([0-9]{1,2})\s*(?:min(?:ute)?s?|mins)\b""",
        RegexOption.IGNORE_CASE,
    )

    private data class DistanceMention(
        val value: Double?,
        val raw: String,
        val start: Int,
        val end: Int,
        val snippet: String,
        val isRate: Boolean,
        val hasPickupLabel: Boolean,
        val hasDropLabel: Boolean,
        val hasAwayCue: Boolean,
        /** OLA-2: the row reads "<n> km · <m> mins" (ETA right after the unit). */
        val hasEtaAfter: Boolean = false,
    )

    private enum class LabelKind {
        NONE,
        PICKUP,
        DROP,
    }

    fun parseKm(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        var match = valueRegex.find(value)
        while (match != null) {
            if (!isRateAt(value, match.range.first, match.range.last + 1)) {
                kmFrom(match.groupValues[1], match.groups[2]?.value)?.let { return it }
            }
            match = valueRegex.find(value, match.range.last + 1)
        }
        return null
    }

    /** km for an amount; [metreUnit] non-null means the unit was metres (fix 6). */
    private fun kmFrom(amount: String?, metreUnit: String?): Double? {
        if (metreUnit == null) return toPositiveKm(amount)
        val metres = toPositiveKm(amount) ?: return null
        val bare = metreUnit.equals("m", ignoreCase = true)
        if (bare && metres < BARE_METRE_MIN) return null
        return metres / 1000.0
    }

    private fun isUnusableMetre(match: MatchResult): Boolean =
        match.groups[2] != null && kmFrom(match.groupValues[1], match.groups[2]?.value) == null

    fun fromText(text: String): Double? =
        resolveResult(text, extractedPickupDistance = null).distanceKm

    fun resolve(text: String, extractedPickupDistance: String?): Double? =
        resolveResult(text, extractedPickupDistance).distanceKm

    /**
     * Resolves the pickup distance with an explicit, non-throwing status.
     * [extractedPickupDistance] is the platform engine's own pickup field;
     * [text] is the cleaned offer text that reached the pipeline.
     *
     * [allowUnlabeledPairInference] is enabled for Uber offer cards that render
     * pickup/drop as icon rows without the literal "Pickup"/"Drop" words. It is
     * never used to guess when an explicit drop/trip label is present.
     */
    fun resolveResult(
        text: String,
        extractedPickupDistance: String?,
        allowUnlabeledPairInference: Boolean = false,
        pickupRequired: Boolean = true,
        allowZeroWithEtaAfter: Boolean = false,
    ): PickupDistanceResult {
        if (!pickupRequired) {
            return PickupDistanceResult(
                distanceKm = null,
                status = PickupDistanceStatus.NOT_REQUIRED,
                source = "none",
                parseError = "pickup_not_required",
            )
        }

        // U6: OCR of Uber's "<1 min (0 km)" pickup row (REAL DEVICE 10:54:07,
        // ₹126.11, pickup EXTRACTION_FAILED). Repairs only the zero inside
        // "N min (O km)" and an l/I/| read for the digit 1 in that ETA; the
        // repaired row still has to pass the short-ETA zero-km rule.
        val repaired = repairZeroKmRows(text)
        if (repaired != text) {
            return resolveResult(
                repaired, extractedPickupDistance, allowUnlabeledPairInference, pickupRequired, allowZeroWithEtaAfter,
            )
        }

        val extracted = extractedPickupDistance?.trim()
        if (!extracted.isNullOrEmpty()) {
            val parsed = parseKm(extracted)
            return when {
                parsed != null -> PickupDistanceResult(
                    distanceKm = parsed,
                    status = PickupDistanceStatus.KNOWN_DISTANCE,
                    source = "extracted",
                    rawText = extracted.take(MAX_RAW_TEXT),
                )
                distanceTokenRegex.containsMatchIn(extracted) -> {
                    val invalid = PickupDistanceResult(
                        distanceKm = null,
                        status = PickupDistanceStatus.INVALID_DISTANCE,
                        source = "extracted",
                        rawText = extracted.take(MAX_RAW_TEXT),
                        parseError = "non_positive_distance",
                    )
                    // An extracted "0 km" carries no ETA; only the full text
                    // can prove it is a real zero-distance pickup.
                    val fromText = resolveResult(
                        text,
                        extractedPickupDistance = null,
                        allowUnlabeledPairInference = allowUnlabeledPairInference,
                        allowZeroWithEtaAfter = allowZeroWithEtaAfter,
                    )
                    if (fromText.status == PickupDistanceStatus.KNOWN_DISTANCE) fromText else invalid
                }
                else -> PickupDistanceResult(
                    distanceKm = null,
                    status = PickupDistanceStatus.EXTRACTION_FAILED,
                    source = "extracted",
                    rawText = extracted.take(MAX_RAW_TEXT),
                    parseError = "no_distance_token",
                )
            }
        }

        // Fast path: a distance on the same line as an explicit pickup label.
        val labeled = findLabeledPickup(text)
        if (labeled != null) {
            return resultFromMatch(labeled, "text", text, allowZeroWithEtaAfter)
        }

        val mentions = collectDistances(text, allowZeroWithEtaAfter)
        val labeledMention = mentions.firstOrNull { it.hasPickupLabel && !it.isRate }
        if (labeledMention != null) {
            return resultFromMention(labeledMention, "text")
        }

        val awayMention = mentions.firstOrNull {
            it.hasAwayCue && !it.isRate && !it.hasDropLabel
        }
        if (awayMention != null) {
            return resultFromMention(awayMention, "away")
        }

        if (allowUnlabeledPairInference) {
            // Ola: only its own "<n> km · <m> mins" route rows form the pair, so
            // bare unlabelled distances on an Ola screen still fail closed.
            val inferred = inferUnlabeledPickup(mentions, requireEtaRows = allowZeroWithEtaAfter)
            if (inferred != null) {
                return resultFromMention(inferred, "pair_order")
            }
        }

        val hasPickupLabel = pickupLabelRegex.containsMatchIn(text)
        val visibleDistances = mentions.filter { !it.isRate }
        val nonDropDistances = visibleDistances.filter { !it.hasDropLabel }
        val status = when {
            hasPickupLabel -> PickupDistanceStatus.EXTRACTION_FAILED
            nonDropDistances.isEmpty() -> PickupDistanceStatus.DISTANCE_NOT_VISIBLE
            !allowUnlabeledPairInference -> PickupDistanceStatus.DISTANCE_NOT_VISIBLE
            else -> PickupDistanceStatus.EXTRACTION_FAILED
        }
        val parseError = when {
            hasPickupLabel -> "pickup_label_without_distance"
            nonDropDistances.isEmpty() -> "no_pickup_signal"
            !allowUnlabeledPairInference -> "no_pickup_signal"
            else -> "ambiguous_pickup_distance"
        }
        return PickupDistanceResult(
            distanceKm = null,
            status = status,
            source = "none",
            rawText = visibleDistances.firstOrNull()?.snippet,
            parseError = parseError,
        )
    }

    fun exceedsLimit(distanceKm: Double?, maxKm: Double?): Boolean {
        if (distanceKm == null || maxKm == null) return false
        // 1.0.51: 0 km is a real limit (only a 0 km pickup passes); it used to
        // mean "no limit", which would have let every pickup through.
        if (!distanceKm.isFinite() || !maxKm.isFinite() || maxKm < 0.0) return false
        return distanceKm > maxKm
    }

    fun formatKm(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

    private fun findLabeledPickup(text: String): MatchResult? {
        var match = pickupRegex.find(text)
        while (match != null) {
            val amountStart = match.groups[1]?.range?.first ?: match.range.first
            if (!isRateAt(text, amountStart, match.range.last + 1) && !isUnusableMetre(match)) return match
            match = pickupRegex.find(text, match.range.last + 1)
        }
        return null
    }

    private fun resultFromMatch(
        match: MatchResult,
        source: String,
        text: String,
        allowZeroWithEtaAfter: Boolean = false,
    ): PickupDistanceResult {
        val raw = match.value.trim().take(MAX_RAW_TEXT)
        val amount = match.groups[1]
        val metre = match.groups[2]?.value
        val parsed = kmFrom(match.groupValues[1], metre)
            ?: if (metre != null) null else amount?.let { zeroKmWithShortEta(it.value, text, it.range.first) }
            ?: if (allowZeroWithEtaAfter && amount != null && metre == null) {
                zeroKmWithShortEtaAfter(amount.value, text, match.range.last + 1)
            } else {
                null
            }
        return if (parsed != null) {
            PickupDistanceResult(
                distanceKm = parsed,
                status = PickupDistanceStatus.KNOWN_DISTANCE,
                source = source,
                rawText = raw,
            )
        } else {
            PickupDistanceResult(
                distanceKm = null,
                status = PickupDistanceStatus.INVALID_DISTANCE,
                source = source,
                rawText = raw,
                parseError = "non_positive_distance",
            )
        }
    }

    private fun resultFromMention(
        mention: DistanceMention,
        source: String,
    ): PickupDistanceResult {
        val parsed = mention.value
        return if (parsed != null && parsed >= 0.0) {
            PickupDistanceResult(
                distanceKm = parsed,
                status = PickupDistanceStatus.KNOWN_DISTANCE,
                source = source,
                rawText = mention.snippet,
            )
        } else {
            PickupDistanceResult(
                distanceKm = null,
                status = PickupDistanceStatus.INVALID_DISTANCE,
                source = source,
                rawText = mention.snippet,
                parseError = "non_positive_distance",
            )
        }
    }

    private fun collectDistances(text: String, allowZeroWithEtaAfter: Boolean = false): List<DistanceMention> {
        val mentions = mutableListOf<DistanceMention>()
        for (match in valueRegex.findAll(text)) {
            // Fix 6: a bare small "m" (may be minutes) is not a distance at all,
            // so it can never join or break a pickup/drop pair.
            if (isUnusableMetre(match)) continue
            val metre = match.groups[2]?.value
            val start = match.range.first
            val end = match.range.last + 1
            val raw = match.value
            val isRate = isRateAt(text, start, end)
            val lineStart = text.lastIndexOf('\n', start - 1).let {
                if (it < 0) 0 else it + 1
            }
            val lineEnd = text.indexOf('\n', end).let {
                if (it < 0) text.length else it
            }
            val sameLineBefore = text.substring(lineStart, start)
            val sameLineAfter = text.substring(end, lineEnd)
            val previousText = previousLabelLine(text, lineStart)
            val kind = when {
                labelKind(sameLineBefore) != LabelKind.NONE -> labelKind(sameLineBefore)
                labelKind(sameLineAfter) != LabelKind.NONE -> labelKind(sameLineAfter)
                else -> labelKind(previousText)
            }
            val hasAwayCue = awayRegex.containsMatchIn(sameLineAfter)
            val hasEtaAfter = etaAfterRegex.containsMatchIn(sameLineAfter)
            val snippet = text.substring(
                (start - SNIPPET_BEFORE).coerceAtLeast(0),
                (end + SNIPPET_AFTER).coerceAtMost(text.length),
            ).replace(whitespaceRegex, " ").trim().take(MAX_RAW_TEXT)
            mentions.add(
                DistanceMention(
                    value = kmFrom(match.groupValues[1], metre)
                        ?: if (metre != null) null else zeroKmWithShortEta(match.groupValues[1], text, start)
                        ?: if (allowZeroWithEtaAfter && metre == null) {
                            zeroKmWithShortEtaAfter(match.groupValues[1], text, end)
                        } else {
                            null
                        },
                    raw = raw,
                    start = start,
                    end = end,
                    snippet = snippet,
                    isRate = isRate,
                    hasPickupLabel = kind == LabelKind.PICKUP,
                    hasDropLabel = kind == LabelKind.DROP,
                    hasAwayCue = hasAwayCue,
                    hasEtaAfter = hasEtaAfter,
                ),
            )
        }
        return mentions
    }

    /**
     * Returns the immediately preceding non-empty line only when it is a
     * label-only line. A previous route row is deliberately ignored so its
     * "Drop"/"Pickup" label cannot be attached to the next row.
     */
    private fun previousLabelLine(text: String, lineStart: Int): String {
        var end = lineStart - 1
        while (end >= 0 && text[end] == '\n') end--
        if (end < 0) return ""
        val start = text.lastIndexOf('\n', end - 1).let {
            if (it < 0) 0 else it + 1
        }
        val line = text.substring(start, end + 1).trim()
        if (line.isEmpty()) return ""
        if (distanceTokenRegex.containsMatchIn(line)) return ""
        return line
    }

    private fun labelKind(rawContext: String): LabelKind {
        val context = nonRouteTripPhrases.replace(rawContext, " ")
        if (context.isBlank()) return LabelKind.NONE
        val lastPickup = pickupLabelRegex.findAll(context).lastOrNull()?.range?.first
        val lastDrop = dropLabelRegex.findAll(context).lastOrNull()?.range?.first
        return when {
            lastPickup == null && lastDrop == null -> LabelKind.NONE
            lastDrop == null -> LabelKind.PICKUP
            lastPickup == null -> LabelKind.DROP
            lastPickup > lastDrop -> LabelKind.PICKUP
            else -> LabelKind.DROP
        }
    }

    /**
     * Picks the first plausible pickup row when both route distances are
     * unlabelled. Explicit drop/trip rows and per-km rates are excluded.
     */
    private fun inferUnlabeledPickup(
        mentions: List<DistanceMention>,
        requireEtaRows: Boolean = false,
    ): DistanceMention? {
        // M5: order-based inference needs explicit pair evidence. A single
        // visible route distance may be the trip distance, so it is unknown.
        val routeRows = mentions.filter { !it.isRate && (!requireEtaRows || it.hasEtaAfter) }
        if (routeRows.size < 2) return null
        val candidate = routeRows.firstOrNull { !it.hasDropLabel } ?: return null
        // The pickup row precedes the drop row; an unlabelled row that only
        // appears after a drop/trip row is ambiguous.
        val firstDrop = routeRows.firstOrNull { it.hasDropLabel }
        if (firstDrop != null && firstDrop.start < candidate.start) return null
        return candidate
    }

    /** Fix 2: see [currencyBeforeRegex]. [amountStart]..[unitEnd] is the "N km" token. */
    private fun isRateAt(text: String, amountStart: Int, unitEnd: Int): Boolean {
        val end = (unitEnd + RATE_LOOKAHEAD).coerceAtMost(text.length)
        val after = text.substring(unitEnd, end)
        if (speedSuffixRegex.containsMatchIn(after)) return true
        if (perKmSuffixRegex.containsMatchIn(after)) return true
        if (!rateSuffixRegex.containsMatchIn(after)) return false
        val before = text.substring((amountStart - 6).coerceAtLeast(0), amountStart)
        return currencyBeforeRegex.containsMatchIn(before)
    }

    /**
     * Returns 0.0 only for an exact zero distance whose own row shows a pickup
     * ETA of at most [ZERO_KM_MAX_ETA_MIN] minutes directly before it, e.g.
     * "2 min (0 km)". Anything else returns null (still invalid).
     */
    private fun zeroKmWithShortEta(raw: String, text: String, amountStart: Int): Double? {
        val value = raw.replace(',', '.').toDoubleOrNull() ?: return null
        if (value != 0.0 || amountStart <= 0 || amountStart > text.length) return null
        val lineStart = text.lastIndexOf('\n', amountStart - 1).let { if (it < 0) 0 else it + 1 }
        val before = text.substring(lineStart, amountStart)
        val eta = etaBeforeRegex.find(before)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (eta in 0..ZERO_KM_MAX_ETA_MIN) 0.0 else null
    }

    /** OLA-2: 0.0 for an exact zero followed on its row by an ETA ≤ [ZERO_KM_MAX_ETA_MIN] min. */
    private fun zeroKmWithShortEtaAfter(raw: String, text: String, unitEnd: Int): Double? {
        val value = raw.replace(',', '.').toDoubleOrNull() ?: return null
        if (value != 0.0 || unitEnd < 0 || unitEnd > text.length) return null
        val lineEnd = text.indexOf('\n', unitEnd).let { if (it < 0) text.length else it }
        val after = text.substring(unitEnd, lineEnd)
        val eta = etaAfterRegex.find(after)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (eta in 0..ZERO_KM_MAX_ETA_MIN) 0.0 else null
    }

    private val zeroKmRowRegex = Regex(
        """(?<![0-9A-Za-z])([0-9lI|]{1,2})(\s*(?:min(?:ute)?s?|mins)\s*\(\s*)[Oo0](\s*km)""",
    )

    /** See resolveResult (U6). Changes nothing unless a zero-km ETA row is present. */
    fun repairZeroKmRows(text: String): String =
        zeroKmRowRegex.replace(text) { m ->
            val eta = m.groupValues[1].replace('l', '1').replace('I', '1').replace('|', '1')
            "$eta${m.groupValues[2]}0${m.groupValues[3]}"
        }.let { if (it == text) text else it }

    private fun toPositiveKm(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val parsed = raw.replace(',', '.').toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed <= 0.0) return null
        return parsed
    }

    private const val RATE_LOOKAHEAD = 12
    private const val SNIPPET_BEFORE = 30
    private const val SNIPPET_AFTER = 16
    private const val MAX_RAW_TEXT = 120
}
