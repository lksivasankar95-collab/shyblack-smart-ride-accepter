package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Fix 3 (2026-12-14): keeps high-frequency diagnostic lines from flooding
 * logcat's 256 KiB buffer (live 07:50–08:00: 993 `rapido-event-late`,
 * 375 `slow-inspection`, 224 `rapido-target` of 2,059 ShyBlack lines).
 *
 * [LatencySummary]: individual line only for outliers (≥ [outlierMs]); every
 * sample is counted and summarised (count, p50, max) at most once per
 * [windowMs]. [ChangeOnly]: a line is logged only when its signature changes
 * for a key; repeats are counted and reported with the next change.
 * Pure, main-thread only, bounded memory.
 */
object DiagnosticRateLimiter {
    class LatencySummary(
        val name: String,
        val outlierMs: Long,
        val windowMs: Long = 5_000L,
        private val maxSamples: Int = 256,
    ) {
        private val samples = ArrayList<Long>()
        private var count = 0
        private var max = 0L
        private var windowStart = -1L

        /** True when this sample should also be logged on its own. */
        fun isOutlier(valueMs: Long): Boolean = valueMs >= outlierMs

        /** Adds a sample; returns a summary line when the window has closed. */
        fun add(valueMs: Long, now: Long): String? {
            if (windowStart < 0) windowStart = now
            count++
            if (valueMs > max) max = valueMs
            if (samples.size < maxSamples) samples.add(valueMs)
            if (now - windowStart < windowMs) return null
            val sorted = samples.sorted()
            val line = "$name-summary count=$count p50=${sorted[sorted.size / 2]} " +
                "p95=${sorted[((sorted.size - 1) * 95) / 100]} max=$max windowMs=${now - windowStart}"
            samples.clear()
            count = 0
            max = 0L
            windowStart = -1L
            return line
        }
    }

    class ChangeOnly(private val maxKeys: Int = 32) {
        private val last = LinkedHashMap<Int, String>()
        private val suppressed = HashMap<Int, Int>()

        /** Returns how many repeats were suppressed if [signature] changed for [key], else null. */
        fun changed(key: Int, signature: String): Int? {
            if (last[key] == signature) {
                suppressed[key] = (suppressed[key] ?: 0) + 1
                return null
            }
            last.remove(key)
            last[key] = signature
            while (last.size > maxKeys) {
                val oldest = last.keys.first()
                last.remove(oldest)
                suppressed.remove(oldest)
            }
            return suppressed.remove(key) ?: 0
        }
    }
}
