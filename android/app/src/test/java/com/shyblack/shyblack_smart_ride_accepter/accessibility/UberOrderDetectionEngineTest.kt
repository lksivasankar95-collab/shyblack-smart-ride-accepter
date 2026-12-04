package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun extractsBikeMatchPattern() {
        val text = """
            Uber
            Bike
            Fare ₹82.25
            Cash
            Rating 4.91
            Pickup 5 min (1.2 km)
            Drop 15 mins (7.4 km)
            Match
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(
            text,
            confirmAvailable = true,
            actionLabel = "MATCH",
        )

        assertEquals("Bike", details.category)
        assertEquals("MATCH", details.actionLabel)
        assertEquals(82.25, details.fare ?: 0.0, 0.001)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun extractsParcelMatchPattern() {
        val text = """
            Uber
            Parcel
            Fare ₹125.00
            Cash
            Pickup 3 min (0.4 km)
            Drop 18 mins (8.1 km)
            Premium ₹20
            Match
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(
            text,
            confirmAvailable = true,
            actionLabel = "MATCH",
        )

        assertEquals("Parcel", details.category)
        assertEquals("MATCH", details.actionLabel)
        assertEquals("₹20", details.premiumAmount)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun picksTotalFareNotPerKmOrExtra() {
        val text = """
            Uber
            Bike | 0% Tax
            ₹82.66
            ₹14.76/km
            Cash
            Rating: 4.91
            Pickup: 6 min (1.4 km)
            Drop: 14 mins (6.2 km)
            ₹10 extra
            Match
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(
            text,
            confirmAvailable = true,
            actionLabel = "MATCH",
        )

        assertEquals(82.66, details.fare ?: 0.0, 0.001)
        assertEquals(8266L, details.farePaise)
        assertTrue(details.earningPerKm?.contains("14.76") == true)
        assertEquals("₹10", details.premiumAmount)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun ignoresPerKmWhenNoTotalFareIsVisible() {
        val text = """
            Uber
            Bike
            ₹14.76/km
            ₹10 extra
            Pickup: 6 min
            Drop: 14 mins
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)
        assertEquals(null, selection.farePaise)
        assertTrue(!UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun reportsAmbiguousWhenTwoTotalsConflict() {
        val text = """
            Uber
            Bike
            Fare ₹82.66
            Fare ₹46.00
            Pickup: 6 min
            Drop: 14 mins
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)
        assertTrue(selection.ambiguous)
        assertEquals(null, selection.farePaise)
    }

    @Test
    fun unknownFareIsNeverEligible() {
        val reading = UberOrderDetectionEngine.toFareReading(
            "Uber\nBike\nPickup: 6 min\nDrop: 14 mins\nMatch",
        )
        assertEquals(null, reading.fare)
        assertEquals(null, reading.farePaise)
    }

    @Test
    fun recoversFareWhenRupeeGlyphIsMisread() {
        val text = """
            Parcel
            7 116.93
            Cash
            Rating: 4.77
            Pickup: 21 min (4.2 km)
            Drop: 29 mins (10.2 km)
            7 8.00 Premium
            Match
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(
            text,
            confirmAvailable = true,
            actionLabel = "MATCH",
        )

        assertEquals(116.93, details.fare ?: 0.0, 0.001)
        assertEquals(11693L, details.farePaise)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
    }

    @Test
    fun recoversGluedRupeeGlyphUsingPerKmEstimate() {
        val text = """
            uber
            Bike | 0% Tax
            761.91
            15.48/km est.
            Cash payment
            Rating: 4.73
            Includes 10 extra
            Pickup: 11 min (2.1 km)
            Drop: 9 mins (4.0 km)
            Match
        """.trimIndent()

        val details = UberOrderDetectionEngine.extract(
            text,
            confirmAvailable = true,
            actionLabel = "MATCH",
        )

        assertEquals(61.91, details.fare ?: 0.0, 0.001)
        assertEquals(6191L, details.farePaise)
    }

    @Test
    fun recoversGluedIntegerRupeeGlyphUsingPerKmEstimate() {
        val text = """
            uber
            Bike | 0% Tax
            750
            14.76/km
            Cash
            Pickup: 6 min (1.4 km)
            Drop: 12 mins (3.4 km)
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)

        assertEquals(5000L, selection.farePaise)
        assertEquals(50.0, selection.farePaise!! / 100.0, 0.001)
    }

    @Test
    fun keepsMarkedSevenHundredFiftyFare() {
        val text = """
            Uber
            Bike
            Fare ₹750
            Pickup: 6 min (1.4 km)
            Drop: 12 mins (3.4 km)
            Match
        """.trimIndent()

        assertEquals(75000L, UberOrderDetectionEngine.selectFare(text).farePaise)
    }

    @Test
    fun keepsMarkedSevenSixtyOneNinetyOneFare() {
        val text = """
            Uber
            Bike
            Fare ₹761.91
            Pickup: 11 min (2.1 km)
            Drop: 9 mins (4.0 km)
            Match
        """.trimIndent()

        assertEquals(76191L, UberOrderDetectionEngine.selectFare(text).farePaise)
    }

    @Test
    fun preservesDecimalFareThatDoesNotNeedRecovery() {
        val text = """
            Uber
            Bike
            ₹129.59
            Pickup: 7 min
            Drop: 12 mins
            Match
        """.trimIndent()

        assertEquals(12959L, UberOrderDetectionEngine.selectFare(text).farePaise)
    }

    @Test
    fun dropsUncorroboratedGluedAmount() {
        val text = """
            uber
            Bike
            750
            Cash
            Pickup: 6 min
            Drop: 14 mins
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)
        assertNull(selection.farePaise)
        assertTrue(!UberOrderDetectionEngine.isUberOrderText(text, true))
    }
}
