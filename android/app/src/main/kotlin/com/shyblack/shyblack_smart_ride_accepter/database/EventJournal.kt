package com.shyblack.shyblack_smart_ride_accepter.database

import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Fix 3 (2026-12-14): a small, bounded, app-private record of offer events.
 *
 * Why: logcat's 256 KiB buffer overwrote the evidence of missed offers within
 * minutes. This journal keeps the offer lifecycle (detect, dispatch, block,
 * verification result) on the phone, at a fixed size.
 *
 * * Two tiers, each its own file pair (current + one rotated): **critical**
 *   (taps, blocks, results, forced-off) and **routine** (detections,
 *   summaries). Routine volume can never rotate critical evidence away.
 * * Bounded: each tier ≤ 2 × [maxFileBytes]; rotation keeps the newest file.
 * * Off the critical path: callers only build a short line and enqueue it;
 *   one background thread writes. A full queue drops the line and counts it;
 *   counts are written into the next record (`dropped=`).
 * * Privacy: only allowlisted `key=value` tokens whose value is a short
 *   identifier/number are kept ([sanitize]); screen text, phrases, names,
 *   addresses and numbers with spaces are never written.
 * * Never throws to its caller.
 */
class EventJournal(
    private val directory: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
    queueCapacity: Int = DEFAULT_QUEUE_CAPACITY,
    synchronous: Boolean = false,
) {
    enum class Tier(val fileName: String) { CRITICAL("critical.jsonl"), ROUTINE("routine.jsonl") }

    private val droppedCritical = AtomicLong(0)
    private val droppedRoutine = AtomicLong(0)
    private val writeFailures = AtomicLong(0)
    private val writer: ThreadPoolExecutor? = if (synchronous) {
        null
    } else {
        ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(queueCapacity),
            { runnable -> Thread(runnable, "shyblack-journal").apply { isDaemon = true } },
        )
    }

    /** Records [event] for [offerId] with sanitized [fields]. Never throws. */
    fun record(tier: Tier, event: String, offerId: String?, fields: Map<String, String> = emptyMap()) {
        try {
            val line = format(clock(), event, offerId, fields)
            val task = Runnable { append(tier, line) }
            if (writer == null) task.run() else writer.execute(task)
        } catch (_: RejectedExecutionException) {
            (if (tier == Tier.CRITICAL) droppedCritical else droppedRoutine).incrementAndGet()
        } catch (_: Exception) {
            writeFailures.incrementAndGet()
        }
    }

    /**
     * Records one of ShyBlack's own diagnostic log messages
     * (`event key=value …`). The first token is the event name.
     */
    fun recordLogLine(message: String) {
        val tokens = message.trim().split(' ')
        val event = tokens.firstOrNull()?.takeIf { EVENT_NAME.matches(it) } ?: return
        val fields = LinkedHashMap<String, String>()
        var offerId: String? = null
        for (token in tokens.drop(1)) {
            val eq = token.indexOf('=')
            if (eq <= 0) continue
            val key = token.substring(0, eq)
            val value = token.substring(eq + 1)
            if (key == "offerId") {
                offerId = sanitize(value)
            } else if (KEY.matches(key) && fields.size < MAX_FIELDS) {
                sanitize(value)?.let { fields[key] = it }
            }
        }
        record(tierFor(event, fields), event, offerId, fields)
    }

    /** Stops the writer after queued lines are written (bounded wait). */
    fun close(waitMs: Long = 500) {
        writer?.shutdown()
        try {
            writer?.awaitTermination(waitMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    fun stats(): Map<String, Long> = mapOf(
        "droppedCritical" to droppedCritical.get(),
        "droppedRoutine" to droppedRoutine.get(),
        "writeFailures" to writeFailures.get(),
        "criticalBytes" to tierBytes(Tier.CRITICAL),
        "routineBytes" to tierBytes(Tier.ROUTINE),
    )

    /** The newest [max] lines of [tier], oldest first (rotated file first). */
    fun tail(tier: Tier, max: Int): List<String> = try {
        val lines = mutableListOf<String>()
        rotatedFile(tier).takeIf { it.exists() }?.readLines()?.let(lines::addAll)
        currentFile(tier).takeIf { it.exists() }?.readLines()?.let(lines::addAll)
        lines.takeLast(max)
    } catch (_: Exception) {
        emptyList()
    }

    fun tierBytes(tier: Tier): Long = currentFile(tier).length() + rotatedFile(tier).length()

    // One lock for every instance in the process (the service and the
    // restart receiver may both write).
    private fun append(tier: Tier, line: String) = synchronized(FILE_LOCK) {
        try {
            if (!directory.exists()) directory.mkdirs()
            val current = currentFile(tier)
            val withCounts = withDropCounts(line)
            val bytes = (withCounts + "\n").toByteArray(Charsets.UTF_8)
            if (current.exists() && current.length() + bytes.size > maxFileBytes) {
                val rotated = rotatedFile(tier)
                if (rotated.exists()) rotated.delete()
                if (!current.renameTo(rotated)) current.delete()
            }
            current.appendBytes(bytes)
        } catch (_: Exception) {
            writeFailures.incrementAndGet()
        }
    }

    private fun withDropCounts(line: String): String {
        val critical = droppedCritical.getAndSet(0)
        val routine = droppedRoutine.getAndSet(0)
        if (critical == 0L && routine == 0L) return line
        return line.removeSuffix("}") + ",\"droppedCritical\":$critical,\"droppedRoutine\":$routine}"
    }

    private fun currentFile(tier: Tier) = File(directory, tier.fileName)

    private fun rotatedFile(tier: Tier) = File(directory, tier.fileName + ".1")

    companion object {
        private val FILE_LOCK = Any()
        const val DIRECTORY_NAME = "event_journal"
        const val DEFAULT_MAX_FILE_BYTES = 128L * 1024
        const val DEFAULT_QUEUE_CAPACITY = 512
        private const val MAX_FIELDS = 24
        private const val MAX_VALUE_LENGTH = 64
        private val EVENT_NAME = Regex("[a-z][a-z0-9-]{1,48}")
        private val KEY = Regex("[A-Za-z][A-Za-z0-9]{0,31}")
        private val SAFE_VALUE = Regex("[A-Za-z0-9_.:\\-]{1,$MAX_VALUE_LENGTH}")

        /** Events that describe a tap, a block or a final result. */
        private val CRITICAL_EVENTS = setOf(
            "accept-dispatch",
            "accept-dispatch-blocked",
            "accept-single-flight-granted",
            "accept-single-flight-refused",
            "accept-executed",
            "accept-verify-superseded",
            "accept-verify-dropped",
            "accept-verify-read-error",
            "accept-verify-failure-phrase",
            "accept-gesture-cancelled",
            "accept-gesture-exception",
            "auto-accept-forced-off",
            "uber-capability",
            "accept-entitlement",
            "accept-node-fallback",
            "accept-pretap-retry",
            "accept-covered",
            "accept-over-other-app",
            "monitoring-stop",
            "driver-alert",
            "fasttap-link",
            "fasttap-port",
            "fasttap-touch-failed",
        )

        fun tierFor(event: String, fields: Map<String, String>): Tier = when {
            event in CRITICAL_EVENTS -> Tier.CRITICAL
            event == "accept-verify" && fields["final"] == "true" -> Tier.CRITICAL
            event == "detect" && fields["eligibility"] == "eligible" &&
                fields["duplicate"] == "false" -> Tier.CRITICAL
            else -> Tier.ROUTINE
        }

        /** A value is kept only if it is a short identifier or number. */
        fun sanitize(value: String): String? = value.takeIf { SAFE_VALUE.matches(it) }

        fun format(at: Long, event: String, offerId: String?, fields: Map<String, String>): String {
            val out = StringBuilder(96)
            out.append("{\"t\":").append(at).append(",\"e\":\"").append(sanitize(event) ?: "?").append('"')
            offerId?.let(::sanitize)?.let { out.append(",\"id\":\"").append(it).append('"') }
            for ((key, value) in fields) {
                if (!KEY.matches(key)) continue
                val safe = sanitize(value) ?: continue
                out.append(",\"").append(key).append("\":\"").append(safe).append('"')
            }
            return out.append('}').toString()
        }
    }
}
