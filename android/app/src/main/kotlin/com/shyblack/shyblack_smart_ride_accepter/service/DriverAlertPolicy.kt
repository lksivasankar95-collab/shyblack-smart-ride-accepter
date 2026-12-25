package com.shyblack.shyblack_smart_ride_accepter.service

/**
 * SE1 (REAL DEVICE 2026-12-25): the pass ended at 06:36 and was renewed at
 * 09:46; ten eligible offers in between got no tap and only a quiet line said
 * so. Each problem is announced once, and again only after it was solved.
 * Display only: nothing here allows or blocks a tap.
 */
class DriverAlertPolicy {
    enum class Alert { PASS_ENDED, FAST_TAP_OFF }

    data class Input(
        val monitoring: Boolean,
        val autoAcceptOn: Boolean,
        val passEnded: Boolean,
        /** The driver set Fast tap up, and watches an app known to ignore accessibility taps. */
        val fastTapExpected: Boolean,
        val fastTapReady: Boolean,
        val nowMs: Long,
    )

    private val announced = mutableSetOf<Alert>()
    private var fastTapDownSince: Long? = null

    /** Alerts to show now. */
    @Synchronized
    fun due(input: Input): Set<Alert> {
        if (!input.passEnded) announced.remove(Alert.PASS_ENDED)
        if (input.fastTapReady) announced.remove(Alert.FAST_TAP_OFF)
        val active = input.monitoring && input.autoAcceptOn
        val fastTapDown = active && !input.passEnded && input.fastTapExpected && !input.fastTapReady
        val downSince = if (fastTapDown) fastTapDownSince ?: input.nowMs else null
        fastTapDownSince = downSince
        val due = buildSet {
            if (active && input.passEnded) add(Alert.PASS_ENDED)
            if (downSince != null && input.nowMs - downSince >= FAST_TAP_GRACE_MS) add(Alert.FAST_TAP_OFF)
        } - announced
        announced += due
        return due
    }

    companion object {
        /** Connecting after a start or a network change takes a while. */
        const val FAST_TAP_GRACE_MS = 60_000L
    }
}
