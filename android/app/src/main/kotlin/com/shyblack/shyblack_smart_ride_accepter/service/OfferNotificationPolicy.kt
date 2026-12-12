package com.shyblack.shyblack_smart_ride_accepter.service

/**
 * Pure rules for the eligible-offer notification (no Android types, unit-tested).
 *
 * Root cause fixed 2026-12-12 (reports/ENGINEERING_RECOVERY/NOTIFICATION_ROOT_CAUSE.md):
 * the old rule suppressed every notification while test mode was ON. With the
 * compliance gate OFF, test mode is the owner's normal operating state, so
 * drivers got no alert at all. Test mode governs simulated *actions*, not
 * alerts; a notification is never a platform action.
 *
 * Anti-spam: only an offer that was newly persisted (not a duplicate
 * accessibility event, not a re-sighting) is a candidate, and the id is
 * derived from the offer identity, so a re-post replaces instead of stacking.
 */
object OfferNotificationPolicy {
    enum class Status(val wire: String) {
        POSTED("posted"),
        DISABLED_IN_SETTINGS("disabled_in_settings"),
        PERMISSION_DENIED("permission_denied"),
        CHANNEL_BLOCKED("channel_blocked"),
        FAILED("failed"),
    }

    const val ID_BASE = 2_000
    private const val ID_RANGE = 1_000_000

    /** Whether this offer should produce an eligible-offer notification attempt. */
    fun isCandidate(
        eligible: Boolean,
        farePaise: Long?,
        monitoringActive: Boolean,
        uniqueOffer: Boolean,
    ): Boolean = eligible && farePaise != null && farePaise > 0L && monitoringActive && uniqueOffer

    /** Null means "go ahead and post"; otherwise the reason it cannot be delivered. */
    fun preflight(
        enabledInSettings: Boolean,
        appNotificationsAllowed: Boolean,
        channelEnabled: Boolean,
    ): Status? = when {
        !enabledInSettings -> Status.DISABLED_IN_SETTINGS
        !appNotificationsAllowed -> Status.PERMISSION_DENIED
        !channelEnabled -> Status.CHANNEL_BLOCKED
        else -> null
    }

    /** Stable id per offer identity (dedupe key, else record id). Never the FGS id. */
    fun notificationId(dedupeKey: String, recordId: String): Int {
        val key = dedupeKey.ifBlank { recordId }
        return ID_BASE + Math.floorMod(key.hashCode(), ID_RANGE)
    }
}
