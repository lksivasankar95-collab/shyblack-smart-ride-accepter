package com.shyblack.shyblack_smart_ride_accepter.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferIdentityTest {
    @Test
    fun sameBusinessFieldsProduceSameIdentity() {
        val first = OfferIdentity.create(
            platform = "uber",
            farePaise = 3_600L,
            category = "Bike",
            paymentType = "Cash",
            pickupAddress = "12 Main St",
            dropAddress = "5 Park Ave",
            earningPerKm = "₹51.43/km",
            actionLabel = "MATCH",
        )
        val second = OfferIdentity.create(
            platform = "UBER",
            farePaise = 3_600L,
            category = " bike ",
            paymentType = "CASH",
            pickupAddress = "12  MAIN st.",
            dropAddress = "5 park  ave",
            earningPerKm = "Rs 51.43 / KM",
            actionLabel = "match",
        )
        assertEquals(first, second)
    }

    @Test
    fun differentRouteProducesDifferentIdentity() {
        val first = OfferIdentity.create(
            platform = "uber",
            farePaise = 3_600L,
            category = "Bike",
            paymentType = "Cash",
            pickupAddress = "12 Main St",
            dropAddress = "5 Park Ave",
        )
        val second = OfferIdentity.create(
            platform = "uber",
            farePaise = 3_600L,
            category = "Bike",
            paymentType = "Cash",
            pickupAddress = "14 Main St",
            dropAddress = "5 Park Ave",
        )
        assertNotEquals(first, second)
    }

    @Test
    fun fareAloneDoesNotFormIdentity() {
        assertTrue(
            OfferIdentity.create(
                platform = "uber",
                farePaise = 3_600L,
            ).isBlank(),
        )
    }

    @Test
    fun sameFareCategoryAndPaymentCollapseWithoutRoute() {
        val first = OfferIdentity.create(
            platform = "uber",
            farePaise = 3_600L,
            category = "Bike",
            paymentType = "Cash",
            actionLabel = "MATCH",
        )
        val second = OfferIdentity.create(
            platform = "uber",
            farePaise = 3_600L,
            category = "Bike",
            paymentType = "Cash",
            actionLabel = "MATCH",
        )
        assertEquals(first, second)
    }
}
