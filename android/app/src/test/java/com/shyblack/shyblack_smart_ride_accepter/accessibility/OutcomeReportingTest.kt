package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 (UNIT): reason codes are reporting only. Each test builds the
 * decision with the real [AutoAcceptPolicy] and checks the reported code.
 */
class OutcomeReportingTest {
    private fun decision(
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        pickupKm: Double? = 1.0,
        maxKm: Double = 2.0,
        decisionEnabled: Boolean = true,
        duplicate: Boolean = false,
        expired: Boolean = false,
    ) = AutoAcceptPolicy.evaluate(
        eligibility = eligibility,
        platform = RidePlatform.RAPIDO,
        farePaise = 5_000L,
        pickupDistanceKm = pickupKm,
        maxPickupDistanceKm = maxKm,
        decisionEnabled = decisionEnabled,
        duplicate = duplicate,
        offerExpired = expired,
        realPlatformActionsAllowed = true,
        hasActionTarget = true,
    )

    private fun code(
        eligibility: Eligibility = Eligibility.ELIGIBLE,
        d: AutoAcceptDecision = decision(eligibility = eligibility),
        expired: Boolean = false,
        exceeds: Boolean = false,
        testMode: Boolean = false,
        autoSupported: Boolean = true,
        production: Boolean = true,
    ) = DecisionReason.code(eligibility, d, expired, exceeds, testMode, autoSupported, production)

    @Test
    fun approvedOnlyWhenThePolicyApproved() {
        assertTrue(decision().autoAcceptDecision)
        assertEquals(DecisionReason.APPROVED, code())
    }

    @Test
    fun unreadablePickupIsReportedNotHidden() {
        // External-user hypothesis 1: fare passes, pickup missing, fail closed.
        val d = decision(pickupKm = null)
        assertFalse(d.autoAcceptDecision)
        assertEquals(DecisionReason.PICKUP_UNREADABLE, code(d = d))
    }

    @Test
    fun eachNonApprovalReasonIsDistinct() {
        assertEquals(DecisionReason.DUPLICATE, code(d = decision(duplicate = true)))
        assertEquals(
            DecisionReason.TEST_MODE,
            code(d = decision(decisionEnabled = false), testMode = true),
        )
        assertEquals(
            DecisionReason.PLATFORM_MANUAL_ONLY,
            code(d = decision(decisionEnabled = false), autoSupported = false),
        )
        assertEquals(
            DecisionReason.AUTO_ACCEPT_OFF,
            code(d = decision(decisionEnabled = false), production = false),
        )
        assertEquals(DecisionReason.PICKUP_OVER_LIMIT, code(d = decision(pickupKm = 3.0)))
        assertEquals(DecisionReason.OFFER_EXPIRED, code(d = decision(expired = true)))
    }

    @Test
    fun ineligibleOffersReportTheEligibilityReason() {
        assertEquals(DecisionReason.FARE_BELOW_MINIMUM, code(Eligibility.IGNORED))
        assertEquals(DecisionReason.FARE_AMBIGUOUS, code(Eligibility.MANUAL_REVIEW))
        assertEquals(DecisionReason.OFFER_EXPIRED, code(Eligibility.REJECTED, expired = true))
        assertEquals(DecisionReason.PICKUP_OVER_LIMIT, code(Eligibility.REJECTED, exceeds = true))
        assertEquals(DecisionReason.FARE_UNREADABLE, code(Eligibility.REJECTED))
    }

    @Test
    fun sanitizeKeepsMachineCodesOnly() {
        assertEquals(
            "failed_foreground_platform_conflict:com.ubercab.driver",
            StateEventDetail.sanitize("failed_foreground_platform_conflict:com.ubercab.driver"),
        )
        assertEquals("failed_confirmation_stale:ageMs=140", StateEventDetail.sanitize("failed_confirmation_stale:ageMs=140"))
        // Quotes, newlines, rupee signs, @ and slashes are stripped; length capped.
        val dirty = StateEventDetail.sanitize("boom \"12 MG Road\"\n₹99 a@b.c /x")!!
        assertFalse(dirty.contains("\""))
        assertFalse(dirty.contains("\n"))
        assertFalse(dirty.contains("₹"))
        assertFalse(dirty.contains("@"))
        assertTrue(StateEventDetail.sanitize("x".repeat(500))!!.length <= 120)
        assertNull(StateEventDetail.sanitize(null))
        assertNull(StateEventDetail.sanitize("\"\""))
    }

    @Test
    fun blockedReasonsCarryTheBlockedStage() {
        for (reason in listOf(
            "failed_dispatch_not_authorized",
            CallSafetyPolicy.BLOCK_REASON,
            "failed_stale_action_node",
            "failed_node_not_actionable",
            "failed_action_label_stale",
            "failed_stale_offer_window",
            "failed_duplicate_dispatch_suppressed",
            DispatchFreshnessPolicy.CHANGED_REASON,
        )) {
            val detail = StateEventDetail.blocked(reason)
            assertEquals(OutcomeStage.DISPATCH_BLOCKED, detail.stage)
            assertEquals(reason, detail.reason)
            assertNull(detail.actionMethod)
        }
    }

    @Test
    fun dispatchDetailNamesTheMethodButNeverClaimsAcceptance() {
        val node = StateEventDetail.dispatch(ActionMethod.NODE, "click_executed")
        assertEquals(OutcomeStage.DISPATCH, node.stage)
        assertEquals("node", node.actionMethod)
        assertNull(node.verificationResult)
        val gesture = StateEventDetail.dispatch(ActionMethod.GESTURE, "gesture_completed")
        assertEquals("gesture", gesture.actionMethod)
        assertNull(gesture.verificationResult)
    }

    @Test
    fun readinessNeverClaimsUberOrOla() {
        assertEquals(PlatformReadiness.MANUAL_ONLY, PlatformReadiness.evidence("uber"))
        assertEquals(PlatformReadiness.UNVERIFIED, PlatformReadiness.evidence("ola"))
        assertEquals(PlatformReadiness.VERIFIED_ONE_DEVICE, PlatformReadiness.evidence("rapido"))
    }
}
