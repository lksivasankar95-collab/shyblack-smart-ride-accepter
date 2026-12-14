package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcceptanceConfirmationPolicyTest {
    @Test
    fun `explicit post acceptance text confirms`() {
        assertTrue(AcceptanceConfirmationPolicy.isConfirmed("You have accepted the ride"))
        assertTrue(AcceptanceConfirmationPolicy.isConfirmed("Heading to pickup"))
        assertTrue(AcceptanceConfirmationPolicy.isConfirmed("Trip started"))
    }

    @Test
    fun `navigate and rider controls confirm a post acceptance screen`() {
        assertTrue(AcceptanceConfirmationPolicy.isConfirmed("Navigate\nPickup\nCall rider"))
        assertTrue(AcceptanceConfirmationPolicy.isConfirmed("Message rider\nStart trip"))
    }

    @Test
    fun `plain offer text does not confirm`() {
        assertFalse(
            AcceptanceConfirmationPolicy.isConfirmed(
                "Uber Bike fare \u20B958 pickup 1.2 km drop 4 km Confirm",
            ),
        )
        assertFalse(AcceptanceConfirmationPolicy.isConfirmed("Fare below minimum"))
    }

    @Test
    fun `action is still visible only in an offer context`() {
        assertTrue(
            AcceptanceConfirmationPolicy.actionStillVisible(
                "New request\nUber Bike \u20B958\nConfirm",
                "CONFIRM",
            ),
        )
        assertFalse(
            AcceptanceConfirmationPolicy.actionStillVisible(
                "You have accepted the ride",
                "CONFIRM",
            ),
        )
        assertFalse(
            AcceptanceConfirmationPolicy.actionStillVisible(
                "Ride history\nConfirm payment method",
                "CONFIRM",
            ),
        )
    }

    // L3: Rapido 5.104 strings (from its own resources) name the phrase only.
    @Test
    fun `failure phrase names the fixed phrase not the screen text`() {
        assertEquals(
            "accepted by another",
            AcceptanceConfirmationPolicy.failurePhrase(
                "Sorry, this order was accepted by another captain. Rider A 4.9",
            ),
        )
        assertEquals(
            "no longer available",
            AcceptanceConfirmationPolicy.failurePhrase("Order is no longer available"),
        )
        assertEquals(
            "you missed",
            AcceptanceConfirmationPolicy.failurePhrase("You missed the order!"),
        )
        assertNull(AcceptanceConfirmationPolicy.failurePhrase("Go to pickup  Message customer"))
        assertNull(AcceptanceConfirmationPolicy.failurePhrase(""))
    }

    @Test
    fun `isFailed still agrees with failurePhrase`() {
        listOf(
            "Sorry, this order was accepted by another captain",
            "Offer expired",
            "Go to pickup",
            "",
        ).forEach { text ->
            assertEquals(AcceptanceConfirmationPolicy.failurePhrase(text) != null, AcceptanceConfirmationPolicy.isFailed(text))
        }
    }
}
