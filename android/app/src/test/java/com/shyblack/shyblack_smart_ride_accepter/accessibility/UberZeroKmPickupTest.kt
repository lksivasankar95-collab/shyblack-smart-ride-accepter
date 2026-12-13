package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U6. REAL DEVICE 10:54:07: Uber ₹126.11, "<1 min (0 km)", Match button,
 * pickup EXTRACTION_FAILED so the Match tap was (correctly) withheld.
 * UNIT; card text rebuilt with neutral placeholder addresses.
 */
class UberZeroKmPickupTest {
    private fun card(pickupRow: String) = listOf(
        "Saver | 0% Tax", "₹126.11", "Cash payment", "5.00", pickupRow,
        "12 First St, Northarea, Chennai, 600001", "21 mins (10.5 km)",
        "Second Main Rd, Southarea, Chennai, 600002", "Match",
    ).joinToString("\n")

    private fun evaluate(row: String) = card(row).let { text ->
        OfferEvaluator.evaluate(
            text, RidePlatform.UBER,
            UberOrderDetectionEngine.extract(text, true, "Match", true), 12_000L, 2.8, true,
        )
    }

    @Test
    fun ocrReadsOfTheZeroKmRowResolveToZero() {
        for (row in listOf("<1 min (0 km)", "<1 min (O km)", "<1 min (o km)", "<l min (0 km)", "<I min (O km)", "2 min (O km)")) {
            val e = evaluate(row)
            assertEquals(row, 0.0, e.pickup.distanceKm!!, 0.0)
            assertEquals(row, Eligibility.ELIGIBLE, e.eligibility)
        }
    }

    @Test
    fun repairStaysNarrow() {
        // Long ETA with a zero is still not trusted.
        assertNull(evaluate("15 min (O km)").pickup.distanceKm)
        // An unreadable row stays unread (fail closed).
        assertNull(evaluate("<1 min").pickup.distanceKm)
        // Real distances are untouched.
        assertEquals("4 min (1.4 km)", PickupDistancePolicy.repairZeroKmRows("4 min (1.4 km)"))
        assertEquals("Model 2 min (Oak km", PickupDistancePolicy.repairZeroKmRows("Model 2 min (Oak km"))
        assertFalse(PickupDistancePolicy.repairZeroKmRows("Gold street km").contains("0"))
    }

    @Test
    fun fareNumberTokensShowTheGlyphAndCarryNoAddress() {
        val parcel = listOf(
            "Parcel", "263.51", "Cash payment", "5.00", "13 min (3.7 km)",
            "15B 12th St, Kuberan Nagar, Madipakkam, Chennai, 600091", "10 mins (3.8 km)",
            "Chitti Babu Nagar, Pallikaranai, Chennai, 600100", "Match",
        ).joinToString("\n")
        val nums = UberPickupTokens.numbers(parcel)
        // The misread glyph before the fare is visible: "2" of "263.51".
        assertTrue(nums.toString(), nums.any { it.contains("63.51") })
        val joined = nums.joinToString(" ")
        for (word in listOf("Kuberan", "Madipakkam", "Chitti", "Pallikaranai", "Parcel", "Cash")) {
            assertFalse(joined, joined.contains(word))
        }
    }

    @Test
    fun pickupTokensCarryNoAddress() {
        val tokens = UberPickupTokens.of(card("<1 min (O km)"))
        assertTrue(tokens.toString(), tokens.any { it.contains("min") && it.contains("km") })
        val joined = tokens.joinToString(" ")
        for (word in listOf("First", "Northarea", "Chennai", "Second", "Southarea", "Saver", "Cash")) {
            assertFalse(joined, joined.contains(word))
        }
    }
}
