package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Driver-accept confirmation (2026-12-19).
 *
 * An eligible offer that ShyBlack does not tap (manual mode, auto-accept off,
 * blocked, simulated), or whose ShyBlack tap the platform ignored, can still
 * be accepted by the driver with their own finger. Before this change such an
 * acceptance could never be recorded: verification only followed a dispatched
 * input, and ACCEPTED_CONFIRMED only follows ACTION_EXECUTED/UNVERIFIED.
 *
 * A bounded watch reads the offer platform's own windows (never ShyBlack's,
 * never another app's) and classifies them with the same
 * [AcceptanceConfirmationPolicy] used after ShyBlack's taps. Rules (fail
 * closed):
 *  - Only windows allowed by [ConfirmationWindowPolicy] with the watch start
 *    as the action time may confirm, so an earlier in-trip screen behind the
 *    card cannot.
 *  - If the platform already showed confirmation text when the watch began
 *    (driver mid-trip with a queued offer), the watch never confirms:
 *    [Result.AMBIGUOUS_BASELINE].
 *  - The confirmation must be seen after the offer's accept control was
 *    observed gone (the card left) or after at least one non-offering frame,
 *    i.e. never on the very frame that still shows the offer.
 *  - An explicit failure phrase (expired / taken) ends the watch as
 *    [Result.OFFER_LOST]; the deadline ends it as [Result.NO_ACCEPTANCE_OBSERVED].
 * Only [Result.DRIVER_CONFIRMED] changes the lifecycle
 * ([AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED]).
 */
object ManualAcceptancePolicy {
    /** Long enough for a driver to read and tap an Uber/Ola card (~15 s) plus the screen change. */
    const val WATCH_WINDOW_MS = 30_000L
    const val POLL_INTERVAL_MS = 600L
    /** Uber's card has no accessibility text; OCR at most this often during a watch. */
    const val OCR_MIN_INTERVAL_MS = 2_000L

    enum class Result(val wire: String, val terminal: Boolean) {
        PENDING("pending", false),
        DRIVER_CONFIRMED("driver_confirmed", true),
        OFFER_LOST("offer_lost", true),
        NO_ACCEPTANCE_OBSERVED("no_acceptance_observed", true),
        AMBIGUOUS_BASELINE("ambiguous_baseline_in_trip", true),
        SUPERSEDED("superseded_by_newer_offer", true),
    }

    /** Why the watch started; kept in the evidence line. */
    enum class Origin(val wire: String) {
        MANUAL_OFFER("manual_offer"),
        AFTER_IGNORED_TAP("after_ignored_tap"),
    }

    data class Watch(
        val recordId: String,
        val platform: RidePlatform,
        val action: String,
        val offerWindowId: Int?,
        val origin: Origin,
        val startedAt: Long,
        val deadline: Long,
        val baselineConfirmed: Boolean,
        val offerSeenGone: Boolean = false,
        val polls: Int = 0,
        val lastOcrAt: Long = Long.MIN_VALUE / 2,
    )

    fun start(
        recordId: String,
        platform: RidePlatform,
        action: String,
        offerWindowId: Int?,
        origin: Origin,
        now: Long,
        baselineConfirmed: Boolean,
        windowMs: Long = WATCH_WINDOW_MS,
    ): Watch = Watch(
        recordId = recordId,
        platform = platform,
        action = action,
        offerWindowId = offerWindowId,
        origin = origin,
        startedAt = now,
        deadline = now + windowMs,
        baselineConfirmed = baselineConfirmed,
    )

    /**
     * Was the platform already showing an in-order / in-trip screen? Uses
     * every platform window (not only confirmable ones) on purpose: any
     * pre-existing confirmation text makes a later confirmation ambiguous.
     */
    fun baselineConfirmed(platform: RidePlatform, platformTexts: List<String>): Boolean =
        platformTexts.any { AcceptanceConfirmationPolicy.isConfirmedFor(platform, it) }

    data class Step(val watch: Watch, val result: Result)

    fun observe(
        watch: Watch,
        outcome: AcceptanceConfirmationPolicy.Outcome,
        now: Long,
    ): Step {
        val polled = watch.copy(polls = watch.polls + 1)
        if (watch.baselineConfirmed) return Step(polled, Result.AMBIGUOUS_BASELINE)
        val next = when (outcome) {
            AcceptanceConfirmationPolicy.Outcome.FAILED -> return Step(polled, Result.OFFER_LOST)
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED ->
                if (watch.offerSeenGone || watch.polls > 0) {
                    return Step(polled, Result.DRIVER_CONFIRMED)
                } else {
                    // First frame of the watch: the card was just on screen.
                    polled
                }
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED -> polled.copy(offerSeenGone = true)
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING -> polled
        }
        return if (now >= watch.deadline) {
            Step(next, Result.NO_ACCEPTANCE_OBSERVED)
        } else {
            Step(next, Result.PENDING)
        }
    }

    /**
     * Detection OCR shares the screenshot interval: the watch never takes a
     * screenshot while detection OCR is in flight or ran within this window,
     * so it cannot delay the next offer's read.
     */
    const val DETECTION_OCR_QUIET_MS = 1_000L

    fun mayOcr(
        watch: Watch,
        now: Long,
        platformWindowCount: Int,
        a11yOutcome: AcceptanceConfirmationPolicy.Outcome,
        detectionOcrBusy: Boolean = false,
    ): Boolean =
        !detectionOcrBusy &&
            platformWindowCount > 0 &&
            a11yOutcome == AcceptanceConfirmationPolicy.Outcome.UNVERIFIED &&
            now - watch.lastOcrAt >= OCR_MIN_INTERVAL_MS

    /**
     * Who gets credit for a platform confirmation seen after ShyBlack's own
     * input. On platforms whose apps were observed ignoring accessibility
     * input (REAL DEVICE: Uber 17/17 taps ignored, 2026-12-11..13; Ola all
     * five methods ignored, 2026-12-15), the driver may have tapped inside the
     * verification window, so ShyBlack is not credited alone.
     */
    val PLATFORMS_IGNORING_A11Y_INPUT: Set<RidePlatform> = setOf(RidePlatform.UBER, RidePlatform.OLA)

    fun actorAmbiguous(platform: RidePlatform): Boolean = platform in PLATFORMS_IGNORING_A11Y_INPUT

    /**
     * Evidence actor of a watch confirmation. After an ignored ShyBlack tap
     * the confirmation may still be ShyBlack's own (slowly processed) tap, so
     * it is not credited to the driver alone.
     */
    fun driverActor(origin: Origin): String = when (origin) {
        Origin.MANUAL_OFFER -> "driver"
        Origin.AFTER_IGNORED_TAP -> "ambiguous_after_ignored_tap"
    }
}

/**
 * One active driver-accept watch per platform. A newer eligible offer on the
 * same platform supersedes the older watch (the screen now belongs to the new
 * card). Main thread only.
 */
class ManualAcceptanceWatches {
    private val active = HashMap<RidePlatform, ManualAcceptancePolicy.Watch>()

    /** Starts [watch]; returns the watch it replaced, if any. */
    fun begin(watch: ManualAcceptancePolicy.Watch): ManualAcceptancePolicy.Watch? {
        val previous = active[watch.platform]
        if (previous?.recordId == watch.recordId) return null
        active[watch.platform] = watch
        return previous
    }

    fun get(platform: RidePlatform): ManualAcceptancePolicy.Watch? = active[platform]

    fun isActive(platform: RidePlatform, recordId: String): Boolean = active[platform]?.recordId == recordId

    fun update(watch: ManualAcceptancePolicy.Watch) {
        if (active[watch.platform]?.recordId == watch.recordId) active[watch.platform] = watch
    }

    fun end(platform: RidePlatform, recordId: String) {
        if (active[platform]?.recordId == recordId) active.remove(platform)
    }

    fun activeCount(): Int = active.size

    fun clear() = active.clear()
}
