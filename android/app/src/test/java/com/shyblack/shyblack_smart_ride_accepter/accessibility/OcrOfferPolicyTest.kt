package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrOfferPolicyTest {
    private val genuineUber = """
        Uber
        Parcel
        Rs. 58.81
        Cash
        Pickup 3 min (0.4 km)
        Drop 18 mins (8.1 km)
        Match
    """.trimIndent()

    @Test
    fun removesShyBlackPanelLines() {
        val text = """
            SHYBLACK
            RUNNING
            Rs. 30 MIN
            $genuineUber
        """.trimIndent()

        val clean = OcrOfferPolicy.sanitize(text)

        assertFalse(clean.lowercase().contains("shyblack"))
        assertFalse(clean.lowercase().contains("running"))
        assertFalse(clean.contains("Rs. 30"))
        assertTrue(clean.contains("58.81"))
        assertTrue(clean.contains("Match"))
    }

    @Test
    fun removesSplitMinimumPanelLines() {
        val text = """
            SHYBLACK
            Rs. 30
            MIN
            $genuineUber
        """.trimIndent()

        val clean = OcrOfferPolicy.sanitize(text)

        assertFalse(clean.contains("Rs. 30"))
        assertTrue(clean.contains("58.81"))
    }

    @Test
    fun minimumPanelAloneIsNotAGenuineOffer() {
        val clean = OcrOfferPolicy.sanitize("SHYBLACK\nRUNNING\nRs. 30 MIN")
        assertEquals("", clean)
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate(clean))
    }

    @Test
    fun genuineUberCardIsAcceptedAfterSanitize() {
        val text = "SHYBLACK\nRUNNING\nRs. 30 MIN\n$genuineUber"
        assertTrue(OcrOfferPolicy.isGenuineCandidate(text, RidePlatform.UBER))
        assertEquals("MATCH", OcrOfferPolicy.actionLabel(text))
    }

    @Test
    fun cardWithoutActionIsRejected() {
        val text = """
            Uber
            Bike
            Rs. 82.25
            Pickup 5 min (1.2 km)
            Drop 15 mins (7.4 km)
        """.trimIndent()

        assertFalse(OcrOfferPolicy.hasAction(text))
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate(text))
    }

    @Test
    fun bareAcceptCountsAsAction() {
        assertTrue(OcrOfferPolicy.hasAction("Accept"))
        assertEquals("CONFIRM", OcrOfferPolicy.actionLabel("Accept"))
    }

    @Test
    fun confirmAndMatchBothCount() {
        assertTrue(OcrOfferPolicy.hasAction("Confirm"))
        assertTrue(OcrOfferPolicy.hasAction("Match"))
        assertEquals("MATCH", OcrOfferPolicy.actionLabel("Match"))
        assertEquals("CONFIRM", OcrOfferPolicy.actionLabel("Confirm"))
    }

    @Test
    fun keepsPerKmAndExtraAmountsOutOfFare() {
        val text = """
            Uber
            Bike
            Rs. 82.66
            Rs. 14.76/km
            Pickup 6 min (1.4 km)
            Drop 14 mins (6.2 km)
            Rs. 10 extra
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)

        assertEquals(8266L, selection.farePaise)
        assertFalse(selection.ambiguous)
    }

    @Test
    fun minimumAmountDoesNotWinOverRealFare() {
        val text = """
            Rs. 30 MIN
            Uber
            Bike
            Rs. 36.00
            Pickup 4 min (0.8 km)
            Drop 10 mins (4.1 km)
            Match
        """.trimIndent()

        val selection = UberOrderDetectionEngine.selectFare(text)

        assertEquals(3600L, selection.farePaise)
    }
}
