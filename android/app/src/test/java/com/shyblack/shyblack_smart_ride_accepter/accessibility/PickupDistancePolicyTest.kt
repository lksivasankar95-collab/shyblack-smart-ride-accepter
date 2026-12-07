package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickupDistancePolicyTest {
    @Test
    fun `parses extracted pickup distance strings`() {
        assertEquals(0.6, PickupDistancePolicy.parseKm("0.6 km") ?: 0.0, 0.001)
        assertEquals(2.0, PickupDistancePolicy.parseKm("2 km") ?: 0.0, 0.001)
        assertEquals(1.5, PickupDistancePolicy.parseKm("1,5 km") ?: 0.0, 0.001)
    }

    @Test
    fun `rejects missing and non-positive distances`() {
        assertNull(PickupDistancePolicy.parseKm(null))
        assertNull(PickupDistancePolicy.parseKm(""))
        assertNull(PickupDistancePolicy.parseKm("0 km"))
        assertNull(PickupDistancePolicy.parseKm("not a distance"))
    }

    @Test
    fun `reads pickup distance from each platform offer text`() {
        val texts = mapOf(
            RidePlatform.UBER to "Uber\nPickup: 7 min (1.5 km)\nDrop: 6 km",
            RidePlatform.RAPIDO to "New ride request\nPickup 1.5 km\nDrop 6 km",
            RidePlatform.OLA to "Ride request\nPickup: 1.5 km\nDrop 6 km",
        )
        for ((platform, text) in texts) {
            assertEquals(
                "platform=$platform",
                1.5,
                PickupDistancePolicy.fromText(text) ?: 0.0,
                0.001,
            )
        }
    }

    @Test
    fun `enforces the same configured limit for all platforms`() {
        val texts = mapOf(
            RidePlatform.UBER to "Uber\nPickup: 9 min (2.5 km)\nDrop: 6 km",
            RidePlatform.RAPIDO to "New ride request\nPickup 2.5 km\nDrop 6 km",
            RidePlatform.OLA to "Ride request\nPickup: 2.5 km\nDrop 6 km",
        )
        for ((platform, text) in texts) {
            val distance = PickupDistancePolicy.fromText(text)
            assertTrue(
                "platform=$platform should exceed 2 km",
                PickupDistancePolicy.exceedsLimit(distance, 2.0),
            )
            assertFalse(
                "platform=$platform should be within 5 km",
                PickupDistancePolicy.exceedsLimit(distance, 5.0),
            )
        }
    }

    @Test
    fun `missing distance does not trigger a distance rejection`() {
        assertNull(PickupDistancePolicy.fromText("New ride request\nFare 100"))
        assertFalse(PickupDistancePolicy.exceedsLimit(null, 2.0))
    }

    @Test
    fun `prefers the extracted distance and falls back to text`() {
        assertEquals(
            0.6,
            PickupDistancePolicy.resolve(
                "Pickup: 7 min (0.6 km)",
                "0.6 km",
            ) ?: 0.0,
            0.001,
        )
        assertEquals(
            1.4,
            PickupDistancePolicy.resolve(
                "Pickup 1.4 km",
                null,
            ) ?: 0.0,
            0.001,
        )
    }
}
