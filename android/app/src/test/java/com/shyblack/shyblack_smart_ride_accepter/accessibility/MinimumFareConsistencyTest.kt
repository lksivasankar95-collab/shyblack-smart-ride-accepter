package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MINIMUM FARE CONSISTENCY (2026-12-12). REAL DEVICE bug: dashboard ₹42 but a
 * Rapido notification said "₹74 meets your ₹50 minimum" because a hidden
 * Rapido-only default (RapidoConfig ₹50, commit 9db2d1c) replaced the
 * configured minimum. Every platform must now evaluate and notify against the
 * single configured MonitoringSettings.minimumFarePaise. UNIT, synthetic text.
 */
class MinimumFareConsistencyTest {
    private fun offer(platform: RidePlatform, fare: String, pickupKm: String = "1.4"): String = when (platform) {
        RidePlatform.RAPIDO -> "Auto Xtra duty\n$fare\n$pickupKm km\nArea One\n0.8 km\nArea Two\nAccept"
        RidePlatform.UBER -> "Uber\nSaver\n$fare\n4 min ($pickupKm km)\n18 min (8.1 km)\nMatch"
        RidePlatform.OLA -> "Ride request\n$fare\nPickup: $pickupKm km\nDrop 6 km\nAccept"
        // 2026-12-20 prototypes (SIMULATED cards): labelled pickup only.
        RidePlatform.PORTER -> "New order request\n$fare\nPickup $pickupKm km\nDrop 6 km\nAccept"
        RidePlatform.NAMMAYATRI -> "New ride request\n$fare\nPickup $pickupKm km away\nDrop 6 km\nAccept"
        RidePlatform.INDRIVE -> "New order\n$fare\nPickup $pickupKm km\nDrop 6 km\nAccept"
        // 2026-12-21 researched cards (SIMULATED from each app's own strings).
        RidePlatform.JUGNOO -> "Ride Request\n$pickupKm Km away\nEstimated Fare: $fare\nEstimated Distance: 6 Km\nAccept Request"
        RidePlatform.REDTAXI -> "Estimated Ride Fare\n$fare\n$pickupKm km away\n7.2 km\nAccept\nDecline"
        RidePlatform.BHARATTAXI -> "New ride request\n$fare\nPickup $pickupKm km away\nDrop 6 km\nAccept"
    }

    private fun evaluate(platform: RidePlatform, fare: String, minimumPaise: Long, maxKm: Double = 3.0): OfferEvaluation {
        val text = offer(platform, fare)
        val uber = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.extract(text, true, "MATCH", true)
        } else {
            null
        }
        return OfferEvaluator.evaluate(text, platform, uber, minimumPaise, maxKm, false)
    }

    private fun fareDecision(platform: RidePlatform, fare: String, minimumPaise: Long) =
        evaluate(platform, fare, minimumPaise).eligibility

    private fun assertBoundary(minimumPaise: Long, below: String, at: String) {
        for (p in OfferAdapters.actionable) {
            assertEquals("$p $below", Eligibility.IGNORED, fareDecision(p, below, minimumPaise))
            assertEquals("$p $at", Eligibility.ELIGIBLE, fareDecision(p, at, minimumPaise))
            assertEquals("$p ₹74", Eligibility.ELIGIBLE, fareDecision(p, "₹74.00", minimumPaise))
        }
    }

    @Test
    fun configuredFortyTwoRupeesAppliesToEveryPlatform() = assertBoundary(4_200L, "₹41.99", "₹42.00")

    @Test
    fun configuredFiftyRupeesAppliesToEveryPlatform() = assertBoundary(5_000L, "₹49.99", "₹50.00")

    @Test
    fun fareSurvivesExtractionForEveryPlatform() {
        for (p in OfferAdapters.actionable) {
            val e = evaluate(p, "₹74.00", 4_200L)
            assertEquals("$p", 7_400L, e.reading.farePaise)
            assertEquals("$p", 1.4, e.pickup.distanceKm!!, 1e-9)
        }
    }

    @Test
    fun notificationStatesTheConfiguredMinimum() {
        for (p in RidePlatform.entries) {
            assertEquals(
                "₹74 on ${p.displayName} meets your ₹42 minimum, pickup 1.4 km.",
                NotificationHelper.eligibleOfferFacts(p.displayName, 7_400L, 4_200L, 1.4),
            )
            assertEquals(
                "₹74 on ${p.displayName} meets your ₹50 minimum, pickup 1.4 km.",
                NotificationHelper.eligibleOfferFacts(p.displayName, 7_400L, 5_000L, 1.4),
            )
        }
        assertEquals(
            "₹74 on Rapido meets your ₹42.50 minimum.",
            NotificationHelper.eligibleOfferFacts("Rapido", 7_400L, 4_250L, null),
        )
    }

    @Test
    fun changingTheMinimumChangesTheDecisionWithoutAnyOtherState() {
        // ₹42 → ₹50 → ₹42: the evaluator holds no state, so the value the
        // service reads per offer (store.loadSettings()) is what applies.
        val p = RidePlatform.RAPIDO
        assertEquals(Eligibility.ELIGIBLE, fareDecision(p, "₹46", 4_200L))
        assertEquals(Eligibility.IGNORED, fareDecision(p, "₹46", 5_000L))
        assertEquals(Eligibility.ELIGIBLE, fareDecision(p, "₹46", 4_200L))
    }

    @Test
    fun rapidoPickupFollowsTheConfiguredLimitToo() {
        // The same hidden override forced Rapido to 2.0 km while 3.0 km was saved.
        val e = OfferEvaluator.evaluate(offer(RidePlatform.RAPIDO, "₹74", "2.5"), RidePlatform.RAPIDO, null, 4_200L, 3.0, false)
        assertEquals(Eligibility.ELIGIBLE, e.eligibility)
    }

    /** Guards the root cause: the service must use only the configured values. */
    @Test
    fun serviceHasNoPlatformSpecificMinimumSource() {
        val root = File("src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter")
        assertTrue(root.isDirectory)
        val sources = root.walk().filter { it.extension == "kt" }.toList()
        for (name in listOf("RapidoConfig", "PlatformLimits", "rapido_minimum_fare_paise", "rapido_max_pickup_km")) {
            assertFalse(name, sources.any { it.readText().contains(name) })
        }
        val service = File(root, "accessibility/ShyBlackAccessibilityService.kt").readText()
        assertTrue(service.contains("minimumPaise = settings.minimumFarePaise,"))
        assertFalse(Regex("""minimumPaise = (?!settings\.minimumFarePaise)""").containsMatchIn(service))
    }
}
