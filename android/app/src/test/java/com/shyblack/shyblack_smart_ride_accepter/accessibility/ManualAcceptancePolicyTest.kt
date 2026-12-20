package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ManualAcceptancePolicy.Origin
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ManualAcceptancePolicy.Result
import com.shyblack.shyblack_smart_ride_accepter.action.RideOfferStatus
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: driver-accept confirmation for Uber / Ola / Rapido (2026-12-19). */
class ManualAcceptancePolicyTest {
    private fun watch(
        platform: RidePlatform = RidePlatform.OLA,
        baseline: Boolean = false,
        origin: Origin = Origin.MANUAL_OFFER,
    ) = ManualAcceptancePolicy.start("r1", platform, "accept", 7, origin, now = 1_000L, baselineConfirmed = baseline)

    @Test fun offerStillOnScreenIsPending() {
        val step = ManualAcceptancePolicy.observe(watch(), Outcome.STILL_OFFERING, 1_600L)
        assertEquals(Result.PENDING, step.result)
    }

    @Test fun confirmationAfterCardLeftIsDriverConfirmed() {
        var w = watch()
        w = ManualAcceptancePolicy.observe(w, Outcome.STILL_OFFERING, 1_600L).watch
        w = ManualAcceptancePolicy.observe(w, Outcome.UNVERIFIED, 2_200L).watch
        assertTrue(w.offerSeenGone)
        val step = ManualAcceptancePolicy.observe(w, Outcome.CONFIRMED, 2_800L)
        assertEquals(Result.DRIVER_CONFIRMED, step.result)
    }

    @Test fun confirmationOnTheVeryFirstFrameIsNotTrusted() {
        val step = ManualAcceptancePolicy.observe(watch(), Outcome.CONFIRMED, 1_600L)
        assertEquals(Result.PENDING, step.result)
        // Seen again on the next poll: now it counts.
        assertEquals(Result.DRIVER_CONFIRMED, ManualAcceptancePolicy.observe(step.watch, Outcome.CONFIRMED, 2_200L).result)
    }

    @Test fun inTripBaselineNeverConfirms() {
        val step = ManualAcceptancePolicy.observe(watch(baseline = true), Outcome.CONFIRMED, 5_000L)
        assertEquals(Result.AMBIGUOUS_BASELINE, step.result)
    }

    @Test fun failurePhraseEndsAsOfferLost() {
        assertEquals(Result.OFFER_LOST, ManualAcceptancePolicy.observe(watch(), Outcome.FAILED, 2_000L).result)
    }

    @Test fun deadlineEndsWithoutAcceptance() {
        val w = watch()
        val step = ManualAcceptancePolicy.observe(w, Outcome.STILL_OFFERING, w.deadline)
        assertEquals(Result.NO_ACCEPTANCE_OBSERVED, step.result)
    }

    @Test fun ocrIsRateLimitedAndOnlyForUnverifiedVisibleWindows() {
        val w = watch(RidePlatform.UBER)
        assertTrue(ManualAcceptancePolicy.mayOcr(w, 1_000L, 1, Outcome.UNVERIFIED))
        val after = w.copy(lastOcrAt = 1_000L)
        assertFalse(ManualAcceptancePolicy.mayOcr(after, 2_500L, 1, Outcome.UNVERIFIED))
        assertTrue(ManualAcceptancePolicy.mayOcr(after, 3_000L, 1, Outcome.UNVERIFIED))
        assertFalse(ManualAcceptancePolicy.mayOcr(w, 1_000L, 0, Outcome.UNVERIFIED))
        assertFalse(ManualAcceptancePolicy.mayOcr(w, 1_000L, 1, Outcome.STILL_OFFERING))
        // Never competes with detection OCR for the screenshot interval.
        assertFalse(ManualAcceptancePolicy.mayOcr(w, 1_000L, 1, Outcome.UNVERIFIED, detectionOcrBusy = true))
    }

    @Test fun afterIgnoredTapConfirmationIsNotCreditedToTheDriverAlone() {
        assertEquals("driver", ManualAcceptancePolicy.driverActor(Origin.MANUAL_OFFER))
        assertTrue(ManualAcceptancePolicy.driverActor(Origin.AFTER_IGNORED_TAP).startsWith("ambiguous"))
    }

    @Test fun baselineDetectsAnInTripScreen() {
        assertTrue(ManualAcceptancePolicy.baselineConfirmed(RidePlatform.UBER, listOf("Picking up Ravi")))
        assertFalse(ManualAcceptancePolicy.baselineConfirmed(RidePlatform.UBER, listOf("Match ₹120 4 min away")))
    }

    @Test fun uberAndOlaConfirmationsAfterShyBlackTapAreActorAmbiguous() {
        assertTrue(ManualAcceptancePolicy.actorAmbiguous(RidePlatform.UBER))
        assertTrue(ManualAcceptancePolicy.actorAmbiguous(RidePlatform.OLA))
        assertFalse(ManualAcceptancePolicy.actorAmbiguous(RidePlatform.RAPIDO))
    }

    // ---- registry ----

    @Test fun newerOfferSupersedesOlderWatchOnSamePlatform() {
        val reg = ManualAcceptanceWatches()
        assertNull(reg.begin(watch()))
        val newer = ManualAcceptancePolicy.start("r2", RidePlatform.OLA, "accept", 8, Origin.MANUAL_OFFER, 2_000L, false)
        assertEquals("r1", reg.begin(newer)?.recordId)
        assertFalse(reg.isActive(RidePlatform.OLA, "r1"))
        assertTrue(reg.isActive(RidePlatform.OLA, "r2"))
        // Other platforms are independent.
        assertNull(reg.begin(watch(RidePlatform.UBER)))
        assertEquals(2, reg.activeCount())
        reg.end(RidePlatform.OLA, "r1") // stale id: no effect
        assertTrue(reg.isActive(RidePlatform.OLA, "r2"))
    }

    // ---- lifecycle ----

    @Test fun driverAcceptedMayFollowManualBlockedSimulatedAndUnverified() {
        val target = AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED
        listOf(
            AcceptanceLifecycle.ELIGIBLE_MANUAL,
            AcceptanceLifecycle.ACTION_BLOCKED,
            AcceptanceLifecycle.ACTION_SIMULATED,
            AcceptanceLifecycle.ACTION_EXECUTED,
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED,
        ).forEach { assertTrue("$it", AcceptanceLifecycle.canTransition(it, target)) }
    }

    @Test fun driverAcceptedNeverOverwritesFinalOrStartsARecord() {
        val target = AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED
        assertFalse(AcceptanceLifecycle.canTransition(null, target))
        assertFalse(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ACCEPTED_CONFIRMED, target))
        assertFalse(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ACCEPTANCE_FAILED, target))
        assertFalse(AcceptanceLifecycle.canTransition(target, target))
        assertFalse(AcceptanceLifecycle.canTransition(target, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
    }

    @Test fun shyBlackConfirmationRuleIsUnchanged() {
        // ACCEPTED_CONFIRMED still needs ShyBlack's own executed/unverified action.
        assertFalse(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ELIGIBLE_MANUAL, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        assertFalse(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ACTION_SIMULATED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        assertTrue(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ACTION_EXECUTED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        // Other terminal states stay terminal.
        assertFalse(AcceptanceLifecycle.canTransition(AcceptanceLifecycle.ACTION_BLOCKED, AcceptanceLifecycle.ACCEPTANCE_FAILED))
    }

    @Test fun statusViewMapsDriverAccepted() {
        assertEquals(
            RideOfferStatus.DRIVER_ACCEPTED_CONFIRMED,
            RideOfferStatus.fromLifecycle(AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED),
        )
        assertEquals(AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED, AcceptanceLifecycle.fromWire("driverAcceptedConfirmed"))
    }
}
