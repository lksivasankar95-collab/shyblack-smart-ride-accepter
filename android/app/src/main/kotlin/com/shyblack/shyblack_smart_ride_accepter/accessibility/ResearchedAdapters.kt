package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.FareReading
import com.shyblack.shyblack_smart_ride_accepter.platform.NammaYatriCard
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Detection and accept for platforms researched from public sources on
 * 2026-12-21 (public APK resources read with aapt, the open-source Namma Yatri
 * driver app, Play/App Store listings). None has been seen on a live offer;
 * every rule below fails closed when the screen differs from the research:
 *
 * - accept only on an exact accept label from the app's own strings;
 * - never on a counter-bid / raise / offer / +₹ control ([BidSafety] plus a
 *   per-app block list);
 * - "Accept for ₹N" only where the app uses it to take the passenger's price;
 * - fare and pickup from the confirmed fields, else the generic labelled
 *   parsers (missing pickup or an ambiguous fare never auto-accepts).
 */
internal class ResearchedAdapter(
    override val platform: RidePlatform,
    override val acceptModel: AcceptModel,
    /** Exact accept labels, normalised with [NammaYatriCard.normalizeLabel]. */
    private val acceptLabels: Set<String>,
    /** Whole-label patterns for "accept for <price>" buttons (taking the shown price). */
    private val acceptForPatterns: List<Regex> = emptyList(),
    /** Whole-label patterns that are never an accept (counter-bids, raises). */
    private val blockedLabels: List<Regex> = emptyList(),
    /** Platform-specific text clean-up before the generic parsers. */
    private val prepare: (String) -> String = { it },
    private val cardFare: ((String) -> FareReading?)? = null,
    private val cardPickup: ((String) -> PickupDistanceResult?)? = null,
) : OfferAdapter {
    override val captureOnly = false

    override fun detectOffer(text: String, nodes: List<NodeSnapshot>, hasActionNode: Boolean): Boolean =
        FareExtractor.looksLikeOffer(prepare(text), platform)

    override fun parseFare(text: String, ocrSource: Boolean): FareReading {
        cardFare?.invoke(text)?.let { return it }
        return FareExtractor.extract(prepare(text), platform, allowMisreadRecovery = ocrSource)
    }

    override fun parsePickup(text: String, uberDetails: UberOrderDetails?): PickupDistanceResult {
        cardPickup?.invoke(text)?.let { return it }
        return PickupDistancePolicy.resolveResult(prepare(text), null, allowUnlabeledPairInference = false)
    }

    override fun acceptLabel(text: String?, description: String?, maxLength: Int): String? {
        if (BidSafety.isCounterBidLabel(text, description)) return null
        val candidates = listOfNotNull(text, description).map { it.trim() }.filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return null
        if (candidates.any { c -> blockedLabels.any { it.matches(NammaYatriCard.normalizeLabel(c)) } }) return null
        for (c in candidates) {
            val normalized = NammaYatriCard.normalizeLabel(c)
            if (normalized.length > maxLength + 16) continue
            if (normalized in acceptLabels) return "CONFIRM"
            if (acceptForPatterns.any { it.matches(normalized) }) return "CONFIRM"
        }
        // The shared allow-list ("accept", "accept ride", …) still applies.
        return ActionLabelPolicy.labelForNode(text, description, maxLength)
    }

    override fun findAcceptNode(nodes: List<NodeSnapshot>, maxLength: Int): Int? {
        val candidates = nodes.withIndex().mapNotNull { (index, node) ->
            if (!node.visible || !node.enabled || !node.clickable) return@mapNotNull null
            val label = acceptLabel(node.text, node.description, maxLength) ?: return@mapNotNull null
            ActionTargetSelector.Candidate(label, node.boundsKey, index)
        }
        return (ActionTargetSelector.select(candidates) as? ActionTargetSelector.Result.Selected)
            ?.candidate?.handle
    }

    override fun confirmAccepted(text: String): Boolean =
        AcceptanceConfirmationPolicy.isConfirmedFor(platform, text)

    companion object {
        private const val PRICE = """(?:₹|rs\.?|inr)?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?"""
        private val PLUS_OR_MINUS = Regex("""^[+\-−]\s*(?:₹\s*)?\d*$""")

        /** Namma Yatri and Bharat Taxi: one card (see [NammaYatriCard]). */
        fun nammaYatriFamily(platform: RidePlatform) = ResearchedAdapter(
            platform = platform,
            // The card has a "+ 10" raise control: shown fare only, never raise.
            acceptModel = AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY,
            acceptLabels = NammaYatriCard.ACCEPT_LABELS,
            blockedLabels = listOf(PLUS_OR_MINUS, Regex("""^\d{1,3}$""")),
            cardFare = NammaYatriCard::parseFare,
            cardPickup = NammaYatriCard::parsePickup,
        )

        /** inDrive 5.197.0 (city_contractor_* strings). */
        fun inDrive() = ResearchedAdapter(
            platform = RidePlatform.INDRIVE,
            acceptModel = AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY,
            acceptLabels = emptySet(),
            acceptForPatterns = listOf(
                Regex("""^accept\s+for\s+$PRICE$"""),
                Regex("""^$PRICE\s*के लिए स्वीकारें$"""),
                Regex("""^$PRICE\s*-?\s*க்கு ஏற்றுக்கொள்ளவும்$"""),
            ),
            blockedLabels = listOf(
                Regex("""^offer(\s+.*)?$"""),
                Regex("""^.*प्रस्ताव.*$"""),
                Regex("""^ஆஃபர்.*$"""),
                PLUS_OR_MINUS,
            ),
        )

        /** Jugnoo Drivers 5.2.7. */
        fun jugnoo() = ResearchedAdapter(
            platform = RidePlatform.JUGNOO,
            acceptModel = AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY,
            acceptLabels = setOf("accept request", "accept ride", "accept"),
            acceptForPatterns = listOf(Regex("""^accept\s+for\s+$PRICE$""")),
            blockedLabels = listOf(
                PLUS_OR_MINUS,
                Regex("""^(increase|reduce)\s+by\s+\d+%$"""),
                Regex("""^(raise|skip|cancel)$"""),
            ),
            prepare = { it.replace(Regex("""(?i)(increase|reduce)\s+by\s+\d+%"""), " ") },
        )

        /** Red Taxi Driver 4.0.3 (English and Tamil). */
        fun redTaxi() = ResearchedAdapter(
            platform = RidePlatform.REDTAXI,
            acceptModel = AcceptModel.FIXED_FARE,
            acceptLabels = setOf("accept", "ஏற்றுக்கொள்க"),
            blockedLabels = listOf(Regex("""^(bid|bids|பிட்|பிட்கள்)$"""), PLUS_OR_MINUS),
            // Tamil "N கி.மீ தொலைவில்" = "N km away"; "₹N/கி.மீ" is the per-km rate.
            prepare = { it.replace("தொலைவில்", " away").replace("/கி.மீ", "/km") },
        )
    }
}
