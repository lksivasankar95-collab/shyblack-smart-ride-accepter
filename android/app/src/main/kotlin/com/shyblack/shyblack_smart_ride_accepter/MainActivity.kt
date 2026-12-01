package com.shyblack.shyblack_smart_ride_accepter

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringActions
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringForegroundService
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.EventChannel

class MainActivity : FlutterActivity() {
    private lateinit var store: DetectionStore

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        store = DetectionStore(this)
        NotificationHelper.ensureChannels(this)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            CHANNEL_NAME,
        )
        channel.setMethodCallHandler { call, result ->
            try {
                handleMethodCall(call, result)
            } catch (error: Exception) {
                result.error("native_error", error.message, null)
            }
        }
        EventChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            EVENTS_CHANNEL_NAME,
        ).setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                ShyBlackAccessibilityService.setEventSink(events)
            }

            override fun onCancel(arguments: Any?) {
                ShyBlackAccessibilityService.setEventSink(null)
            }
        })
    }

    private fun handleMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getPermissions" -> result.success(permissionMap())

            "openAccessibilitySettings" -> {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                result.success(null)
            }

            "openOverlaySettings" -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                )
                startActivitySafely(intent)
                result.success(null)
            }

            "openNotificationSettings" -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                } else {
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName"),
                    )
                }
                startActivitySafely(intent)
                result.success(null)
            }

            "requestNotificationPermission" -> {
                requestNotificationPermissionIfNeeded()
                result.success(null)
            }

            "openBatteryOptimizationSettings" -> {
                startActivitySafely(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                )
                result.success(null)
            }

            "syncSettings" -> {
                val minimumFare =
                    (call.argument<Any>("minimumFare") as? Number)?.toDouble() ?: 50.0
                val minimumFarePaise =
                    (call.argument<Any>("minimumFarePaise") as? Number)?.toLong()
                val platformNames = call.argument<List<*>>("platforms") ?: emptyList<Any>()
                val platforms = platformNames
                    .mapNotNull { it as? String }
                    .mapNotNull { RidePlatform.fromWireName(it) }
                    .toSet()
                val notifications = call.argument<Boolean>("notificationsEnabled") ?: true
                val overlay = call.argument<Boolean>("overlayEnabled") ?: true
                val protectedPackages = SecureAppPolicy.sanitize(
                    call.argument<List<*>>("securePackages")
                        ?.mapNotNull { it as? String }
                        ?: SecureAppPolicy.defaultPackages,
                )
                val protectedMode = call.argument<Boolean>("upiProtectionEnabled") ?: true
                val automaticAcceptance =
                    call.argument<Boolean>("automaticAcceptanceEnabled") ?: false
                store.saveSettings(
                    minimumFare,
                    platforms,
                    notifications,
                    overlay,
                    protectedPackages,
                    protectedMode,
                    minimumFarePaise,
                    automaticAcceptance,
                )
                ShyBlackAccessibilityService.refreshEventFilter()
                refreshServiceIfRunning()
                result.success(null)
            }

            "startMonitoring" -> {
                val settings = store.loadSettings()
                if (settings.platforms.isEmpty() || !isAccessibilityServiceEnabled()) {
                    result.success(false)
                    return
                }
                if (store.isManualUpiProtectionActive()) {
                    store.setManualUpiProtection(false)
                    ShyBlackAccessibilityService.onUpiProtectionChanged()
                }
                val status = store.status()
                if (status == DetectionStore.STATUS_RUNNING ||
                    status == DetectionStore.STATUS_PAUSED ||
                    status == DetectionStore.STATUS_STARTING
                ) {
                    refreshServiceIfRunning()
                    result.success(true)
                    return
                }
                store.setStatus(DetectionStore.STATUS_STARTING)
                val intent = Intent(this, MonitoringForegroundService::class.java)
                    .setAction(MonitoringActions.ACTION_START)
                try {
                    ContextCompat.startForegroundService(this, intent)
                } catch (error: Exception) {
                    store.setStatus(DetectionStore.STATUS_ERROR)
                    result.error(
                        "service_start_failed",
                        "Unable to start the monitoring service: ${error.message}",
                        null,
                    )
                    return
                }
                result.success(true)
            }

            "pauseMonitoring" -> {
                sendServiceAction(MonitoringActions.ACTION_PAUSE)
                result.success(null)
            }

            "resumeMonitoring" -> {
                sendServiceAction(MonitoringActions.ACTION_RESUME)
                result.success(null)
            }

            "stopMonitoring" -> {
                sendServiceAction(MonitoringActions.ACTION_STOP)
                result.success(null)
            }

            "setUpiProtectionActive" -> {
                val active = call.argument<Boolean>("active") ?: false
                val status = store.effectiveStatus()
                val effective = active && (
                    status == DetectionStore.STATUS_RUNNING ||
                        status == DetectionStore.STATUS_PAUSED ||
                        status == DetectionStore.STATUS_STARTING
                    )
                store.setManualUpiProtection(effective)
                ShyBlackAccessibilityService.onUpiProtectionChanged()
                refreshServiceIfRunning()
                result.success(null)
            }

            "setOverlayEnabled" -> {
                val enabled = call.argument<Boolean>("enabled") ?: true
                store.setOverlayEnabled(enabled)
                refreshServiceIfRunning()
                result.success(null)
            }

            "getMonitoringSnapshot" -> {
                val settings = store.loadSettings()
                result.success(
                    mapOf(
                        "status" to store.effectiveStatus(),
                        "minimumFare" to settings.minimumFare,
                        "minimumFarePaise" to settings.minimumFarePaise,
                        "enabledPlatforms" to settings.platforms.map { it.wireName },
                        "overlayVisible" to store.isOverlayVisible(),
                        "upiProtectionActive" to (
                            store.isManualUpiProtectionActive() &&
                                store.effectiveStatus() != DetectionStore.STATUS_STOPPED
                            ),
                        "secureAppActive" to store.isSecureAppActive(),
                        "secureAppPackage" to store.secureAppPackage(),
                    ),
                )
            }

            "getDiagnostics" -> result.success(store.diagnostics())

            "getPendingDetections" -> result.success(store.peekPending())

            "acknowledgeDetections" -> {
                val ids = call.argument<List<*>>("ids")
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                store.removePending(ids)
                result.success(null)
            }

            else -> result.notImplemented()
        }
    }

    private fun permissionMap(): Map<String, Boolean> {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        return mapOf(
            "accessibilityEnabled" to isAccessibilityServiceEnabled(),
            "overlayGranted" to Settings.canDrawOverlays(this),
            "notificationsEnabled" to
                NotificationManagerCompat.from(this).areNotificationsEnabled(),
            "batteryOptimizationIgnored" to
                powerManager.isIgnoringBatteryOptimizations(packageName),
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        if (enabledServices.split(':').any { entry ->
                entry.startsWith("$packageName/") &&
                    entry.endsWith(SHYBLACK_ACCESSIBILITY_SERVICE)
            }
        ) {
            return true
        }

        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val services = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        )
        return services.any { info ->
            info.resolveInfo?.serviceInfo?.packageName == packageName
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST,
            )
        }
    }

    private fun sendServiceAction(action: String) {
        if (store.status() == DetectionStore.STATUS_STOPPED) return
        val intent = Intent(this, MonitoringForegroundService::class.java)
            .setAction(action)
        startService(intent)
    }

    private fun refreshServiceIfRunning() {
        val status = store.status()
        if (status == DetectionStore.STATUS_STOPPED) return
        startService(
            Intent(this, MonitoringForegroundService::class.java)
                .setAction(MonitoringActions.ACTION_REFRESH),
        )
    }

    private fun startActivitySafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName"),
                ),
            )
        }
    }

    companion object {
        private const val CHANNEL_NAME = "com.shyblack.ride/control"
        private const val EVENTS_CHANNEL_NAME = "com.shyblack.ride/events"
        private const val NOTIFICATION_PERMISSION_REQUEST = 9001
        private const val SHYBLACK_ACCESSIBILITY_SERVICE =
            "com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService"
    }
}
