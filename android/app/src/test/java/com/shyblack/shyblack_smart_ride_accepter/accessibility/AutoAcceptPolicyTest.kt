package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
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
        decisionEnabled: Boolean = true,
        duplicate: Boolean = false,
        realPlatformActionsAllowed: Boolean = false,
        hasActionNode: Boolean = true,
    ) = AutoAcceptPolicy.evaluate(
        eligibility = eligibility,
        platform = platform,
        farePaise = farePaise,
        decisionEnabled = decisionEnabled,
        duplicate = duplicate,
        realPlatformActionsAllowed = realPlatformActionsAllowed,
        hasActionNode = hasActionNode,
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
            AutoAcceptPolicy.dispatchResult(decision, hasActionNode = true),
        )
    }

    @Test
    fun `gate allowed performs real action only when an action node exists`() {
        val withNode = evaluate(realPlatformActionsAllowed = true, hasActionNode = true)
        assertTrue(withNode.autoAcceptDecision)
        assertTrue(withNode.safetyGateAllowsRealAction)
        assertFalse(withNode.realPlatformActionBlocked)
        assertTrue(withNode.realPlatformActionPerformed)
        assertEquals("allowed", AutoAcceptPolicy.safetyGateResult(withNode))

        val withoutNode = evaluate(realPlatformActionsAllowed = true, hasActionNode = false)
        assertTrue(withoutNode.autoAcceptDecision)
        assertFalse(withoutNode.realPlatformActionPerformed)
        assertEquals(
            "no_action_node",
            AutoAcceptPolicy.dispatchResult(withoutNode, hasActionNode = false),
        )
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
            AutoAcceptPolicy.dispatchResult(decision, hasActionNode = true),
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
    fun `non uber platform never decides`() {
        assertFalse(evaluate(platform = RidePlatform.RAPIDO).autoAcceptDecision)
        assertFalse(evaluate(platform = RidePlatform.OLA).autoAcceptDecision)
    }

    @Test
    fun `null or zero fare never decides`() {
        assertFalse(evaluate(farePaise = null).autoAcceptDecision)
        assertFalse(evaluate(farePaise = 0L).autoAcceptDecision)
        assertFalse(evaluate(farePaise = -100L).autoAcceptDecision)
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
