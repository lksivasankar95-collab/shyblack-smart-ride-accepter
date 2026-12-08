package com.shyblack.shyblack_smart_ride_accepter.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FareExtractorTest {
    private val minimumFare = 50.0

    @Test
    fun `fare below minimum is ignored`() {
        val text = "NEW RIDE REQUEST\n\u20B9 35\nTOTAL FARE\nACCEPT RIDE"
        val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)

        assertEquals(35.0, reading.fare!!, 0.001)
        assertEquals(
            Eligibility.IGNORED,
            FareExtractor.decide(reading.fare, reading.confidence, minimumFare, reading.ambiguous),
        )
        assertEquals(
            Eligibility.IGNORED,
            FareExtractor.decide(49.99, 0.93, minimumFare),
        )
    }

    @Test
    fun `fare exactly equal to minimum is eligible`() {
        val text = "RIDE REQUEST\nFare \u20B9 50\nACCEPT"
        val reading = FareExtractor.extract(text, RidePlatform.OLA)

        assertEquals(50.0, reading.fare!!, 0.001)
        assertEquals(
            Eligibility.ELIGIBLE,
            FareExtractor.decide(reading.fare, reading.confidence, minimumFare, reading.ambiguous),
        )
        assertEquals(
            Eligibility.ELIGIBLE,
            FareExtractor.decide(50.00, 0.93, minimumFare),
        )
    }

    @Test
    fun `fare above minimum is eligible`() {
        val text = "TRIP OFFER\nYou earn \u20B9 120\nACCEPT TRIP"
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertEquals(120.0, reading.fare!!, 0.001)
        assertEquals(
            Eligibility.ELIGIBLE,
            FareExtractor.decide(reading.fare, reading.confidence, minimumFare, reading.ambiguous),
        )
        assertEquals(
            Eligibility.ELIGIBLE,
            FareExtractor.decide(50.50, 0.93, minimumFare),
        )
    }

    @Test
    fun `supports rs and inr prefixes and grouped amounts`() {
        assertEquals(58.0, FareExtractor.extract("Fare Rs. 58", RidePlatform.OLA).fare!!, 0.001)
        assertEquals(42.0, FareExtractor.extract("Fare INR 42", RidePlatform.OLA).fare!!, 0.001)
        assertEquals(
            1250.50,
            FareExtractor.extract("Fare Rs 1,250.50", RidePlatform.OLA).fare!!,
            0.001,
        )
    }

    @Test
    fun `decimal fare is parsed`() {
        val text = "TRIP OFFER\n\u20B9 75.50\nYOU EARN\nACCEPT TRIP"
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertEquals(75.50, reading.fare!!, 0.001)
    }

    @Test
    fun `Tamil offer and rupee text are parsed`() {
        val text = "புதிய சவாரி\nமொத்த கட்டணம் ரூ.58\nஏற்றுக்கொள்"
        val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)

        assertEquals(58.0, reading.fare!!, 0.001)
        assertTrue(FareExtractor.looksLikeOffer(text, RidePlatform.RAPIDO))
    }

    @Test
    fun `Tamil currency after amount is parsed`() {
        val reading = FareExtractor.extract(
            "பயணக் கட்டணம் 75.50 ரூபாய்",
            RidePlatform.OLA,
        )

        assertEquals(75.5, reading.fare!!, 0.001)
    }

    @Test
    fun `missing fare is rejected`() {
        val text = "TRIP OFFER\nFare unavailable\nACCEPT TRIP"
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertNull(reading.fare)
        assertEquals(
            Eligibility.REJECTED,
            FareExtractor.decide(reading.fare, reading.confidence, minimumFare),
        )
    }

    @Test
    fun `invalid fare value is rejected`() {
        assertEquals(Eligibility.REJECTED, FareExtractor.decide(0.0, 0.9, minimumFare))
        assertEquals(Eligibility.REJECTED, FareExtractor.decide(-20.0, 0.9, minimumFare))
    }

    @Test
    fun `low confidence reading is rejected`() {
        assertEquals(Eligibility.REJECTED, FareExtractor.decide(80.0, 0.3, minimumFare))
    }

    @Test
    fun `promotional amount is not selected as fare`() {
        val text = "\u20B9 50 off your next ride. Total fare \u20B9 75. Accept trip."
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertEquals(75.0, reading.fare!!, 0.001)
    }

    @Test
    fun `negative keywords disqualify cashback and wallet amounts`() {
        assertNull(
            FareExtractor.extract(
                "\u20B9 60 cashback on this trip. Accept ride.",
                RidePlatform.RAPIDO,
            ).fare,
        )
        assertNull(
            FareExtractor.extract(
                "Wallet balance \u20B9 200. Accept ride.",
                RidePlatform.RAPIDO,
            ).fare,
        )
        assertEquals(
            80.0,
            FareExtractor.extract(
                "\u20B9 50 coupon. Total fare \u20B9 80. Accept trip.",
                RidePlatform.UBER,
            ).fare!!,
            0.001,
        )
    }

    @Test
    fun `total fare is preferred over driver earnings`() {
        val text = "Total fare \u20B9 58. You earn \u20B9 50. Accept trip."
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertEquals(58.0, reading.fare!!, 0.001)
        assertFalse(reading.ambiguous)
    }

    @Test
    fun `conflicting primary fares fail closed`() {
        val text = "Total fare \u20B9 58. Trip fare \u20B9 60. Accept trip."
        val reading = FareExtractor.extract(text, RidePlatform.UBER)

        assertNull(reading.fare)
        assertTrue(reading.ambiguous)
        assertEquals(
            Eligibility.REJECTED,
            FareExtractor.decide(reading.fare, reading.confidence, minimumFare, reading.ambiguous),
        )
    }

    @Test
    fun `per-kilometre rate is not treated as total fare`() {
        val text = "NEW RIDE REQUEST. \u20B9 15/km. ACCEPT RIDE."
        val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)

        assertNull(reading.fare)
    }

    @Test
    fun `pickup charge is not treated as total fare`() {
        val text = "NEW RIDE REQUEST. Pickup charge \u20B9 20. Total fare \u20B9 74. ACCEPT RIDE."
        val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)

        assertEquals(74.0, reading.fare!!, 0.001)
    }

    @Test
    fun `offer screen detection requires strong evidence`() {
        assertTrue(
            FareExtractor.looksLikeOffer(
                "New ride request. Total fare \u20B9 58. Accept ride.",
                RidePlatform.RAPIDO,
            ),
        )
        assertFalse(FareExtractor.looksLikeOffer("Settings. Profile. Help.", RidePlatform.RAPIDO))
        assertTrue(
            FareExtractor.looksLikeOffer(
                "Trip offer. You earn \u20B9 75. Accept trip.",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            FareExtractor.looksLikeOffer(
                "You are online. Today earnings \u20B9 500. Profile.",
                RidePlatform.UBER,
            ),
        )
        assertTrue(
            FareExtractor.looksLikeOffer(
                "Ride request. Fare \u20B9 42. Accept.",
                RidePlatform.OLA,
            ),
        )
    }

    @Test
    fun `expired offer screens are rejected`() {
        assertFalse(
            FareExtractor.looksLikeOffer(
                "Ride request expired. No longer available. \u20B9 58.",
                RidePlatform.RAPIDO,
            ),
        )
        assertTrue(
            FareExtractor.hasExpiredSignal("Request expired. Please try again."),
        )
    }

    @Test
    fun `currency and accept fallback is an offer`() {
        assertTrue(
            FareExtractor.looksLikeOffer(
                "\u20B9 80\nAccept",
                RidePlatform.RAPIDO,
            ),
        )
    }

    @Test
    fun `decimal fares keep exact paise`() {
        val reading = FareExtractor.extract(
            "Total fare \u20B9 80.01. Accept ride.",
            RidePlatform.UBER,
        )

        assertEquals(8001L, reading.farePaise)
        assertEquals(Eligibility.IGNORED, FareExtractor.decide(7999L, 0.93, 8000L))
        assertEquals(Eligibility.ELIGIBLE, FareExtractor.decide(8000L, 0.93, 8000L))
        assertEquals(Eligibility.ELIGIBLE, FareExtractor.decide(8001L, 0.93, 8000L))
    }

    @Test
    fun `mandatory paise matrix for configured minimums`() {
        for (minimum in listOf(30L, 50L, 80L, 100L)) {
            val minimumPaise = minimum * 100L
            assertEquals(
                Eligibility.IGNORED,
                FareExtractor.decide(minimumPaise - 1L, 0.95, minimumPaise),
            )
            assertEquals(
                Eligibility.ELIGIBLE,
                FareExtractor.decide(minimumPaise, 0.95, minimumPaise),
            )
            assertEquals(
                Eligibility.ELIGIBLE,
                FareExtractor.decide(minimumPaise + 1L, 0.95, minimumPaise),
            )
        }
    }

    @Test
    fun `platform identification maps known packages`() {
        assertEquals(RidePlatform.RAPIDO, RidePlatform.fromPackage("com.rapido.captain"))
        assertEquals(RidePlatform.RAPIDO, RidePlatform.fromPackage("com.rapido.rider"))
        assertEquals(RidePlatform.UBER, RidePlatform.fromPackage("com.ubercab.driver"))
        assertEquals(RidePlatform.OLA, RidePlatform.fromPackage("com.olacabs.oladriver"))
        assertNull(RidePlatform.fromPackage("com.example.notarideapp"))
    }

    @Test
    fun `passenger apps are never driver platforms`() {
        assertNull(RidePlatform.fromPackage("com.rapido.passenger"))
        assertNull(RidePlatform.fromPackage("com.olacabs.customer"))
        assertNull(RidePlatform.fromPackage("com.android.systemui"))
    }

    @Test
    fun `spaced rupee glyph is recovered in generic extraction`() {
        val reading = FareExtractor.extract(
            "New ride request. Total fare 7 58. Accept ride.",
            RidePlatform.RAPIDO,
        )

        assertEquals(58.0, reading.fare!!, 0.001)
        assertEquals(5800L, reading.farePaise)
    }

    @Test
    fun `marked fare is never stripped`() {
        val reading = FareExtractor.extract(
            "Total fare \u20B9 750. Accept ride.",
            RidePlatform.RAPIDO,
        )

        assertEquals(750.0, reading.fare!!, 0.001)
        assertEquals(75000L, reading.farePaise)
    }

    @Test
    fun `uncorroborated glued glyph fails closed`() {
        val reading = FareExtractor.extract(
            "New ride request. Total fare 750. Accept ride.",
            RidePlatform.RAPIDO,
        )

        assertNull(reading.fare)
    }
}
