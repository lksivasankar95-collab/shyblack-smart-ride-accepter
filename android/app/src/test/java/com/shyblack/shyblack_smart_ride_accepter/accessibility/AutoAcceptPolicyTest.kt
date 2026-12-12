package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoAcceptPolicyTest {
    private fun evaluate(
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        platform: RidePlatform = RidePlatform.UBER,
        farePaise: Long? = 5_000L,
        pickupDistanceKm: Double? = 1.0,
        maxPickupDistanceKm: Double? = 2.0,
        decisionEnabled: Boolean = true,
        duplicate: Boolean = false,
        offerExpired: Boolean = false,
        realPlatformActionsAllowed: Boolean = false,
        hasActionTarget: Boolean = true,
    ) = AutoAcceptPolicy.evaluate(
        eligibility = eligibility,
        platform = platform,
        farePaise = farePaise,
        pickupDistanceKm = pickupDistanceKm,
        maxPickupDistanceKm = maxPickupDistanceKm,
        decisionEnabled = decisionEnabled,
        duplicate = duplicate,
        offerExpired = offerExpired,
        realPlatformActionsAllowed = realPlatformActionsAllowed,
        hasActionTarget = hasActionTarget,
    )

    @Test
    fun `test mode uses test decision flag and ignores production flag`() {
        assertTrue(
            AutoAcceptPolicy.decisionEnabled(
                testMode = true,
                testDecisionEnabled = true,
                productionEnabled = false,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.decisionEnabled(
                testMode = true,
                testDecisionEnabled = false,
                productionEnabled = true,
            ),
        )
    }

    @Test
    fun `production mode uses production flag and ignores test flag`() {
        assertTrue(
            AutoAcceptPolicy.decisionEnabled(
                testMode = false,
                testDecisionEnabled = false,
                productionEnabled = true,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.decisionEnabled(
                testMode = false,
                testDecisionEnabled = true,
                productionEnabled = false,
            ),
        )
    }

    @Test
    fun `production authorization comes from production setting`() {
        assertTrue(
            AutoAcceptPolicy.realActionsAuthorized(
                testMode = false,
                testRealActionsAllowed = false,
                productionEnabled = true,
                complianceAuthorized = true,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.realActionsAuthorized(
                testMode = false,
                testRealActionsAllowed = true,
                productionEnabled = false,
                complianceAuthorized = true,
            ),
        )
    }

    @Test
    fun `test authorization never inherits production setting`() {
        assertFalse(
            AutoAcceptPolicy.realActionsAuthorized(
                testMode = true,
                testRealActionsAllowed = false,
                productionEnabled = true,
                complianceAuthorized = true,
            ),
        )
        assertTrue(
            AutoAcceptPolicy.realActionsAuthorized(
                testMode = true,
                testRealActionsAllowed = true,
                productionEnabled = false,
                complianceAuthorized = true,
            ),
        )
    }

    @Test
    fun `shipped build never authorizes real actions in any mode`() {
        // 2026-12-12 owner decision: gate OFF. Below, the mode logic is still
        // checked for a hypothetical authorized build (complianceAuthorized = true).
        assertFalse(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        for (testMode in listOf(true, false)) {
            for (testReal in listOf(true, false)) {
                for (production in listOf(true, false)) {
                    val expected = if (testMode) testReal else production
                    assertEquals(
                        expected,
                        AutoAcceptPolicy.realActionsAuthorized(
                            testMode = testMode,
                            testRealActionsAllowed = testReal,
                            productionEnabled = production,
                            complianceAuthorized = true,
                        ),
                    )
                    // Shipped default: blocked whatever the flags say.
                    assertFalse(
                        AutoAcceptPolicy.realActionsAuthorized(
                            testMode = testMode,
                            testRealActionsAllowed = testReal,
                            productionEnabled = production,
                        ),
                    )
                    // The gate still overrides every mode when switched off.
                    assertFalse(
                        AutoAcceptPolicy.realActionsAuthorized(
                            testMode = testMode,
                            testRealActionsAllowed = testReal,
                            productionEnabled = production,
                            complianceAuthorized = false,
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun `eligible notification is independent of the action outcome`() {
        assertTrue(
            AutoAcceptPolicy.shouldNotifyEligible(
                eligibility = Eligibility.ELIGIBLE,
                farePaise = 6_000L,
                notificationsEnabled = true,
                testMode = false,
                monitoringActive = true,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.shouldNotifyEligible(
                eligibility = Eligibility.IGNORED,
                farePaise = 6_000L,
                notificationsEnabled = true,
                testMode = false,
                monitoringActive = true,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.shouldNotifyEligible(
                eligibility = Eligibility.ELIGIBLE,
                farePaise = 6_000L,
                notificationsEnabled = false,
                testMode = false,
                monitoringActive = true,
            ),
        )
        assertFalse(
            AutoAcceptPolicy.shouldNotifyEligible(
                eligibility = Eligibility.ELIGIBLE,
                farePaise = 6_000L,
                notificationsEnabled = true,
                testMode = true,
                monitoringActive = true,
            ),
        )
    }

    @Test
    fun `eligible uber fare reaches decision and dispatch but gate blocks real tap`() {
        val decision = evaluate(realPlatformActionsAllowed = false)

        assertTrue(decision.autoAcceptDecision)
        assertTrue(decision.dispatchReached)
        assertFalse(decision.safetyGateAllowsRealAction)
        assertTrue(decision.realPlatformActionBlocked)
        assertFalse(decision.realPlatformActionPerformed)
        assertEquals("blocked", AutoAcceptPolicy.safetyGateResult(decision))
        assertEquals(
            "blocked_by_safety_gate",
            AutoAcceptPolicy.dispatchResult(decision, hasActionTarget = true),
        )
    }

    @Test
    fun `gate allowed performs real action only when an action target exists`() {
        val withTarget = evaluate(
            realPlatformActionsAllowed = true,
            hasActionTarget = true,
        )
        assertTrue(withTarget.autoAcceptDecision)
        assertTrue(withTarget.safetyGateAllowsRealAction)
        assertFalse(withTarget.realPlatformActionBlocked)
        assertTrue(withTarget.realPlatformActionPerformed)
        assertEquals("allowed", AutoAcceptPolicy.safetyGateResult(withTarget))

        val withoutTarget = evaluate(
            realPlatformActionsAllowed = true,
            hasActionTarget = false,
        )
        assertTrue(withoutTarget.autoAcceptDecision)
        assertFalse(withoutTarget.realPlatformActionPerformed)
        assertEquals(
            "no_action_target",
            AutoAcceptPolicy.dispatchResult(withoutTarget, hasActionTarget = false),
        )
    }

    @Test
    fun `rapido and ola are supported platforms`() {
        for (platform in listOf(RidePlatform.RAPIDO, RidePlatform.OLA)) {
            val decision = evaluate(
                platform = platform,
                realPlatformActionsAllowed = true,
            )
            assertTrue(decision.platformSupported)
            assertTrue(decision.autoAcceptDecision)
            assertTrue(decision.realPlatformActionPerformed)
        }
    }

    @Test
    fun `below minimum ignored offer never decides or dispatches`() {
        val decision = evaluate(eligibility = Eligibility.IGNORED, farePaise = 2_999L)

        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
        assertFalse(decision.realPlatformActionBlocked)
        assertEquals("not_reached", AutoAcceptPolicy.safetyGateResult(decision))
        assertEquals(
            "not_reached",
            AutoAcceptPolicy.dispatchResult(decision, hasActionTarget = true),
        )
    }

    @Test
    fun `rejected offer never decides`() {
        val decision = evaluate(eligibility = Eligibility.REJECTED, farePaise = null)

        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
    }

    @Test
    fun `manual review offer never decides`() {
        val decision = evaluate(eligibility = Eligibility.MANUAL_REVIEW, farePaise = null)

        assertFalse(decision.autoAcceptDecision)
    }

    @Test
    fun `null or zero fare never decides`() {
        assertFalse(evaluate(farePaise = null).autoAcceptDecision)
        assertFalse(evaluate(farePaise = 0L).autoAcceptDecision)
        assertFalse(evaluate(farePaise = -100L).autoAcceptDecision)
    }

    @Test
    fun `missing pickup distance blocks automatic acceptance`() {
        val decision = evaluate(pickupDistanceKm = null)

        assertFalse(decision.pickupDistanceAvailable)
        assertFalse(decision.pickupWithinLimit)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
    }

    @Test
    fun `pickup distance beyond configured limit blocks automatic acceptance`() {
        val decision = evaluate(pickupDistanceKm = 3.4, maxPickupDistanceKm = 2.0)

        assertTrue(decision.pickupDistanceAvailable)
        assertFalse(decision.pickupWithinLimit)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.realPlatformActionPerformed)
    }

    @Test
    fun `expired offer never decides`() {
        val decision = evaluate(offerExpired = true)

        assertTrue(decision.offerExpired)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
    }

    @Test
    fun `duplicate offer never decides or dispatches`() {
        val decision = evaluate(duplicate = true)

        assertTrue(decision.duplicate)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
        assertFalse(decision.realPlatformActionBlocked)
    }

    @Test
    fun `same offer with ocr variations dedupes and never dispatches twice`() {
        val firstText =
            "Uber Bike fare \u20B958 pickup 12 Main St drop 5 Park Ave order 1234567890"
        val secondText =
            "Uber Bike fare \u20B958.00 pickup 12 Main St drop 5 Park Ave order 9876543210"
        val firstFingerprint = TextNormalizer.fingerprint(
            RidePlatform.UBER,
            5_800L,
            firstText,
        )
        val secondFingerprint = TextNormalizer.fingerprint(
            RidePlatform.UBER,
            5_800L,
            secondText,
        )

        assertEquals(firstFingerprint, secondFingerprint)
        val duplicate = OfferDedupePolicy.isDuplicate(
            platform = "uber",
            fingerprint = secondFingerprint,
            dedupeKey = "",
            detectedAt = 1_000_000L,
            existing = sequenceOf(
                OfferDedupePolicy.Entry(
                    platform = "uber",
                    fingerprint = firstFingerprint,
                    detectedAt = 999_000L,
                ),
            ),
        )
        assertTrue(duplicate)

        val decision = evaluate(duplicate = duplicate)
        assertTrue(decision.duplicate)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
        assertEquals("not_reached", AutoAcceptPolicy.safetyGateResult(decision))
    }

    @Test
    fun `recent processed offer is deduped for the longer processed window`() {
        val now = 1_000_000L
        val duplicate = OfferDedupePolicy.isDuplicate(
            platform = "uber",
            fingerprint = "uber|5800|abc",
            dedupeKey = "",
            detectedAt = now,
            existing = sequenceOf(
                OfferDedupePolicy.Entry(
                    platform = "uber",
                    fingerprint = "uber|5800|abc",
                    detectedAt = now - OfferDedupePolicy.TTL_MS - 1_000L,
                ),
            ),
            ttlMs = 10 * 60 * 1000L,
        )
        assertTrue(duplicate)
    }

    @Test
    fun `disabled decision never decides`() {
        val decision = evaluate(decisionEnabled = false)

        assertFalse(decision.decisionEnabled)
        assertFalse(decision.autoAcceptDecision)
        assertFalse(decision.dispatchReached)
    }

    @Test
    fun `unknown platform package is not a ride platform`() {
        assertEquals(null, RidePlatform.fromPackage("com.example.notarideapp"))
        assertEquals(null, RidePlatform.fromPackage("com.android.systemui"))
    }

    @Test
    fun `rider side uber package is rejected as a driver platform`() {
        assertEquals(null, RidePlatform.fromPackage("com.ubercab"))
        assertEquals(
            RidePlatform.UBER,
            RidePlatform.fromPackage("com.ubercab.driver"),
        )
    }
}
