package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT. PT1: the two blocks of 2026-12-24 19:34 must not end the attempt. */
class PreTapRetryPolicyTest {
    @Test
    fun staleNodeFallsBackToTheScreenshotCheckedTap() {
        assertTrue(PreTapRetryPolicy.nodeFallsBack("failed_stale_action_node"))
        assertTrue(PreTapRetryPolicy.nodeFallsBack("failed_node_not_actionable"))
        assertTrue(PreTapRetryPolicy.nodeFallsBack("failed_action_label_stale"))
    }

    @Test
    fun coveredCardIsLookedAtAgainButOnlyTwice() {
        val reason = "failed_stale_offer_window"
        var used = 0
        while (PreTapRetryPolicy.gestureRetries(reason, used)) used++
        assertEquals(2, used)
        assertFalse(PreTapRetryPolicy.gestureRetries(reason, -1))
    }

    @Test
    fun refusalsAndSentTapsAreFinal() {
        listOf(
            "failed_dispatch_not_authorized",
            "failed_foreground_platform_conflict:com.rapido.rider",
            "failed_action_node_package:com.phonepe.app",
            "failed_duplicate_dispatch_suppressed",
            "failed_offer_not_stable_or_gone",
            // Changed pixels may be another offer with the same fare.
            DispatchFreshnessPolicy.CHANGED_REASON,
            "failed_click_returned_false",
            "blocked_duplicate_action",
            UberInteractionCapabilityPolicy.BLOCK_REASON,
            CallSafetyPolicy.BLOCK_REASON,
            "gesture_cancelled",
            "",
        ).forEach {
            assertFalse(it, PreTapRetryPolicy.nodeFallsBack(it))
            assertFalse(it, PreTapRetryPolicy.gestureRetries(it, 0))
        }
    }
}
