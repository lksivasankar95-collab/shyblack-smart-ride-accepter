package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Package identity for accessibility windows whose root node is unavailable (H1).
 *
 * `AccessibilityWindowInfo` exposes no package name; the only verified source
 * is the system-populated `AccessibilityEvent.packageName` together with
 * `AccessibilityEvent.windowId`. This registry remembers which ride package
 * last emitted an event for a window id, so a root-less overlay window can
 * still be attributed and offered to OCR. Window titles and the foreground
 * app are never used. Entries expire after [ttlMs] and are dropped when the
 * window disappears.
 */
class WindowPackageRegistry(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = 32,
) {
    private data class Entry(val packageName: String, val at: Long)

    private val entries = LinkedHashMap<Int, Entry>()

    @Synchronized
    fun record(windowId: Int, packageName: String?, now: Long) {
        if (windowId < 0) return
        val normalized = packageName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
        // Only ride-platform packages are remembered; unrelated apps never
        // become OCR candidates through this path.
        if (RidePlatform.fromPackage(normalized) == null) {
            entries.remove(windowId)
            return
        }
        entries.remove(windowId)
        entries[windowId] = Entry(normalized, now)
        while (entries.size > maxEntries) {
            entries.remove(entries.keys.first())
        }
    }

    @Synchronized
    fun packageFor(windowId: Int, now: Long): String? {
        val entry = entries[windowId] ?: return null
        if (now - entry.at > ttlMs || now < entry.at) {
            entries.remove(windowId)
            return null
        }
        return entry.packageName
    }

    /** Drops entries for windows that are no longer on screen. */
    @Synchronized
    fun retainOnly(visibleWindowIds: Set<Int>) {
        entries.keys.retainAll(visibleWindowIds)
    }

    @Synchronized
    fun clear() = entries.clear()

    companion object {
        const val DEFAULT_TTL_MS = 120_000L

        /**
         * Resolves the package for a window. The root node's package wins;
         * the registry is used only when the root is unavailable.
         */
        fun resolve(rootPackage: String?, registeredPackage: String?): String? =
            rootPackage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                ?: registeredPackage
    }
}
