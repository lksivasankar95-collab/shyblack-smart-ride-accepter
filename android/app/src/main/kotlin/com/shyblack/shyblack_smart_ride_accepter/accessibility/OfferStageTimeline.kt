package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Per-offer stage timestamps for the accept path (speed fix 2026-12-18).
 * All times are SystemClock.elapsedRealtime() milliseconds; numbers only, no
 * offer text, so the line is safe in release logcat (tag ShyBlackTiming).
 *
 * Stages:
 *  - appeared: the ride app changed its window (event time minus Android's
 *    delivery delay; equal to detected when the delivery delay is unknown)
 *  - detected: ShyBlack received the event or tick for this offer
 *  - ocr: OCR text ready (OCR offers only)
 *  - fareRead / fareValidated: fare extracted / eligibility decided
 *  - safety: every dispatch gate passed (claim, call block, arbitration)
 *  - attempt: tap or click executed
 *  - result: verification final, or the reason nothing was tapped
 */
class OfferStageTimeline(
    val recordId: String,
    val platform: String,
    val appearedAt: Long,
    val detectedAt: Long,
    val ocrAt: Long?,
    val fareReadAt: Long,
    val fareValidatedAt: Long,
) {
    @Volatile var safetyAt: Long? = null
        private set
    @Volatile var attemptAt: Long? = null
        private set
    @Volatile var resultAt: Long? = null
        private set
    @Volatile var result: String? = null
        private set

    fun markSafety(now: Long) {
        if (safetyAt == null) safetyAt = now
    }

    fun markAttempt(now: Long) {
        if (attemptAt == null) attemptAt = now
    }

    /** First result wins; returns false when a result was already recorded. */
    @Synchronized
    fun markResult(now: Long, outcome: String): Boolean {
        if (resultAt != null) return false
        resultAt = now
        result = outcome
        return true
    }

    fun line(): String {
        fun gap(from: Long?, to: Long?): Long = if (from == null || to == null) -1L else to - from
        val beforeAttempt = attemptAt ?: safetyAt ?: fareValidatedAt
        return "offer-timeline offerId=$recordId platform=$platform " +
            "appearedToDetectedMs=${gap(appearedAt, detectedAt)} " +
            "detectedToOcrMs=${gap(detectedAt, ocrAt)} " +
            "detectedToFareReadMs=${gap(detectedAt, fareReadAt)} " +
            "fareReadToValidatedMs=${gap(fareReadAt, fareValidatedAt)} " +
            "validatedToSafetyMs=${gap(fareValidatedAt, safetyAt)} " +
            "safetyToAttemptMs=${gap(safetyAt, attemptAt)} " +
            "attemptToResultMs=${gap(attemptAt, resultAt)} " +
            "appearedToAttemptMs=${gap(appearedAt, attemptAt)} " +
            "appearedToResultMs=${gap(appearedAt, resultAt)} " +
            "lastStageBeforeResultMs=${gap(beforeAttempt, resultAt)} " +
            "result=${result ?: "pending"}"
    }

    companion object {
        /** [deliveryMs] < 0 means unknown (tick or OCR trigger). */
        fun appearedAt(eventAt: Long, deliveryMs: Long): Long =
            if (deliveryMs > 0L) eventAt - deliveryMs else eventAt
    }
}
