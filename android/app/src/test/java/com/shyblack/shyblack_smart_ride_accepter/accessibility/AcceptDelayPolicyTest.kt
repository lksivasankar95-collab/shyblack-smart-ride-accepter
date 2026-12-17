package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Test

class AcceptDelayPolicyTest {
    @Test
    fun sanitizeClampsToZeroToOneThousand() {
        assertEquals(0L, AcceptDelayPolicy.sanitize(null))
        assertEquals(0L, AcceptDelayPolicy.sanitize(-5L))
        assertEquals(0L, AcceptDelayPolicy.sanitize(0L))
        assertEquals(350L, AcceptDelayPolicy.sanitize(350L))
        assertEquals(1_000L, AcceptDelayPolicy.sanitize(1_000L))
        assertEquals(1_000L, AcceptDelayPolicy.sanitize(5_000L))
    }

    @Test
    fun waitsOnceThenTaps() {
        assertEquals(400L, AcceptDelayPolicy.waitMs(400L, alreadyWaited = false))
        assertEquals(0L, AcceptDelayPolicy.waitMs(400L, alreadyWaited = true))
        assertEquals(0L, AcceptDelayPolicy.waitMs(0L, alreadyWaited = false))
        assertEquals(1_000L, AcceptDelayPolicy.waitMs(9_999L, alreadyWaited = false))
    }
}
