package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** H3 / compliance: SIMULATED pipeline from decision to lifecycle state. */
class AcceptancePipelineTest {
    private fun decision(
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        decisionEnabled: Boolean = true,
        realAllowed: Boolean = false,
        hasTarget: Boolean = true,
    ) = AutoAcceptPolicy.evaluate(
        eligibility = eligibility,
        platform = RidePlatform.UBER,
        farePaise = 9_000L,
        pickupDistanceKm = 1.0,
        maxPickupDistanceKm = 2.0,
        decisionEnabled = decisionEnabled,
        duplicate = false,
        offerExpired = false,
        realPlatformActionsAllowed = realAllowed,
        hasActionTarget = hasTarget,
    )

    @Test
    fun `compliance gate is enabled in this build and permits only requested actions`() {
        // Owner decisions: enabled 2026-12-11, disabled 2026-12-12,
        // re-enabled 2026-12-13. The gate-off branch stays tested below.
        assertTrue(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        assertTrue(ComplianceGate.permits(requested = true))
        assertFalse(ComplianceGate.permits(requested = false))
        assertFalse(ComplianceGate.permits(requested = true, authorized = false))
        assertTrue(ComplianceGate.permits(requested = true, authorized = true))
    }

    @Test
    fun `eligible offer without automatic decision requires the driver`() {
        val d = decision(decisionEnabled = false)
        assertEquals("driverActionRequired", AcceptancePipeline.initialState(Eligibility.ELIGIBLE, d))
        assertNull(AcceptancePipeline.dispatchOutcome(d, hasActionTarget = true))
    }

    @Test
    fun `ineligible and rejected offers keep their states`() {
        assertEquals(
            "ineligible",
            AcceptancePipeline.initialState(Eligibility.IGNORED, decision(Eligibility.IGNORED)),
        )
        assertEquals(
            "rejected",
            AcceptancePipeline.initialState(Eligibility.REJECTED, decision(Eligibility.REJECTED)),
        )
    }

    @Test
    fun `authorized decision requests a real dispatch only in an authorized build`() {
        val d = decision(realAllowed = true)
        assertEquals("acceptanceAuthorized", AcceptancePipeline.initialState(Eligibility.ELIGIBLE, d))
        val outcome = AcceptancePipeline.dispatchOutcome(d, hasActionTarget = true, complianceAuthorized = true)!!
        assertEquals(AcceptanceLifecycle.ACTION_REQUESTED, outcome.state)
        assertTrue(outcome.realDispatch)
        // Shipped build (gate on since 2026-12-13): the same decision is dispatched.
        val shipped = AcceptancePipeline.dispatchOutcome(d, hasActionTarget = true)!!
        assertTrue(shipped.realDispatch)
        // With the gate off it would never be dispatched.
        val gateOff = AcceptancePipeline.dispatchOutcome(d, hasActionTarget = true, complianceAuthorized = false)!!
        assertFalse(gateOff.realDispatch)
        assertEquals("simulated_not_executed:blocked_by_compliance_gate", gateOff.reason)
    }

    @Test
    fun `with the compliance gate off an authorized decision is only simulated`() {
        val outcome = AcceptancePipeline.dispatchOutcome(
            decision(realAllowed = true),
            hasActionTarget = true,
            complianceAuthorized = false,
        )!!
        assertEquals(AcceptanceLifecycle.ACTION_SIMULATED, outcome.state)
        assertFalse(outcome.realDispatch)
        assertEquals("simulated_not_executed:blocked_by_compliance_gate", outcome.reason)
    }

    @Test
    fun `missing target is blocked not simulated`() {
        val outcome = AcceptancePipeline.dispatchOutcome(decision(), hasActionTarget = false)!!
        assertEquals(AcceptanceLifecycle.ACTION_BLOCKED, outcome.state)
        assertFalse(outcome.realDispatch)
    }

    @Test
    fun `with hypothetical authorization the safety gate still blocks`() {
        val blocked = AcceptancePipeline.dispatchOutcome(
            decision(realAllowed = false),
            hasActionTarget = true,
            complianceAuthorized = true,
        )!!
        assertEquals(AcceptanceLifecycle.ACTION_BLOCKED, blocked.state)
        assertEquals("blocked_by_safety_gate", blocked.reason)

        val requested = AcceptancePipeline.dispatchOutcome(
            decision(realAllowed = true),
            hasActionTarget = true,
            complianceAuthorized = true,
        )!!
        assertEquals(AcceptanceLifecycle.ACTION_REQUESTED, requested.state)
        assertTrue(requested.realDispatch)
    }

    @Test
    fun `lifecycle only moves forward and terminal states are final`() {
        val l = AcceptanceLifecycle
        assertTrue(l.canTransition(null, AcceptanceLifecycle.ELIGIBLE_MANUAL))
        assertTrue(l.canTransition(AcceptanceLifecycle.ACCEPTANCE_AUTHORIZED, AcceptanceLifecycle.ACTION_SIMULATED))
        assertTrue(l.canTransition(AcceptanceLifecycle.ACTION_ATTEMPTED, AcceptanceLifecycle.ACTION_EXECUTED))
        assertTrue(l.canTransition(AcceptanceLifecycle.ACTION_EXECUTED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        assertTrue(l.canTransition(AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        // Replay of an older event is a no-op.
        assertFalse(l.canTransition(AcceptanceLifecycle.ACTION_EXECUTED, AcceptanceLifecycle.ACTION_ATTEMPTED))
        assertFalse(l.canTransition(AcceptanceLifecycle.ACTION_EXECUTED, AcceptanceLifecycle.ACTION_EXECUTED))
        // Terminal states never change.
        assertFalse(l.canTransition(AcceptanceLifecycle.ACTION_SIMULATED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        assertFalse(l.canTransition(AcceptanceLifecycle.ACTION_BLOCKED, AcceptanceLifecycle.ACTION_EXECUTED))
        assertFalse(l.canTransition(AcceptanceLifecycle.ACCEPTED_CONFIRMED, AcceptanceLifecycle.ACCEPTANCE_FAILED))
        // Confirmation can never be claimed without an executed action.
        assertFalse(l.canTransition(AcceptanceLifecycle.ACCEPTANCE_AUTHORIZED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
        assertFalse(l.canTransition(AcceptanceLifecycle.ACTION_ATTEMPTED, AcceptanceLifecycle.ACCEPTED_CONFIRMED))
    }

    @Test
    fun `wire names round trip`() {
        for (state in AcceptanceLifecycle.entries) {
            assertEquals(state, AcceptanceLifecycle.fromWire(state.wireName))
        }
        assertNull(AcceptanceLifecycle.fromWire("nonsense"))
    }

    @Test
    fun `verification outcomes never claim acceptance without confirmation`() {
        assertEquals(
            AcceptanceLifecycle.ACCEPTED_CONFIRMED,
            AcceptancePipeline.verificationState(AcceptanceConfirmationPolicy.Outcome.CONFIRMED),
        )
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED,
            AcceptancePipeline.verificationState(AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING),
        )
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED,
            AcceptancePipeline.verificationState(AcceptanceConfirmationPolicy.Outcome.UNVERIFIED),
        )
        assertEquals(
            AcceptanceLifecycle.ACCEPTANCE_FAILED,
            AcceptancePipeline.verificationState(AcceptanceConfirmationPolicy.Outcome.FAILED),
        )
    }
}
