package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: M6 regression found live on 2026-12-11 (stale ON re-enabled after update). */
class AutoAcceptEnablePolicyTest {
    @Test
    fun `stale on request after forced off is refused`() {
        assertFalse(AutoAcceptEnablePolicy.resolve(requested = true, current = false, armedAtMs = -1L, nowMs = 5_000L))
    }

    @Test
    fun `confirmed dialog arms one enable`() {
        assertTrue(AutoAcceptEnablePolicy.resolve(true, false, armedAtMs = 1_000L, nowMs = 2_000L))
    }

    @Test
    fun `expired arming is refused`() {
        assertFalse(AutoAcceptEnablePolicy.resolve(true, false, 1_000L, 1_000L + AutoAcceptEnablePolicy.ARM_WINDOW_MS + 1))
    }

    @Test
    fun `arming from before a reboot clock reset is refused`() {
        assertFalse(AutoAcceptEnablePolicy.resolve(true, false, armedAtMs = 900_000L, nowMs = 10_000L))
    }

    @Test
    fun `already on stays on and off always wins`() {
        assertTrue(AutoAcceptEnablePolicy.resolve(true, true, -1L, 0L))
        assertFalse(AutoAcceptEnablePolicy.resolve(false, true, 1_000L, 1_500L))
    }
}
