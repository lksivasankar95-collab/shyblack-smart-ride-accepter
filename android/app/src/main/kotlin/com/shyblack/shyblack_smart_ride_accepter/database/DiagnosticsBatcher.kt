package com.shyblack.shyblack_smart_ride_accepter.database

/**
 * Accumulates non-critical accessibility-event diagnostics in memory and
 * releases them as one batch at most every [flushIntervalMs] (H6).
 *
 * Only ride-platform and protected-app events update the "last event"
 * fields; other apps only increment the counter, so their package names are
 * never written to disk. Critical offer data never goes through this class.
 */
class DiagnosticsBatcher(private val flushIntervalMs: Long = DEFAULT_FLUSH_INTERVAL_MS) {
    data class Batch(
        val eventCount: Long,
        val rideEventCount: Long,
        val lastRelevantPackage: String?,
        val lastRelevantType: Int,
        val lastRelevantAt: Long,
    )

    private var eventCount = 0L
    private var rideEventCount = 0L
    private var lastPackage: String? = null
    private var lastType = 0
    private var lastAt = 0L
    private var lastFlushAt = Long.MIN_VALUE

    @Synchronized
    fun onEvent(packageName: String?, eventType: Int, at: Long, relevant: Boolean, ride: Boolean) {
        eventCount++
        if (ride) rideEventCount++
        if (relevant) {
            lastPackage = packageName
            lastType = eventType
            lastAt = at
        }
    }

    /** Returns a batch to persist when the interval elapsed (or [force]), else null. */
    @Synchronized
    fun drainIfDue(now: Long, force: Boolean = false): Batch? {
        if (eventCount == 0L) return null
        if (!force && lastFlushAt != Long.MIN_VALUE && now - lastFlushAt < flushIntervalMs) {
            return null
        }
        val batch = Batch(eventCount, rideEventCount, lastPackage, lastType, lastAt)
        eventCount = 0L
        rideEventCount = 0L
        lastPackage = null
        lastType = 0
        lastAt = 0L
        lastFlushAt = now
        return batch
    }

    companion object {
        const val DEFAULT_FLUSH_INTERVAL_MS = 5_000L
    }
}

/**
 * Generic "write at most once per interval unless the value changed" throttle
 * for frequently recorded health fields.
 */
class WriteThrottle(private val intervalMs: Long) {
    private val lastWrite = HashMap<String, Pair<Long, Any?>>()

    @Synchronized
    fun shouldWrite(key: String, value: Any?, now: Long): Boolean {
        val previous = lastWrite[key]
        if (previous == null || previous.second != value || now - previous.first >= intervalMs ||
            now < previous.first
        ) {
            lastWrite[key] = now to value
            return true
        }
        return false
    }
}
