package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.service.OfferNotificationPolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Pure decision/safety-gate policy for the Auto Accept pipeline.
 *
 * The *decision* (would this offer be accepted?) is separated from the
 * *action* (may a real tap be dispatched?). Real actions additionally require
 * [ComplianceGate] (re-enabled 2026-12-13 by owner instruction) and the
 * driver's confirmed production switch.
 *
 * Note: [AutoAcceptDecision.realPlatformActionPerformed] is NOT a statement
 * that an action happened. It only says the pre-dispatch gates would allow an
 * attempt. Whether an action was attempted/executed/blocked is recorded
 * separately through [AcceptanceLifecycle] after dispatch.
 */
data class AutoAcceptDecision(
    val decisionEnabled: Boolean,
    val duplicate: Boolean,
    val platformSupported: Boolean,
    val pickupDistanceAvailable: Boolean,
    val pickupWithinLimit: Boolean,
    val offerExpired: Boolean,
    val autoAcceptDecision: Boolean,
    val dispatchReached: Boolean,
    val safetyGateAllowsRealAction: Boolean,
    val realPlatformActionBlocked: Boolean,
    val realPlatformActionPerformed: Boolean,
) {
    /** Pre-dispatch permission for a real attempt; never evidence of an action. */
    val realActionAttemptPermitted: Boolean
        get() = realPlatformActionPerformed
}

object AutoAcceptPolicy {
    const val SAFETY_GATE_REASON = "blocked_by_safety_gate"

    fun decisionEnabled(
        testMode: Boolean,
        testDecisionEnabled: Boolean,
        productionEnabled: Boolean,
    ): Boolean = if (testMode) testDecisionEnabled else productionEnabled

    /**
     * Whether real platform actions are authorized. Always false unless the
     * compliance gate is authorized; [complianceAuthorized] exists only so
     * unit tests can verify the mode logic independently of the gate.
     */
    fun realActionsAuthorized(
        testMode: Boolean,
        testRealActionsAllowed: Boolean,
        productionEnabled: Boolean,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    ): Boolean {
        val requested = if (testMode) testRealActionsAllowed else productionEnabled
        return ComplianceGate.permits(requested, complianceAuthorized)
    }

    fun evaluate(
        eligibility: Eligibility,
        platform: RidePlatform,
        farePaise: Long?,
        pickupDistanceKm: Double?,
        maxPickupDistanceKm: Double?,
        decisionEnabled: Boolean,
        duplicate: Boolean,
        offerExpired: Boolean,
        realPlatformActionsAllowed: Boolean,
        hasActionTarget: Boolean,
    ): AutoAcceptDecision {
        val eligible = eligibility == Eligibility.ELIGIBLE
        val validFare = farePaise != null && farePaise > 0L
        // Capture-only platforms (Porter) are never supported for acceptance.
        val platformSupported = platform in OfferAdapters.actionable
        val pickupDistanceAvailable = pickupDistanceKm != null &&
            pickupDistanceKm.isFinite() &&
            pickupDistanceKm >= 0.0 // 0.0 only via PickupDistancePolicy short-ETA rule
        val pickupWithinLimit = pickupDistanceAvailable &&
            !PickupDistancePolicy.exceedsLimit(pickupDistanceKm, maxPickupDistanceKm)
        val decision = eligible &&
            validFare &&
            platformSupported &&
            pickupWithinLimit &&
            !offerExpired &&
            decisionEnabled &&
            !duplicate
        val gateAllows = realPlatformActionsAllowed
        return AutoAcceptDecision(
            decisionEnabled = decisionEnabled,
            duplicate = duplicate,
            platformSupported = platformSupported,
            pickupDistanceAvailable = pickupDistanceAvailable,
            pickupWithinLimit = pickupWithinLimit,
            offerExpired = offerExpired,
            autoAcceptDecision = decision,
            dispatchReached = decision,
            safetyGateAllowsRealAction = gateAllows,
            realPlatformActionBlocked = decision && !gateAllows,
            realPlatformActionPerformed = decision && gateAllows && hasActionTarget,
        )
    }

    fun safetyGateResult(decision: AutoAcceptDecision): String = when {
        !decision.autoAcceptDecision -> "not_reached"
        decision.realPlatformActionBlocked -> "blocked"
        else -> "allowed"
    }

    fun dispatchResult(
        decision: AutoAcceptDecision,
        hasActionTarget: Boolean,
        gateReason: String = SAFETY_GATE_REASON,
    ): String = when {
        !decision.autoAcceptDecision -> "not_reached"
        decision.realPlatformActionBlocked -> gateReason
        !hasActionTarget -> "no_action_target"
        else -> "real_action_dispatched"
    }

    /**
     * The eligible-offer notification depends only on eligibility, user
     * notification settings and offer uniqueness. Action outcome (blocked,
     * failed, simulated, executed) must never suppress it (H3), and since
     * 2026-12-12 neither does test mode (root cause of "no notifications").
     * The service uses [OfferNotificationPolicy] directly to also record why
     * a candidate was not delivered.
     */
    fun shouldNotifyEligible(
        eligibility: Eligibility,
        farePaise: Long?,
        notificationsEnabled: Boolean,
        monitoringActive: Boolean,
        uniqueOffer: Boolean,
    ): Boolean = notificationsEnabled &&
        OfferNotificationPolicy.isCandidate(
            eligible = eligibility == Eligibility.ELIGIBLE,
            farePaise = farePaise,
            monitoringActive = monitoringActive,
            uniqueOffer = uniqueOffer,
        )
}
