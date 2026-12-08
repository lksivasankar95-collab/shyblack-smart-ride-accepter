package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Pure decision/safety-gate policy for the Auto Accept pipeline.
 *
 * Production actions are authorised only by the persisted production setting.
 * The isolated test configuration can enable the decision without enabling
 * production auto-accept; its separate real-action flag is always forced false.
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
)

object AutoAcceptPolicy {
    fun decisionEnabled(
        testMode: Boolean,
        testDecisionEnabled: Boolean,
        productionEnabled: Boolean,
    ): Boolean = if (testMode) testDecisionEnabled else productionEnabled

    fun realActionsAuthorized(
        testMode: Boolean,
        testRealActionsAllowed: Boolean,
        productionEnabled: Boolean,
    ): Boolean = if (testMode) testRealActionsAllowed else productionEnabled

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
        val platformSupported = platform in RidePlatform.entries
        val pickupDistanceAvailable = pickupDistanceKm != null &&
            pickupDistanceKm.isFinite() &&
            pickupDistanceKm > 0.0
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
    ): String = when {
        !decision.autoAcceptDecision -> "not_reached"
        decision.realPlatformActionBlocked -> "blocked_by_safety_gate"
        !hasActionTarget -> "no_action_target"
        else -> "real_action_dispatched"
    }
}
