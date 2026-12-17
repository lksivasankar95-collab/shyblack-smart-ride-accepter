package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The build-level gate. Owner decisions: OFF 2026-12-12, back ON 2026-12-13
 * (auto accept follows the confirmed Settings switch on every platform).
 *
 * The hard block itself is still verified: with the gate passed as OFF, real
 * dispatch must stay blocked even if the production setting is ON, at every
 * layer the accessibility service consults. With the gate ON (shipped), a real
 * tap still needs the production switch ON. Every other input is favourable:
 * monitoring on, no secure/UPI app, eligible fare, pickup within limit, a
 * located action target, not a duplicate, not expired. UNIT; synthetic inputs.
 */
class ComplianceHardBlockTest {
    private val switchOn = true

    private fun serviceChainDecision(
        platform: RidePlatform,
        gate: Boolean,
        production: Boolean = switchOn,
        testMode: Boolean = false,
        testReal: Boolean = false,
    ): AutoAcceptDecision {
        // Mirrors ShyBlackAccessibilityService.evaluateAndRecord.
        val platformProduction = PlatformInteractionPolicy.productionEnabledFor(platform, production, gate)
        return AutoAcceptPolicy.evaluate(
            eligibility = Eligibility.ELIGIBLE,
            platform = platform,
            farePaise = 13_200L,
            pickupDistanceKm = 1.2,
            maxPickupDistanceKm = 2.0,
            decisionEnabled = AutoAcceptPolicy.decisionEnabled(
                testMode = testMode,
                testDecisionEnabled = true,
                productionEnabled = platformProduction,
            ),
            duplicate = false,
            offerExpired = false,
            realPlatformActionsAllowed = AutoAcceptPolicy.realActionsAuthorized(
                testMode = testMode,
                testRealActionsAllowed = testReal,
                productionEnabled = platformProduction,
                complianceAuthorized = gate,
            ),
            hasActionTarget = true,
        )
    }

    @Test
    fun gateIsOnInTheShippedBuild() {
        assertTrue(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        assertTrue(ComplianceGate.permits(requested = true))
        assertFalse(ComplianceGate.permits(requested = false))
        assertFalse(ComplianceGate.permits(requested = true, authorized = false))
    }

    @Test
    fun withGateOffTheProductionFlagLeavesEveryPlatformManual() {
        for (p in RidePlatform.entries) {
            assertEquals(
                PlatformInteractionPolicy.Mode.MANUAL,
                PlatformInteractionPolicy.mode(p, productionEnabled = switchOn, testMode = false, complianceAuthorized = false),
            )
            assertFalse(PlatformInteractionPolicy.productionEnabledFor(p, switchOn, complianceAuthorized = false))
        }
    }

    @Test
    fun shippedBuildIsAutoOnEveryPlatformOnlyWithTheSwitchOn() {
        for (p in OfferAdapters.actionable) {
            assertEquals(
                PlatformInteractionPolicy.Mode.AUTO,
                PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = false),
            )
            assertEquals(
                PlatformInteractionPolicy.Mode.MANUAL,
                PlatformInteractionPolicy.mode(p, productionEnabled = false, testMode = false),
            )
            // Test mode never acts for real, whatever the switch says.
            assertEquals(
                PlatformInteractionPolicy.Mode.MANUAL,
                PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = true),
            )
        }
    }

    @Test
    fun withGateOffTheProductionFlagNeverAuthorizesRealActions() {
        for (p in RidePlatform.entries) {
            assertFalse(
                AutoAcceptPolicy.realActionsAuthorized(
                    testMode = false,
                    testRealActionsAllowed = false,
                    productionEnabled = switchOn,
                    complianceAuthorized = false,
                ),
            )
            val decision = serviceChainDecision(p, gate = false)
            assertFalse("$p real action", decision.realPlatformActionPerformed)
            val outcome = AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true, complianceAuthorized = false)
            assertTrue("$p outcome $outcome", outcome == null || !outcome.realDispatch)
        }
    }

    @Test
    fun shippedBuildDispatchesOnlyWithTheSwitchOn() {
        for (p in OfferAdapters.actionable) {
            val on = serviceChainDecision(p, gate = true, production = true)
            assertTrue("$p switch on", on.realPlatformActionPerformed)
            assertTrue(AcceptancePipeline.dispatchOutcome(on, hasActionTarget = true)!!.realDispatch)
            val off = serviceChainDecision(p, gate = true, production = false)
            assertFalse("$p switch off", off.realPlatformActionPerformed)
            val outcome = AcceptancePipeline.dispatchOutcome(off, hasActionTarget = true)
            assertTrue("$p outcome $outcome", outcome == null || !outcome.realDispatch)
        }
    }

    @Test
    fun withGateOffEvenAForcedAuthorizedDecisionIsOnlySimulated() {
        // Worst case: something upstream claims real actions are allowed.
        val forced = AutoAcceptPolicy.evaluate(
            eligibility = Eligibility.ELIGIBLE,
            platform = RidePlatform.RAPIDO,
            farePaise = 13_200L,
            pickupDistanceKm = 1.2,
            maxPickupDistanceKm = 2.0,
            decisionEnabled = true,
            duplicate = false,
            offerExpired = false,
            realPlatformActionsAllowed = true,
            hasActionTarget = true,
        )
        val outcome = AcceptancePipeline.dispatchOutcome(forced, hasActionTarget = true, complianceAuthorized = false)!!
        assertFalse(outcome.realDispatch)
        assertEquals("simulated_not_executed:${ComplianceGate.BLOCKED_REASON}", outcome.reason)
    }

    @Test
    fun dispatchTimeRevalidationRefusesWithGateOffAndFollowsTheSwitchWhenOn() {
        // executeAcceptAction / executeAcceptGesture re-check this right before the tap.
        for (testMode in listOf(false, true)) {
            assertFalse(
                DispatchAuthorizationPolicy.isAuthorized(
                    monitoringActive = true,
                    secureAppActive = false,
                    upiProtectionActive = false,
                    testMode = testMode,
                    testRealActionsAllowed = true,
                    productionEnabled = switchOn,
                    entitlementValid = true,
                    complianceAuthorized = false,
                ),
            )
        }
        assertTrue(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true, secureAppActive = false, upiProtectionActive = false,
                testMode = false, testRealActionsAllowed = false, productionEnabled = true, entitlementValid = true,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true, secureAppActive = false, upiProtectionActive = false,
                testMode = false, testRealActionsAllowed = false, productionEnabled = false, entitlementValid = true,
            ),
        )
    }

    @Test
    fun withGateOffTestModeWithRealActionsRequestedIsAlsoBlocked() {
        for (p in RidePlatform.entries) {
            val decision = serviceChainDecision(p, gate = false, testMode = true, testReal = true)
            assertFalse(decision.realPlatformActionPerformed)
        }
    }

    @Test
    fun withGateOffDecisionReasonSaysManualOnly() {
        val decision = serviceChainDecision(RidePlatform.RAPIDO, gate = false)
        assertEquals(
            DecisionReason.PLATFORM_MANUAL_ONLY,
            DecisionReason.code(
                eligibility = Eligibility.ELIGIBLE,
                decision = decision,
                offerExpired = false,
                pickupExceeds = false,
                testMode = false,
                platformAutoSupported = PlatformInteractionPolicy.autoSupported(RidePlatform.RAPIDO, complianceAuthorized = false),
                productionEnabled = switchOn,
            ),
        )
    }

    @Test
    fun eligibleOffersStillGetTheDriverHighlight() {
        // Manual workflow remains: passes filters, no real dispatch, target located.
        assertTrue(
            PlatformInteractionPolicy.shouldHighlightForDriver(
                testMode = false,
                passesAllFilters = true,
                realDispatch = false,
                hasTarget = true,
            ),
        )
    }
}
