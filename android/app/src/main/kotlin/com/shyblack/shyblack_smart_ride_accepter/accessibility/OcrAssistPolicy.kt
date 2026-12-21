package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Decides when an offer found through accessibility text should be read with
 * OCR before it is recorded.
 *
 * Some driver apps (Rapido Captain in particular) expose the fare as text but
 * draw the accept control and the pickup distance without accessible text.
 * Accessibility alone then yields no tappable target or no pickup distance,
 * and production auto accept must fail closed. When the driver has enabled
 * production auto accept and the fare is eligible, one OCR pass on the same
 * window can supply both. Nothing changes when auto accept is off, in test
 * mode, or when accessibility already provides a target and a pickup.
 *
 * Fail-closed rules are unchanged: the OCR result goes through the same
 * OfferEvaluator / AutoAcceptPolicy, so a still-missing pickup never accepts.
 */
object OcrAssistPolicy {
    fun needsAssist(
        productionAutoAcceptEnabled: Boolean,
        testMode: Boolean,
        ocrSupported: Boolean,
        eligibility: Eligibility,
        hasActionTarget: Boolean,
        pickupDistanceKm: Double?,
        offerExpired: Boolean,
        fareUnreadable: Boolean = false,
        awaitsEnabledButton: Boolean = false,
    ): Boolean {
        if (!productionAutoAcceptEnabled || testMode || !ocrSupported) return false
        if (offerExpired) return false
        // An accept control with no readable fare: one OCR read of the card.
        // The OCR text is evaluated by the same rules, so it still fails
        // closed when OCR cannot read the fare or pickup either.
        if (eligibility != Eligibility.ELIGIBLE) return fareUnreadable && hasActionTarget
        val pickupKnown = pickupDistanceKm != null &&
            pickupDistanceKm.isFinite() &&
            pickupDistanceKm >= 0.0
        // Speed 2026-12-20 (live Ola 22:36:54): Ola's accept button is in the
        // tree but disabled while "ACCEPT IN n" counts down. OCR deliberately
        // ignores countdown labels, so it cannot supply a target; three passes
        // only delayed the record and the button wait by ~350 ms.
        if (awaitsEnabledButton && pickupKnown && !hasActionTarget) return false
        return !hasActionTarget || !pickupKnown
    }
}
