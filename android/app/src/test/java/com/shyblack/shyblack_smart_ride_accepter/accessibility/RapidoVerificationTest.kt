package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rapido acceptance seen live 2026-12-11 22:21:54 (phone locked; name/address omitted). */
class RapidoVerificationTest {
    private val inOrder = "Go to pickup\nCustomer Verified Location\nMessage customer\nArrived"

    @Test
    fun inOrderScreenConfirms() {
        assertEquals(Outcome.CONFIRMED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(inOrder), "CONFIRM"))
    }

    @Test
    fun singleRapidoPhraseIsNotProof() {
        assertEquals(Outcome.UNVERIFIED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf("Arrived"), "CONFIRM"))
        assertEquals(Outcome.UNVERIFIED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf("Searching for orders..."), "CONFIRM"))
    }

    @Test
    fun missedOrderStillFails() {
        val missed = "You missed the order\nSorry, this order was accepted by another captain.\n$inOrder"
        assertEquals(Outcome.FAILED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(missed), "CONFIRM"))
    }

    @Test
    fun offerCardIsStillOffering() {
        val card = "Auto\n₹103\n0.5 km\nPickup area\n2.6 km\nDrop area\nAccept"
        assertEquals(Outcome.STILL_OFFERING, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(card), "accept"))
    }

    @Test
    fun noWindowsIsUnverified() {
        assertEquals(Outcome.UNVERIFIED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, emptyList(), "CONFIRM"))
    }

    @Test
    fun fastPhaseUnchanged() {
        for (a in 0..8) {
            assertEquals(300L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, a, 1, 100L * a))
            assertEquals(300L, VerificationRetryPolicy.nextDelayMs(Outcome.STILL_OFFERING, a, 1, 100L * a))
        }
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.CONFIRMED, 0, 1, 0))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.FAILED, 0, 1, 0))
    }

    @Test
    fun lockedScreenContinuesLateChecks() {
        // Live: attempt 9 at +3583 ms saw windows=0.
        assertEquals(2_000L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 9, 0, 3_583))
        assertEquals(2_000L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 20, 0, 57_999))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 30, 0, 58_001))
    }

    /**
     * Fix 2 (2026-12-14), intentional behaviour change: this test used to
     * assert that a visible platform window ends the check after the fast
     * phase (`assertNull(nextDelayMs(UNVERIFIED, 9, 1, 3_583))`). Live ₹76
     * (07:55:35) ended UNVERIFIED at attempt 9 while Rapido showed an
     * 11-character loading screen. A visible but inconclusive window is now
     * re-read every 2 s up to LATE_VISIBLE_WINDOW_MS (20 s).
     */
    @Test
    fun visibleInconclusiveWindowContinuesUpTo20s() {
        assertEquals(2_000L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 9, 1, 5_567))
        assertEquals(2_000L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 15, 1, 18_000))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 16, 1, 18_001))
        // No window at all keeps the 60 s lock-screen window.
        assertEquals(2_000L, VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 16, 0, 18_001))
    }

    @Test
    fun stillOfferingAndFinalOutcomesStillEndTheCheck() {
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.STILL_OFFERING, 9, 0, 3_583))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.STILL_OFFERING, 9, 1, 3_583))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.CONFIRMED, 15, 0, 20_000))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.FAILED, 15, 1, 6_000))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 9, 1, -1))
    }

    @Test
    fun timeoutIsNeverRecordedAsAcceptance() {
        assertEquals("verify_timeout", VerificationRetryPolicy.finalReason(Outcome.UNVERIFIED))
        assertEquals("verify_confirmed", VerificationRetryPolicy.finalReason(Outcome.CONFIRMED))
        assertEquals("verify_failed", VerificationRetryPolicy.finalReason(Outcome.FAILED))
        assertEquals("verify_still_offering", VerificationRetryPolicy.finalReason(Outcome.STILL_OFFERING))
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED,
            AcceptancePipeline.verificationState(Outcome.UNVERIFIED),
        )
        // Timeout/superseded reasons keep the action claim (a tap was sent).
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock(VerificationRetryPolicy.REASON_TIMEOUT))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock(VerificationRetryPolicy.REASON_SUPERSEDED))
    }

    @Test
    fun onlyOcrAttemptsStayOnTheMainThread() {
        val ocr = (0..20).filter { VerificationRetryPolicy.isNodeOcrAttempt(it) }
        assertEquals(listOf(3, 6, 9, 12, 15, 18), ocr)
    }

    @Test
    fun visibleWindowLatePhaseIsBounded() {
        // Simulated chain: fast phase then late phase with a window that never
        // becomes conclusive. Total attempts and OCR attempts stay bounded.
        var attempt = 0
        var since = 200L
        var ocr = 0
        while (true) {
            if (VerificationRetryPolicy.isNodeOcrAttempt(attempt)) ocr++
            val delay = VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, attempt, 1, since) ?: break
            since += delay
            attempt++
        }
        assertTrue("attempts=$attempt", attempt <= 20)
        assertTrue("ocr=$ocr", ocr <= 6)
        assertTrue("since=$since", since <= VerificationRetryPolicy.LATE_VISIBLE_WINDOW_MS)
    }

    @Test
    fun messageSheetOverInOrderConfirms() {
        val sheet = "Send message to customer\nI am on my way to your pickup location"
        assertEquals(Outcome.CONFIRMED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(sheet), "CONFIRM"))
        val ocr = "Pick up here\nGo to pickup\nCustomer Verified Location"
        assertEquals(Outcome.CONFIRMED, AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(ocr), "CONFIRM"))
    }

    @Test
    fun nodePathOcrOnlyOnVisibleUnverifiedWindowEveryThirdAttempt() {
        val ocrAttempts = (0..9).filter { VerificationRetryPolicy.shouldOcrVerify(false, Outcome.UNVERIFIED, 1, it) }
        assertEquals(listOf(3, 6, 9), ocrAttempts)
        assertEquals(false, VerificationRetryPolicy.shouldOcrVerify(false, Outcome.UNVERIFIED, 0, 3))
        assertEquals(false, VerificationRetryPolicy.shouldOcrVerify(false, Outcome.STILL_OFFERING, 1, 3))
        assertEquals(false, VerificationRetryPolicy.shouldOcrVerify(true, Outcome.FAILED, 1, 0))
    }

    @Test
    fun gesturePathOcrUnchanged() {
        for (a in 0..9) assertEquals(true, VerificationRetryPolicy.shouldOcrVerify(true, Outcome.UNVERIFIED, 0, a))
    }
}
