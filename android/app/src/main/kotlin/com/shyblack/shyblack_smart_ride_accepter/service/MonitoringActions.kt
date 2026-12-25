package com.shyblack.shyblack_smart_ride_accepter.service

object MonitoringActions {
    const val ACTION_START = "com.shyblack.ride.action.START"
    const val ACTION_PAUSE = "com.shyblack.ride.action.PAUSE"
    const val ACTION_RESUME = "com.shyblack.ride.action.RESUME"
    const val ACTION_STOP = "com.shyblack.ride.action.STOP"

    /** Who asked for the stop: app or notification (the panel calls directly). */
    const val EXTRA_SOURCE = "source"
    const val ACTION_REFRESH = "com.shyblack.ride.action.REFRESH"

    // Restores an already-enabled monitoring session after a reboot or process
    // restart without clearing the user's UPI-protection preference.
    const val ACTION_RESTORE = "com.shyblack.ride.action.RESTORE"
}
