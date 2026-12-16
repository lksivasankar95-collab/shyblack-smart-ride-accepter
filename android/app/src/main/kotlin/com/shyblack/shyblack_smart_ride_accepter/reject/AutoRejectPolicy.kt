package com.shyblack.shyblack_smart_ride_accepter.reject

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Auto reject (owner request 2026-12-16): like auto accept, but for offers
 * that do NOT pass the driver's filters, tap the ride app's own
 * Reject / Decline / Skip button. Premium (paid subscription) members only.
 *
 * Pure, so every rule is JVM unit-tested. Fail-safe in every direction: when
 * anything is uncertain the offer is simply left alone, exactly as before.
 *  - off by default; enabling needs the confirmed dialog and a verified paid
 *    subscription; forced off after reboot / app update (like auto accept);
 *  - ComplianceGate must authorize real platform actions;
 *  - only clearly non-eligible offers: a fare read from the app's own text
 *    that is below the minimum, or a pickup distance read and over the
 *    limit. Unreadable, ambiguous, OCR-only or expired offers are never
 *    rejected (an OCR misread must never throw away a good ride);
 *  - never in test mode, during a call, in a payment app or when monitoring
 *    is not running; once per offer.
 */
object AutoRejectPolicy {
    data class Inputs(
        val enabled: Boolean,
        val premium: Boolean,
        val complianceAuthorized: Boolean,
        val monitoringActive: Boolean,
        val secureAppActive: Boolean,
        val phoneCallBlocks: Boolean,
        val testMode: Boolean,
        val eligibility: Eligibility,
        val farePaise: Long?,
        val pickupExceeds: Boolean,
        val pickupDistanceKm: Double?,
        val offerExpired: Boolean,
        val ocrSource: Boolean,
        val duplicate: Boolean,
        val alreadyHandled: Boolean,
    )

    enum class Reason(val wireName: String) {
        REJECT("reject"),
        OFF("off"),
        NOT_PREMIUM("not_premium"),
        COMPLIANCE_BLOCKED("compliance_blocked"),
        MONITORING_NOT_RUNNING("monitoring_not_running"),
        SECURE_APP("secure_app"),
        PHONE_CALL("phone_call"),
        TEST_MODE("test_mode"),
        ELIGIBLE("eligible"),
        NOT_CLEARLY_INELIGIBLE("not_clearly_ineligible"),
        EXPIRED("expired"),
        OCR_ONLY("ocr_only"),
        DUPLICATE("duplicate"),
    }

    fun decide(input: Inputs): Reason = when {
        !input.enabled -> Reason.OFF
        !input.premium -> Reason.NOT_PREMIUM
        !input.complianceAuthorized -> Reason.COMPLIANCE_BLOCKED
        !input.monitoringActive -> Reason.MONITORING_NOT_RUNNING
        input.secureAppActive -> Reason.SECURE_APP
        input.phoneCallBlocks -> Reason.PHONE_CALL
        input.testMode -> Reason.TEST_MODE
        input.eligibility == Eligibility.ELIGIBLE -> Reason.ELIGIBLE
        input.offerExpired -> Reason.EXPIRED
        !clearlyIneligible(input) -> Reason.NOT_CLEARLY_INELIGIBLE
        input.ocrSource -> Reason.OCR_ONLY
        input.duplicate || input.alreadyHandled -> Reason.DUPLICATE
        else -> Reason.REJECT
    }

    /** Fare read and below minimum, or pickup read and too far. Nothing else. */
    private fun clearlyIneligible(input: Inputs): Boolean = when (input.eligibility) {
        Eligibility.IGNORED -> input.farePaise != null
        Eligibility.REJECTED -> input.pickupExceeds && input.pickupDistanceKm != null && input.farePaise != null
        else -> false
    }

    private val rejectWords = "reject|decline|skip|ignore|pass|dismiss|close"
    private val rejectLabel = Regex(
        "^(?:$rejectWords)(?: (?:ride|trip|request|order|offer|booking))?(?: in \\d{1,2} ?s?)?$",
    )
    private val tamilReject = setOf("வேண்டாம்", "தவிர்", "நிராகரி")

    /**
     * True for the label of a ride app's own negative button: the whole label
     * must be a reject word ("Decline", "Skip ride", "Reject in 8"); words
     * inside longer text ("Don't skip", "Close to pickup") never match.
     */
    fun isRejectLabel(raw: String?): Boolean {
        val label = raw?.trim()?.lowercase()?.replace(Regex("\\s+"), " ") ?: return false
        if (label.isEmpty() || label.length > 24) return false
        return rejectLabel.matches(label) || label in tamilReject
    }

    /** Screen rectangle of a control (pure, so the geometry is unit-tested). */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val valid: Boolean get() = width > 0 && height > 0
    }

    /**
     * Rapido (live 2026-12-16): the card's reject control is an icon with no
     * text beside the Accept slider (the slider starts at x=174, not 0). When
     * no labelled Reject button exists, the one candidate that is
     *  - an icon-sized, roughly square control (24..[MAX_ICON_PX] px, ratio 0.6..1.7),
     *  - on the same row as Accept (at least half of its height overlaps),
     *  - entirely to the left of Accept, and not overlapping it,
     * is the reject control. Returns its index, or null when there is not
     * exactly one (fail closed: then nothing is tapped).
     */
    fun iconBesideAccept(accept: Box, candidates: List<Box>): Int? {
        if (!accept.valid) return null
        val matches = candidates.withIndex().filter { (_, c) ->
            c.valid &&
                c.width in MIN_ICON_PX..MAX_ICON_PX &&
                c.height in MIN_ICON_PX..MAX_ICON_PX &&
                c.width.toDouble() / c.height in 0.6..1.7 &&
                c.right <= accept.left &&
                overlapY(c, accept) * 2 >= minOf(c.height, accept.height)
        }
        return matches.singleOrNull()?.index
    }

    private fun overlapY(a: Box, b: Box): Int = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0)

    const val MIN_ICON_PX = 24
    const val MAX_ICON_PX = 220

    fun describe(reason: Reason): String = when (reason) {
        Reason.REJECT -> "Rejected"
        Reason.OFF -> "Off"
        Reason.NOT_PREMIUM -> "Premium members only"
        Reason.COMPLIANCE_BLOCKED -> "Blocked: real taps are disabled in this build"
        Reason.MONITORING_NOT_RUNNING -> "Waiting: press Start monitoring"
        Reason.SECURE_APP -> "Paused: payment app protection is active"
        Reason.PHONE_CALL -> "Paused: phone call"
        Reason.TEST_MODE -> "Not used in test mode"
        Reason.ELIGIBLE -> "Offer was eligible"
        Reason.NOT_CLEARLY_INELIGIBLE -> "Left alone: fare or pickup could not be read"
        Reason.EXPIRED -> "Offer had already expired"
        Reason.OCR_ONLY -> "Left alone: read only from a screenshot"
        Reason.DUPLICATE -> "Already handled"
    }
}
