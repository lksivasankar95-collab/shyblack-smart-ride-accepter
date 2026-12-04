package com.shyblack.shyblack_smart_ride_accepter.ocr

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TextNormalizerTest {
    @Test
    fun longIdsDoNotSplitTheSameOffer() {
        val first = TextNormalizer.stableKey(
            "Uber Bike pickup 12 Main St drop 5 Park Ave order 1234567890 fare \u20B958",
        )
        val second = TextNormalizer.stableKey(
            "Uber Bike pickup 12 Main St drop 5 Park Ave order 9876543210 fare \u20B958",
        )

        assertEquals(first, second)
    }

    @Test
    fun phoneNumbersAreStabilised() {
        assertEquals(
            TextNormalizer.stableKey("Rider call 9876543210 pickup 12 Main St"),
            TextNormalizer.stableKey("Rider call 9123456789 pickup 12 Main St"),
        )
    }

    @Test
    fun otpCodesAreStabilised() {
        assertEquals(
            TextNormalizer.stableKey("OTP 1234 pickup 12 Main St"),
            TextNormalizer.stableKey("OTP 9876 pickup 12 Main St"),
        )
    }

    @Test
    fun differentRoutesStayDistinct() {
        assertNotEquals(
            TextNormalizer.stableKey("Uber Bike pickup 12 Main St drop 5 Park Ave"),
            TextNormalizer.stableKey("Uber Bike pickup 14 Main St drop 5 Park Ave"),
        )
    }

    @Test
    fun fingerprintStillSeparatesDistinctFares() {
        assertNotEquals(
            TextNormalizer.fingerprint(RidePlatform.UBER, 5800L, "Uber offer"),
            TextNormalizer.fingerprint(RidePlatform.UBER, 5900L, "Uber offer"),
        )
    }
}
