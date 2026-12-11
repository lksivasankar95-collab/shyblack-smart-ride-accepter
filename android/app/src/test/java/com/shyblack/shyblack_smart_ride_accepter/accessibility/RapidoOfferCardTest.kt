package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layout of the genuine Rapido overlay card seen live 2026-12-11 22:03 (addresses shortened). */
class RapidoOfferCardTest {
    private val card = "Auto Xtra duty\n₹50 + ₹25\n1.4 km\nArea One - Main Rd\n" +
        "0.8 km\nArea Two - Cross St\nAccept"

    private fun eval(text: String, platform: RidePlatform = RidePlatform.RAPIDO, minPaise: Long = 3000, maxKm: Double = 5.0) =
        OfferEvaluator.evaluate(text, platform, null, minPaise, maxKm, ocrSource = false)

    @Test
    fun liveCardIsEligibleWithBaseFareAndFirstRowPickup() {
        val e = eval(card)
        assertEquals(5000L, e.reading.farePaise)
        assertEquals(1.4, e.pickup.distanceKm!!, 1e-9)
        assertEquals(Eligibility.ELIGIBLE, e.eligibility)
    }

    @Test
    fun bonusNeverLiftsBaseFareOverMinimum() {
        // ₹50 base < ₹60 minimum even though ₹50 + ₹25 = ₹75.
        assertEquals(Eligibility.IGNORED, eval(card, minPaise = 6000).eligibility)
    }

    @Test
    fun pickupRowBeyondLimitRejects() {
        assertEquals(Eligibility.REJECTED, eval(card, maxKm = 1.0).eligibility)
    }

    @Test
    fun singleUnlabelledDistanceStaysUnknown() {
        val e = eval("₹50\n1.4 km\nArea One\nAccept")
        assertNull(e.pickup.distanceKm)
        assertTrue(e.pickup.status != PickupDistanceStatus.KNOWN_DISTANCE)
    }

    @Test
    fun olaUnlabelledPairStillFailsClosed() {
        assertNull(eval(card.replace("Auto Xtra duty", "Ride"), RidePlatform.OLA).pickup.distanceKm)
    }

    @Test
    fun separateAmountsWithoutPlusAreStillAmbiguous() {
        val r = FareExtractor.extract("₹50\n₹75\n1.4 km\n0.8 km\nAccept", RidePlatform.RAPIDO, false)
        assertNull(r.farePaise)
        assertTrue(r.ambiguous)
    }

    @Test
    fun unreadableFareWithTargetRequestsOneOcrRead() {
        assertTrue(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.REJECTED, true, null, false, fareUnreadable = true))
        assertFalse(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.REJECTED, false, null, false, fareUnreadable = true))
        assertFalse(OcrAssistPolicy.needsAssist(false, false, true, Eligibility.REJECTED, true, null, false, fareUnreadable = true))
        assertFalse(OcrAssistPolicy.needsAssist(true, true, true, Eligibility.REJECTED, true, null, false, fareUnreadable = true))
        assertFalse(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.REJECTED, true, null, true, fareUnreadable = true))
        assertFalse(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.REJECTED, true, null, false))
    }
}
