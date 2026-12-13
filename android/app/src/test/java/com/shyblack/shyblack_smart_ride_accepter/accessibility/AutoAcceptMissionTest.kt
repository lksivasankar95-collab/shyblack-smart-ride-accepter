package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auto-accept mission (2026-12-11): evaluation to the real-dispatch decision,
 * plus the OCR assist rule. Since 2026-12-12 the shipped compliance gate is
 * OFF; tests of the dispatch logic pass `complianceAuthorized = true`
 * explicitly (a hypothetical authorized build), and
 * `shipped build never dispatches` covers the real build.
 * UNIT tests only: no device, no platform interaction.
 */
class AutoAcceptMissionTest {
    private val uberOffer = "Uber\nSaver\n₹162.17\n4 min (1.2 km)\n18 min (8.1 km)\nMatch"

    private fun shippedDecision(
        text: String = uberOffer,
        productionEnabled: Boolean = true,
        duplicate: Boolean = false,
        hasTarget: Boolean = true,
        minimumPaise: Long = 5_000L,
        maxPickupKm: Double = 2.0,
        complianceAuthorized: Boolean = true,
    ): Pair<OfferEvaluation, AutoAcceptDecision> {
        val details = UberOrderDetectionEngine.extract(text, true, "MATCH", true)
        val evaluation = OfferEvaluator.evaluate(
            text, RidePlatform.UBER, details, minimumPaise, maxPickupKm, false,
        )
        val decision = AutoAcceptPolicy.evaluate(
            eligibility = evaluation.eligibility,
            platform = RidePlatform.UBER,
            farePaise = evaluation.reading.farePaise,
            pickupDistanceKm = evaluation.pickup.distanceKm,
            maxPickupDistanceKm = maxPickupKm,
            decisionEnabled = AutoAcceptPolicy.decisionEnabled(
                testMode = false,
                testDecisionEnabled = false,
                productionEnabled = productionEnabled,
            ),
            duplicate = duplicate,
            offerExpired = evaluation.offerExpired,
            realPlatformActionsAllowed = AutoAcceptPolicy.realActionsAuthorized(
                testMode = false,
                testRealActionsAllowed = false,
                productionEnabled = productionEnabled,
                complianceAuthorized = complianceAuthorized,
            ),
            hasActionTarget = hasTarget,
        )
        return evaluation to decision
    }

    @Test
    fun `auto accept enabled eligible offer requests a real dispatch`() {
        val (evaluation, decision) = shippedDecision()
        assertEquals(Eligibility.ELIGIBLE, evaluation.eligibility)
        assertTrue(decision.autoAcceptDecision)
        assertEquals("real_action_dispatched", AutoAcceptPolicy.dispatchResult(decision, true))
        val outcome = AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true, complianceAuthorized = true)!!
        assertTrue(outcome.realDispatch)
        assertEquals(AcceptanceLifecycle.ACTION_REQUESTED, outcome.state)
    }

    @Test
    fun `auto accept disabled never dispatches`() {
        val (_, decision) = shippedDecision(productionEnabled = false)
        assertFalse(decision.autoAcceptDecision)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `fare below minimum never dispatches`() {
        val (evaluation, decision) = shippedDecision(minimumPaise = 20_000L)
        assertEquals(Eligibility.IGNORED, evaluation.eligibility)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `pickup beyond the limit never dispatches`() {
        val (evaluation, decision) = shippedDecision(maxPickupKm = 1.0)
        assertEquals(Eligibility.REJECTED, evaluation.eligibility)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `missing pickup distance never dispatches`() {
        val (_, decision) = shippedDecision(text = "Uber\nSaver\n₹162.17\nMatch")
        assertFalse(decision.pickupDistanceAvailable)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `duplicate offer never dispatches`() {
        val (_, decision) = shippedDecision(duplicate = true)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `missing action target is a dispatch failure not a tap`() {
        val (_, decision) = shippedDecision(hasTarget = false)
        val outcome = AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = false)!!
        assertFalse(outcome.realDispatch)
        assertEquals(AcceptanceLifecycle.ACTION_BLOCKED, outcome.state)
        assertEquals("no_action_target", outcome.reason)
    }

    @Test
    fun `platform rejection after the tap is recorded as failed`() {
        val outcome = AcceptanceConfirmationPolicy.classify(
            RidePlatform.UBER,
            listOf("This request is no longer available"),
            "MATCH",
        )
        assertEquals(AcceptanceConfirmationPolicy.Outcome.FAILED, outcome)
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_FAILED,
            AcceptancePipeline.verificationState(outcome),
        )
    }

    @Test
    fun `platform confirmation after the tap is recorded as confirmed`() {
        val outcome = AcceptanceConfirmationPolicy.classify(
            RidePlatform.UBER,
            listOf("Picking up Rider\nHeading to pickup"),
            "MATCH",
        )
        assertEquals(AcceptanceConfirmationPolicy.Outcome.CONFIRMED, outcome)
        assertEquals(
            AcceptanceLifecycle.ACCEPTED_CONFIRMED,
            AcceptancePipeline.verificationState(outcome),
        )
    }

    @Test
    fun `a tap alone is never a confirmed acceptance`() {
        val outcome = AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, emptyList(), "MATCH")
        assertEquals(AcceptanceConfirmationPolicy.Outcome.UNVERIFIED, outcome)
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED,
            AcceptancePipeline.verificationState(outcome),
        )
    }

    // --- OCR assist ---------------------------------------------------------

    private fun assist(
        enabled: Boolean = true,
        testMode: Boolean = false,
        ocrSupported: Boolean = true,
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        hasTarget: Boolean = false,
        pickupKm: Double? = null,
        expired: Boolean = false,
    ) = OcrAssistPolicy.needsAssist(enabled, testMode, ocrSupported, eligibility, hasTarget, pickupKm, expired)

    @Test
    fun `ocr assist runs for an eligible offer without target or pickup`() {
        assertTrue(assist(hasTarget = false, pickupKm = 1.0))
        assertTrue(assist(hasTarget = true, pickupKm = null))
        assertTrue(assist(hasTarget = false, pickupKm = null))
    }

    @Test
    fun `ocr assist is skipped when accessibility already has target and pickup`() {
        assertFalse(assist(hasTarget = true, pickupKm = 1.2))
    }

    @Test
    fun `ocr assist never runs with auto accept off, in test mode or without ocr`() {
        assertFalse(assist(enabled = false))
        assertFalse(assist(testMode = true))
        assertFalse(assist(ocrSupported = false))
    }

    @Test
    fun `ocr assist never runs for ineligible or expired offers`() {
        assertFalse(assist(eligibility = Eligibility.IGNORED))
        assertFalse(assist(eligibility = Eligibility.REJECTED))
        assertFalse(assist(eligibility = Eligibility.MANUAL_REVIEW))
        assertFalse(assist(expired = true))
    }

    // Behaviour change (live 2026-12-11): a validated 0.0 km pickup is known.
    @Test
    fun `negative or non finite pickup counts as missing for assist`() {
        assertTrue(assist(hasTarget = true, pickupKm = -1.0))
        assertTrue(assist(hasTarget = true, pickupKm = Double.NaN))
        assertFalse(assist(hasTarget = true, pickupKm = 0.0))
    }

    // Layout of the genuine Uber card seen on the device at 06:47 on
    // 2026-12-11 (unlabelled icon rows), with placeholder addresses.
    private val zeroPickupOffer =
        "Bike | 0% Tax\n₹76.60\nCash payment\n5.00\n2 min (0 km)\nPlace A\n11 mins (6.1 km)\nPlace B\nMatch"

    @Test
    fun `uber zero km pickup with short eta is eligible and dispatches`() {
        val (evaluation, decision) = shippedDecision(text = zeroPickupOffer)
        assertEquals(Eligibility.ELIGIBLE, evaluation.eligibility)
        assertEquals(0.0, evaluation.pickup.distanceKm!!, 0.0)
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, evaluation.pickup.status)
        assertTrue(decision.pickupWithinLimit)
        assertTrue(decision.autoAcceptDecision)
        assertTrue(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true, complianceAuthorized = true)!!.realDispatch)
    }

    @Test
    fun `shipped build dispatches only with production auto accept on`() {
        // Gate re-enabled 2026-12-13 (owner instruction).
        val (evaluation, decision) = shippedDecision(
            complianceAuthorized = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
        )
        assertEquals(Eligibility.ELIGIBLE, evaluation.eligibility)
        assertTrue(decision.realPlatformActionPerformed)
        assertTrue(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true)!!.realDispatch)
        val (_, off) = shippedDecision(productionEnabled = false)
        assertFalse(off.realPlatformActionPerformed)
        assertNull(AcceptancePipeline.dispatchOutcome(off, hasActionTarget = true))
    }

    @Test
    fun `with the gate off nothing dispatches even with production auto accept on`() {
        val (_, decision) = shippedDecision(complianceAuthorized = false)
        assertFalse(decision.realPlatformActionPerformed)
        val outcome = AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true, complianceAuthorized = false)
        assertTrue(outcome == null || !outcome.realDispatch)
    }

    @Test
    fun `zero km with a long eta stays invalid and never dispatches`() {
        val text = zeroPickupOffer.replace("2 min (0 km)", "16 min (0 km)")
        val (evaluation, decision) = shippedDecision(text = text)
        assertNull(evaluation.pickup.distanceKm)
        assertFalse(decision.autoAcceptDecision)
        assertNull(AcceptancePipeline.dispatchOutcome(decision, hasActionTarget = true))
    }

    @Test
    fun `zero km without an eta on the same row stays invalid`() {
        val text = zeroPickupOffer.replace("2 min (0 km)", "2 min\n(0 km)")
        val (evaluation, decision) = shippedDecision(text = text)
        assertNull(evaluation.pickup.distanceKm)
        assertFalse(decision.autoAcceptDecision)
    }

    @Test
    fun `two digit eta is not read as its last digit`() {
        val text = zeroPickupOffer.replace("2 min (0 km)", "12 min (0 km)")
        assertNull(shippedDecision(text = text).first.pickup.distanceKm)
    }

    @Test
    fun `labelled zero pickup with short eta is known`() {
        val result = PickupDistancePolicy.resolveResult("Pickup: 1 min (0 km)\nDrop: 20 min (9 km)", "0 km")
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, result.status)
        assertEquals(0.0, result.distanceKm!!, 0.0)
    }

    @Test
    fun `zero pickup never bypasses the limit for other rows`() {
        // The drop row's 6.1 km is never used as the pickup.
        val (evaluation, _) = shippedDecision(text = zeroPickupOffer, maxPickupKm = 1.0)
        assertEquals(0.0, evaluation.pickup.distanceKm!!, 0.0)
        assertFalse(evaluation.pickupExceeds)
    }
}
