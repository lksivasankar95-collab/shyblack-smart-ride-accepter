package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OlaAcceptStrategy.Decision
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OlaAcceptStrategy.OlaAcceptStep
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OlaAcceptStrategy.StepOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OlaAcceptStrategyTest {

    // --- plans -------------------------------------------------------------

    @Test
    fun normalPlanRunsAThroughFInOrder() {
        assertEquals(
            listOf("a_node_click", "b_focus_select_click", "c_parent_click", "d_center_tap", "e_swipe", "f_retry_tap_click"),
            OlaAcceptStrategy.plan(swipeButton = false).map { it.wireName },
        )
    }

    @Test
    fun swipePlanRunsAEDBCF() {
        assertEquals(
            listOf(
                OlaAcceptStep.NODE_CLICK,
                OlaAcceptStep.SWIPE,
                OlaAcceptStep.CENTER_TAP,
                OlaAcceptStep.FOCUS_SELECT_CLICK,
                OlaAcceptStep.PARENT_CLICK,
                OlaAcceptStep.RETRY_TAP_AND_CLICK,
            ),
            OlaAcceptStrategy.plan(swipeButton = true),
        )
    }

    @Test
    fun bothPlansContainEveryStepExactlyOnce() {
        for (swipe in listOf(false, true)) {
            val plan = OlaAcceptStrategy.plan(swipe)
            assertEquals(OlaAcceptStep.entries.size, plan.size)
            assertEquals(OlaAcceptStep.entries.toSet(), plan.toSet())
        }
    }

    @Test
    fun swipeLabelDetection() {
        assertTrue(OlaAcceptStrategy.isSwipeLabel("Swipe to accept"))
        assertTrue(OlaAcceptStrategy.isSwipeLabel(null, "SLIDE TO ACCEPT"))
        assertTrue(OlaAcceptStrategy.isSwipeLabel("Accept", null, "slide right"))
        assertFalse(OlaAcceptStrategy.isSwipeLabel("Accept"))
        assertFalse(OlaAcceptStrategy.isSwipeLabel(null, null))
        assertFalse(OlaAcceptStrategy.isSwipeLabel())
    }

    @Test
    fun gestureFlagsAndClickableRequirement() {
        assertEquals(
            setOf(OlaAcceptStep.CENTER_TAP, OlaAcceptStep.SWIPE, OlaAcceptStep.RETRY_TAP_AND_CLICK),
            OlaAcceptStep.entries.filter { it.isGesture }.toSet(),
        )
        assertEquals(
            setOf(OlaAcceptStep.NODE_CLICK, OlaAcceptStep.FOCUS_SELECT_CLICK),
            OlaAcceptStep.entries.filter { it.requiresClickableNode }.toSet(),
        )
    }

    // --- next() -------------------------------------------------------------

    @Test
    fun confirmedStopsConfirmedAtAnyIndexAndTime() {
        assertEquals(Decision.StopConfirmed(OlaAcceptStrategy.REASON_CONFIRMED), OlaAcceptStrategy.next(StepOutcome.CONFIRMED, 0, 6, 0))
        assertEquals(Decision.StopConfirmed(OlaAcceptStrategy.REASON_CONFIRMED), OlaAcceptStrategy.next(StepOutcome.CONFIRMED, 5, 6, 9_999))
    }

    @Test
    fun offerGoneStopsUnverifiedAndNeverTapsAgain() {
        for (index in 0 until 6) {
            assertEquals(
                Decision.StopUnverified(OlaAcceptStrategy.REASON_OFFER_GONE),
                OlaAcceptStrategy.next(StepOutcome.OFFER_GONE, index, 6, 100),
            )
        }
    }

    @Test
    fun platformFailureStopsFailed() {
        assertEquals(
            Decision.StopFailed(OlaAcceptStrategy.REASON_PLATFORM_FAILED),
            OlaAcceptStrategy.next(StepOutcome.PLATFORM_FAILED, 0, 6, 100),
        )
    }

    @Test
    fun stillOfferingRunsNextStep() {
        for (index in 0 until 5) {
            assertEquals(Decision.RunNext(index + 1), OlaAcceptStrategy.next(StepOutcome.STILL_OFFERING, index, 6, 1_000))
        }
    }

    @Test
    fun stepThatCouldNotRunGoesStraightToNextStep() {
        assertEquals(Decision.RunNext(1), OlaAcceptStrategy.next(StepOutcome.NOT_RUN, 0, 6, 0))
        assertEquals(Decision.RunNext(3), OlaAcceptStrategy.next(StepOutcome.NOT_RUN, 2, 6, 50))
    }

    @Test
    fun lastStepDoneStopsFailed() {
        assertEquals(
            Decision.StopFailed(OlaAcceptStrategy.REASON_EXHAUSTED),
            OlaAcceptStrategy.next(StepOutcome.STILL_OFFERING, 5, 6, 1_000),
        )
        assertEquals(
            Decision.StopFailed(OlaAcceptStrategy.REASON_EXHAUSTED),
            OlaAcceptStrategy.next(StepOutcome.NOT_RUN, 5, 6, 1_000),
        )
    }

    @Test
    fun timeCapStopsFailedAtExactly4000Ms() {
        assertEquals(4000L, OlaAcceptStrategy.MAX_CHAIN_MS)
        assertEquals(Decision.RunNext(2), OlaAcceptStrategy.next(StepOutcome.STILL_OFFERING, 1, 6, 3_999))
        assertEquals(
            Decision.StopFailed(OlaAcceptStrategy.REASON_TIME_CAP),
            OlaAcceptStrategy.next(StepOutcome.STILL_OFFERING, 1, 6, 4_000),
        )
        assertEquals(
            Decision.StopFailed(OlaAcceptStrategy.REASON_TIME_CAP),
            OlaAcceptStrategy.next(StepOutcome.NOT_RUN, 1, 6, 12_000),
        )
    }

    @Test
    fun wholeChainNeverExceedsPlanLength() {
        var index = 0
        var steps = 1
        while (true) {
            val decision = OlaAcceptStrategy.next(StepOutcome.STILL_OFFERING, index, 6, 0)
            if (decision !is Decision.RunNext) break
            index = decision.index
            steps++
        }
        assertEquals(6, steps)
    }

    // --- verification mapping -----------------------------------------------

    @Test
    fun verificationMapping() {
        assertEquals(StepOutcome.CONFIRMED, OlaAcceptStrategy.fromVerification(Outcome.CONFIRMED, 1))
        assertEquals(StepOutcome.PLATFORM_FAILED, OlaAcceptStrategy.fromVerification(Outcome.FAILED, 1))
        assertEquals(StepOutcome.STILL_OFFERING, OlaAcceptStrategy.fromVerification(Outcome.STILL_OFFERING, 1))
        assertEquals(StepOutcome.OFFER_GONE, OlaAcceptStrategy.fromVerification(Outcome.UNVERIFIED, 1))
        // No Ola window left: the offer is gone, never keep tapping.
        assertEquals(StepOutcome.OFFER_GONE, OlaAcceptStrategy.fromVerification(Outcome.UNVERIFIED, 0))
        assertEquals(StepOutcome.OFFER_GONE, OlaAcceptStrategy.fromVerification(Outcome.STILL_OFFERING, 0))
    }

    @Test
    fun liveAcceptNodeMeansStillOfferingOnTheRealOlaCard() {
        // The real card has no "pickup"/"request" words, so the shared text rule
        // says UNVERIFIED; the live accept node keeps the chain going.
        assertEquals(StepOutcome.STILL_OFFERING, OlaAcceptStrategy.fromVerification(Outcome.UNVERIFIED, 1, acceptNodeStillLive = true))
        assertEquals(StepOutcome.OFFER_GONE, OlaAcceptStrategy.fromVerification(Outcome.UNVERIFIED, 1, acceptNodeStillLive = false))
        // Never overrides confirmation, failure text, or a screen with no Ola window.
        assertEquals(StepOutcome.CONFIRMED, OlaAcceptStrategy.fromVerification(Outcome.CONFIRMED, 1, acceptNodeStillLive = true))
        assertEquals(StepOutcome.PLATFORM_FAILED, OlaAcceptStrategy.fromVerification(Outcome.FAILED, 1, acceptNodeStillLive = true))
        assertEquals(StepOutcome.OFFER_GONE, OlaAcceptStrategy.fromVerification(Outcome.UNVERIFIED, 0, acceptNodeStillLive = true))
    }

    @Test
    fun disabledCountdownNodeIsWaitedOnOnlyInsideTheCap() {
        assertEquals(150L, OlaAcceptStrategy.ENABLE_POLL_MS)
        val r = OlaAcceptStrategy.NOT_ENABLED_REASON
        assertTrue(OlaAcceptStrategy.shouldWaitForEnabled(r, 0))
        assertTrue(OlaAcceptStrategy.shouldWaitForEnabled(r, 3_850))
        assertFalse(OlaAcceptStrategy.shouldWaitForEnabled(r, 3_851))
        assertFalse(OlaAcceptStrategy.shouldWaitForEnabled(r, 4_000))
        // Any other gate failure (offer gone, stale node, call, ...) never waits.
        for (other in listOf(null, "failed_stale_action_node", "failed_node_not_actionable", "failed_action_label_stale")) {
            assertFalse(OlaAcceptStrategy.shouldWaitForEnabled(other, 0))
        }
        assertEquals("ola_wait_enabled", OlaAcceptStrategy.WAIT_ENABLED_LOG)
    }

    @Test
    fun verifyWaitIncludesGestureDuration() {
        assertEquals(450L, OlaAcceptStrategy.VERIFY_DELAY_MS)
        assertEquals(450L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.NODE_CLICK))
        assertEquals(450L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.FOCUS_SELECT_CLICK))
        assertEquals(450L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.PARENT_CLICK))
        assertEquals(600L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.CENTER_TAP))
        assertEquals(650L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.SWIPE))
        assertEquals(600L, OlaAcceptStrategy.verifyWaitMs(OlaAcceptStep.RETRY_TAP_AND_CLICK))
    }

    // --- geometry ------------------------------------------------------------

    private val buttons = listOf(
        intArrayOf(100, 1800, 980, 1960),
        intArrayOf(0, 0, 1, 1),
        intArrayOf(0, 0, 7, 3),
        intArrayOf(540, 2100, 1079, 2300),
        intArrayOf(-20, 50, 30, 51),
    )

    private fun inside(p: OlaAcceptStrategy.Point, b: IntArray) =
        p.x >= b[0] && p.x < b[2] && p.y >= b[1] && p.y < b[3]

    @Test
    fun swipePointsStayInsideButton() {
        for (b in buttons) {
            val (start, end) = OlaAcceptStrategy.swipePoints(b[0], b[1], b[2], b[3])
            assertTrue("start $start in ${b.toList()}", inside(start, b))
            assertTrue("end $end in ${b.toList()}", inside(end, b))
            assertEquals(start.y, end.y)
            assertTrue(end.x >= start.x)
        }
    }

    @Test
    fun swipeGoesFrom15To90PercentOfWidth() {
        val (start, end) = OlaAcceptStrategy.swipePoints(100, 1800, 1100, 1960)
        assertEquals(OlaAcceptStrategy.Point(250, 1880), start)
        assertEquals(OlaAcceptStrategy.Point(1000, 1880), end)
        assertEquals(200L, OlaAcceptStrategy.SWIPE_DURATION_MS)
    }

    @Test
    fun centerPointStaysInsideButton() {
        for (b in buttons) {
            assertTrue(inside(OlaAcceptStrategy.centerPoint(b[0], b[1], b[2], b[3]), b))
        }
        assertEquals(OlaAcceptStrategy.Point(540, 1880), OlaAcceptStrategy.centerPoint(100, 1800, 980, 1960))
    }

    @Test
    fun gesturePointsPerStep() {
        val b = intArrayOf(100, 1800, 980, 1960)
        assertEquals(1, OlaAcceptStrategy.gesturePoints(OlaAcceptStep.CENTER_TAP, b[0], b[1], b[2], b[3]).size)
        assertEquals(1, OlaAcceptStrategy.gesturePoints(OlaAcceptStep.RETRY_TAP_AND_CLICK, b[0], b[1], b[2], b[3]).size)
        assertEquals(2, OlaAcceptStrategy.gesturePoints(OlaAcceptStep.SWIPE, b[0], b[1], b[2], b[3]).size)
        for (step in listOf(OlaAcceptStep.NODE_CLICK, OlaAcceptStep.FOCUS_SELECT_CLICK, OlaAcceptStep.PARENT_CLICK)) {
            assertTrue(OlaAcceptStrategy.gesturePoints(step, b[0], b[1], b[2], b[3]).isEmpty())
        }
        for (step in OlaAcceptStep.entries) {
            OlaAcceptStrategy.gesturePoints(step, b[0], b[1], b[2], b[3]).forEach { assertTrue(inside(it, b)) }
        }
    }

    @Test
    fun emptyBoundsAreNotUsable() {
        assertFalse(OlaAcceptStrategy.usableBounds(10, 10, 10, 50))
        assertFalse(OlaAcceptStrategy.usableBounds(10, 10, 50, 10))
        assertFalse(OlaAcceptStrategy.usableBounds(50, 10, 10, 50))
        assertTrue(OlaAcceptStrategy.usableBounds(10, 10, 11, 11))
    }

    @Test fun touchOnlyPlanHasNoNodeClicks() {
        for (swipe in listOf(false, true)) {
            val plan = OlaAcceptStrategy.plan(swipe, touchOnly = true)
            org.junit.Assert.assertTrue(plan.isNotEmpty() && plan.all { it.isGesture })
        }
        org.junit.Assert.assertEquals(
            OlaAcceptStrategy.OlaAcceptStep.CENTER_TAP, OlaAcceptStrategy.plan(false, touchOnly = true).first(),
        )
    }
}
