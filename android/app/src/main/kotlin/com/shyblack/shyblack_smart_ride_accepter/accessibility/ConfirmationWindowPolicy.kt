package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Which windows may prove an acceptance (N20).
 *
 * A previous ride's in-order screen ("Go to pickup", …) can still be open
 * behind a new offer. If that tap loses, the old screen reappears and its
 * phrases would read as CONFIRMED. Only the offer's own window, or a window
 * first seen at or after the action, may confirm. Older windows still count
 * for FAILED and STILL_OFFERING, which can only make the result more cautious.
 */
object ConfirmationWindowPolicy {
    fun mayConfirm(
        windowId: Int?,
        offerWindowId: Int?,
        firstSeenAt: Long?,
        actionAt: Long,
    ): Boolean {
        if (windowId == null || windowId < 0) return false
        if (offerWindowId != null && offerWindowId >= 0 && windowId == offerWindowId) return true
        // Never noted before this check: it was not seen before the action.
        return firstSeenAt == null || firstSeenAt >= actionAt
    }
}

/**
 * First time each ride-platform window id was seen (elapsedRealtime).
 * Entries are not dropped when a window is hidden, so a screen covered by an
 * offer card keeps its original first-seen time. Bounded, oldest evicted.
 */
class WindowFirstSeen(private val maxEntries: Int = 512) {
    private val firstSeen = LinkedHashMap<Int, Long>()

    @Synchronized
    fun note(windowId: Int, now: Long) {
        if (firstSeen.containsKey(windowId)) return
        firstSeen[windowId] = now
        while (firstSeen.size > maxEntries) firstSeen.remove(firstSeen.keys.first())
    }

    @Synchronized
    fun firstSeenAt(windowId: Int): Long? = firstSeen[windowId]
}
