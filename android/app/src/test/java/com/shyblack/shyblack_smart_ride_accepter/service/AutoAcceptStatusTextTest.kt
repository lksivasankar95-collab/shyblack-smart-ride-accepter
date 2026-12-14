package com.shyblack.shyblack_smart_ride_accepter.service

import com.shyblack.shyblack_smart_ride_accepter.service.AutoAcceptStatusText.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NT1 (UNIT): driver-facing auto-accept wording. Reproduces REAL DEVICE
 * 2026-12-13 23:15:01 (Rapido ₹109 eligible, mode=manual after the update
 * forced auto-accept OFF; the alert still promised a tap).
 */
class AutoAcceptStatusTextTest {
    private fun state(platform: Boolean = true, test: Boolean = false, on: Boolean = true, entitled: Boolean = true) =
        AutoAcceptStatusText.state(platform, test, on, entitled)

    @Test
    fun gateOrderMatchesTheDecision() {
        assertEquals(State.PLATFORM_NOT_AUTHORIZED, state(platform = false, on = false, entitled = false))
        assertEquals(State.TEST_MODE, state(test = true, on = false))
        assertEquals(State.SWITCH_OFF, state(on = false, entitled = false))
        assertEquals(State.SUBSCRIPTION_NOT_VERIFIED, state(entitled = false))
        assertEquals(State.ACTIVE, state())
    }

    @Test
    fun the2315OfferNowSaysNoTapIsComing() {
        val line = AutoAcceptStatusText.eligibleOfferLine(state(on = false), tapRequested = false, platformName = "Rapido")
        assertTrue(line, line.contains("OFF"))
        assertTrue(line, line.contains("Accept it yourself"))
        assertFalse(line, line.contains("taps Accept/Match/Confirm for you"))
    }

    @Test
    fun onlyARealDispatchSaysTapping_andNeverAccepted() {
        val tapping = AutoAcceptStatusText.eligibleOfferLine(State.ACTIVE, tapRequested = true, platformName = "Rapido")
        assertTrue(tapping.contains("trying to tap"))
        assertTrue(tapping.contains("accept it yourself"))
        assertFalse(tapping.lowercase().contains("accepted"))
        for (s in State.values()) {
            val idle = AutoAcceptStatusText.eligibleOfferLine(s, tapRequested = false, platformName = "Rapido")
            assertFalse("$s: $idle", idle.contains("trying to tap"))
            assertTrue("$s: $idle", idle.contains("yourself") || idle.contains("authorization"))
        }
    }

    @Test
    fun subscriptionAndPlatformBlocksAreNamed() {
        assertTrue(
            AutoAcceptStatusText.eligibleOfferLine(State.SUBSCRIPTION_NOT_VERIFIED, false, "Uber").contains("subscription"),
        )
        assertEquals(
            NotificationHelper.AUTO_ACCEPT_UNAVAILABLE,
            AutoAcceptStatusText.eligibleOfferLine(State.PLATFORM_NOT_AUTHORIZED, false, "Uber"),
        )
    }

    @Test
    fun monitoringLineStatesTheRealState() {
        assertEquals("Auto-accept ON", AutoAcceptStatusText.monitoringLine(State.ACTIVE))
        assertTrue(AutoAcceptStatusText.monitoringLine(State.SWITCH_OFF).contains("OFF"))
        assertTrue(AutoAcceptStatusText.monitoringLine(State.SUBSCRIPTION_NOT_VERIFIED).contains("subscription"))
    }

    @Test
    fun forcedOffNoticeOnlyWhenItWasOn() {
        assertTrue(AutoAcceptStatusText.notifyForcedOff(wasOn = true, platformAuthorized = true))
        assertFalse(AutoAcceptStatusText.notifyForcedOff(wasOn = false, platformAuthorized = true))
        assertFalse(AutoAcceptStatusText.notifyForcedOff(wasOn = true, platformAuthorized = false))
    }
}
