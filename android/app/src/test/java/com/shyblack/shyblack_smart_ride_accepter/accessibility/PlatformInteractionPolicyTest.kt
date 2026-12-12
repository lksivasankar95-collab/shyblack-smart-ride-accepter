package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT. Fix 3 (per-platform mode) and fix 4 (driver highlight). */
class PlatformInteractionPolicyTest {
    private val auto = PlatformInteractionPolicy.Mode.AUTO
    private val manual = PlatformInteractionPolicy.Mode.MANUAL

    @Test
    fun uberIsAlwaysManual() {
        assertFalse(PlatformInteractionPolicy.autoSupported(RidePlatform.UBER))
        assertEquals(manual, PlatformInteractionPolicy.mode(RidePlatform.UBER, productionEnabled = true, testMode = false))
        assertFalse(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.UBER, true))
    }

    @Test
    fun rapidoAndOlaFollowTheConfirmedSwitchInAnAuthorizedBuild() {
        for (p in listOf(RidePlatform.RAPIDO, RidePlatform.OLA)) {
            assertTrue(PlatformInteractionPolicy.autoSupported(p, complianceAuthorized = true))
            assertEquals(auto, PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = false, complianceAuthorized = true))
            assertEquals(manual, PlatformInteractionPolicy.mode(p, productionEnabled = false, testMode = false, complianceAuthorized = true))
            assertTrue(PlatformInteractionPolicy.productionEnabledFor(p, true, complianceAuthorized = true))
            assertFalse(PlatformInteractionPolicy.productionEnabledFor(p, false, complianceAuthorized = true))
        }
    }

    @Test
    fun everyPlatformIsManualOnlyInTheShippedBuild() {
        // 2026-12-12: no platform authorization, gate OFF.
        for (p in RidePlatform.entries) {
            assertFalse(PlatformInteractionPolicy.autoSupported(p))
            assertFalse(PlatformInteractionPolicy.productionEnabledFor(p, true))
            assertEquals(manual, PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = false))
        }
    }

    @Test
    fun testModeIsNeverAuto() {
        for (p in RidePlatform.entries) {
            assertEquals(manual, PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = true))
        }
    }

    @Test
    fun uberProductionFlagNeverAuthorisesRealActions() {
        // With the global switch ON, Uber still gets no real action and no
        // auto decision; Rapido does.
        fun decision(platform: RidePlatform): AutoAcceptDecision {
            val enabled = PlatformInteractionPolicy.productionEnabledFor(platform, true, complianceAuthorized = true)
            return AutoAcceptPolicy.evaluate(
                eligibility = Eligibility.ELIGIBLE,
                platform = platform,
                farePaise = 5_003L,
                pickupDistanceKm = 2.1,
                maxPickupDistanceKm = 5.0,
                decisionEnabled = AutoAcceptPolicy.decisionEnabled(
                    testMode = false,
                    testDecisionEnabled = false,
                    productionEnabled = enabled,
                ),
                duplicate = false,
                offerExpired = false,
                realPlatformActionsAllowed = AutoAcceptPolicy.realActionsAuthorized(
                    testMode = false,
                    testRealActionsAllowed = false,
                    productionEnabled = enabled,
                    complianceAuthorized = true,
                ),
                hasActionTarget = true,
            )
        }
        assertFalse(decision(RidePlatform.UBER).realPlatformActionPerformed)
        assertFalse(decision(RidePlatform.UBER).autoAcceptDecision)
        assertTrue(decision(RidePlatform.RAPIDO).realPlatformActionPerformed)
    }

    @Test
    fun highlightOnlyForFilteredOffersWithoutRealDispatch() {
        assertTrue(PlatformInteractionPolicy.shouldHighlightForDriver(false, true, false, true))
        // Real tap coming: the tap path shows its own indicator.
        assertFalse(PlatformInteractionPolicy.shouldHighlightForDriver(false, true, true, true))
        // Fails a filter (fare, pickup unreadable/too far, expired, duplicate).
        assertFalse(PlatformInteractionPolicy.shouldHighlightForDriver(false, false, false, true))
        // No located control: nothing to highlight.
        assertFalse(PlatformInteractionPolicy.shouldHighlightForDriver(false, true, false, false))
        // Test mode never draws over ride apps.
        assertFalse(PlatformInteractionPolicy.shouldHighlightForDriver(true, true, false, true))
    }
}
