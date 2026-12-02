package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Bounded periodic inspection and OCR throttle.
 *
 * Ride offers can appear over a static Home or chat screen where Android does
 * not emit an accessibility event. A periodic tick closes that gap. The same
 * policy is used by unit tests to verify stop/restart lifecycles and duplicate
 * OCR attempts.
 */
class DetectionCadence(
    val tickIntervalMs: Long = 1_800L,
    val ocrMinIntervalMs: Long = 1_500L,
) {
    private var running = false
    private var lastTickAt = Long.MIN_VALUE
    private var lastOcrAt = Long.MIN_VALUE

    @Synchronized
    fun start(now: Long) {
        running = true
        lastTickAt = now - tickIntervalMs
        lastOcrAt = Long.MIN_VALUE
    }

    @Synchronized
    fun stop() {
        running = false
    }

    @Synchronized
    fun onTick(now: Long): Boolean {
        if (!running) return false
        if (lastTickAt != Long.MIN_VALUE && now - lastTickAt < tickIntervalMs) {
            return false
        }
        lastTickAt = now
        return true
    }

    @Synchronized
    fun canOcr(now: Long): Boolean {
        if (!running) return false
        if (lastOcrAt != Long.MIN_VALUE && now - lastOcrAt < ocrMinIntervalMs) {
            return false
        }
        return true
    }

    @Synchronized
    fun markOcr(now: Long) {
        lastOcrAt = now
    }

    @Synchronized
    fun resetOcr() {
        lastOcrAt = Long.MIN_VALUE
    }

    val isRunning: Boolean
        @Synchronized get() = running
}

/**
 * Suppresses repeated processing of the same stable offer text. Duplicate
 * accessibility events and repeated OCR passes over one card are ignored for
 * [windowMs].
 */
class SignatureDedupe(private val windowMs: Long = 20_000L) {
    private var signature: String? = null
    private var at = Long.MIN_VALUE

    @Synchronized
    fun isDuplicate(candidate: String, now: Long): Boolean {
        if (candidate.isBlank()) return false
        val previous = signature ?: return false
        if (previous != candidate) return false
        if (at == Long.MIN_VALUE) return false
        return now - at < windowMs
    }

    @Synchronized
    fun commit(candidate: String, now: Long) {
        if (candidate.isBlank()) return
        signature = candidate
        at = now
    }

    @Synchronized
    fun reset() {
        signature = null
        at = Long.MIN_VALUE
    }
}
