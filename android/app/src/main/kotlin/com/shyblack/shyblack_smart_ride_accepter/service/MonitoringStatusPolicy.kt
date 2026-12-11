package com.shyblack.shyblack_smart_ride_accepter.service

/**
 * Pure monitoring status transitions (M8).
 *
 * Status values: stopped, starting, running, paused, error.
 *  - STARTING must be confirmed by the foreground service (heartbeat) within
 *    [startTimeoutMs]; otherwise the effective status is ERROR, never a
 *    permanent STARTING.
 *  - RUNNING/PAUSED without a fresh heartbeat are reported as STOPPED for the
 *    UI, but the monitoring *intent* stays so the service can be healed.
 */
object MonitoringStatusPolicy {
    const val STOPPED = "stopped"
    const val STARTING = "starting"
    const val RUNNING = "running"
    const val PAUSED = "paused"
    const val ERROR = "error"

    const val START_TIMEOUT_MS = 20_000L

    fun effective(
        status: String,
        serviceAlive: Boolean,
        statusAgeMs: Long,
        startTimeoutMs: Long = START_TIMEOUT_MS,
    ): String = when (status) {
        STOPPED, ERROR -> status
        STARTING -> when {
            serviceAlive -> STARTING
            statusAgeMs in 0..startTimeoutMs -> STARTING
            else -> ERROR
        }
        RUNNING, PAUSED -> if (serviceAlive) status else STOPPED
        else -> STOPPED
    }

    /** What the app should do when the user presses Start. */
    enum class StartAction { START_SERVICE, REFRESH_SERVICE, ALREADY_ACTIVE }

    fun startAction(status: String, serviceAlive: Boolean): StartAction = when {
        status == RUNNING || status == PAUSED ->
            if (serviceAlive) StartAction.ALREADY_ACTIVE else StartAction.START_SERVICE
        status == STARTING && serviceAlive -> StartAction.REFRESH_SERVICE
        else -> StartAction.START_SERVICE
    }

    /** When the service confirms it is alive while STARTING, it must become RUNNING. */
    fun onServiceConfirmed(status: String): String =
        if (status == STARTING) RUNNING else status

    /** Payment-app protection follows the monitoring intent, not the heartbeat (M1). */
    fun protectionRequired(status: String): Boolean =
        status == RUNNING || status == PAUSED || status == STARTING
}
