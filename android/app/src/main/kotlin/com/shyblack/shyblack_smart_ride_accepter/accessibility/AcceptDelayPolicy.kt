package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Owner request 2026-12-17: with automatic acceptance ON, wait a user-chosen
 * 0–1000 ms before the accept tap. The wait happens once per offer, before
 * the cross-platform fare arbiter and the single-flight claim, so every
 * existing gate (monitoring, UPI/secure app, call block, foreground platform,
 * stale node, window ownership) still runs at tap time, after the wait.
 */
object AcceptDelayPolicy {
    const val MIN_MS = 0L
    const val MAX_MS = 1_000L
    const val DEFAULT_MS = 0L

    /** Any stored or requested value, forced into [MIN_MS]..[MAX_MS]. */
    fun sanitize(ms: Long?): Long = (ms ?: DEFAULT_MS).coerceIn(MIN_MS, MAX_MS)

    /**
     * Speed 2026-12-20: waits up to this long are slept in place on the worker.
     * Live (g45, delay set to 1 ms) the re-post through the main thread and the
     * worker queue cost 39–86 ms per tap for a 1 ms wait. The wait is still
     * honoured, and every gate still runs after it.
     */
    const val INLINE_MAX_MS = 20L

    fun waitInline(waitMs: Long): Boolean = waitMs in 1L..INLINE_MAX_MS

    /** How long to wait now; 0 = tap without waiting (already waited, or no delay set). */
    fun waitMs(configuredMs: Long, alreadyWaited: Boolean): Long =
        if (alreadyWaited) 0L else sanitize(configuredMs)
}
