package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner decision 2026-12-12: no ride platform has authorized automated
 * acceptance, so the build-level gate is OFF and real dispatch must stay
 * blocked even if the production auto-accept setting is accidentally ON.
 *
 * Every layer the accessibility service consults is checked with the raw
 * production flag forced to true (deliberately bypassing DetectionStore's own
 * `ComplianceGate && pref` AND, which needs Android to test), with every other
 * input favourable: monitoring on, no secure/UPI app, eligible fare, pickup
 * within limit, a located action target, not a duplicate, not expired.
 * UNIT; synthetic inputs; no device.
 */
class ComplianceHardBlockTest {
    private val accidentallyOn = true

    private fun serviceChainDecision(platform: RidePlatform, testMode: Boolean = false, testReal: Boolean = false): AutoAcceptDecision {
        // Mirrors ShyBlackAccessibilityService.evaluateAndRecord.
        val platformProduction = PlatformInteractionPolicy.productionEnabledFor(platform, accidentallyOn)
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
            ),
            hasActionTarget = true,
        )
    }

    @Test
    fun gateIsOffInTheShippedBuild() {
        assertFalse(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        assertFalse(ComplianceGate.permits(requested = true))
    }

    @Test
    fun accidentalProductionFlagLeavesEveryPlatformManual() {
        for (p in RidePlatform.entries) {
            assertEquals(
                PlatformInteractionPolicy.Mode.MANUAL,
                PlatformInteractionPolicy.mode(p, productionEnabled = accidentallyOn, testMode = false),
            )
            assertFalse(PlatformInteractionPolicy.productionEnabledFor(p, accidentallyOn))
        }
    }

    @Test
    fun accidentalProductionFlagNeverAuthorizesRealActions() {
        for (p in RidePlatform.entries) {
            assertFalse(
                AutoAcceptPolicy.realActionsAuthorized(
                    testMode = false,
                    testRealActionsAllowed = false,
                    productionEnabled = accidentallyOn,
                ),
            )
            val decision = serviceChainDecision(p)
            assertFalse("$p real action", decision.realPlatformActionPerformed)
            val outcome = AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true)
            assertTrue("$p outcome $outcome", outcome == null || !outcome.realDispatch)
        }
    }

    @Test
    fun evenAForcedAuthorizedDecisionIsOnlySimulatedByThePipeline() {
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
        val outcome = AcceptancePipeline.dispatchOutcome(forced, hasActionTarget = true)!!
        assertFalse(outcome.realDispatch)
        assertEquals("simulated_not_executed:${ComplianceGate.BLOCKED_REASON}", outcome.reason)
    }

    @Test
    fun dispatchTimeRevalidationRefusesWithTheProductionFlagOn() {
        // executeAcceptAction / executeAcceptGesture re-check this right before the tap.
        for (testMode in listOf(false, true)) {
            assertFalse(
                DispatchAuthorizationPolicy.isAuthorized(
                    monitoringActive = true,
                    secureAppActive = false,
                    upiProtectionActive = false,
                    testMode = testMode,
                    testRealActionsAllowed = true,
                    productionEnabled = accidentallyOn,
                ),
            )
        }
    }

    @Test
    fun testModeWithRealActionsRequestedIsAlsoBlocked() {
        for (p in RidePlatform.entries) {
            val decision = serviceChainDecision(p, testMode = true, testReal = true)
            assertFalse(decision.realPlatformActionPerformed)
        }
    }

    @Test
    fun decisionReasonSaysManualOnly() {
        val decision = serviceChainDecision(RidePlatform.RAPIDO)
        assertEquals(
            DecisionReason.PLATFORM_MANUAL_ONLY,
            DecisionReason.code(
                eligibility = Eligibility.ELIGIBLE,
                decision = decision,
                offerExpired = false,
                pickupExceeds = false,
                testMode = false,
                platformAutoSupported = PlatformInteractionPolicy.autoSupported(RidePlatform.RAPIDO),
                productionEnabled = accidentallyOn,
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
