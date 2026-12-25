package com.shyblack.shyblack_smart_ride_accepter.entitlement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: moving from Wi-Fi to mobile data must not let the 1-minute token run out. */
class RefreshBackoffTest {
    @Test
    fun aFailedRefreshIsRetriedInsideTheTokenLifetime() {
        // Refresh due at 30 s fails after the 5 s connect timeout.
        val retryAt = RefreshBackoff.nextDelayMs(0) + 5_000L + RefreshBackoff.nextDelayMs(1)
        assertTrue(retryAt < 60_000L)
    }

    @Test
    fun aLongOutageGoesBackToTheNormalPace() {
        assertEquals(RefreshBackoff.REFRESH_INTERVAL_MS, RefreshBackoff.nextDelayMs(6))
        assertEquals(RefreshBackoff.REFRESH_INTERVAL_MS, RefreshBackoff.nextDelayMs(1_000))
    }

    @Test
    fun aNewNetworkRefreshesAtOnceButFlappingDoesNotFlood() {
        assertTrue(RefreshBackoff.runOnNewNetwork(5_000L))
        assertFalse(RefreshBackoff.runOnNewNetwork(500L))
    }
}
