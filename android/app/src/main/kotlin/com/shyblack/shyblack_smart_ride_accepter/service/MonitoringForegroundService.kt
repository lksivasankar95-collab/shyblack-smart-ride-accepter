package com.shyblack.shyblack_smart_ride_accepter.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.floating.FloatingControlPanel
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppSession

class MonitoringForegroundService : Service() {
    private lateinit var store: DetectionStore
    private var panel: FloatingControlPanel? = null
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private val secureAppListener = object : SecureAppSession.Listener {
        override fun onSecureAppChanged(packageName: String?) {
            if (packageName != null) {
                panel?.remove()
                store.setOverlayVisible(false)
            }
            updateForeground()
            syncOverlay(store.loadSettings())
        }
    }
    private val heartbeat = object : Runnable {
        override fun run() {
            store.touchHeartbeat()
            heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = DetectionStore.get(this)
        val wasActive = store.status() == DetectionStore.STATUS_RUNNING ||
            store.status() == DetectionStore.STATUS_PAUSED
        store.recordServiceStart(restart = wasActive)
        Log.i(TAG, "service-created status=${store.status()} restart=$wasActive")
        NotificationHelper.ensureChannels(this)
        store.touchHeartbeat()
        heartbeatHandler.postDelayed(heartbeat, HEARTBEAT_INTERVAL_MS)
        panel = FloatingControlPanel(
            this,
            object : FloatingControlPanel.Listener {
                override fun onStart() {
                    startMonitoring(explicit = true)
                }

                override fun onPauseOrResume() {
                    when (store.status()) {
                        DetectionStore.STATUS_RUNNING -> pauseMonitoring()
                        DetectionStore.STATUS_PAUSED -> resumeMonitoring()
                        else -> startMonitoring()
                    }
                }

                override fun onStop() {
                    stopMonitoring()
                }
            },
        )
        SecureAppSession.addListener(secureAppListener)
        if (SecureAppSession.packageName != null) {
            panel?.remove()
            store.setOverlayVisible(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MonitoringActions.ACTION_START -> startMonitoring(explicit = true)
            MonitoringActions.ACTION_PAUSE -> pauseMonitoring()
            MonitoringActions.ACTION_RESUME -> resumeMonitoring()
            MonitoringActions.ACTION_STOP -> stopMonitoring()
            MonitoringActions.ACTION_REFRESH -> refresh()
            MonitoringActions.ACTION_RESTORE -> {
                Log.i(TAG, "restore-request status=${store.status()}")
                // A restore never overrides a driver's explicit stop.
                when (store.status()) {
                    DetectionStore.STATUS_RUNNING,
                    DetectionStore.STATUS_STARTING -> startMonitoring(explicit = false)
                    DetectionStore.STATUS_PAUSED -> refresh()
                    else -> stopSelf()
                }
            }
            null -> {
                when (store.status()) {
                    DetectionStore.STATUS_RUNNING,
                    DetectionStore.STATUS_STARTING -> startMonitoring(explicit = false)

                    DetectionStore.STATUS_PAUSED -> {
                        store.touchHeartbeat()
                        updateForeground()
                        syncOverlay(store.loadSettings())
                    }

                    else -> stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        SecureAppSession.removeListener(secureAppListener)
        heartbeatHandler.removeCallbacksAndMessages(null)
        store.clearHeartbeat()
        panel?.remove()
        store.setOverlayVisible(false)
        super.onDestroy()
    }

    private fun startMonitoring(explicit: Boolean = false) {
        val settings = store.loadSettings()
        if (settings.platforms.isEmpty()) {
            store.setStatus(DetectionStore.STATUS_ERROR)
            updateForeground()
            stopSelf()
            return
        }
        if (explicit) store.setManualUpiProtection(false)
        store.setStatus(DetectionStore.STATUS_RUNNING)
        store.touchHeartbeat()
        updateForeground()
        syncOverlay(settings)
    }

    private fun pauseMonitoring() {
        if (store.status() != DetectionStore.STATUS_RUNNING) return
        store.setStatus(DetectionStore.STATUS_PAUSED)
        store.touchHeartbeat()
        updateForeground()
        syncOverlay(store.loadSettings())
    }

    private fun resumeMonitoring() {
        if (store.status() != DetectionStore.STATUS_PAUSED) return
        store.setManualUpiProtection(false)
        store.setStatus(DetectionStore.STATUS_RUNNING)
        store.touchHeartbeat()
        updateForeground()
        syncOverlay(store.loadSettings())
    }

    private fun refresh() {
        val status = store.status()
        if (status == DetectionStore.STATUS_STOPPED) {
            stopSelf()
            return
        }
        // M8: this service is alive, so a STARTING status is confirmed.
        val confirmed = MonitoringStatusPolicy.onServiceConfirmed(status)
        if (confirmed != status) store.setStatus(confirmed)
        updateForeground()
        syncOverlay(store.loadSettings())
    }

    private fun stopMonitoring() {
        store.setStatus(DetectionStore.STATUS_STOPPED)
        store.setManualUpiProtection(false)
        store.clearHeartbeat()
        panel?.remove()
        store.setOverlayVisible(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateForeground() {
        store.touchHeartbeat()
        val settings = store.loadSettings()
        val notification = NotificationHelper.buildMonitoringNotification(
            this,
            settings,
            store.status(),
            upiProtectionActive = store.isManualUpiProtectionActive(),
            secureAppActive = store.isSecureAppActive(),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.MONITORING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationHelper.MONITORING_NOTIFICATION_ID, notification)
        }
    }

    private fun syncOverlay(settings: com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings) {
        val status = store.status()
        val shouldShow = settings.overlayEnabled &&
            status != DetectionStore.STATUS_STOPPED &&
            !store.isUpiProtectionActive() &&
            SecureAppSession.packageName == null &&
            Settings.canDrawOverlays(this)
        if (shouldShow) {
            panel?.show(settings, status)
            store.setOverlayVisible(panel?.isShowing == true)
        } else {
            panel?.remove()
            store.setOverlayVisible(false)
        }
    }

    companion object {
        private const val TAG = "ShyBlackService"
        private const val HEARTBEAT_INTERVAL_MS = 5_000L
    }
}
