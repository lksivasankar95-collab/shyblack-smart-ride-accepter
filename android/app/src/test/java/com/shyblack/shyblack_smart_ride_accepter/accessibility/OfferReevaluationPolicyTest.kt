package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UNIT. Mirrors the real 08:37:34 Uber offer (₹118.55): the first frame had
 * an unreadable pickup (EXTRACTION_FAILED), the next frame read 0 km but was
 * suppressed as a duplicate.
 */
class OfferReevaluationPolicyTest {
    private fun decision(
        pickupKm: Double?,
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        enabled: Boolean = true,
        duplicate: Boolean = false,
        maxKm: Double = 5.0,
    ) = AutoAcceptPolicy.evaluate(
        eligibility = eligibility,
        platform = RidePlatform.UBER,
        farePaise = 11_855L,
        pickupDistanceKm = pickupKm,
        maxPickupDistanceKm = maxKm,
        decisionEnabled = enabled,
        duplicate = duplicate,
        offerExpired = false,
        realPlatformActionsAllowed = true,
        hasActionTarget = true,
    )

    private fun mark(
        status: PickupDistanceStatus,
        d: AutoAcceptDecision,
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        testMode: Boolean = false,
        expired: Boolean = false,
    ) = OfferReevaluationPolicy.markReevaluable(testMode, eligibility, status, d, expired)

    @Test
    fun `eligible offer with unreadable pickup is re-evaluable`() {
        assertTrue(mark(PickupDistanceStatus.EXTRACTION_FAILED, decision(null)))
        assertTrue(mark(PickupDistanceStatus.DISTANCE_NOT_VISIBLE, decision(null)))
    }

    @Test
    fun `pickup read and beyond the limit is never re-evaluated`() {
        assertFalse(mark(PickupDistanceStatus.KNOWN_DISTANCE, decision(7.5)))
    }

    @Test
    fun `fare below minimum is never re-evaluated`() {
        assertFalse(
            mark(PickupDistanceStatus.EXTRACTION_FAILED, decision(null, Eligibility.IGNORED), Eligibility.IGNORED),
        )
    }

    @Test
    fun `ambiguous fare is never re-evaluated`() {
        assertFalse(
            mark(
                PickupDistanceStatus.EXTRACTION_FAILED,
                decision(null, Eligibility.MANUAL_REVIEW),
                Eligibility.MANUAL_REVIEW,
            ),
        )
    }

    @Test
    fun `offers seen while auto accept was off are never re-evaluated`() {
        assertFalse(mark(PickupDistanceStatus.EXTRACTION_FAILED, decision(null, enabled = false)))
    }

    @Test
    fun `test mode and expired offers are never re-evaluated`() {
        assertFalse(mark(PickupDistanceStatus.EXTRACTION_FAILED, decision(null), testMode = true))
        assertFalse(mark(PickupDistanceStatus.EXTRACTION_FAILED, decision(null), expired = true))
    }

    @Test
    fun `an offer that was already dispatched is not re-evaluable`() {
        assertFalse(mark(PickupDistanceStatus.KNOWN_DISTANCE, decision(0.0)))
    }

    @Test
    fun `claim is one shot`() {
        assertTrue(OfferReevaluationPolicy.canClaim(true, claimed = false, firstDetectedAt = 1_000L, now = 2_200L))
        assertFalse(OfferReevaluationPolicy.canClaim(true, claimed = true, firstDetectedAt = 1_000L, now = 2_200L))
    }

    @Test
    fun `claim only for re-evaluable entries inside the window`() {
        assertFalse(OfferReevaluationPolicy.canClaim(false, false, 1_000L, 2_200L))
        val late = 1_000L + OfferReevaluationPolicy.WINDOW_MS + 1
        assertFalse(OfferReevaluationPolicy.canClaim(true, false, 1_000L, late))
        assertFalse(OfferReevaluationPolicy.canClaim(true, false, 5_000L, 1_000L))
    }

    @Test
    fun `a clean later frame judged without the duplicate flag dispatches`() {
        val fresh = decision(0.0, duplicate = false)
        assertTrue(AcceptancePipeline.dispatchOutcome(fresh, hasActionTarget = true, complianceAuthorized = true)!!.realDispatch)
    }

    @Test
    fun `a later frame still beyond the limit does not dispatch`() {
        val fresh = decision(6.0, duplicate = false)
        assertTrue(AcceptancePipeline.dispatchOutcome(fresh, true, complianceAuthorized = true) == null)
    }
}
