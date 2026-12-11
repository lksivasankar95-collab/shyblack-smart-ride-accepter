package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationWindowPolicyTest {
    private val inOrder = "Go to pickup\nCustomer Verified Location\nMessage customer\nArrived"

    @Test
    fun windowSeenBeforeActionCannotConfirm() {
        assertFalse(ConfirmationWindowPolicy.mayConfirm(windowId = 7, offerWindowId = 9, firstSeenAt = 999, actionAt = 1_000))
    }

    @Test
    fun windowFirstSeenAtOrAfterActionMayConfirm() {
        assertTrue(ConfirmationWindowPolicy.mayConfirm(8, 9, 1_000, 1_000))
        assertTrue(ConfirmationWindowPolicy.mayConfirm(8, 9, 2_260, 1_000))
        assertTrue(ConfirmationWindowPolicy.mayConfirm(8, 9, null, 1_000))
    }

    @Test
    fun offerWindowItselfMayConfirm() {
        assertTrue(ConfirmationWindowPolicy.mayConfirm(9, 9, 10, 1_000))
    }

    @Test
    fun unknownWindowCannotConfirm() {
        assertFalse(ConfirmationWindowPolicy.mayConfirm(null, 9, null, 1_000))
        assertFalse(ConfirmationWindowPolicy.mayConfirm(-1, -1, null, 1_000))
    }

    @Test
    fun firstSeenKeepsOriginalTimeAndEvictsOldest() {
        val seen = WindowFirstSeen(maxEntries = 2)
        seen.note(1, 100); seen.note(1, 500)
        assertEquals(100L, seen.firstSeenAt(1))
        seen.note(2, 200); seen.note(3, 300)
        assertNull(seen.firstSeenAt(1))
        assertEquals(300L, seen.firstSeenAt(3))
    }

    /** N20: a lost tap uncovers the previous ride's in-order screen. */
    @Test
    fun oldInOrderScreenAloneIsNotConfirmation() {
        val outcome = AcceptanceConfirmationPolicy.classify(
            RidePlatform.RAPIDO, listOf(inOrder), "CONFIRM", confirmableTexts = emptyList(),
        )
        assertEquals(Outcome.UNVERIFIED, outcome)
    }

    @Test
    fun oldScreenStillReportsFailure() {
        val lost = "Sorry, order is already accepted by another captain"
        val outcome = AcceptanceConfirmationPolicy.classify(
            RidePlatform.RAPIDO, listOf(inOrder, lost), "CONFIRM", confirmableTexts = emptyList(),
        )
        assertEquals(Outcome.FAILED, outcome)
    }

    @Test
    fun newInOrderScreenConfirms() {
        val outcome = AcceptanceConfirmationPolicy.classify(
            RidePlatform.RAPIDO, listOf(inOrder), "CONFIRM", confirmableTexts = listOf(inOrder),
        )
        assertEquals(Outcome.CONFIRMED, outcome)
    }
}
