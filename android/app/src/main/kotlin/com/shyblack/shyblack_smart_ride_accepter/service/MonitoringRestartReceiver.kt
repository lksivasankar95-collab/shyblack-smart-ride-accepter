package com.shyblack.shyblack_smart_ride_accepter.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.database.EventJournal

/**
 * Restarts an already-enabled monitoring session after a device reboot or an
 * application update. Without this, Android clears the foreground service while
 * the accessibility service and the persisted monitoring status survive, so
 * detection silently stops until the Flutter UI is reopened.
 */
class MonitoringRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: "unknown"
        val store = DetectionStore.get(context)
        // M6: a reboot or update never turns production auto-accept on.
        val wasOn = store.loadSettings().automaticAcceptanceEnabled
        store.forceAutomaticAcceptanceOff()
        // Multi-clicker follows the same rule: never resumes tapping on its own.
        val clickerWasOn = com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerStore(context).forceOff()
        if (clickerWasOn) Log.i(TAG, "multiclicker-forced-off action=$action")
        // Auto reject follows the same rule.
        val rejectWasOn = com.shyblack.shyblack_smart_ride_accepter.reject.AutoRejectStore(context).forceOff()
        if (rejectWasOn) Log.i(TAG, "autoreject-forced-off action=$action")
        // Fast tap too (owner request 2026-12-24): off after update or reboot.
        val fastTapWasOn = com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTap.forceOff(context)
        if (fastTapWasOn) Log.i(TAG, "fasttap-forced-off action=$action")
        // NT1: say so, or the driver waits for taps that never come.
        if (AutoAcceptStatusText.notifyForcedOff(
                wasOn = wasOn,
                platformAuthorized = com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            )
        ) {
            val posted = NotificationHelper.showAutoAcceptForcedOff(context)
            Log.i(TAG, "auto-accept-forced-off action=$action notified=$posted")
            // Fix 3: keep this on the phone; logcat loses it within minutes.
            EventJournal(java.io.File(context.filesDir, EventJournal.DIRECTORY_NAME), synchronous = true)
                .recordLogLine("auto-accept-forced-off action=${action.substringAfterLast('.')} notified=$posted")
        }
        val status = store.status()
        val settings = store.loadSettings()
        Log.i(
            TAG,
            "restart-broadcast action=$action status=$status " +
                "platforms=${settings.platforms.size}",
        )
        if (status != DetectionStore.STATUS_RUNNING) {
            store.recordRestoreAttempt(action, success = false)
            return
        }
        if (settings.platforms.isEmpty()) {
            store.recordRestoreAttempt(action, success = false)
            return
        }
        val serviceIntent = Intent(context, MonitoringForegroundService::class.java)
            .setAction(MonitoringActions.ACTION_RESTORE)
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
            store.recordRestoreAttempt(action, success = true)
        } catch (error: Exception) {
            store.recordRestoreAttempt(action, success = false)
            store.recordError("restart receiver: ${error.message}")
            Log.w(TAG, "Unable to restore monitoring service", error)
        }
    }

    companion object {
        private const val TAG = "ShyBlackRestart"
    }
}
