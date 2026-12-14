package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy.Capability
import com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy.State
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.service.AutoAcceptStatusText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UC1 (UNIT). The outcome sequences replay the REAL DEVICE final verification
 * outcomes of Uber gesture taps (12-11 … 12-13): STILL_OFFERING ×5,
 * UNVERIFIED ×4, CONFIRMED ×0.
 */
class UberInteractionCapabilityPolicyTest {
    private val v = 4_609_10002L
    private val p = UberInteractionCapabilityPolicy

    private fun fold(vararg outcomes: Outcome, platform: RidePlatform = RidePlatform.UBER, start: State = State()) =
        outcomes.fold(start) { s, o -> p.afterVerification(s, platform, v, o) }

    @Test
    fun freshInstallMayTap() {
        assertTrue(p.mayDispatch(State(), RidePlatform.UBER, v))
        assertEquals(Capability.UNKNOWN, p.capability(State(), RidePlatform.UBER, v))
    }

    @Test
    fun threeTapsLeftOnScreenStopUberTaps() {
        val s = fold(Outcome.STILL_OFFERING, Outcome.STILL_OFFERING)
        assertTrue("two rejections are not enough", p.mayDispatch(s, RidePlatform.UBER, v))
        val blocked = p.afterVerification(s, RidePlatform.UBER, v, Outcome.STILL_OFFERING)
        assertEquals(Capability.REJECTED_BY_PLATFORM, p.capability(blocked, RidePlatform.UBER, v))
        assertFalse(p.mayDispatch(blocked, RidePlatform.UBER, v))
    }

    @Test
    fun realDeviceSequenceEndsBlocked() {
        val s = fold(
            Outcome.STILL_OFFERING, Outcome.UNVERIFIED, Outcome.STILL_OFFERING, Outcome.UNVERIFIED,
            Outcome.UNVERIFIED, Outcome.STILL_OFFERING, Outcome.UNVERIFIED, Outcome.STILL_OFFERING,
            Outcome.STILL_OFFERING,
        )
        assertFalse(p.mayDispatch(s, RidePlatform.UBER, v))
        assertEquals("streak is capped", UberInteractionCapabilityPolicy.REJECTION_THRESHOLD, s.rejectedStreak)
    }

    @Test
    fun unverifiedAndFailedAreNotEvidence() {
        val s = fold(Outcome.UNVERIFIED, Outcome.FAILED, Outcome.UNVERIFIED, Outcome.FAILED, Outcome.UNVERIFIED)
        assertEquals(0, s.rejectedStreak)
        assertTrue(p.mayDispatch(s, RidePlatform.UBER, v))
    }

    @Test
    fun aConfirmedAcceptanceResetsTheStreak() {
        val s = fold(Outcome.STILL_OFFERING, Outcome.STILL_OFFERING, Outcome.CONFIRMED, Outcome.STILL_OFFERING)
        assertEquals(1, s.rejectedStreak)
        assertTrue(p.mayDispatch(s, RidePlatform.UBER, v))
    }

    @Test
    fun uberUpdateGivesAFreshTrial() {
        val blocked = fold(Outcome.STILL_OFFERING, Outcome.STILL_OFFERING, Outcome.STILL_OFFERING)
        assertFalse(p.mayDispatch(blocked, RidePlatform.UBER, v))
        assertTrue(p.mayDispatch(blocked, RidePlatform.UBER, v + 1))
        val after = p.afterVerification(blocked, RidePlatform.UBER, v + 1, Outcome.STILL_OFFERING)
        assertEquals(1, after.rejectedStreak)
        assertEquals(v + 1, after.appVersionCode)
    }

    @Test
    fun rapidoAndOlaAreNeverAffected() {
        val blocked = fold(Outcome.STILL_OFFERING, Outcome.STILL_OFFERING, Outcome.STILL_OFFERING)
        for (other in listOf(RidePlatform.RAPIDO, RidePlatform.OLA)) {
            assertTrue(p.mayDispatch(blocked, other, v))
            assertEquals(Capability.SUPPORTED, p.capability(blocked, other, v))
            assertEquals(State(), fold(Outcome.STILL_OFFERING, Outcome.STILL_OFFERING, Outcome.STILL_OFFERING, platform = other))
        }
    }

    @Test
    fun withheldTapIsRecordedAsBlockedNotFailed() {
        assertEquals(
            AcceptanceLifecycle.ACTION_BLOCKED.wireName,
            ActionClaimLifecyclePolicy.blockedState(UberInteractionCapabilityPolicy.BLOCK_REASON),
        )
    }

    @Test
    fun driverIsToldNoTapIsSent() {
        val line = AutoAcceptStatusText.eligibleOfferLine(
            AutoAcceptStatusText.State.ACTIVE, tapRequested = true, platformName = "Uber", platformIgnoresTaps = true,
        )
        assertTrue(line, line.contains("none is sent"))
        assertTrue(line, line.contains("Accept it yourself"))
        assertFalse(line, line.contains("trying to tap"))
    }
}
