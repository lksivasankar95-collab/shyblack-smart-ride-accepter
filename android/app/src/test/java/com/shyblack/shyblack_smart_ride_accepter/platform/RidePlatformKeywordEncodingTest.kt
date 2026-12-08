package com.shyblack.shyblack_smart_ride_accepter.platform

import com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionLabelPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the verified Indic keyword code points.
 *
 * The source files are UTF-8; some Windows consoles render Tamil as mojibake,
 * which previously looked like corruption. This test compares the compiled
 * keywords against explicit code points so a real encoding regression (byte
 * damage, re-save as Latin-1, replacement characters) fails the build.
 */
class RidePlatformKeywordEncodingTest {
    // புதிய சவாரி
    private val newRide = "\u0BAA\u0BC1\u0BA4\u0BBF\u0BAF \u0B9A\u0BB5\u0BBE\u0BB0\u0BBF"
    // சவாரி கோரிக்கை
    private val rideRequest =
        "\u0B9A\u0BB5\u0BBE\u0BB0\u0BBF \u0B95\u0BCB\u0BB0\u0BBF\u0B95\u0BCD\u0B95\u0BC8"
    // புதிய பயணம்
    private val newTrip =
        "\u0BAA\u0BC1\u0BA4\u0BBF\u0BAF \u0BAA\u0BAF\u0BA3\u0BAE\u0BCD"
    // பயண கோரிக்கை
    private val tripRequest =
        "\u0BAA\u0BAF\u0BA3 \u0B95\u0BCB\u0BB0\u0BBF\u0B95\u0BCD\u0B95\u0BC8"
    // ஏற்றுக்கொள்
    private val tamilAccept =
        "\u0B8F\u0BB1\u0BCD\u0BB1\u0BC1\u0B95\u0BCD\u0B95\u0BCA\u0BB3\u0BCD"
    // வேண்டாம்
    private val decline =
        "\u0BB5\u0BC7\u0BA3\u0BCD\u0B9F\u0BBE\u0BAE\u0BCD"
    // தவிர்
    private val skip = "\u0BA4\u0BB5\u0BBF\u0BB0\u0BCD"
    // மொத்த கட்டணம்
    private val totalFare =
        "\u0BAE\u0BCA\u0BA4\u0BCD\u0BA4 \u0B95\u0B9F\u0BCD\u0B9F\u0BA3\u0BAE\u0BCD"
    // பயணக் கட்டணம்
    private val tripFare =
        "\u0BAA\u0BAF\u0BA3\u0B95\u0BCD \u0B95\u0B9F\u0BCD\u0B9F\u0BA3\u0BAE\u0BCD"
    // கட்டணம்
    private val fare = "\u0B95\u0B9F\u0BCD\u0B9F\u0BA3\u0BAE\u0BCD"
    // நீங்கள் சம்பாதிப்பது
    private val youEarn =
        "\u0BA8\u0BC0\u0B99\u0BCD\u0B95\u0BB3\u0BCD " +
            "\u0B9A\u0BAE\u0BCD\u0BAA\u0BBE\u0BA4\u0BBF\u0BAA\u0BCD\u0BAA\u0BA4\u0BC1"
    // வருமானம்
    private val earnings =
        "\u0BB5\u0BB0\u0BC1\u0BAE\u0BBE\u0BA9\u0BAE\u0BCD"

    @Test
    fun `rapido keeps the verified tamil offer keywords`() {
        assertTrue(RidePlatform.RAPIDO.strongOfferKeywords.contains(newRide))
        assertTrue(RidePlatform.RAPIDO.strongOfferKeywords.contains(rideRequest))
        assertTrue(RidePlatform.RAPIDO.strongOfferKeywords.contains(newTrip))
        assertTrue(RidePlatform.RAPIDO.strongOfferKeywords.contains(tripRequest))
    }

    @Test
    fun `rapido keeps the verified tamil control and fare keywords`() {
        assertTrue(RidePlatform.RAPIDO.indicatorKeywords.contains(tamilAccept))
        assertTrue(RidePlatform.RAPIDO.indicatorKeywords.contains(decline))
        assertTrue(RidePlatform.RAPIDO.indicatorKeywords.contains(skip))
        assertTrue(RidePlatform.RAPIDO.fareKeywords.contains(totalFare))
        assertTrue(RidePlatform.RAPIDO.fareKeywords.contains(tripFare))
        assertTrue(RidePlatform.RAPIDO.fareKeywords.contains(fare))
        assertTrue(RidePlatform.RAPIDO.fareKeywords.contains(youEarn))
        assertTrue(RidePlatform.RAPIDO.fareKeywords.contains(earnings))
    }

    @Test
    fun `accept keyword is shared with the action label policy`() {
        assertEquals(tamilAccept, ActionLabelPolicy.TAMIL_ACCEPT)
    }

    @Test
    fun `no platform keyword contains replacement or mojibake characters`() {
        val forbidden = listOf('\uFFFD', '\u00EF', '\u00BF', '\u00BD', '\u00C3', '\u00C2')
        for (platform in RidePlatform.entries) {
            val keywords = platform.strongOfferKeywords +
                platform.indicatorKeywords +
                platform.fareKeywords
            for (keyword in keywords) {
                assertFalse(
                    "$platform contains U+FFFD: $keyword",
                    keyword.contains('\uFFFD'),
                )
                for (bad in forbidden) {
                    assertFalse(
                        "$platform contains mojibake U+%04X: $keyword".format(bad.code),
                        keyword.contains(bad),
                    )
                }
            }
        }
    }
}
