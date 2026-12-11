package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Native authority over turning production auto accept ON (M6).
 *
 * A settings sync from Flutter may always keep it ON or turn it OFF, but may
 * turn it from OFF to ON only within [ARM_WINDOW_MS] of the confirmation
 * dialog arming it. After a reboot or update native forces it OFF, and a
 * stale stored Flutter value can therefore never silently re-enable it.
 */
object AutoAcceptEnablePolicy {
    const val ARM_WINDOW_MS = 60_000L

    fun resolve(requested: Boolean, current: Boolean, armedAtMs: Long, nowMs: Long): Boolean {
        if (!requested) return false
        if (current) return true
        if (armedAtMs < 0L) return false
        val age = nowMs - armedAtMs
        return age in 0..ARM_WINDOW_MS
    }
}
