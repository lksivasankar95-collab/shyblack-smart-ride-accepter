package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Converts raw ML Kit output into the text that the offer pipeline evaluates.
 *
 * The ShyBlack floating panel is drawn above ride apps, so a full-display
 * screenshot can contain its "SHYBLACK", minimum-fare and RUNNING/PAUSE/STOP
 * labels. Those lines are removed before fare selection and before the strong
 * offer-signal check. The panel window is also masked out of the bitmap by the
 * accessibility service; this is a second layer of protection.
 */
object OcrOfferPolicy {
    private val panelBrand = Regex("""shyblack""", RegexOption.IGNORE_CASE)
    private val panelStatusLine = Regex(
        """^\s*(?:running|paused|stopped|start|pause|stop)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val panelMinLine = Regex(
        """^\s*(?:min|minimum)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val panelFareLine = Regex(
        """^\s*(?:\u20B9|rs\.?|inr)?\s*\d{1,6}(?:[.,]\d{1,2})?\s*min(?:imum)?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val amountOnlyLine = Regex(
        """^\s*(?:\u20B9|rs\.?|inr)\s*\d{1,6}(?:[.,]\d{1,2})?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val categoryRegex = Regex(
        """(^|[^a-z])(bike|parcel|saver)([^a-z]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val uberSignalRegex = Regex(
        """(^|[^a-z])(uber|trip request|new request|ride request)([^a-z]|$)""",
        RegexOption.IGNORE_CASE,
    )

    fun sanitize(text: String): String {
        val lines = text.replace('\u00A0', ' ').lines()
        val kept = mutableListOf<String>()
        var index = 0
        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.isEmpty()) {
                index++
                continue
            }
            if (panelBrand.containsMatchIn(line) ||
                panelStatusLine.matches(line) ||
                panelMinLine.matches(line) ||
                panelFareLine.matches(line)
            ) {
                index++
                continue
            }
            // Some OCR engines split "Rs. 30" and "MIN" onto separate lines.
            if (amountOnlyLine.matches(line) &&
                index + 1 < lines.size &&
                panelMinLine.matches(lines[index + 1].trim())
            ) {
                index += 2
                continue
            }
            kept.add(line)
            index++
        }
        return kept.joinToString("\n").trim()
    }

    fun hasAction(text: String): Boolean = ActionLabelPolicy.hasAction(text)

    fun hasRideCategoryOrRoute(text: String): Boolean {
        if (categoryRegex.containsMatchIn(text)) return true
        if (uberSignalRegex.containsMatchIn(text)) return true
        // Category-independent: two "N min (N km)" route legs (pickup + trip).
        if (UberOrderDetectionEngine.hasOfferRouteShape(text)) return true
        val lower = text.lowercase()
        return lower.contains("pickup") && lower.contains("drop")
    }

    /** Privacy-safe gate breakdown for the Uber miss log: booleans only. */
    fun uberGateBreakdown(text: String): String {
        val clean = sanitize(text)
        val action = hasAction(clean)
        val route = hasRideCategoryOrRoute(clean)
        val fare = UberOrderDetectionEngine.selectFare(clean).farePaise != null
        val struct = UberOrderDetectionEngine.isUberOrderText(clean, actionAvailable = true)
        return "action=$action route=$route fare=$fare struct=$struct"
    }

    fun isGenuineUberCandidate(text: String): Boolean {
        val clean = sanitize(text)
        if (clean.length < MIN_TEXT_LENGTH) return false
        if (!hasAction(clean)) return false
        if (!hasRideCategoryOrRoute(clean)) return false
        if (UberOrderDetectionEngine.selectFare(clean).farePaise == null) return false
        return UberOrderDetectionEngine.isUberOrderText(clean, actionAvailable = true)
    }

    fun isGenuineCandidate(text: String, platform: RidePlatform): Boolean {
        val clean = sanitize(text)
        if (clean.length < MIN_TEXT_LENGTH) return false
        return if (platform == RidePlatform.UBER) {
            isGenuineUberCandidate(clean)
        } else {
            FareExtractor.looksLikeOffer(clean, platform)
        }
    }

    fun actionLabel(text: String): String? =
        ActionLabelPolicy.labelInText(sanitize(text))

    private const val MIN_TEXT_LENGTH = 6
}
