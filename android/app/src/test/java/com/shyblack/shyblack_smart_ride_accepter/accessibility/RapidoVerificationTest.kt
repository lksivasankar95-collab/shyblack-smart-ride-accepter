package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun visibleWindowEndsLatePhase() {
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.UNVERIFIED, 9, 1, 3_583))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.STILL_OFFERING, 9, 0, 3_583))
        assertNull(VerificationRetryPolicy.nextDelayMs(Outcome.CONFIRMED, 15, 0, 20_000))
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
