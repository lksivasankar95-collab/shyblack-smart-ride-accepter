package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Adaptive periodic-inspection cadence (H2).
 *
 * The periodic tick exists because an offer can appear over a static screen
 * without an accessibility event. It is only useful shortly after ride-app
 * activity, so the interval grows with the time since the last ride-platform
 * event and stops entirely after [idleStopMs]. Any new ride-platform event
 * resets the cadence to [activeIntervalMs].
 */
object AdaptiveInspectionCadence {
    const val ACTIVE_WINDOW_MS = 15_000L
    const val WARM_WINDOW_MS = 120_000L
    const val ACTIVE_INTERVAL_MS = 800L
    const val WARM_INTERVAL_MS = 2_000L
    const val IDLE_INTERVAL_MS = 5_000L
    const val IDLE_STOP_MS = 10 * 60_000L

    /** Returns the next tick interval, or null when periodic inspection should stop. */
    fun intervalFor(
        sinceLastRideEventMs: Long?,
        activeIntervalMs: Long = ACTIVE_INTERVAL_MS,
        idleStopMs: Long = IDLE_STOP_MS,
    ): Long? {
        if (sinceLastRideEventMs == null || sinceLastRideEventMs < 0L) return null
        return when {
            sinceLastRideEventMs <= ACTIVE_WINDOW_MS -> activeIntervalMs
            sinceLastRideEventMs <= WARM_WINDOW_MS -> WARM_INTERVAL_MS
            sinceLastRideEventMs <= idleStopMs -> IDLE_INTERVAL_MS
            else -> null
        }
    }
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
    private val maxKeys: Int = 16,
) {
    private val rejectedAt = LinkedHashMap<String, Long>()

    @Synchronized
    fun shouldOcr(key: String, rootAvailable: Boolean, now: Long): Boolean {
        val last = rejectedAt[key] ?: return true
        val wait = if (rootAvailable) recheckMs else rootlessRecheckMs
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
