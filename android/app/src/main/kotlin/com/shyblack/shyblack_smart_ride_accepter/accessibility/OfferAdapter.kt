package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.FareReading
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * One adapter per platform. The detection pipeline asks the adapter, not a
 * `when (platform)`, how to:
 *  - recognise an offer ([detectOffer]),
 *  - read the fare ([parseFare]) and the pickup distance ([parsePickup]),
 *  - pick the accept control ([acceptLabel] for one node, [findAcceptNode] for a card),
 *  - recognise that the accept worked ([confirmAccepted]).
 *
 * Rapido, Uber and Ola delegate to the exact code they used before (refactor
 * only, no behaviour change; the existing tests cover it).
 *
 * A platform added before its real screens were captured is [captureOnly]:
 * the service only dumps its node tree for capture and never evaluates, taps,
 * rejects or multi-clicks it. Its parsers are deliberately empty; they are
 * written from real device captures, never from guesses.
 */
interface OfferAdapter {
    val platform: RidePlatform

    /** How the platform's accept works (see [AcceptModel.BID]). */
    val acceptModel: AcceptModel

    /** True while only capture runs for the platform: no evaluation, no taps. */
    val captureOnly: Boolean

    fun detectOffer(text: String, nodes: List<NodeSnapshot>, hasActionNode: Boolean): Boolean

    fun parseFare(text: String, ocrSource: Boolean): FareReading

    fun parsePickup(text: String, uberDetails: UberOrderDetails?): PickupDistanceResult

    /** The accept label of one node, or null when the node is not the accept control. */
    fun acceptLabel(text: String?, description: String?, maxLength: Int): String?

    /** Index of the one accept control among [nodes], or null (none, or ambiguous). */
    fun findAcceptNode(nodes: List<NodeSnapshot>, maxLength: Int = DEFAULT_LABEL_LENGTH): Int?

    fun confirmAccepted(text: String): Boolean

    companion object {
        const val DEFAULT_LABEL_LENGTH = 24
    }
}

enum class AcceptModel {
    /** The driver takes the offer as shown (Rapido, Uber, Ola, Porter). */
    FIXED_FARE,

    /**
     * Bid apps (e.g. inDrive): the card shows a fare and may also offer a
     * counter-bid. ShyBlack may only ever accept the SHOWN fare. It must NEVER
     * send, choose or change a counter-bid; [BidSafety.isCounterBidLabel]
     * marks those controls so they are never treated as accept.
     */
    BID_ACCEPT_SHOWN_FARE_ONLY,
}

/** Pure node data for adapters and capture dumps (no live AccessibilityNodeInfo). */
data class NodeSnapshot(
    val className: String?,
    val viewId: String?,
    val text: String?,
    val description: String?,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val clickable: Boolean,
    val enabled: Boolean,
    val visible: Boolean,
    val depth: Int,
) {
    val boundsKey: String get() = "$left,$top,$right,$bottom"
}

/** Counter-bid controls of bid apps: never an accept target (fail closed). */
object BidSafety {
    private val COUNTER = Regex(
        """\b(offer\s+your\s+(fare|price)|counter|propose|your\s+price|raise|bid)\b|\+\s*₹?\s*\d+""",
        RegexOption.IGNORE_CASE,
    )

    fun isCounterBidLabel(vararg labels: String?): Boolean =
        labels.any { !it.isNullOrBlank() && COUNTER.containsMatchIn(it) }
}

/** Rapido, Uber and Ola: the behaviour they had before the adapter refactor. */
private class ExistingPlatformAdapter(override val platform: RidePlatform) : OfferAdapter {
    override val acceptModel = AcceptModel.FIXED_FARE
    override val captureOnly = false

    override fun detectOffer(text: String, nodes: List<NodeSnapshot>, hasActionNode: Boolean): Boolean =
        if (platform == RidePlatform.UBER) {
            // For Uber the strict engine is authoritative. The generic
            // currency heuristic is not used because it can accept fuel
            // prices, promos or unrelated amounts.
            UberOrderDetectionEngine.isUberOrderText(text, hasActionNode)
        } else {
            FareExtractor.looksLikeOffer(text, platform)
        }

    // M2: rupee-glyph misread recovery applies only to OCR text.
    override fun parseFare(text: String, ocrSource: Boolean): FareReading =
        if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.toFareReading(text, allowMisreadRecovery = ocrSource)
        } else {
            FareExtractor.extract(text, platform, allowMisreadRecovery = ocrSource)
        }

    override fun parsePickup(text: String, uberDetails: UberOrderDetails?): PickupDistanceResult =
        PickupDistancePolicy.resolveResult(
            text,
            uberDetails?.pickupDistance,
            // Rapido's offer card lists the pickup row (distance to the rider)
            // above the drop row (trip length), both unlabelled (live 22:03).
            // Ola (OLA-2, 2026-12-15): first "<n> km · <m> mins" row = pickup,
            // second = drop; "0 km · 1 mins" is a real zero-distance pickup.
            allowUnlabeledPairInference = true,
            allowZeroWithEtaAfter = platform == RidePlatform.OLA,
        )

    override fun acceptLabel(text: String?, description: String?, maxLength: Int): String? =
        ActionLabelPolicy.labelForNode(text, description, maxLength)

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
}

/**
 * A platform whose real offer screens have not been captured yet. Nothing
 * here guesses: no offer, no fare, no pickup, no accept control, no
 * confirmation. Only the capture dump runs for it.
 */
private class CaptureOnlyAdapter(
    override val platform: RidePlatform,
    override val acceptModel: AcceptModel,
) : OfferAdapter {
    override val captureOnly = true

    override fun detectOffer(text: String, nodes: List<NodeSnapshot>, hasActionNode: Boolean) = false

    override fun parseFare(text: String, ocrSource: Boolean) =
        FareReading(fare = null, confidence = 0.0, reason = NOT_CAPTURED, ambiguous = true)

    override fun parsePickup(text: String, uberDetails: UberOrderDetails?) =
        PickupDistanceResult(
            distanceKm = null,
            status = PickupDistanceStatus.DISTANCE_NOT_VISIBLE,
            source = NOT_CAPTURED,
        )

    override fun acceptLabel(text: String?, description: String?, maxLength: Int): String? = null

    override fun findAcceptNode(nodes: List<NodeSnapshot>, maxLength: Int): Int? = null

    override fun confirmAccepted(text: String) = false

    companion object {
        const val NOT_CAPTURED = "platform_not_captured_yet"
    }
}

/**
 * 2026-12-20 PROTOTYPE (owner request) for Porter, Namma Yatri and inDrive,
 * written before any live offer of theirs was captured. It uses only the
 * shared, fail-closed building blocks:
 *  - offer: [FareExtractor.looksLikeOffer] with the platform keywords;
 *  - fare: [FareExtractor.extract] (ambiguous / promotional amounts reject);
 *  - pickup: LABELLED only ("Pickup 1.2 km", "1.2 km away"). Unlabelled pair
 *    inference is off: a lone distance is never guessed to be the pickup;
 *  - accept: the strict [ActionLabelPolicy] allowlist, plus inDrive's
 *    "Accept for ₹N"; any counter-bid / "+₹" / "offer your fare" control is
 *    never an accept target ([BidSafety]), on every one of these platforms
 *    (Namma Yatri cards can show "+₹10" add-on buttons).
 * The driver's minimum fare and maximum pickup apply exactly as elsewhere.
 */
internal class PrototypeAdapter(
    override val platform: RidePlatform,
    override val acceptModel: AcceptModel,
) : OfferAdapter {
    override val captureOnly = false

    override fun detectOffer(text: String, nodes: List<NodeSnapshot>, hasActionNode: Boolean): Boolean =
        FareExtractor.looksLikeOffer(text, platform)

    override fun parseFare(text: String, ocrSource: Boolean): FareReading =
        FareExtractor.extract(text, platform, allowMisreadRecovery = ocrSource)

    override fun parsePickup(text: String, uberDetails: UberOrderDetails?): PickupDistanceResult =
        PickupDistancePolicy.resolveResult(text, null, allowUnlabeledPairInference = false)

    override fun acceptLabel(text: String?, description: String?, maxLength: Int): String? {
        if (BidSafety.isCounterBidLabel(text, description)) return null
        ActionLabelPolicy.labelForNode(text, description, maxLength)?.let { return it }
        if (platform == RidePlatform.INDRIVE) {
            val label = listOfNotNull(text, description).firstOrNull { it.isNotBlank() }?.trim() ?: return null
            if (label.length <= maxLength + 8 && INDRIVE_ACCEPT_FOR.matches(label)) return "CONFIRM"
        }
        return null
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
        private val INDRIVE_ACCEPT_FOR = Regex("""^accept\s+for\s+(?:₹|rs\.?\s*)?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?$""", RegexOption.IGNORE_CASE)
    }
}

object OfferAdapters {
    private val adapters: Map<RidePlatform, OfferAdapter> = RidePlatform.entries.associateWith { platform ->
        when (platform) {
            RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA -> ExistingPlatformAdapter(platform)
            // Package confirmed on the phone 2026-12-16 (Porter Partner 5.177.0).
            // Capture first; selectors come from real captures (step D).
            // 2026-12-20: prototype detection + accept (owner request).
            RidePlatform.PORTER -> PrototypeAdapter(platform, AcceptModel.FIXED_FARE)
            // Confirmed on the phone 2026-12-17 (Namma Yatri Partner 4.15.0).
            // Its offer model (fixed or with +₹ offers) is learned from captures.
            // 2026-12-21: rules from public sources (see ResearchedAdapters.kt).
            RidePlatform.NAMMAYATRI, RidePlatform.BHARATTAXI -> ResearchedAdapter.nammaYatriFamily(platform)
            // Confirmed on the phone 2026-12-17 (inDrive 5.197.0): bid platform.
            RidePlatform.INDRIVE -> ResearchedAdapter.inDrive()
            RidePlatform.JUGNOO -> ResearchedAdapter.jugnoo()
            RidePlatform.REDTAXI -> ResearchedAdapter.redTaxi()
        }
    }

    fun forPlatform(platform: RidePlatform): OfferAdapter = adapters.getValue(platform)

    fun isCaptureOnly(platform: RidePlatform): Boolean = forPlatform(platform).captureOnly

    /** Platforms ShyBlack may evaluate and act on (never capture-only ones). */
    val actionable: Set<RidePlatform>
        get() = RidePlatform.entries.filterNot { isCaptureOnly(it) }.toSet()
}
