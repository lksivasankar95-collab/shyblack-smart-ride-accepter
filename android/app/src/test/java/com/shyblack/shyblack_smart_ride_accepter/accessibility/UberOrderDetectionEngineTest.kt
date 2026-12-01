package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UberOrderDetectionEngineTest {
    @Test
    fun extractsReferenceUberBikeOrder() {
        val text = """
            Uber
            Bike | 0% Tax
            Fare: ₹71.52
            Cash
            Rating: 4.74
            Pickup: 7 min (0.6 km)
            Drop: 12 mins (5.6 km)
            Uber Confirm
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(text, confirmAvailable = true)

        assertEquals(71.52, details.fare ?: 0.0, 0.001)
        assertEquals(7152L, details.farePaise)
        assertEquals("Cash", details.paymentType)
        assertEquals(4.74, details.riderRating ?: 0.0, 0.001)
        assertEquals("7 min", details.pickupTime)
        assertEquals("0.6 km", details.pickupDistance)
        assertEquals("12 mins", details.dropTime)
        assertEquals("5.6 km", details.dropDistance)
        assertTrue(details.confirmAvailable)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun rejectsPartialOrderWithoutConfirm() {
        val text = "Uber\nFare: ₹71.52\nPickup: 7 min"
        assertTrue(!UberOrderDetectionEngine.isUberOrderText(text, false))
    }
}
