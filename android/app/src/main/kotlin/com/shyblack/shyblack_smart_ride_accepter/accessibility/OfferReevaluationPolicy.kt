package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Re-evaluation of an offer whose first frame failed closed only because the
 * pickup distance could not be read (typically a frame captured while the
 * card was still animating in). Later frames of the same offer are normally
 * suppressed as duplicates; this policy lets exactly one of them be judged on
 * its own merits, while the card is still being seen.
 *
 * Never re-evaluated: offers rejected for a readable reason (fare below
 * minimum, pickup beyond the limit, expired, ambiguous fare), offers seen
 * while automatic decisions were off, and test-mode offers.
 */
object OfferReevaluationPolicy {
    /** Card lifetime on Uber is ~15 s; nothing older is re-evaluated. */
    const val WINDOW_MS = 20_000L

    private val unreadable = setOf(
        PickupDistanceStatus.EXTRACTION_FAILED,
        PickupDistanceStatus.DISTANCE_NOT_VISIBLE,
        PickupDistanceStatus.INVALID_DISTANCE,
    )

    fun pickupUnreadable(status: PickupDistanceStatus): Boolean = status in unreadable

    /** Whether a newly recorded offer may be re-evaluated by a later frame. */
    fun markReevaluable(
        testMode: Boolean,
        eligibility: Eligibility,
        pickupStatus: PickupDistanceStatus,
        decision: AutoAcceptDecision,
        offerExpired: Boolean,
    ): Boolean = !testMode &&
        eligibility == Eligibility.ELIGIBLE &&
        decision.decisionEnabled &&
        !decision.autoAcceptDecision &&
        !decision.duplicate &&
        !offerExpired &&
        pickupUnreadable(pickupStatus)

    /**
     * Whether the stored entry can be claimed now. [claimed] makes the upgrade
     * one-shot: after one claim no later frame can dispatch for this offer.
     */
    fun canClaim(
        reevaluable: Boolean,
        claimed: Boolean,
        firstDetectedAt: Long,
        now: Long,
    ): Boolean = reevaluable && !claimed && now >= firstDetectedAt && now - firstDetectedAt <= WINDOW_MS
}
