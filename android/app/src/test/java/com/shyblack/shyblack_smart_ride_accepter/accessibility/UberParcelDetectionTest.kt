package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parcel / non-"Saver" offers were dropped when the category badge word was not
 * OCR-read (REAL DEVICE 2026-12-13, e.g. the stable ₹122.12 card logged
 * uber-ocr-no-offer for 20 s). Detection now also accepts the category-
 * independent route shape: two "N min (N km)" legs with a fare and a button.
 * UNIT; card texts rebuilt with neutral placeholder addresses, no category word.
 */
class UberParcelDetectionTest {
    private fun card(vararg lines: String) = lines.joinToString("\n")

    // ₹122.12 card, no "Parcel"/"Saver"/"uber" word, no literal pickup/drop.
    private val noBadgeCard = card(
        "122.12", "Cash payment", "5.00",
        "<1 min (0 km)", "12 First St, North Area, Chennai, 600129",
        "19 mins (10.3 km)", "Second Rd, South Area, Chennai, 600016",
        "Match",
    )

    @Test
    fun offerWithTwoRouteLegsIsDetectedWithoutACategoryWord() {
        assertTrue(UberOrderDetectionEngine.hasOfferRouteShape(noBadgeCard))
        assertTrue(UberOrderDetectionEngine.isUberOrderText(noBadgeCard, actionAvailable = true))
        assertTrue(OcrOfferPolicy.isGenuineCandidate(noBadgeCard, RidePlatform.UBER))
        val eval = OfferEvaluator.evaluate(
            noBadgeCard, RidePlatform.UBER,
            UberOrderDetectionEngine.extract(noBadgeCard, true, "Match", true),
            5200L, 2.8, true,
        )
        assertEquals(12212L, eval.reading.farePaise)
    }

    @Test
    fun ocrMisreadLegsStillCountAsRouteShape() {
        // 'l'/'I'->1, 'O'->0 inside the leg tokens.
        val misread = card(
            "88.06", "Cash payment", "5.00",
            "7 min (l.3 km)", "A St, Area, Chennai, 600001",
            "1O mins (3.l km)", "B Rd, Area, Chennai, 600002",
            "Match",
        )
        assertTrue(UberOrderDetectionEngine.hasOfferRouteShape(misread))
        assertTrue(OcrOfferPolicy.isGenuineCandidate(misread, RidePlatform.UBER))
    }

    @Test
    fun aSingleLegWithoutACategoryIsNotAnOffer() {
        // One leg only: not the two-leg offer shape, no category/signal → rejected.
        val oneLeg = card(
            "63.51", "Cash payment", "5.00",
            "7 min (1.3 km)", "A St, Area, Chennai, 600001",
            "Match",
        )
        assertFalse(UberOrderDetectionEngine.hasOfferRouteShape(oneLeg))
        assertFalse(OcrOfferPolicy.isGenuineCandidate(oneLeg, RidePlatform.UBER))
    }

    @Test
    fun routeShapeWithoutAFareIsStillNotAnOffer() {
        // Fail-closed stays: no readable fare means no offer even with two legs.
        val noFare = card(
            "Cash payment", "5.00",
            "7 min (1.3 km)", "A St, Area, Chennai, 600001",
            "21 mins (10.5 km)", "B Rd, Area, Chennai, 600002",
            "Match",
        )
        assertFalse(UberOrderDetectionEngine.isUberOrderText(noFare, actionAvailable = true))
        assertFalse(OcrOfferPolicy.isGenuineCandidate(noFare, RidePlatform.UBER))
    }

    @Test
    fun explicitParcelBadgeStillDetects() {
        val parcel = card(
            "Parcel", "63.51", "Cash payment", "5.00",
            "13 min (3.7 km)", "A St, Area, Chennai, 600001",
            "10 mins (3.8 km)", "B Rd, Area, Chennai, 600002",
            "Match",
        )
        assertTrue(OcrOfferPolicy.isGenuineCandidate(parcel, RidePlatform.UBER))
    }
}
