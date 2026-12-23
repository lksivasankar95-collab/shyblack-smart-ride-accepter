package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UNIT. Fix 1: Multi-clicker / auto reject never tap during a call (09:36:00
 * REAL DEVICE incident). Owner decision 2026-12-22: automatic acceptance is
 * allowed during a call; the other dispatch checks still apply.
 */
class CallSafetyPolicyTest {
    // android.media.AudioManager constants (stable public API values).
    private val ringtone = 1
    private val inCall = 2
    private val inCommunication = 3
    private val callScreening = 4
    private val callRedirect = 5
    private val communicationRedirect = 6
    private val current = -1
    private val invalid = -2

    @Test
    fun normalModeAllowsDispatch() {
        assertFalse(CallSafetyPolicy.blocksDispatch(CallSafetyPolicy.MODE_NORMAL))
    }

    @Test
    fun ringingBlocks() = assertTrue(CallSafetyPolicy.blocksDispatch(ringtone))

    @Test
    fun activeCellularCallBlocks() = assertTrue(CallSafetyPolicy.blocksDispatch(inCall))

    @Test
    fun voipCallBlocks() = assertTrue(CallSafetyPolicy.blocksDispatch(inCommunication))

    @Test
    fun screeningAndRedirectBlock() {
        assertTrue(CallSafetyPolicy.blocksDispatch(callScreening))
        assertTrue(CallSafetyPolicy.blocksDispatch(callRedirect))
        assertTrue(CallSafetyPolicy.blocksDispatch(communicationRedirect))
    }

    @Test
    fun unreadableModeFailsClosed() {
        assertTrue(CallSafetyPolicy.blocksDispatch(null))
        assertTrue(CallSafetyPolicy.blocksDispatch(current))
        assertTrue(CallSafetyPolicy.blocksDispatch(invalid))
    }

    @Test
    fun callDetectionIsUnchanged() {
        assertFalse(CallSafetyPolicy.callActive(CallSafetyPolicy.MODE_NORMAL))
        for (mode in listOf(ringtone, inCall, inCommunication, callScreening, callRedirect, communicationRedirect)) {
            assertTrue(CallSafetyPolicy.callActive(mode))
        }
        assertTrue(CallSafetyPolicy.callActive(null))
    }

    @Test
    fun autoAcceptIsAllowedDuringEveryKindOfCall() {
        assertTrue(CallSafetyPolicy.AUTO_ACCEPT_DURING_CALL_ALLOWED)
        for (mode in listOf(CallSafetyPolicy.MODE_NORMAL, ringtone, inCall, inCommunication,
            callScreening, callRedirect, communicationRedirect, current, invalid, null)) {
            assertFalse("mode=$mode", CallSafetyPolicy.blocksAutoAccept(mode))
        }
    }
}
