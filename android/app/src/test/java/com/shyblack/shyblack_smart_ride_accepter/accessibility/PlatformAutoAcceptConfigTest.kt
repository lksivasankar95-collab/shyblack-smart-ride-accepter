package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.PlatformLimits
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auto-accept master configuration (2026-12-12). UNIT. Per-platform
 * preferences are independent and never grant execution on their own.
 */
class PlatformAutoAcceptConfigTest {
    /** Mirrors the service: master AND selected AND that platform's preference. */
    private fun flag(p: RidePlatform, master: Boolean, selected: Set<RidePlatform>, prefs: Set<RidePlatform>) =
        PlatformLimits.productionFlag(master, p in selected, p in prefs)

    private val all = RidePlatform.entries.toSet()

    @Test
    fun eachPlatformReadsOnlyItsOwnPreference() {
        for (on in RidePlatform.entries) {
            for (p in RidePlatform.entries) {
                assertEquals("$on -> $p", p == on, flag(p, true, all, setOf(on)))
            }
        }
    }

    @Test
    fun preferenceOffDisablesThatPlatformOnly() {
        val prefs = all - RidePlatform.RAPIDO
        assertFalse(flag(RidePlatform.RAPIDO, true, all, prefs))
        assertTrue(flag(RidePlatform.UBER, true, all, prefs))
        assertTrue(flag(RidePlatform.OLA, true, all, prefs))
    }

    @Test
    fun platformSelectionStillControlsProcessing() {
        assertFalse(flag(RidePlatform.OLA, true, all - RidePlatform.OLA, all))
    }

    @Test
    fun masterOffDisablesEveryPlatform() {
        for (p in RidePlatform.entries) assertFalse(flag(p, false, all, all))
    }

    @Test
    fun everyPreferenceOnStillCannotExecuteWithoutAuthorization() {
        assertFalse(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        for (p in RidePlatform.entries) {
            val f = flag(p, true, all, all)
            assertTrue(f)
            assertFalse(PlatformInteractionPolicy.productionEnabledFor(p, f))
            assertEquals(PlatformInteractionPolicy.Mode.MANUAL, PlatformInteractionPolicy.mode(p, f, testMode = false))
            assertFalse(
                DispatchAuthorizationPolicy.isAuthorized(
                    monitoringActive = true, secureAppActive = false, upiProtectionActive = false,
                    testMode = false, testRealActionsAllowed = false, productionEnabled = f,
                ),
            )
            val d = AutoAcceptPolicy.evaluate(
                Eligibility.ELIGIBLE, p, 8_000L, 1.0, 2.0,
                decisionEnabled = true, duplicate = false, offerExpired = false,
                realPlatformActionsAllowed = true, hasActionTarget = true,
            )
            val outcome = AcceptancePipeline.dispatchOutcome(d, hasActionTarget = true)!!
            assertFalse(outcome.realDispatch)
            assertEquals("simulated_not_executed:${ComplianceGate.BLOCKED_REASON}", outcome.reason)
        }
    }

    @Test
    fun withHypotheticalAuthorizationUberStaysManualAndTestModeStaysManual() {
        assertFalse(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.UBER, true, complianceAuthorized = true))
        assertTrue(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.RAPIDO, true, complianceAuthorized = true))
        assertEquals(
            PlatformInteractionPolicy.Mode.MANUAL,
            PlatformInteractionPolicy.mode(RidePlatform.RAPIDO, true, testMode = true, complianceAuthorized = true),
        )
        // Preference OFF at dispatch time blocks a pending action.
        assertFalse(
            PlatformInteractionPolicy.productionEnabledFor(
                RidePlatform.RAPIDO,
                PlatformLimits.productionFlag(true, true, false),
                complianceAuthorized = true,
            ),
        )
    }
}
