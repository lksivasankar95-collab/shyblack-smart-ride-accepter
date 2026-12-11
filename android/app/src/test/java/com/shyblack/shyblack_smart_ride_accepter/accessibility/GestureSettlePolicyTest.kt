package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.GestureSettlePolicy.Decision
import com.shyblack.shyblack_smart_ride_accepter.accessibility.GestureSettlePolicy.Frame
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * UNIT: Uber Match fix. Coordinates are from the real device (2026-12-11):
 * the first OCR frame of the ₹92.78 offer put Match at y=2267 while the
 * settled button was at y≈2226 (card still sliding up).
 */
class GestureSettlePolicyTest {
    private val fare = 9_278L
    private val firstFrame = Frame(539, 2267, "MATCH")

    @Test
    fun `card still sliding up is rechecked not tapped`() {
        assertEquals(
            Decision.RECHECK,
            GestureSettlePolicy.decide(firstFrame, Frame(541, 2226, "MATCH"), fare, fare, recheck = 0),
        )
    }

    @Test
    fun `settled card at the same position is tapped`() {
        assertEquals(
            Decision.DISPATCH,
            GestureSettlePolicy.decide(Frame(541, 2226, "MATCH"), Frame(541, 2228, "MATCH"), fare, fare, 1),
        )
    }

    @Test
    fun `offer gone before dispatch cancels the tap`() {
        assertEquals(Decision.CANCEL, GestureSettlePolicy.decide(firstFrame, null, fare, fare, 0))
    }

    @Test
    fun `a different fare means a different offer and cancels`() {
        assertEquals(
            Decision.CANCEL,
            GestureSettlePolicy.decide(firstFrame, Frame(539, 2267, "MATCH"), fare, 7_688L, 0),
        )
    }

    @Test
    fun `a different accept label cancels`() {
        assertEquals(
            Decision.CANCEL,
            GestureSettlePolicy.decide(firstFrame, Frame(539, 2267, "CONFIRM"), fare, fare, 0),
        )
    }

    @Test
    fun `unknown expected fare never taps`() {
        assertEquals(
            Decision.CANCEL,
            GestureSettlePolicy.decide(firstFrame, Frame(539, 2267, "MATCH"), null, fare, 0),
        )
    }

    @Test
    fun `unreadable fare frame is rechecked then cancelled`() {
        assertEquals(Decision.RECHECK, GestureSettlePolicy.decide(firstFrame, firstFrame, fare, null, 0))
        assertEquals(
            Decision.CANCEL,
            GestureSettlePolicy.decide(firstFrame, firstFrame, fare, null, GestureSettlePolicy.MAX_RECHECKS - 1),
        )
    }

    @Test
    fun `a card that never settles is cancelled after the recheck budget`() {
        assertEquals(
            Decision.CANCEL,
            GestureSettlePolicy.decide(
                firstFrame, Frame(541, 2100, "MATCH"), fare, fare, GestureSettlePolicy.MAX_RECHECKS - 1,
            ),
        )
    }

    @Test
    fun `movement just inside tolerance counts as settled`() {
        val moved = Frame(539, 2267 - GestureSettlePolicy.SETTLE_TOLERANCE_PX, "MATCH")
        assertEquals(Decision.DISPATCH, GestureSettlePolicy.decide(firstFrame, moved, fare, fare, 0))
    }

    @Test
    fun `ocr text of a still showing uber card is still offering not confirmed`() {
        val card = "Bike | 0% Tax\n₹92.78\nCash payment\n5.00\n3 min (0.2 km)\nPlace A\n15 mins (7.4 km)\nPlace B\nMatch"
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING,
            AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, listOf(card), "MATCH"),
        )
    }
}
