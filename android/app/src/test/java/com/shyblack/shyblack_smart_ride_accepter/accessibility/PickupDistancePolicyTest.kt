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
    fun `a 0 km limit rejects every pickup farther than 0 km`() {
        assertTrue(PickupDistancePolicy.exceedsLimit(0.1, 0.0))
        assertTrue(PickupDistancePolicy.exceedsLimit(3.0, 0.0))
        assertFalse(PickupDistancePolicy.exceedsLimit(0.0, 0.0))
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

    @Test
    fun `classifies a known text distance`() {
        val result = PickupDistancePolicy.resolveResult(
            "Pickup: 7 min (0.6 km)",
            null,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.6, result.distanceKm ?: 0.0, 0.001)
        assertEquals("text", result.source)
    }

    @Test
    fun `classifies a not-visible distance when no pickup label exists`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nBike\nFare Rs.82.66\nRs.13.01/km\nMatch",
            null,
        )
        assertEquals(PickupDistanceStatus.DISTANCE_NOT_VISIBLE, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `never treats the per-km earning rate as pickup distance`() {
        assertNull(PickupDistancePolicy.fromText("Pickup Rs.13.01/km"))
        assertEquals(
            PickupDistanceStatus.EXTRACTION_FAILED,
            PickupDistancePolicy.resolveResult("Pickup Rs.13.01/km", null).status,
        )
        assertNull(PickupDistancePolicy.parseKm("13.01 km / km"))
    }

    @Test
    fun `ignores the drop distance`() {
        assertNull(PickupDistancePolicy.fromText("Drop 6 km only"))
        assertEquals(
            PickupDistanceStatus.DISTANCE_NOT_VISIBLE,
            PickupDistancePolicy.resolveResult("Drop 6 km only", null).status,
        )
    }

    @Test
    fun `parses the Tamil kilometre unit`() {
        assertEquals(
            1.2,
            PickupDistancePolicy.fromText("Pickup 1.2 கி.மீ") ?: 0.0,
            0.001,
        )
    }

    @Test
    fun `reports invalid when a visible pickup distance is not positive`() {
        val result = PickupDistancePolicy.resolveResult("Pickup 0 km", null)
        assertEquals(PickupDistanceStatus.INVALID_DISTANCE, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `reports extraction failure for a malformed extracted field`() {
        val result = PickupDistancePolicy.resolveResult("Pickup soon", "soon")
        assertEquals(PickupDistanceStatus.EXTRACTION_FAILED, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `reports invalid for a malformed extracted distance token`() {
        val result = PickupDistancePolicy.resolveResult("Pickup soon", "0 km")
        assertEquals(PickupDistanceStatus.INVALID_DISTANCE, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `extracted field wins over text`() {
        val result = PickupDistancePolicy.resolveResult(
            "Pickup 1.4 km",
            "0.6 km",
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.6, result.distanceKm ?: 0.0, 0.001)
        assertEquals("extracted", result.source)
    }

    @Test
    fun `infers pickup from unlabeled Uber pair order`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n\u20B9162.17\n3 min (0.4 km)\n18 min (8.1 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.4, result.distanceKm ?: 0.0, 0.001)
        assertEquals("pair_order", result.source)
        assertEquals("VALID_DISTANCE", result.diagnosticStatus)
        assertTrue(result.rawText?.contains("0.4 km") == true)
    }

    @Test
    fun `does not infer unlabeled pairs unless enabled`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n\u20B9162.17\n3 min (0.4 km)\n18 min (8.1 km)\nMATCH",
            null,
        )
        assertEquals(PickupDistanceStatus.DISTANCE_NOT_VISIBLE, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `excludes a labelled drop row when inferring`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n\u20B9162.17\n3 min (0.4 km)\nDrop 18 min (8.1 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.4, result.distanceKm ?: 0.0, 0.001)
        assertEquals("pair_order", result.source)
    }

    @Test
    fun `does not use a drop-only pair as pickup`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n\u20B9162.17\nDrop 18 min (8.1 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.DISTANCE_NOT_VISIBLE, result.status)
        assertNull(result.distanceKm)
    }

    @Test
    fun `uses the away cue for pickup distance`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\n3 min (0.4 km) away\n18 min (8.1 km) trip\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.4, result.distanceKm ?: 0.0, 0.001)
        assertEquals("away", result.source)
    }

    @Test
    fun `reads a pickup label on the previous line`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nPickup\n3 min (0.4 km)\nDrop\n18 min (8.1 km)\nMATCH",
            null,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.4, result.distanceKm ?: 0.0, 0.001)
        assertEquals("text", result.source)
    }

    @Test
    fun `reports parse failure when the pickup label has no distance`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nPickup\nSaver\n\u20B9162.17\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.EXTRACTION_FAILED, result.status)
        assertNull(result.distanceKm)
        assertEquals("pickup_label_without_distance", result.parseError)
        assertEquals("PARSE_FAILED", result.diagnosticStatus)
    }

    @Test
    fun `reports not required when the pickup gate is disabled`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\n3 min (0.4 km)\nMATCH",
            null,
            pickupRequired = false,
        )
        assertEquals(PickupDistanceStatus.NOT_REQUIRED, result.status)
        assertNull(result.distanceKm)
        assertEquals("NOT_REQUIRED", result.diagnosticStatus)
    }

    @Test
    fun `never infers a per-km rate as pickup`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n\u20B9162.17\n\u20B913.01/km\n3 min (0.4 km)\n18 min (8.1 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.4, result.distanceKm ?: 0.0, 0.001)
        assertEquals("pair_order", result.source)
    }
}
