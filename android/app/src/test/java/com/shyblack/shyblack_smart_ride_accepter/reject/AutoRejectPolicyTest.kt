package com.shyblack.shyblack_smart_ride_accepter.reject

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.reject.AutoRejectPolicy.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: fares and labels are made up; no device involved. */
class AutoRejectPolicyTest {
    private fun lowFare() = AutoRejectPolicy.Inputs(
        enabled = true,
        premium = true,
        complianceAuthorized = true,
        monitoringActive = true,
        secureAppActive = false,
        phoneCallBlocks = false,
        testMode = false,
        eligibility = Eligibility.IGNORED,
        farePaise = 4_500,
        pickupExceeds = false,
        pickupDistanceKm = 1.2,
        offerExpired = false,
        ocrSource = false,
        duplicate = false,
        alreadyHandled = false,
    )

    @Test
    fun rejectsAFareReadBelowTheMinimum() {
        assertEquals(Reason.REJECT, AutoRejectPolicy.decide(lowFare()))
    }

    @Test
    fun rejectsAPickupReadOverTheLimit() {
        val far = lowFare().copy(eligibility = Eligibility.REJECTED, farePaise = 20_000, pickupExceeds = true, pickupDistanceKm = 6.5)
        assertEquals(Reason.REJECT, AutoRejectPolicy.decide(far))
    }

    @Test
    fun offByDefaultAndPremiumOnly() {
        assertEquals(Reason.OFF, AutoRejectPolicy.decide(lowFare().copy(enabled = false)))
        assertEquals(Reason.NOT_PREMIUM, AutoRejectPolicy.decide(lowFare().copy(premium = false)))
    }

    @Test
    fun everySafetyGateLeavesTheOfferAlone() {
        val base = lowFare()
        val cases = mapOf(
            Reason.COMPLIANCE_BLOCKED to base.copy(complianceAuthorized = false),
            Reason.MONITORING_NOT_RUNNING to base.copy(monitoringActive = false),
            Reason.SECURE_APP to base.copy(secureAppActive = true),
            Reason.PHONE_CALL to base.copy(phoneCallBlocks = true),
            Reason.TEST_MODE to base.copy(testMode = true),
            Reason.EXPIRED to base.copy(offerExpired = true),
            Reason.OCR_ONLY to base.copy(ocrSource = true),
            Reason.DUPLICATE to base.copy(duplicate = true),
        )
        cases.forEach { (expected, input) -> assertEquals(expected.wireName, AutoRejectPolicy.decide(input).wireName) }
        assertEquals(Reason.DUPLICATE, AutoRejectPolicy.decide(base.copy(alreadyHandled = true)))
    }

    @Test
    fun eligibleOrUncertainOffersAreNeverRejected() {
        val base = lowFare()
        assertEquals(Reason.ELIGIBLE, AutoRejectPolicy.decide(base.copy(eligibility = Eligibility.ELIGIBLE)))
        // Unreadable fare (REJECTED without a pickup reason), ambiguous fares, missing pickup.
        assertEquals(Reason.NOT_CLEARLY_INELIGIBLE, AutoRejectPolicy.decide(base.copy(eligibility = Eligibility.REJECTED, farePaise = null)))
        assertEquals(Reason.NOT_CLEARLY_INELIGIBLE, AutoRejectPolicy.decide(base.copy(eligibility = Eligibility.REJECTED)))
        assertEquals(Reason.NOT_CLEARLY_INELIGIBLE, AutoRejectPolicy.decide(base.copy(eligibility = Eligibility.MANUAL_REVIEW)))
        assertEquals(Reason.NOT_CLEARLY_INELIGIBLE, AutoRejectPolicy.decide(base.copy(farePaise = null)))
        assertEquals(
            Reason.NOT_CLEARLY_INELIGIBLE,
            AutoRejectPolicy.decide(base.copy(eligibility = Eligibility.REJECTED, pickupExceeds = true, pickupDistanceKm = null)),
        )
    }

    @Test
    fun recognisesTheRideAppsOwnRejectButtons() {
        listOf("Reject", "DECLINE", "Skip", "Ignore", "Pass", "Close", "Skip ride", "Decline request", "Reject in 8", "Decline in 10s", "வேண்டாம்", "தவிர்")
            .forEach { assertTrue(it, AutoRejectPolicy.isRejectLabel(it)) }
    }

    @Test
    fun neverMatchesAcceptOrLongerText() {
        listOf(
            "Accept", "Accept ride", "ACCEPT IN 6", "Don't skip", "Close to pickup", "Skip the queue and earn more",
            "Rejected rides", "Declined", "", "   ", "Go offline", null,
        ).forEach { assertFalse(it.toString(), AutoRejectPolicy.isRejectLabel(it)) }
    }

    // ---- Rapido icon reject beside the Accept slider (live bounds 2026-12-16) ----
    private val accept = AutoRejectPolicy.Box(174, 554, 1038, 653)

    @Test
    fun picksTheOneIconLeftOfAcceptOnTheSameRow() {
        val icon = AutoRejectPolicy.Box(40, 560, 140, 650)
        val farAbove = AutoRejectPolicy.Box(40, 200, 140, 290)
        val wide = AutoRejectPolicy.Box(0, 115, 1080, 719)
        assertEquals(1, AutoRejectPolicy.iconBesideAccept(accept, listOf(farAbove, icon, wide, accept)))
    }

    @Test
    fun iconRuleFailsClosed() {
        // Two candidates: ambiguous.
        val a = AutoRejectPolicy.Box(20, 560, 80, 640)
        val b = AutoRejectPolicy.Box(90, 560, 160, 640)
        assertEquals(null, AutoRejectPolicy.iconBesideAccept(accept, listOf(a, b)))
        // Right of Accept, overlapping Accept, not on the same row, not icon sized.
        listOf(
            AutoRejectPolicy.Box(1040, 560, 1078, 640),
            AutoRejectPolicy.Box(150, 560, 250, 650),
            AutoRejectPolicy.Box(40, 680, 140, 760),
            AutoRejectPolicy.Box(0, 554, 170, 600),
            AutoRejectPolicy.Box(10, 600, 20, 610),
        ).forEach { assertEquals(it.toString(), null, AutoRejectPolicy.iconBesideAccept(accept, listOf(it))) }
        assertEquals(null, AutoRejectPolicy.iconBesideAccept(AutoRejectPolicy.Box(0, 0, 0, 0), listOf(a)))
    }
}
