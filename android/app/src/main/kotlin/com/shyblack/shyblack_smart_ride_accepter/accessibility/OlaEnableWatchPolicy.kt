package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Speed 2026-12-20: while an approved Ola card waits for its "ACCEPT IN n"
 * button, ShyBlack re-checks that one cached button every [POLL_MS] instead of
 * waiting for Ola's next screen event or the 800 ms tick. When the button is
 * pressable it starts one immediate screen read; the normal pipeline (every
 * rule and dispatch gate) then decides and taps. It never taps by itself.
 */
object OlaEnableWatchPolicy {
    const val POLL_MS = 40L
    const val MAX_WATCH_MS = OlaOfferFramePolicy.TARGET_WAIT_MS

    enum class Step { CONTINUE, FIRE, STOP }

    fun next(elapsedMs: Long, stillAwaiting: Boolean, nodeLive: Boolean, enabled: Boolean): Step = when {
        !stillAwaiting || !nodeLive -> Step.STOP
        enabled -> Step.FIRE
        elapsedMs >= MAX_WATCH_MS -> Step.STOP
        else -> Step.CONTINUE
    }
}
