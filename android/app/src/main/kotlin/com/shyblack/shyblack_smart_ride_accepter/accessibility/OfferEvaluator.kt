package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.FareReading
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * The production fare/pickup/expiry decision, shared by the accessibility
 * service and the Detection Lab (Phase 4 parity): both call exactly this code,
 * so a Lab result is the result production would compute for the same text.
 */
data class OfferEvaluation(
    val reading: FareReading,
    val pickup: PickupDistanceResult,
    val pickupExceeds: Boolean,
    val offerExpired: Boolean,
    val eligibility: Eligibility,
)

object OfferEvaluator {
    fun evaluate(
        text: String,
        platform: RidePlatform,
        uberDetails: UberOrderDetails?,
        minimumFarePaise: Long,
        maxPickupDistanceKm: Double,
        ocrSource: Boolean,
    ): OfferEvaluation {
        // M2: rupee-glyph misread recovery applies only to OCR text.
        val reading = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.toFareReading(text, allowMisreadRecovery = ocrSource)
        } else {
            FareExtractor.extract(text, platform, allowMisreadRecovery = ocrSource)
        }
        val baseEligibility = FareExtractor.decide(
            farePaise = reading.farePaise,
            confidence = reading.confidence,
            minimumFarePaise = minimumFarePaise,
            ambiguous = reading.ambiguous,
        )
        val pickup = PickupDistancePolicy.resolveResult(
            text,
            uberDetails?.pickupDistance,
            // Rapido's offer card lists the pickup row (distance to the rider)
            // above the drop row (trip length), both unlabelled (live 22:03).
            // Ola (OLA-2, 2026-12-15): first "<n> km · <m> mins" row = pickup,
            // second = drop; "0 km · 1 mins" is a real zero-distance pickup.
            allowUnlabeledPairInference = platform == RidePlatform.UBER ||
                platform == RidePlatform.RAPIDO ||
                platform == RidePlatform.OLA,
            allowZeroWithEtaAfter = platform == RidePlatform.OLA,
        )
        val pickupExceeds = PickupDistancePolicy.exceedsLimit(pickup.distanceKm, maxPickupDistanceKm)
        val offerExpired = FareExtractor.hasExpiredSignal(text)
        val eligibility = when {
            offerExpired -> Eligibility.REJECTED
            pickupExceeds -> Eligibility.REJECTED
            else -> baseEligibility
        }
        return OfferEvaluation(reading, pickup, pickupExceeds, offerExpired, eligibility)
    }

    /** Full evaluation of free text as the Detection Lab sees it (SIMULATED). */
    fun evaluateText(
        text: String,
        platform: RidePlatform,
        minimumFarePaise: Long,
        maxPickupDistanceKm: Double,
        ocrSource: Boolean,
    ): Map<String, Any?> {
        val actionLabel = ActionLabelPolicy.labelInText(text)
        val details = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.extract(text, actionLabel != null, actionLabel, ocrSource)
        } else {
            null
        }
        val looksLikeOffer = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.isUberOrderText(text, actionLabel != null)
        } else {
            FareExtractor.looksLikeOffer(text, platform)
        }
        val evaluation = evaluate(text, platform, details, minimumFarePaise, maxPickupDistanceKm, ocrSource)
        return mapOf(
            "label" to "SIMULATED",
            "looksLikeOffer" to looksLikeOffer,
            "fare" to evaluation.reading.fare,
            "farePaise" to evaluation.reading.farePaise,
            "confidence" to evaluation.reading.confidence,
            "ambiguous" to evaluation.reading.ambiguous,
            "reason" to evaluation.reading.reason,
            "pickupDistanceKm" to evaluation.pickup.distanceKm,
            "pickupStatus" to evaluation.pickup.status.wireName,
            "pickupExceeds" to evaluation.pickupExceeds,
            "offerExpired" to evaluation.offerExpired,
            "eligibility" to evaluation.eligibility.wireName,
            "actionLabel" to actionLabel,
            "automaticAcceptance" to if (ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                "controlled_by_production_setting"
            } else {
                "disabled_by_compliance_gate"
            },
        )
    }
}
