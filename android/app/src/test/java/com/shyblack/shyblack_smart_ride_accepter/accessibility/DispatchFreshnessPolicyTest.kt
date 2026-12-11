package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT. Fix 2: the tap must follow a fresh, matching re-capture of the label. */
class DispatchFreshnessPolicyTest {
    /** A 40x10 "label": dark glyph columns on a light background. */
    private fun label(background: Int = 220, ink: Int = 40, shift: Int = 0): IntArray =
        IntArray(400) { i ->
            val x = i % 40
            (if (x % 6 < 2) ink else background) + shift
        }

    @Test
    fun freshWithinLimit() {
        assertTrue(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_100L))
        assertTrue(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_000L))
    }

    @Test
    fun staleBeyondLimitIsRejected() {
        // 09:36:00 incident: the settle frame was ~290 ms old at dispatch.
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_290L))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_101L))
    }

    @Test
    fun missingOrFutureConfirmationIsRejected() {
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = null, now = 1_000L))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = 2_000L, now = 1_000L))
    }

    @Test
    fun identicalRegionMatches() {
        assertTrue(DispatchFreshnessPolicy.regionMatches(label(), label()))
    }

    @Test
    fun uniformShadeShiftStillMatches() {
        // e.g. a countdown fill darkening the button behind the label.
        assertTrue(DispatchFreshnessPolicy.regionMatches(label(), label(shift = -30)))
    }

    @Test
    fun labelGoneDoesNotMatch() {
        // Offer closed: the region is now flat background or other content.
        assertFalse(DispatchFreshnessPolicy.regionMatches(label(), IntArray(400) { 200 }))
        val other = IntArray(400) { i -> if ((i / 40) % 3 == 0) 30 else 230 } // horizontal stripes
        assertFalse(DispatchFreshnessPolicy.regionMatches(label(), other))
    }

    @Test
    fun flatReferenceNeverConfirms() {
        assertFalse(DispatchFreshnessPolicy.regionMatches(IntArray(400) { 128 }, IntArray(400) { 128 }))
    }

    @Test
    fun missingOrMismatchedSizesFailClosed() {
        assertFalse(DispatchFreshnessPolicy.regionMatches(null, label()))
        assertFalse(DispatchFreshnessPolicy.regionMatches(label(), null))
        assertFalse(DispatchFreshnessPolicy.regionMatches(label(), IntArray(399) { 100 }))
        assertFalse(DispatchFreshnessPolicy.regionMatches(IntArray(0), IntArray(0)))
    }
}
