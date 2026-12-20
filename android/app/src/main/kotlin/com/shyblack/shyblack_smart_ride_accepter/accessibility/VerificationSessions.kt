package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Fix 2 (2026-12-14): which result check owns each platform's screen.
 *
 * A result check reads the platform's screen after a tap. If a second offer
 * on the same platform is tapped while the first check is still running, the
 * screen now belongs to the second offer: anything the first check would read
 * (an in-order screen, a failure message) could be the second offer's result.
 * The older check is therefore superseded and ends as an explicit "result
 * unknown" (`verify_superseded`), never as accepted or failed.
 *
 * Ownership follows the tap time, not the order in which checks start: a
 * check that starts late for an older tap never takes over from a newer one.
 *
 * Bounded: one active check per platform, at most [maxSuperseded] superseded
 * ids remembered (each is cleared when its chain reaches its final step).
 * Main thread only.
 */
class VerificationSessions(private val maxSuperseded: Int = 16) {
    enum class Status { ACTIVE, SUPERSEDED, UNKNOWN }

    private data class Session(val recordId: String, val executedAt: Long)

    private val active = HashMap<RidePlatform, Session>()
    private val superseded = LinkedHashSet<String>()

    /**
     * Starts [recordId]'s check for a tap at [executedAt]; returns the record
     * that lost ownership (the previous one, or [recordId] itself when a newer
     * tap already owns the screen), or null.
     */
    fun begin(platform: RidePlatform, recordId: String, executedAt: Long): String? {
        val current = active[platform]
        if (current == null || current.recordId == recordId) {
            superseded.remove(recordId)
            active[platform] = Session(recordId, executedAt)
            return null
        }
        val loser = if (executedAt >= current.executedAt) {
            active[platform] = Session(recordId, executedAt)
            current.recordId
        } else {
            recordId
        }
        superseded.add(loser)
        while (superseded.size > maxSuperseded) superseded.remove(superseded.first())
        return loser
    }

    fun status(platform: RidePlatform, recordId: String): Status = when {
        active[platform]?.recordId == recordId -> Status.ACTIVE
        recordId in superseded -> Status.SUPERSEDED
        else -> Status.UNKNOWN
    }

    /** The check for [recordId] reached its final step. */
    fun end(platform: RidePlatform, recordId: String) {
        if (active[platform]?.recordId == recordId) active.remove(platform)
        superseded.remove(recordId)
    }

    fun activeCount(): Int = active.size

    /** A post-tap check currently owns [platform]'s screen. */
    fun hasActive(platform: RidePlatform): Boolean = active.containsKey(platform)

    fun supersededCount(): Int = superseded.size

    fun clear() {
        active.clear()
        superseded.clear()
    }
}
