package com.shyblack.shyblack_smart_ride_accepter.accessibility

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Fix 2 (dispatch-time re-confirmation) for the OCR gesture path.
 *
 * The settle OCR read can be ~300 ms old by the time a gesture is dispatched
 * (OCR time plus indicator frames). Immediately before the tap a second raw
 * screenshot is taken and the target label region is compared with the
 * settle frame. The tap is only dispatched when:
 *  - the region still matches (same label pixels, shade-shift tolerant), and
 *  - the dispatch happens within [MAX_CONFIRMATION_AGE_MS] of that capture.
 * Anything else cancels the tap (fail closed).
 *
 * REAL DEVICE motivation: 09:36:00 settle frame at .25, dispatch at .54, and
 * Android's input log shows the tap reached no app window: the offer was gone.
 */
object DispatchFreshnessPolicy {
    const val MAX_CONFIRMATION_AGE_MS = 100L
    /** Mean absolute luma difference allowed after removing each region's mean. */
    const val MAX_MEAN_ABS_DIFF = 20.0
    /** The reference must contain visible structure (text), not a flat area. */
    const val MIN_REFERENCE_STDDEV = 12.0

    const val STALE_REASON = "failed_confirmation_stale"
    const val CHANGED_REASON = "failed_target_changed_before_dispatch"
    const val CAPTURE_REASON = "failed_final_capture"

    /**
     * Capture time in uptime milliseconds from ScreenshotResult.getTimestamp().
     * The code assumed nanoseconds; on the Android 17 test phone the value is
     * already uptime milliseconds (live 2026-12-13 10:36:17: ageMs=479363558 ==
     * the phone's uptime, so every Uber tap was refused as stale). A value far
     * above [nowUptimeMs] can only be nanoseconds and is converted; anything
     * else is used as milliseconds. [fresh] stays strict either way.
     */
    fun captureUptimeMs(rawTimestamp: Long, nowUptimeMs: Long): Long =
        if (rawTimestamp > nowUptimeMs * 1_000L) rawTimestamp / 1_000_000L else rawTimestamp

    fun fresh(confirmedAt: Long?, now: Long): Boolean =
        confirmedAt != null && now >= confirmedAt && now - confirmedAt <= MAX_CONFIRMATION_AGE_MS

    /**
     * True when [current] shows the same target as [reference] (luma 0..255,
     * same size). A uniform brightness shift (e.g. a progress fill behind the
     * label) is tolerated; changed or missing text is not.
     */
    fun regionMatches(reference: IntArray?, current: IntArray?): Boolean {
        if (reference == null || current == null) return false
        if (reference.isEmpty() || reference.size != current.size) return false
        val refMean = reference.average()
        val curMean = current.average()
        var variance = 0.0
        var diff = 0.0
        for (i in reference.indices) {
            val r = reference[i] - refMean
            variance += r * r
            diff += abs(r - (current[i] - curMean))
        }
        val stddev = sqrt(variance / reference.size)
        if (stddev < MIN_REFERENCE_STDDEV) return false
        return diff / reference.size <= MAX_MEAN_ABS_DIFF
    }
}
