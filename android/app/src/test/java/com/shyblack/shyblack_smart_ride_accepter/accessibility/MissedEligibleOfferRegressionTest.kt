package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-20 driver report: a ₹600 offer with a 1 km pickup was not accepted
 * under rules "minimum ₹150, pickup ≤ 2 km". Each card below reproduced a
 * fail-closed miss in the production evaluator before the fix (SIMULATED
 * card text, UNIT test). Safety cases at the end prove nothing was loosened.
 */
class MissedEligibleOfferRegressionTest {
    private val minPaise = 15_000L
    private val maxKm = 2.0

    private fun eval(text: String, platform: RidePlatform = RidePlatform.RAPIDO, ocr: Boolean = false) =
        OfferEvaluator.evaluateText(text, platform, minPaise, maxKm, ocr)

    private fun assertEligible600(text: String, platform: RidePlatform = RidePlatform.RAPIDO) {
        for (ocr in listOf(false, true)) {
            val r = eval(text, platform, ocr)
            assertEquals("eligibility ocr=$ocr: $r", "eligible", r["eligibility"])
            assertEquals("fare ocr=$ocr: $r", 60_000L, r["farePaise"])
            assertEquals("pickup ocr=$ocr: $r", 1.0, r["pickupDistanceKm"] as Double, 0.001)
        }
    }

    // Cause 2: "/" after the pickup distance is an ETA separator, not a rate.
    @Test fun `pickup row with slash ETA keeps the pickup distance`() {
        assertEligible600("New ride request\nBike\n₹600\n1 km / 3 min\n8.2 km / 22 min\nAccept")
        assertEligible600("New ride request\nBike\n₹600\n1km/3min\n8.2km/22min\nAccept")
        assertEligible600("New ride request\n₹600\nPickup 1 km / 3 min\nDrop 8 km / 20 min\nAccept")
    }

    // Cause 3: Uber add-on line must not make the fare ambiguous or hide the card.
    @Test fun `uber add-on included line keeps fare and card`() {
        val text = "Bike\n₹600.00\n+₹40.00 included\n4 mins (1.0 km)\n25 mins (12 km)\nAccept"
        assertEligible600(text, RidePlatform.UBER)
        assertEquals(60_000L, UberOrderDetectionEngine.selectFare(text).farePaise)
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, actionAvailable = true))
        val tip = "Bike\n₹600.00\nTip ₹20.00\n4 mins (1.0 km)\n25 mins (12 km)\nAccept"
        assertEquals(60_000L, UberOrderDetectionEngine.selectFare(tip).farePaise)
    }

    // Cause 4: harmless words next to the fare.
    @Test fun `drop off tax and next-line bonus do not hide the fare`() {
        assertEligible600("New ride request\n₹600 Drop off\nPickup 1 km\nDrop 8 km\nAccept")
        assertEligible600("New ride request\n₹600 drop-off\nPickup 1 km\nDrop 8 km\nAccept")
        assertEligible600("New ride request\n₹600 incl. tax\nPickup 1 km\nDrop 8 km\nAccept")
        assertEligible600("Mini\n₹600\nBonus ₹50\n1 km · 4 mins\n19 km · 45 mins\nACCEPT", RidePlatform.OLA)
    }

    // Cause 5: tip / extra lines are add-ons, not competing fares.
    @Test fun `tip and extra lines are add-ons`() {
        assertEligible600("New ride request\n₹600\nTip ₹20\nPickup 1 km\nDrop 8 km\nAccept")
        assertEligible600("New ride request\n₹600\nExtra ₹15\nPickup 1 km\nDrop 8 km\nAccept")
        assertEligible600("New ride request\n₹600\n+ ₹30 incentive\nPickup 1 km\nDrop 8 km\nAccept")
    }

    // Cause 6: pickup in metres.
    @Test fun `pickup in metres is converted to km`() {
        for (pickup in listOf("1000 m", "1000m", "1000 mtrs", "1000 metres", "1,000 meters".replace(",", ""))) {
            assertEligible600("New ride request\n₹600\nPickup $pickup\nDrop 8 km\nAccept")
        }
        val near = eval("New ride request\n₹600\nPickup 950 m\nDrop 8 km\nAccept")
        assertEquals("eligible", near["eligibility"])
        assertEquals(0.95, near["pickupDistanceKm"] as Double, 0.001)
        val far = eval("New ride request\n₹600\nPickup 2500 m\nDrop 8 km\nAccept")
        assertEquals(2.5, far["pickupDistanceKm"] as Double, 0.001)
        assertEquals("rejected", far["eligibility"])
    }

    // ---- Safety: nothing became more permissive ----

    @Test fun `real per-km rates and speeds are still not pickup distances`() {
        assertNull(PickupDistancePolicy.fromText("Pickup Rs.13.01/km"))
        assertNull(PickupDistancePolicy.fromText("Pickup ₹13 per km"))
        assertNull(PickupDistancePolicy.fromText("Pickup speed 30 km/h"))
        assertNull(PickupDistancePolicy.parseKm("13.01 km / km"))
    }

    @Test fun `a bare small m (could be minutes) is never a distance`() {
        assertNull(PickupDistancePolicy.fromText("Pickup 4m"))
        val r = eval("New ride request\n₹600\nPickup 4m\nAccept")
        // No pickup distance: AutoAcceptPolicy's pickupWithinLimit is false (fail closed).
        assertNull(r["pickupDistanceKm"])
        assertFalse(r["pickupStatus"] == "KNOWN_DISTANCE")
    }

    @Test fun `an add-on alone is never the fare`() {
        assertNull(FareExtractor.extract("New ride request\nTip ₹20\nPickup 1 km\nDrop 8 km\nAccept", RidePlatform.RAPIDO).farePaise)
        assertNull(UberOrderDetectionEngine.selectFare("Bike\n+₹40.00 included\n4 mins (1.0 km)\nAccept").farePaise)
    }

    @Test fun `base fare below minimum stays below even with a tip`() {
        val r = eval("New ride request\n₹120\nTip ₹50\nPickup 1 km\nDrop 8 km\nAccept")
        assertEquals(12_000L, r["farePaise"])
        assertEquals("ignored", r["eligibility"])
    }

    @Test fun `promotional amounts on the fare line are still excluded`() {
        assertNull(FareExtractor.extract("New ride request\n₹100 off\nAccept", RidePlatform.RAPIDO).farePaise)
        assertNull(FareExtractor.extract("New ride request\n₹50 bonus\nAccept", RidePlatform.RAPIDO).farePaise)
        assertNull(FareExtractor.extract("New ride request\n₹20 cashback\nAccept", RidePlatform.RAPIDO).farePaise)
    }

    @Test fun `two unexplained amounts stay ambiguous`() {
        val r = eval("New ride request\n₹600\n₹450\nPickup 1 km\nDrop 8 km\nAccept")
        assertEquals("rejected", r["eligibility"])
        assertEquals(true, r["ambiguous"])
    }

    @Test fun `pickup over the limit is still rejected`() {
        val r = eval("New ride request\n₹600\n3 km / 9 min\n8.2 km / 22 min\nAccept")
        assertEquals(3.0, r["pickupDistanceKm"] as Double, 0.001)
        assertEquals("rejected", r["eligibility"])
    }
}
