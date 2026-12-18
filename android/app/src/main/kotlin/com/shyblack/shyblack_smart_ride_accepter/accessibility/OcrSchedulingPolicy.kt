package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Adaptive periodic-inspection cadence (H2).
 *
 * The periodic tick exists because an offer can appear over a static screen
 * without an accessibility event. The interval grows with the time since the
 * last ride-platform event; any new ride-platform event resets it to
 * [ACTIVE_INTERVAL_MS].
 *
 * Changed 2026-12-13 (REAL DEVICE): the tick used to stop entirely 10 min
 * after the last ride event (and never started without one). At 10:25 an
 * Uber overlay (2285x1080, over a landscape video, 19 s) arrived after a
 * 54 min quiet period and nothing inspected it. After [IDLE_STOP_MS], and
 * before any ride event, a slow [QUIET_INTERVAL_MS] watch tick now continues.
 * A tick with no large ride window only enumerates windows; OCR still runs
 * only for a large ride-platform window and stays behind the idle gate.
 */
object AdaptiveInspectionCadence {
    const val ACTIVE_WINDOW_MS = 15_000L
    const val WARM_WINDOW_MS = 120_000L
    const val ACTIVE_INTERVAL_MS = 800L

    /**
     * Speed fix 2026-12-18 (owner request): while monitoring runs, a window
     * check happens at least once per second in every phase. Was 2 s (warm),
     * 5 s (idle) and 3 s (quiet): an offer drawn without an accessibility event
     * could wait up to 5 s. A tick with no large ride window only lists
     * windows (logged p50 40-45 ms); OCR stays behind OcrIdleGate and the
     * 1.5 s OCR minimum, so this does not add OCR.
     */
    const val MONITORING_MAX_INTERVAL_MS = 1_000L
    const val WARM_INTERVAL_MS = MONITORING_MAX_INTERVAL_MS
    const val IDLE_INTERVAL_MS = MONITORING_MAX_INTERVAL_MS
    const val QUIET_INTERVAL_MS = MONITORING_MAX_INTERVAL_MS

    /** Loop beat while monitoring is OFF: only service healing, no inspection. */
    const val NOT_MONITORING_INTERVAL_MS = 5_000L
    const val IDLE_STOP_MS = 10 * 60_000L

    /** Returns the next tick interval. Never stops while monitoring runs. */
    fun intervalFor(
        sinceLastRideEventMs: Long?,
        activeIntervalMs: Long = ACTIVE_INTERVAL_MS,
        idleStopMs: Long = IDLE_STOP_MS,
        monitoring: Boolean = true,
    ): Long {
        if (!monitoring) return NOT_MONITORING_INTERVAL_MS
        if (sinceLastRideEventMs == null || sinceLastRideEventMs < 0L) return QUIET_INTERVAL_MS
        return when {
            sinceLastRideEventMs <= ACTIVE_WINDOW_MS -> activeIntervalMs
            sinceLastRideEventMs <= WARM_WINDOW_MS -> WARM_INTERVAL_MS
            sinceLastRideEventMs <= idleStopMs -> IDLE_INTERVAL_MS
            else -> QUIET_INTERVAL_MS
        }
    }

    /** "active" while ride events are recent, "quiet" after [IDLE_STOP_MS]. */
    fun phase(sinceLastRideEventMs: Long?, idleStopMs: Long = IDLE_STOP_MS): String =
        if (sinceLastRideEventMs == null || sinceLastRideEventMs < 0L || sinceLastRideEventMs > idleStopMs) "quiet" else "active"
}

/**
 * Suppresses repeated OCR of an unchanged, already-rejected ride window (H2).
 *
 * The key identifies what would be OCR'd: window id, bounds and the window's
 * accessibility-text signature. After an OCR pass of a key produced no offer,
 * the same key is not OCR'd again until [recheckMs] elapses. A changed key
 * (new text, new bounds, new window) is OCR'd immediately, so a new offer on
 * the same window is never delayed by this gate. Root-less windows have no
 * text signature and therefore use the shorter [rootlessRecheckMs].
 */
class OcrIdleGate(
    private val recheckMs: Long = 10_000L,
    private val rootlessRecheckMs: Long = 3_000L,
    private val textBlindRecheckMs: Long = TEXT_BLIND_RECHECK_MS,
    private val maxKeys: Int = 16,
) {
    private val rejectedAt = LinkedHashMap<String, Long>()

    /**
     * [textBlind]: the window's accessibility tree does not carry the offer
     * text (Uber Driver's offer card), so an unchanged key says nothing about
     * the pixels. Live 2026-12-13: a first OCR pass during the card's entry
     * animation found no fare, the 10 s gate then hid a ₹67.43 / 0.7 km card
     * for its whole ~10 s life, and the next card at the same bounds too. Such
     * windows are re-checked after [textBlindRecheckMs] (the OCR rate limit).
     */
    @Synchronized
    fun shouldOcr(key: String, rootAvailable: Boolean, now: Long, textBlind: Boolean = false): Boolean {
        val last = rejectedAt[key] ?: return true
        val wait = when {
            textBlind -> textBlindRecheckMs
            rootAvailable -> recheckMs
            else -> rootlessRecheckMs
        }
        return now - last >= wait || now < last
    }

    @Synchronized
    fun recordNoOffer(key: String, now: Long) {
        rejectedAt.remove(key)
        rejectedAt[key] = now
        while (rejectedAt.size > maxKeys) rejectedAt.remove(rejectedAt.keys.first())
    }

    @Synchronized
    fun recordOffer(key: String) {
        rejectedAt.remove(key)
    }

    @Synchronized
    fun reset() = rejectedAt.clear()

    companion object {
        const val TEXT_BLIND_RECHECK_MS = 1_500L

        /** Uber windows whose tree text is too short to describe an offer. */
        fun isTextBlind(platform: RidePlatform?, treeTextLength: Int, minTextLength: Int): Boolean =
            platform == RidePlatform.UBER && treeTextLength < minTextLength

        fun key(windowId: Int?, bounds: WindowRect, textSignature: String?): String =
            "${windowId ?: -1}|${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}|" +
                (textSignature ?: "rootless")
    }
}

/**
 * Watchdog for a single in-flight OCR job. ML Kit and screenshot callbacks
 * normally clear the flag; if one never fires the job is considered timed out
 * after [timeoutMs] so OCR cannot stay blocked forever.
 */
class OcrInFlightTracker(private val timeoutMs: Long = 6_000L) {
    private var startedAt: Long = NONE
    private var generation: Long = 0L

    @Synchronized
    fun tryStart(now: Long): Long? {
        if (startedAt != NONE && now - startedAt < timeoutMs && now >= startedAt) return null
        startedAt = now
        generation++
        return generation
    }

    /** Finishes the job only if [jobGeneration] is still the current one. */
    @Synchronized
    fun finish(jobGeneration: Long): Boolean {
        if (jobGeneration != generation) return false
        startedAt = NONE
        return true
    }

    @Synchronized
    fun isCurrent(jobGeneration: Long): Boolean = jobGeneration == generation && startedAt != NONE

    /** Cancels any job; late callbacks of the cancelled job are ignored. */
    @Synchronized
    fun cancel() {
        generation++
        startedAt = NONE
    }

    val inFlight: Boolean
        @Synchronized get() = startedAt != NONE

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}
