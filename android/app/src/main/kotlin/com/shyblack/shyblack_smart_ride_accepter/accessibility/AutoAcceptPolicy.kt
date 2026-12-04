package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Pure decision/safety-gate policy for the Auto Accept pipeline.
 *
 * The isolated test configuration can enable the decision without enabling
 * production auto-accept. The safety gate is independent of the decision: even
 * when the decision is TRUE, a real Match/Accept/Confirm tap is only permitted
 * when [realPlatformActionsAllowed] is explicitly TRUE. The test configuration
 * always forces it to FALSE.
 */
data class AutoAcceptDecision(
    val decisionEnabled: Boolean,
    val duplicate: Boolean,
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

    fun evaluate(
        eligibility: Eligibility,
        platform: RidePlatform,
        farePaise: Long?,
        decisionEnabled: Boolean,
        duplicate: Boolean,
        realPlatformActionsAllowed: Boolean,
        hasActionNode: Boolean,
    ): AutoAcceptDecision {
        val eligible = eligibility == Eligibility.ELIGIBLE
        val validFare = farePaise != null && farePaise > 0L
        val isUber = platform == RidePlatform.UBER
        val decision = eligible && validFare && isUber && decisionEnabled && !duplicate
        val gateAllows = realPlatformActionsAllowed
        return AutoAcceptDecision(
            decisionEnabled = decisionEnabled,
            duplicate = duplicate,
            autoAcceptDecision = decision,
            dispatchReached = decision,
            safetyGateAllowsRealAction = gateAllows,
            realPlatformActionBlocked = decision && !gateAllows,
            realPlatformActionPerformed = decision && gateAllows && hasActionNode,
        )
    }

    fun safetyGateResult(decision: AutoAcceptDecision): String = when {
        !decision.autoAcceptDecision -> "not_reached"
        decision.realPlatformActionBlocked -> "blocked"
        else -> "allowed"
    }

    fun dispatchResult(decision: AutoAcceptDecision, hasActionNode: Boolean): String = when {
        !decision.autoAcceptDecision -> "not_reached"
        decision.realPlatformActionBlocked -> "blocked_by_safety_gate"
        !hasActionNode -> "no_action_node"
        else -> "real_action_dispatched"
    }
}
