package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import com.shyblack.shyblack_smart_ride_accepter.database.PlatformRule
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner request 2026-12-17: own minimum fare / pickup km per platform. UNIT, synthetic text. */
class PlatformRuleTest {
    private fun settings(rules: Map<RidePlatform, PlatformRule> = emptyMap()) = MonitoringSettings(
        minimumFarePaise = 10_000L,
        maxPickupDistanceKm = 2.0,
        platforms = OfferAdapters.actionable,
        notificationsEnabled = true,
        overlayEnabled = false,
        platformRules = rules,
    )

    @Test
    fun noRulesKeepsTheGlobalLimitsForEveryPlatform() {
        val s = settings()
        for (p in RidePlatform.entries) {
            assertEquals(10_000L, s.minimumFarePaiseFor(p))
            assertEquals(2.0, s.maxPickupKmFor(p), 0.0)
            assertEquals(s, s.forPlatform(p))
        }
    }

    /** 1.0.51 (owner: pickup 0–10 km): 0 km is a real limit, not "use main". */
    @Test
    fun aZeroKmRuleIsKeptAsZero() {
        val s = settings(mapOf(RidePlatform.UBER to PlatformRule(maxPickupDistanceKm = 0.0)))
        assertEquals(0.0, s.maxPickupKmFor(RidePlatform.UBER), 0.0)
        assertEquals(2.0, s.maxPickupKmFor(RidePlatform.OLA), 0.0)
    }

    @Test
    fun aRuleChangesOnlyItsOwnPlatformAndOnlyTheFieldsSet() {
        val s = settings(mapOf(RidePlatform.RAPIDO to PlatformRule(minimumFarePaise = 6_000L)))
        assertEquals(6_000L, s.minimumFarePaiseFor(RidePlatform.RAPIDO))
        assertEquals(2.0, s.maxPickupKmFor(RidePlatform.RAPIDO), 0.0)
        assertEquals(10_000L, s.minimumFarePaiseFor(RidePlatform.UBER))
        assertEquals(10_000L, s.minimumFarePaiseFor(RidePlatform.OLA))
        val uberKm = settings(mapOf(RidePlatform.UBER to PlatformRule(maxPickupDistanceKm = 4.5)))
        assertEquals(4.5, uberKm.maxPickupKmFor(RidePlatform.UBER), 0.0)
        assertEquals(10_000L, uberKm.minimumFarePaiseFor(RidePlatform.UBER))
        assertEquals(2.0, uberKm.maxPickupKmFor(RidePlatform.OLA), 0.0)
    }

    @Test
    fun invalidRuleValuesFallBackToGlobalNeverToZeroOrUnlimited() {
        val s = settings(
            mapOf(
                RidePlatform.OLA to PlatformRule(minimumFarePaise = 0L, maxPickupDistanceKm = -1.0),
                RidePlatform.UBER to PlatformRule(minimumFarePaise = -5L, maxPickupDistanceKm = 999.0),
                RidePlatform.RAPIDO to PlatformRule(maxPickupDistanceKm = Double.NaN),
            ),
        )
        for (p in listOf(RidePlatform.OLA, RidePlatform.UBER, RidePlatform.RAPIDO)) {
            assertEquals(10_000L, s.minimumFarePaiseFor(p))
            assertEquals(2.0, s.maxPickupKmFor(p), 0.0)
        }
    }

    @Test
    fun evaluatorFollowsThePlatformRule() {
        val text = "Auto Xtra duty\n₹80\n1.4 km\nArea One\n0.8 km\nArea Two\nAccept"
        val global = settings()
        val rapidoLower = settings(mapOf(RidePlatform.RAPIDO to PlatformRule(minimumFarePaise = 7_000L)))
        fun eval(s: MonitoringSettings) = s.forPlatform(RidePlatform.RAPIDO).let {
            OfferEvaluator.evaluate(text, RidePlatform.RAPIDO, null, it.minimumFarePaise, it.maxPickupDistanceKm, false)
        }
        // ₹80 is below the global ₹100 but above Rapido's own ₹70.
        assertTrue(eval(global).eligibility != Eligibility.ELIGIBLE)
        assertEquals(Eligibility.ELIGIBLE, eval(rapidoLower).eligibility)
        // Rapido's own pickup limit below the 1.4 km pickup makes it exceed.
        val tightKm = settings(
            mapOf(RidePlatform.RAPIDO to PlatformRule(minimumFarePaise = 7_000L, maxPickupDistanceKm = 1.0)),
        )
        assertTrue(eval(tightKm).pickupExceeds)
    }
}
