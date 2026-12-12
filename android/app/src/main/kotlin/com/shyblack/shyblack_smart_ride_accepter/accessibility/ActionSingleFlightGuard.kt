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
 *  - A claim ends only when the offer has been unseen for [holdMs]; there is
 *    no automatic retry.
 *  - [tryClaim] is atomic; claims are written through [ClaimStore] before the
 *    caller may dispatch, so they survive process recreation.
 *  - Every claim and every refusal gets a unique action-event id, so history
 *    deduplication can never erase evidence of an attempt.
 */
class ActionSingleFlightGuard(
    private val store: ClaimStore,
    private val holdMs: Long = DEFAULT_HOLD_MS,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    enum class Status { CLAIMED, DISPATCHED, DISPATCH_FAILED }

    data class Claim(
        val key: String,
        val actionEventId: String,
        val claimedAt: Long,
        val lastSeenAt: Long,
        val status: Status,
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

    fun tryClaim(key: OfferActionKey, now: Long): Result = synchronized(lock) {
        val claims = store.load().filterValues { now - it.lastSeenAt < holdMs }.toMutableMap()
        val existing = claims[key.value]
        if (existing != null) {
            // Seeing the offer again extends the hold: a card that stays on
            // screen can never be tapped twice.
            claims[key.value] = existing.copy(lastSeenAt = maxOf(existing.lastSeenAt, now))
            store.save(claims)
            return Result.Refused(idFactory(), existing.actionEventId, existing.status)
        }
        val id = idFactory()
        claims[key.value] = Claim(key.value, id, now, now, Status.CLAIMED)
        store.save(claims)
        Result.Granted(id)
    }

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

    fun claims(): Map<String, Claim> = synchronized(lock) { store.load() }

    companion object {
        /** Longer than any observed Rapido/Uber card lifetime (~15–20 s). */
        const val DEFAULT_HOLD_MS = 60_000L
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

/** Plain-text claim encoding (one claim per line, tab-separated). */
object ActionClaimCodec {
    fun encode(claims: Map<String, ActionSingleFlightGuard.Claim>): String =
        claims.values.joinToString("\n") { c ->
            listOf(c.key, c.actionEventId, c.claimedAt, c.lastSeenAt, c.status.name)
                .joinToString("\t")
        }

    fun decode(raw: String?): Map<String, ActionSingleFlightGuard.Claim> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, ActionSingleFlightGuard.Claim>()
        for (line in raw.split('\n')) {
            val parts = line.split('\t')
            if (parts.size != 5) continue
            val claimedAt = parts[2].toLongOrNull() ?: continue
            val lastSeenAt = parts[3].toLongOrNull() ?: continue
            val status = runCatching { ActionSingleFlightGuard.Status.valueOf(parts[4]) }
                .getOrNull() ?: continue
            result[parts[0]] = ActionSingleFlightGuard.Claim(
                parts[0], parts[1], claimedAt, lastSeenAt, status,
            )
        }
        return result
    }
}
