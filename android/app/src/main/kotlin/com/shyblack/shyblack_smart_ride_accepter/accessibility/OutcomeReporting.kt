package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Phase 2 (reason propagation): reporting vocabulary only.
 *
 * Nothing in this file decides, authorises or dispatches anything. It names
 * outcomes the pipeline has already produced so they survive the
 * Kotlin → Flutter bridge instead of being visible only in logcat.
 */
object OutcomeStage {
    /** The automatic decision (approved / why not). */
    const val DECISION = "decision"

    /** A dispatch was refused before any click or gesture reached the platform. */
    const val DISPATCH_BLOCKED = "dispatch_blocked"

    /** A click or gesture was started or delivered (never proof of acceptance). */
    const val DISPATCH = "dispatch"

    /** Post-action platform verification. */
    const val VERIFICATION = "verification"
}

object ActionMethod {
    const val NODE = "node"
    const val GESTURE = "gesture"
}

/**
 * Optional detail attached to a durable lifecycle state event. Every field is
 * nullable: absent evidence is reported as absent, never invented.
 */
data class StateEventDetail(
    val stage: String? = null,
    val reason: String? = null,
    val actionMethod: String? = null,
    val verificationSource: String? = null,
    val verificationResult: String? = null,
    val evidence: String? = null,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "stage" to stage,
        "reason" to reason,
        "actionMethod" to actionMethod,
        "verificationSource" to verificationSource,
        "verificationResult" to verificationResult,
        "evidence" to evidence,
    )

    companion object {
        val KEYS: List<String> = listOf(
            "stage", "reason", "actionMethod",
            "verificationSource", "verificationResult", "evidence",
        )

        private const val MAX_CODE_LENGTH = 120
        private val allowed = Regex("[^A-Za-z0-9_.:=, -]")

        /**
         * Reason strings are machine codes (e.g. `failed_stale_action_node`,
         * `failed_foreground_platform_conflict:com.ubercab.driver`). Anything
         * else (exception messages, screen text) is stripped so free text can
         * never cross the bridge.
         */
        fun sanitize(raw: String?): String? {
            if (raw == null) return null
            val cleaned = raw.replace(allowed, "").trim().take(MAX_CODE_LENGTH)
            return cleaned.ifEmpty { null }
        }

        fun blocked(reason: String): StateEventDetail =
            StateEventDetail(stage = OutcomeStage.DISPATCH_BLOCKED, reason = sanitize(reason))

        fun dispatch(method: String, reason: String? = null): StateEventDetail =
            StateEventDetail(
                stage = OutcomeStage.DISPATCH,
                reason = sanitize(reason),
                actionMethod = method,
            )
    }
}

/**
 * Why the automatic decision came out as it did, as a stable code. It reads
 * the [AutoAcceptDecision] that [AutoAcceptPolicy.evaluate] already produced;
 * it does not re-evaluate or change any rule.
 */
object DecisionReason {
    const val APPROVED = "approved"
    const val FARE_BELOW_MINIMUM = "fare_below_minimum"
    const val FARE_AMBIGUOUS = "fare_ambiguous"
    const val FARE_UNREADABLE = "fare_unreadable_or_low_confidence"
    const val OFFER_EXPIRED = "offer_expired"
    const val PICKUP_OVER_LIMIT = "pickup_over_limit"
    const val PICKUP_UNREADABLE = "pickup_unreadable"
    const val DUPLICATE = "duplicate"
    const val TEST_MODE = "test_mode"
    const val PLATFORM_MANUAL_ONLY = "platform_manual_only"
    const val AUTO_ACCEPT_OFF = "auto_accept_off"
    const val NOT_APPROVED = "not_approved"

    fun code(
        eligibility: Eligibility,
        decision: AutoAcceptDecision,
        offerExpired: Boolean,
        pickupExceeds: Boolean,
        testMode: Boolean,
        platformAutoSupported: Boolean,
        productionEnabled: Boolean,
    ): String = when (eligibility) {
        Eligibility.IGNORED -> FARE_BELOW_MINIMUM
        Eligibility.MANUAL_REVIEW -> FARE_AMBIGUOUS
        Eligibility.REJECTED -> when {
            offerExpired -> OFFER_EXPIRED
            pickupExceeds -> PICKUP_OVER_LIMIT
            else -> FARE_UNREADABLE
        }
        Eligibility.ELIGIBLE -> when {
            decision.autoAcceptDecision -> APPROVED
            decision.duplicate -> DUPLICATE
            testMode -> TEST_MODE
            !platformAutoSupported -> PLATFORM_MANUAL_ONLY
            !productionEnabled -> AUTO_ACCEPT_OFF
            !decision.pickupDistanceAvailable -> PICKUP_UNREADABLE
            !decision.pickupWithinLimit -> PICKUP_OVER_LIMIT
            decision.offerExpired -> OFFER_EXPIRED
            else -> NOT_APPROVED
        }
    }
}

/**
 * Static, evidence-based readiness of each platform integration (reported in
 * the diagnostics export). This is documentation in code: it never enables or
 * disables anything. Update only with new REAL DEVICE evidence.
 */
object PlatformReadiness {
    const val VERIFIED_ONE_DEVICE = "verified_on_one_device"
    const val MANUAL_ONLY = "manual_only"
    const val UNVERIFIED = "unverified_no_device_evidence"

    fun evidence(platformWire: String): String = when (platformWire) {
        "rapido" -> VERIFIED_ONE_DEVICE
        "uber" -> MANUAL_ONLY
        else -> UNVERIFIED
    }
}
