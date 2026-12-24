package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import java.util.UUID

/**
 * Single-flight action guard (duplicate-tap incident D1, 2026-12-12).
 * WIRED in ShyBlackAccessibilityService.dispatchRealAccept since the
 * engineering recovery of 2026-12-12: every real accept dispatch (node or
 * gesture, first frame or re-evaluation) must be granted a claim first.
 *
 * Contract:
 *  - At most one physical action per [OfferActionKey] while a claim exists,
 *    whether that claim is pending, dispatched, failed or timed out.
 *  - A claim ends when the offer has been unseen for [holdMs] (a claim whose
 *    tap was delivered holds for [dispatchedHoldMs] after the claim), or (AR1,
 *    2026-12-13) through [release] when its attempt is known to have sent no
 *    tap, or the platform showed the tap failed. A claim whose tap was
 *    delivered and not proven failed is never released early. There is no
 *    automatic retry: a released claim only lets a later frame that passes
 *    every gate claim again.
 *  - AR1: claims are timed with elapsedRealtime, which restarts at boot. A
 *    claim dated more than [holdMs] in the future predates a reboot and is
 *    discarded (it used to hold the key until the clock caught up).
 *  - [tryClaim] is atomic; claims are written through [ClaimStore] before the
 *    caller may dispatch, so they survive process recreation.
 *  - Every claim and every refusal gets a unique action-event id, so history
 *    deduplication can never erase evidence of an attempt.
 */
class ActionSingleFlightGuard(
    private val store: ClaimStore,
    private val holdMs: Long = DEFAULT_HOLD_MS,
    private val dispatchedHoldMs: Long = DISPATCHED_HOLD_MS,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    enum class Status { CLAIMED, DISPATCHED, DISPATCH_FAILED }

    data class Claim(
        val key: String,
        val actionEventId: String,
        val claimedAt: Long,
        val lastSeenAt: Long,
        val status: Status,
        /** Offer window the claim was taken for; null when unknown (older claims). */
        val windowId: Int? = null,
    )

    sealed class Result {
        abstract val actionEventId: String

        data class Granted(override val actionEventId: String) : Result()

        data class Refused(
            override val actionEventId: String,
            val heldBy: String,
            val heldStatus: Status,
        ) : Result()
    }

    /** Persistence seam (SharedPreferences commit() in production). */
    interface ClaimStore {
        fun load(): Map<String, Claim>
        fun save(claims: Map<String, Claim>)
    }

    private val lock = Any()

    /**
     * [windowId] is the offer window being tapped. [isNewOfferCard] is asked
     * only when a delivered tap holds the key and [windowId] differs from the
     * claim's window: true means that window is a fresh offer card (live
     * 2026-12-24 07:30: the rider cancelled and Uber re-posted the same ₹77.25
     * order in a new bottom card, which must be accepted again). The trip
     * screen that was re-tapped at 06:40 was a near full-screen window, so it
     * is still refused.
     */
    fun tryClaim(
        key: OfferActionKey,
        now: Long,
        windowId: Int? = null,
        isNewOfferCard: () -> Boolean = { false },
    ): Result = synchronized(lock) {
        val claims = store.load().filterValues { isLive(it, now) }.toMutableMap()
        val existing = claims[key.value]
        if (existing != null && !RepostPolicy.isRepost(existing, windowId, isNewOfferCard)) {
            // Seeing the offer again extends the hold: a card that stays on
            // screen can never be tapped twice.
            claims[key.value] = existing.copy(lastSeenAt = maxOf(existing.lastSeenAt, now))
            store.save(claims)
            return Result.Refused(idFactory(), existing.actionEventId, existing.status)
        }
        val id = idFactory()
        claims[key.value] = Claim(key.value, id, now, now, Status.CLAIMED, windowId)
        store.save(claims)
        Result.Granted(id)
    }

    /**
     * Records what the attempt that owns the claim did. DISPATCHED: a tap was
     * delivered. DISPATCH_FAILED: the platform API refused or cancelled it, so
     * it is unknown whether the ride app saw a touch. Both keep holding the
     * key (fail closed); only [release] ends a claim early.
     */
    fun markDispatched(key: OfferActionKey, actionEventId: String, success: Boolean) =
        synchronized(lock) {
            val claims = store.load().toMutableMap()
            val claim = claims[key.value] ?: return@synchronized
            if (claim.actionEventId != actionEventId) return@synchronized
            claims[key.value] = claim.copy(
                status = if (success) Status.DISPATCHED else Status.DISPATCH_FAILED,
            )
            store.save(claims)
        }

    /**
     * AR1: ends the claim held by [actionEventId] so that a later, fully
     * re-validated frame may claim the key again. Callers use it only when
     * [ActionClaimLifecyclePolicy] says no tap could have been accepted.
     * Another attempt's claim is never touched. Returns true when removed.
     */
    fun release(key: OfferActionKey, actionEventId: String): Boolean = synchronized(lock) {
        val claims = store.load().toMutableMap()
        val claim = claims[key.value] ?: return@synchronized false
        if (claim.actionEventId != actionEventId) return@synchronized false
        claims.remove(key.value)
        store.save(claims)
        true
    }

    private fun isLive(claim: Claim, now: Long): Boolean {
        val age = now - claim.lastSeenAt
        // age < 0 happens legitimately by a few ms between threads; a claim
        // dated more than holdMs ahead can only come from before a reboot.
        val dispatched = claim.status == Status.DISPATCHED
        if (-age > if (dispatched) maxOf(holdMs, dispatchedHoldMs) else holdMs) return false
        if (age < holdMs) return true
        // Live 2026-12-24 (Uber ₹74.63): after the accept tap the trip screen
        // showed the same fare with a "Confirm" label 2 min 54 s later and was
        // tapped again. A key whose tap was delivered keeps holding for
        // [dispatchedHoldMs] after it was claimed, so the accepted ride can
        // never be tapped again while the driver is on it.
        return dispatched && now - claim.claimedAt < dispatchedHoldMs
    }

    fun claims(): Map<String, Claim> = synchronized(lock) { store.load() }

    companion object {
        /** Longer than any observed Rapido/Uber card lifetime (~15–20 s). */
        const val DEFAULT_HOLD_MS = 60_000L

        /** Hold after a delivered tap: longer than the pickup + trip screens. */
        const val DISPATCHED_HOLD_MS = 30 * 60_000L
    }
}

/**
 * Offer identity for ACTIONS, stable across frames and across the
 * accessibility and OCR paths. It holds the platform and the fare only:
 * pickup distance and the button label can be read differently on two frames
 * of one card (OCR vs node text, distance order inference), and either
 * difference would allow a second tap. The cost is fail-closed: a different
 * offer with exactly the same fare inside the hold window is not auto-tapped
 * (it is still detected, recorded and shown to the driver).
 */
data class OfferActionKey(val value: String) {
    companion object {
        fun of(platform: RidePlatform, farePaise: Long?): OfferActionKey =
            OfferActionKey("${platform.wireName}|${farePaise ?: "none"}")
    }
}

/** Re-posted offer after a delivered tap (owner request 2026-12-24). */
object RepostPolicy {
    /** A bottom card starts at or below this share of the screen height. */
    const val CARD_MIN_TOP_FRACTION = 0.4

    fun isRepost(
        existing: ActionSingleFlightGuard.Claim,
        windowId: Int?,
        isNewOfferCard: () -> Boolean,
    ): Boolean =
        existing.status == ActionSingleFlightGuard.Status.DISPATCHED &&
            windowId != null && existing.windowId != null &&
            windowId != existing.windowId &&
            isNewOfferCard()

    /** Uber's offer sheet: a window whose top is in the lower part of the screen. */
    fun isBottomCard(windowTop: Int, screenHeight: Int): Boolean =
        screenHeight > 0 && windowTop >= (screenHeight * CARD_MIN_TOP_FRACTION).toInt()
}

/** Plain-text claim encoding (one claim per line, tab-separated). */
object ActionClaimCodec {
    fun encode(claims: Map<String, ActionSingleFlightGuard.Claim>): String =
        claims.values.joinToString("\n") { c ->
            listOfNotNull(c.key, c.actionEventId, c.claimedAt, c.lastSeenAt, c.status.name, c.windowId)
                .joinToString("\t")
        }

    fun decode(raw: String?): Map<String, ActionSingleFlightGuard.Claim> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, ActionSingleFlightGuard.Claim>()
        for (line in raw.split('\n')) {
            val parts = line.split('\t')
            if (parts.size != 5 && parts.size != 6) continue
            val claimedAt = parts[2].toLongOrNull() ?: continue
            val lastSeenAt = parts[3].toLongOrNull() ?: continue
            val status = runCatching { ActionSingleFlightGuard.Status.valueOf(parts[4]) }
                .getOrNull() ?: continue
            result[parts[0]] = ActionSingleFlightGuard.Claim(
                parts[0], parts[1], claimedAt, lastSeenAt, status,
                parts.getOrNull(5)?.toIntOrNull(),
            )
        }
        return result
    }
}
