package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Speed fixes from the 2026-12-20 g45 logs (UNIT). */
class SpeedPathTest {
    @Test fun `tiny accept delays wait inline, larger ones keep the timed re-post`() {
        assertFalse(AcceptDelayPolicy.waitInline(0))
        assertTrue(AcceptDelayPolicy.waitInline(1)) // live setting on the g45
        assertTrue(AcceptDelayPolicy.waitInline(AcceptDelayPolicy.INLINE_MAX_MS))
        assertFalse(AcceptDelayPolicy.waitInline(AcceptDelayPolicy.INLINE_MAX_MS + 1))
        assertFalse(AcceptDelayPolicy.waitInline(500))
        // The configured wait itself is unchanged.
        assertEquals(1L, AcceptDelayPolicy.waitMs(1, alreadyWaited = false))
        assertEquals(0L, AcceptDelayPolicy.waitMs(1, alreadyWaited = true))
    }

    private fun assist(awaits: Boolean, target: Boolean, pickup: Double?) = OcrAssistPolicy.needsAssist(
        productionAutoAcceptEnabled = true,
        testMode = false,
        ocrSupported = true,
        eligibility = Eligibility.ELIGIBLE,
        hasActionTarget = target,
        pickupDistanceKm = pickup,
        offerExpired = false,
        awaitsEnabledButton = awaits,
    )

    @Test fun `Ola countdown card with fare and pickup skips OCR assist`() {
        assertFalse(assist(awaits = true, target = false, pickup = 0.7))
    }

    @Test fun `OCR assist unchanged elsewhere`() {
        assertTrue(assist(awaits = false, target = false, pickup = 0.7)) // Rapido: no target -> OCR
        assertTrue(assist(awaits = true, target = true, pickup = null)) // Ola, pickup missing -> OCR
        assertTrue(assist(awaits = true, target = false, pickup = null))
        assertFalse(assist(awaits = false, target = true, pickup = 1.0))
    }

    @Test fun `Ola enable watch fires on enable, stops when the card or wait ends`() {
        val w = OlaEnableWatchPolicy
        assertEquals(OlaEnableWatchPolicy.Step.CONTINUE, w.next(0, stillAwaiting = true, nodeLive = true, enabled = false))
        assertEquals(OlaEnableWatchPolicy.Step.FIRE, w.next(450, stillAwaiting = true, nodeLive = true, enabled = true))
        assertEquals(OlaEnableWatchPolicy.Step.STOP, w.next(450, stillAwaiting = true, nodeLive = false, enabled = false)) // card gone
        assertEquals(OlaEnableWatchPolicy.Step.STOP, w.next(450, stillAwaiting = false, nodeLive = true, enabled = true)) // already handled
        assertEquals(OlaEnableWatchPolicy.Step.STOP, w.next(w.MAX_WATCH_MS, stillAwaiting = true, nodeLive = true, enabled = false))
        assertTrue(w.POLL_MS <= 50)
    }
}
