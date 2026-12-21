package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.PlatformSupportRegistry
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-21 research: card texts are SIMULATED from each app's own layout and
 * strings (public APKs read with aapt; Namma Yatri's open-source driver app).
 * No live offer has been seen for any of them. Driver rules: ₹150 / 2 km.
 */
class ResearchedPlatformsTest {
    private val minPaise = 15_000L
    private val maxKm = 2.0

    private fun eval(text: String, platform: RidePlatform) =
        OfferEvaluator.evaluate(text, platform, null, minPaise, maxKm, ocrSource = false)

    private fun label(platform: RidePlatform, text: String?, desc: String? = null) =
        OfferAdapters.forPlatform(platform).acceptLabel(text, desc, 24)

    // Namma Yatri 4.15.0 / Bharat Taxi 4.15.2 fragment_ride_request_item, in view order:
    // #fare (₹ + value), #per_km_fare (₹ + value), Decline (icon), #pickupDistance,
    // Route, source, #tripDistance, destination, "+" "10" (raise), "Accept".
    private val nyCard = "₹\n153\n₹\n12\nDecline\n0.8km\nRoute\nKoramangala 5th Block\n6.4km\nIndiranagar\n+\n10\nAccept\n"

    // Older overlay card (open-source OverlaySheetService sheet_view.xml).
    private val nyOldCard = "Pickup\n1.2 km \n•\n20 min\nRider Tip\n+₹20\nKoramangala\n12 km\nIndiranagar\n-\n10\n₹\n180\n+\n10\nRate: ₹15/km\nPickup ₹10\nDecline\nAccept Offer\n"

    @Test fun `new platforms exist with the packages read from their public APKs`() {
        assertEquals(RidePlatform.JUGNOO, RidePlatform.fromPackage("product.clicklabs.jugnoo.driver"))
        assertEquals(RidePlatform.REDTAXI, RidePlatform.fromPackage("com.ind.redtaxi.driverapp"))
        assertEquals(RidePlatform.BHARATTAXI, RidePlatform.fromPackage("in.mobility.bharattaxidriver"))
        // Rider apps are never driver sources.
        assertNull(RidePlatform.fromPackage("com.eaglefleet.redtaxi"))
        assertNull(RidePlatform.fromPackage("in.mobility.bharatTaxi"))
        for (key in listOf("jugnoo", "redtaxi", "bharattaxi")) {
            assertEquals(PlatformSupportRegistry.SupportLevel.DETECTION_AND_ACTION, PlatformSupportRegistry.entry(key)!!.level)
        }
    }

    @Test fun `Namma Yatri and Bharat Taxi read the fare, not the per-km rate, and pickup before trip`() {
        for (p in listOf(RidePlatform.NAMMAYATRI, RidePlatform.BHARATTAXI)) {
            val r = eval(nyCard, p)
            assertEquals(p.name, 15_300L, r.reading.farePaise)
            assertFalse(r.reading.ambiguous)
            assertEquals(0.8, r.pickup.distanceKm!!, 1e-9)
            assertEquals(Eligibility.ELIGIBLE, r.eligibility)
            assertTrue(OfferAdapters.forPlatform(p).detectOffer(nyCard, emptyList(), true))
        }
    }

    @Test fun `Namma Yatri older card reads fare and pickup too`() {
        val r = eval(nyOldCard, RidePlatform.NAMMAYATRI)
        assertEquals(18_000L, r.reading.farePaise)
        assertEquals(1.2, r.pickup.distanceKm!!, 1e-9)
        assertEquals(Eligibility.ELIGIBLE, r.eligibility)
    }

    @Test fun `Namma Yatri fails closed when the card shape differs`() {
        // Per-km not smaller than the fare, or three prices: ambiguous, never eligible.
        assertEquals(Eligibility.REJECTED, eval("₹\n15\n₹\n153\n0.8km\n6.4km\nAccept", RidePlatform.NAMMAYATRI).eligibility)
        assertEquals(Eligibility.REJECTED, eval("₹\n153\n₹\n12\n₹\n200\n0.8km\n6.4km\nAccept", RidePlatform.NAMMAYATRI).eligibility)
        // Only one unlabelled km value: pickup unknown, so never auto-accepted.
        val oneKm = eval("₹\n153\n₹\n12\n0.8km\nAccept", RidePlatform.NAMMAYATRI)
        assertNull(oneKm.pickup.distanceKm)
        // Pickup over the limit, and fare under the minimum.
        assertEquals(Eligibility.REJECTED, eval(nyCard.replace("0.8km", "2.6km"), RidePlatform.NAMMAYATRI).eligibility)
        assertEquals(Eligibility.IGNORED, eval(nyCard.replace("153", "120"), RidePlatform.NAMMAYATRI).eligibility)
    }

    @Test fun `Namma Yatri taps Accept, Accept Offer and Go-To in every shipped language, never +10 or a countdown`() {
        for (p in listOf(RidePlatform.NAMMAYATRI, RidePlatform.BHARATTAXI)) {
            for (ok in listOf("Accept", "Accept Offer", "Accept “Go To”", "சலுகையை ஏற்கவும்", "प्रस्ताव स्वीकार करें", "ఆఫర్ అంగీకరించు", "“गो-टू” स्वीकार करें")) {
                assertEquals("$p $ok", "CONFIRM", label(p, ok))
            }
            for (no in listOf("+", "10", "+ 10", "-", "Decline", "Accept Offer (3 )", "Accepted by another driver", "Rider Tip", "+₹20", "Route")) {
                assertNull("$p $no", label(p, no))
            }
            assertNull(label(p, null, "Decline"))
        }
    }

    @Test fun `inDrive taps only Accept for the passenger price, never Offer or a counter-bid`() {
        val p = RidePlatform.INDRIVE
        for (ok in listOf("Accept for ₹150", "Accept for 150", "₹150 के लिए स्वीकारें", "₹150-க்கு ஏற்றுக்கொள்ளவும்")) {
            assertEquals(ok, "CONFIRM", label(p, ok))
        }
        for (no in listOf("Offer ₹170", "Offer", "Offer your fare", "₹170 प्रस्ताव गर्नुहोस्", "ஆஃபர் ₹170", "ஆஃபர்", "Skip", "+₹10", "Raise")) {
            assertNull(no, label(p, no))
        }
        assertEquals(com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY, OfferAdapters.forPlatform(p).acceptModel)
    }

    private val jugnooCard = "Ride Request\nAuto\n1.2 Km away\nEstimated Fare: ₹180\nEstimated Distance: 6.5 Km\nCash\nAccept Request\nOffer your fare amount\n-\nReduce\nby 10%\n+\nIncrease\nby 10%\nCancel\n"

    @Test fun `Jugnoo reads the estimated fare and the away pickup`() {
        val r = eval(jugnooCard, RidePlatform.JUGNOO)
        assertEquals(18_000L, r.reading.farePaise)
        assertEquals(1.2, r.pickup.distanceKm!!, 1e-9)
        assertEquals(Eligibility.ELIGIBLE, r.eligibility)
        assertTrue(OfferAdapters.forPlatform(RidePlatform.JUGNOO).detectOffer(jugnooCard, emptyList(), true))
    }

    @Test fun `Jugnoo taps Accept Request, Accept Ride, Accept for, never Raise, Skip or the 10 percent buttons`() {
        val p = RidePlatform.JUGNOO
        for (ok in listOf("Accept Request", "Accept Ride", "Accept", "Accept for ₹180")) assertEquals(ok, "CONFIRM", label(p, ok))
        for (no in listOf("Raise", "Skip", "Cancel", "Increase\nby 10%", "Reduce\nby 10%", "+", "-", "Offer your fare amount", "Enter Raised Bid Value")) {
            assertNull(no, label(p, no))
        }
    }

    private val redCardEn = "Auto\nEstimated Ride Fare\n₹210\n₹14/km\n1.5 km away\n7.2 km\nAccept\nDecline\n"
    private val redCardTa = "ஆட்டோ\nமதிப்பிடப்பட்ட ரைடு கட்டணம்\n₹210\n₹14/கி.மீ\n1.5 கி.மீ தொலைவில்\n7.2 கி.மீ\nஏற்றுக்கொள்க\nநிராகரிக்கவும்\n"

    @Test fun `RedTaxi reads fare and pickup in English and Tamil, not the per-km rate`() {
        for (card in listOf(redCardEn, redCardTa)) {
            val r = eval(card, RidePlatform.REDTAXI)
            assertEquals(card, 21_000L, r.reading.farePaise)
            assertEquals(card, 1.5, r.pickup.distanceKm!!, 1e-9)
            assertEquals(card, Eligibility.ELIGIBLE, r.eligibility)
            assertTrue(OfferAdapters.forPlatform(RidePlatform.REDTAXI).detectOffer(card, emptyList(), true))
        }
    }

    @Test fun `RedTaxi taps Accept in English and Tamil only`() {
        val p = RidePlatform.REDTAXI
        assertEquals("CONFIRM", label(p, "Accept"))
        assertEquals("CONFIRM", label(p, "ஏற்றுக்கொள்க"))
        for (no in listOf("Decline", "நிராகரிக்கவும்", "Bid", "பிட்", "+₹10")) assertNull(no, label(p, no))
    }

    @Test fun `new platforms are off by default on both sides`() {
        assertEquals(
            setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA),
            com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore.DEFAULT_ENABLED_PLATFORMS,
        )
    }
}
