package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Post-action verification heuristics (M4).
 *
 * Verification only looks at text from windows of the platform that produced
 * the offer. Generic words ("call", "message", "rider") are not proof on their
 * own; a confirmation requires a strong post-acceptance phrase. Explicit
 * failure phrases (offer expired, taken by another driver) mark FAILED. Every
 * other outcome is UNVERIFIED, never confirmed.
 */
object AcceptanceConfirmationPolicy {
    enum class Outcome { CONFIRMED, STILL_OFFERING, FAILED, UNVERIFIED }

    private val commonConfirmationPhrases = listOf(
        "you have accepted",
        "you've accepted",
        "ride accepted",
        "trip accepted",
        "order accepted",
        "offer accepted",
        "accepted the ride",
        "heading to pickup",
        "navigate to pickup",
        "picking up",
        "arrived at pickup",
        "trip started",
    )

    private val platformConfirmationPhrases: Map<RidePlatform, List<String>> = mapOf(
        RidePlatform.UBER to listOf("picking up", "heading to pickup", "arrived at pickup", "start trip"),
        // In-order screen seen live 2026-12-11: "Go to pickup", "Customer
        // Verified Location", "Message customer", "Arrived".
        RidePlatform.RAPIDO to listOf(
            "reached pickup", "go to pickup", "start ride", "otp",
            "arrived", "message customer", "customer verified location",
            // Bottom sheet Rapido opens over it (live 22:47): "Send message to
            // customer — I am on my way to your pickup location".
            "send message to customer", "on my way to your pickup", "pick up here",
        ),
        RidePlatform.OLA to listOf("arrived", "start trip", "enter otp", "go to pickup"),
    )

    private val failurePhrases = listOf(
        "offer expired",
        "request expired",
        "ride expired",
        "no longer available",
        "accepted by another",
        "assigned to another",
        "missed this request",
        "you missed",
    )

    private val offerContextTokens = listOf(
        "new request",
        "trip request",
        "ride request",
        "bike",
        "parcel",
        "saver",
        "pickup",
    )

    /**
     * Strong, platform-agnostic confirmation phrase present. "start trip"
     * counts only together with a pickup/rider context, and generic
     * call/message controls never count on their own.
     */
    fun isConfirmed(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        if (commonConfirmationPhrases.any { lower.contains(it) }) return true
        if (token(lower, "navigate") && (lower.contains("pickup") || lower.contains("rider"))) {
            return true
        }
        if (token(lower, "start") && token(lower, "trip") &&
            (lower.contains("pickup") || lower.contains("rider"))
        ) {
            return true
        }
        return false
    }

    fun isConfirmedFor(platform: RidePlatform, text: String): Boolean {
        if (isConfirmed(text)) return true
        val lower = text.lowercase()
        val phrases = platformConfirmationPhrases[platform].orEmpty()
        // Platform phrases need two independent hits to avoid a single
        // generic word (e.g. "otp") confirming on its own.
        return phrases.count { lower.contains(it) } >= 2
    }

    fun isFailed(text: String): Boolean = failurePhrase(text) != null

    /** The fixed failure phrase found in [text], or null. Never returns screen text. */
    fun failurePhrase(text: String): String? {
        val lower = text.lowercase()
        return failurePhrases.firstOrNull { lower.contains(it) }
    }

    fun actionStillVisible(text: String, action: String): Boolean {
        if (text.isBlank() || action.isBlank()) return false
        val lower = text.lowercase()
        if (!token(lower, action.lowercase())) return false
        return offerContextTokens.any { lower.contains(it) }
    }

    /**
     * Classifies the post-action screen using only [platformTexts], i.e. the
     * texts of windows that belong to the offer's platform.
     */
    fun classify(
        platform: RidePlatform,
        platformTexts: List<String>,
        action: String,
        confirmableTexts: List<String> = platformTexts,
    ): Outcome {
        if (platformTexts.isEmpty()) return Outcome.UNVERIFIED
        if (platformTexts.any { isFailed(it) }) return Outcome.FAILED
        val stillOffering = platformTexts.any { actionStillVisible(it, action) }
        if (stillOffering) return Outcome.STILL_OFFERING
        // N20: only windows that may prove this action (ConfirmationWindowPolicy).
        if (confirmableTexts.any { isConfirmedFor(platform, it) }) return Outcome.CONFIRMED
        return Outcome.UNVERIFIED
    }

    private fun token(lower: String, value: String): Boolean =
        Regex("(^|[^a-z])${Regex.escape(value)}([^a-z]|$)").containsMatchIn(lower)
}
