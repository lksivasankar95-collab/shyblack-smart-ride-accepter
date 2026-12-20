package com.shyblack.shyblack_smart_ride_accepter.action

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy
import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceLifecycle

/**
 * Normalized offer status of the multi-platform engine. It is a VIEW of the
 * existing persisted [AcceptanceLifecycle] (plus eligibility), not a second
 * state machine: [fromLifecycle] is the only mapping and the lifecycle's
 * forward-only rules stay authoritative.
 */
enum class RideOfferStatus {
    DETECTED,
    PARSED,
    ELIGIBLE,
    REJECTED,
    READY_TO_ACCEPT,
    ACTION_REQUESTED,
    ACTION_DISPATCHED,
    ACCEPTANCE_PENDING,
    ACCEPTED_CONFIRMED,
    ACCEPTANCE_FAILED,
    ACCEPTANCE_UNKNOWN,
    EXPIRED,
    MANUAL_REQUIRED,
    /** The driver accepted by hand; the platform's screen confirmed it. */
    DRIVER_ACCEPTED_CONFIRMED,
    ;

    companion object {
        fun fromLifecycle(state: AcceptanceLifecycle): RideOfferStatus = when (state) {
            AcceptanceLifecycle.ELIGIBLE_MANUAL -> MANUAL_REQUIRED
            AcceptanceLifecycle.ACCEPTANCE_AUTHORIZED -> READY_TO_ACCEPT
            AcceptanceLifecycle.ACTION_REQUESTED -> ACTION_REQUESTED
            AcceptanceLifecycle.ACTION_ATTEMPTED -> ACTION_REQUESTED
            // Blocked / simulated: nothing was tapped, the driver must act.
            AcceptanceLifecycle.ACTION_BLOCKED -> MANUAL_REQUIRED
            AcceptanceLifecycle.ACTION_SIMULATED -> MANUAL_REQUIRED
            AcceptanceLifecycle.ACTION_EXECUTED -> ACTION_DISPATCHED
            AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED -> ACCEPTANCE_UNKNOWN
            AcceptanceLifecycle.ACCEPTANCE_FAILED -> ACCEPTANCE_FAILED
            AcceptanceLifecycle.ACCEPTED_CONFIRMED -> ACCEPTED_CONFIRMED
            AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED -> DRIVER_ACCEPTED_CONFIRMED
        }

        /** Wire values used for rejected/ignored offers that never entered the lifecycle. */
        fun fromWire(wire: String?): RideOfferStatus = when (wire) {
            "rejected", "ineligible" -> REJECTED
            "offerDetected" -> DETECTED
            else -> AcceptanceLifecycle.fromWire(wire)?.let { fromLifecycle(it) } ?: ACCEPTANCE_UNKNOWN
        }
    }
}

/**
 * Acceptance verification engine. It separates:
 *   action attempted → input dispatched → platform response observed →
 *   confirmed / failed / unknown.
 * A dispatched input alone is never acceptance. [Verdict.CONFIRMED] needs a
 * dispatched action AND platform-observable confirmation text from the
 * offer's own platform windows (AcceptanceConfirmationPolicy.CONFIRMED).
 */
object RideAcceptanceVerifier {
    enum class Verdict(val lifecycle: AcceptanceLifecycle, val status: RideOfferStatus) {
        CONFIRMED(AcceptanceLifecycle.ACCEPTED_CONFIRMED, RideOfferStatus.ACCEPTED_CONFIRMED),
        FAILED(AcceptanceLifecycle.ACCEPTANCE_FAILED, RideOfferStatus.ACCEPTANCE_FAILED),
        /** Platform withdrew/expired the offer, or it was taken (explicit phrase). */
        EXPIRED(AcceptanceLifecycle.ACCEPTANCE_FAILED, RideOfferStatus.EXPIRED),
        /** Offer still on screen after the window: the platform ignored the input. */
        PLATFORM_IGNORED(AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED, RideOfferStatus.ACCEPTANCE_UNKNOWN),
        /** Still inside the window; keep observing. */
        PENDING(AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED, RideOfferStatus.ACCEPTANCE_PENDING),
        UNKNOWN(AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED, RideOfferStatus.ACCEPTANCE_UNKNOWN),
    }

    data class Observation(
        /** True only when an input was actually dispatched (ExecutionStatus.DISPATCHED). */
        val dispatched: Boolean,
        val classification: AcceptanceConfirmationPolicy.Outcome,
        val elapsedSinceDispatchMs: Long,
        val windowMs: Long = DEFAULT_WINDOW_MS,
        /** The offer window is gone with no confirmation text (screen changed). */
        val offerWindowGone: Boolean = false,
        /**
         * The live retry policy (VerificationRetryPolicy) already ended the
         * check. A final observation is never PENDING: it resolves to
         * PLATFORM_IGNORED or UNKNOWN, whatever the elapsed time.
         */
        val final: Boolean = false,
    )

    data class Result(val verdict: Verdict, val evidence: String)

    /**
     * The service's final verification (ShyBlackAccessibilityService
     * .finalizeOnWorker). Every caller follows a delivered action (completed
     * gesture, node click that returned true, Ola chain with a step run), so
     * [inputDispatched] is true there; it stays a parameter so the rule
     * "no dispatched input, no confirmation" is explicit and tested.
     */
    fun finalVerdict(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        executedToObservedMs: Long,
        platformWindowCount: Int,
        inputDispatched: Boolean = true,
    ): Result = verify(
        Observation(
            dispatched = inputDispatched,
            classification = outcome,
            elapsedSinceDispatchMs = executedToObservedMs,
            offerWindowGone = platformWindowCount == 0,
            final = true,
        ),
    )

    const val DEFAULT_WINDOW_MS = 4_000L

    fun verify(obs: Observation): Result {
        if (!obs.dispatched) return Result(Verdict.UNKNOWN, "no_input_dispatched")
        val timedOut = obs.final || obs.elapsedSinceDispatchMs >= obs.windowMs
        return when (obs.classification) {
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED ->
                Result(Verdict.CONFIRMED, "platform_confirmation_text")
            AcceptanceConfirmationPolicy.Outcome.FAILED ->
                Result(Verdict.EXPIRED, "platform_failure_phrase")
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING ->
                if (timedOut) {
                    Result(Verdict.PLATFORM_IGNORED, "offer_still_visible_after_window")
                } else {
                    Result(Verdict.PENDING, "offer_still_visible")
                }
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED -> when {
                obs.offerWindowGone && timedOut -> Result(Verdict.UNKNOWN, "screen_changed_no_confirmation")
                timedOut -> Result(Verdict.UNKNOWN, "no_platform_evidence_in_window")
                else -> Result(Verdict.PENDING, "awaiting_platform_response")
            }
        }
    }
}
