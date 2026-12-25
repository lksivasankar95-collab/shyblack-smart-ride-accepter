package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Explicit acceptance lifecycle (H3). Each value is persisted by its
 * [wireName], which matches the Dart `AcceptanceState` enum names.
 *
 *  - [ELIGIBLE_MANUAL]: offer meets the rules; the driver must act (no automatic decision).
 *  - [ACCEPTANCE_AUTHORIZED]: automatic decision made and authorized to request an action.
 *  - [ACTION_REQUESTED]: an action was requested from the dispatcher.
 *  - [ACTION_ATTEMPTED]: a real dispatch was started.
 *  - [ACTION_BLOCKED]: dispatch refused (compliance gate, stale target, safety gate).
 *  - [ACTION_SIMULATED]: mock dispatcher recorded the intended action; nothing was tapped.
 *  - [ACTION_EXECUTED]: the platform reported the tap was performed (not proof of acceptance).
 *  - [ACCEPTED_CONFIRMED]: independent platform evidence confirmed the acceptance.
 *  - [ACCEPTANCE_FAILED]: the attempt failed or the offer was lost.
 *  - [ACCEPTANCE_UNVERIFIED]: outcome could not be established.
 *  - [DRIVER_ACCEPTED_CONFIRMED] (2026-12-19): the DRIVER accepted the offer
 *    themselves and the platform's own screen confirmed it
 *    (ManualAcceptancePolicy). ShyBlack's input is never credited with it,
 *    and it never counts as [ACCEPTED_CONFIRMED].
 */
enum class AcceptanceLifecycle(val wireName: String, val rank: Int, val terminal: Boolean) {
    ELIGIBLE_MANUAL("driverActionRequired", 10, false),
    ACCEPTANCE_AUTHORIZED("acceptanceAuthorized", 20, false),
    ACTION_REQUESTED("acceptancePending", 30, false),
    ACTION_ATTEMPTED("actionAttempted", 40, false),
    ACTION_BLOCKED("actionBlocked", 50, true),
    ACTION_SIMULATED("actionSimulated", 50, true),
    ACTION_EXECUTED("actionExecuted", 50, false),
    ACCEPTANCE_UNVERIFIED("acceptanceUnverified", 60, false),
    ACCEPTANCE_FAILED("acceptanceFailed", 70, true),
    ACCEPTED_CONFIRMED("acceptedConfirmed", 80, true),
    DRIVER_ACCEPTED_CONFIRMED("driverAcceptedConfirmed", 80, true),
    ;

    companion object {
        fun fromWire(value: String?): AcceptanceLifecycle? =
            entries.firstOrNull { it.wireName == value }

        /**
         * Transitions only move forward. A terminal state is never left,
         * replaying an older event is a no-op, and confirmation can only
         * follow an executed or unverified action.
         */
        fun canTransition(from: AcceptanceLifecycle?, to: AcceptanceLifecycle): Boolean {
            if (from == to) return false
            if (to == DRIVER_ACCEPTED_CONFIRMED) return from in DRIVER_ACCEPT_FROM
            if (from == null) return true
            if (from.terminal) return false
            if (to == ACCEPTED_CONFIRMED &&
                from != ACTION_EXECUTED && from != ACCEPTANCE_UNVERIFIED
            ) {
                return false
            }
            return to.rank > from.rank
        }

        /**
         * States after which the driver may still have accepted by hand:
         * nothing was tapped (manual, blocked, simulated), or ShyBlack's tap
         * was delivered but not confirmed. ACTION_BLOCKED / ACTION_SIMULATED
         * are terminal for ShyBlack's own action, not for the driver's.
         * Never from ACCEPTED_CONFIRMED or ACCEPTANCE_FAILED (offer lost).
         */
        val DRIVER_ACCEPT_FROM: Set<AcceptanceLifecycle> = setOf(
            ELIGIBLE_MANUAL,
            ACTION_BLOCKED,
            ACTION_SIMULATED,
            ACTION_EXECUTED,
            ACCEPTANCE_UNVERIFIED,
        )
    }
}

/**
 * Pure mapping from a decision to lifecycle states (H3). The service persists
 * the offer with [initialState] *before* any action processing and before the
 * eligible-offer notification, then applies [dispatchOutcome].
 */
object AcceptancePipeline {
    data class DispatchOutcome(
        val state: AcceptanceLifecycle,
        val reason: String,
        /** True only when a real platform action may be attempted. */
        val realDispatch: Boolean,
    )

    fun initialState(eligibility: Eligibility, decision: AutoAcceptDecision): String =
        when {
            decision.autoAcceptDecision -> AcceptanceLifecycle.ACCEPTANCE_AUTHORIZED.wireName
            eligibility == Eligibility.ELIGIBLE ->
                AcceptanceLifecycle.ELIGIBLE_MANUAL.wireName
            eligibility == Eligibility.IGNORED -> "ineligible"
            else -> "rejected"
        }

    /**
     * Returns null when no automatic decision was made (the driver acts
     * manually). Without compliance authorization every decision ends as
     * [AcceptanceLifecycle.ACTION_SIMULATED] (a target existed and the mock
     * dispatcher recorded it) or [AcceptanceLifecycle.ACTION_BLOCKED].
     */
    fun dispatchOutcome(
        decision: AutoAcceptDecision,
        hasActionTarget: Boolean,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
        gateReason: String = AutoAcceptPolicy.SAFETY_GATE_REASON,
    ): DispatchOutcome? {
        if (!decision.autoAcceptDecision) return null
        if (!complianceAuthorized) {
            return if (hasActionTarget) {
                DispatchOutcome(
                    AcceptanceLifecycle.ACTION_SIMULATED,
                    "simulated_not_executed:" +
                        ComplianceGate.BLOCKED_REASON,
                    realDispatch = false,
                )
            } else {
                DispatchOutcome(AcceptanceLifecycle.ACTION_BLOCKED, "no_action_target", false)
            }
        }
        if (decision.realPlatformActionBlocked) {
            return DispatchOutcome(AcceptanceLifecycle.ACTION_BLOCKED, gateReason, false)
        }
        if (!hasActionTarget) {
            return DispatchOutcome(AcceptanceLifecycle.ACTION_BLOCKED, "no_action_target", false)
        }
        return DispatchOutcome(AcceptanceLifecycle.ACTION_REQUESTED, "real_action_requested", true)
    }

    /** Maps a verification result to the lifecycle (M4). */
    fun verificationState(outcome: AcceptanceConfirmationPolicy.Outcome): AcceptanceLifecycle =
        when (outcome) {
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED -> AcceptanceLifecycle.ACCEPTED_CONFIRMED
            AcceptanceConfirmationPolicy.Outcome.FAILED -> AcceptanceLifecycle.ACCEPTANCE_FAILED
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING,
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED -> AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED
        }
}
