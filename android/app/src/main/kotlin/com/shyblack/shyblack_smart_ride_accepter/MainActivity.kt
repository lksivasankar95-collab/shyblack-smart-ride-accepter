package com.shyblack.shyblack_smart_ride_accepter

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shyblack.shyblack_smart_ride_accepter.accessibility.AutoAcceptPolicy
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferEvaluator
import com.shyblack.shyblack_smart_ride_accepter.accessibility.PlatformInteractionPolicy
import com.shyblack.shyblack_smart_ride_accepter.accessibility.PlatformReadiness
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementRefresher
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.OperatorControlPolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringActions
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringCapabilityPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringForegroundService
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringStatusPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import com.shyblack.shyblack_smart_ride_accepter.reliability.BackgroundReliabilityReporter
import com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerChannel
import com.shyblack.shyblack_smart_ride_accepter.reject.AutoRejectChannel
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class MainActivity : FlutterActivity() {
    private lateinit var store: DetectionStore

    /** Tab requested by a notification tap, consumed once by Flutter. */
    @Volatile private var pendingOpenTab: String? = null

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        store = DetectionStore.get(this)
        NotificationHelper.ensureChannels(this)
        // Listeners only (no IPC); Shizuku status is read when the driver opens Action providers.
        com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager.start(this)
        captureOpenTab(intent)
        applyControlIntent(intent)
    }

    /** Navigation only (no settings or actions), so it is safe in release builds. */
    private fun captureOpenTab(intent: Intent?) {
        val tab = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB) ?: return
        if (tab == NotificationHelper.TAB_HISTORY) pendingOpenTab = tab
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_TAB)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOpenTab(intent)
        applyControlIntent(intent)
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
        // Background reliability diagnostics (read-only, standard APIs), on its
        // own channel so the control channel above is unchanged.
        val reliability = BackgroundReliabilityReporter(applicationContext)
        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            BackgroundReliabilityReporter.CHANNEL_NAME,
        ).setMethodCallHandler { call, result ->
            try {
                reliability.handle(call, result)
            } catch (error: Throwable) {
                result.error("reliability_error", error.message, null)
            }
        }
        // Multi-clicker settings, on its own channel.
        val multiClicker = MultiClickerChannel(applicationContext)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, MultiClickerChannel.CHANNEL_NAME)
            .setMethodCallHandler { call, result ->
                try {
                    multiClicker.handle(call, result)
                } catch (error: Throwable) {
                    result.error("multiclicker_error", error.message, null)
                }
            }
        // Auto reject (Premium only), on its own channel.
        val autoReject = AutoRejectChannel(applicationContext)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, AutoRejectChannel.CHANNEL_NAME)
            .setMethodCallHandler { call, result ->
                try {
                    autoReject.handle(call, result)
                } catch (error: Throwable) {
                    result.error("autoreject_error", error.message, null)
                }
            }
    }

    private fun handleMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            // Subscription entitlement. Flutter only relays server data: a
            // token is stored only after its signature, uid and session verify.
            "setEntitlementSession" -> {
                val sessionId = call.argument<String>("sessionId")
                if (sessionId.isNullOrBlank()) {
                    result.error("invalid_session", "sessionId required", null)
                } else {
                    EntitlementGate.setSession(this, sessionId, call.argument<String>("uid"))
                    result.success(true)
                }
            }
            "applyEntitlementResult" -> {
                EntitlementRefresher.applyResult(
                    this,
                    entitled = call.argument<Boolean>("entitled") ?: false,
                    token = call.argument<String>("token"),
                    reason = call.argument<String>("reason") ?: "",
                )
                result.success(entitlementStatusMap())
            }
            "clearEntitlement" -> {
                EntitlementGate.clearAll(this)
                result.success(true)
            }
            "getEntitlementStatus" -> result.success(entitlementStatusMap())
            "getPermissions" -> result.success(permissionMap())
            "consumeLaunchTab" -> {
                val tab = pendingOpenTab
                pendingOpenTab = null
                result.success(tab)
            }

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
                val powerManager = getSystemService(PowerManager::class.java)
                val alreadyIgnored = powerManager
                    ?.isIgnoringBatteryOptimizations(packageName) == true
                val intent = if (alreadyIgnored) {
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                } else {
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName"),
                    )
                }
                startActivitySafely(intent)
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
                // M6: OFF->ON only right after the confirmation dialog.
                val automaticAcceptance = store.resolveAutomaticAcceptanceRequest(
                    call.argument<Boolean>("automaticAcceptanceEnabled") ?: false,
                )
                val maxPickupDistanceKm =
                    (call.argument<Any>("maxPickupDistanceKm") as? Number)?.toDouble()
                store.saveSettings(
                    minimumFare,
                    platforms,
                    notifications,
                    overlay,
                    protectedPackages,
                    protectedMode,
                    minimumFarePaise,
                    automaticAcceptance,
                    maxPickupDistanceKm,
                )
                ShyBlackAccessibilityService.refreshEventFilter()
                refreshServiceIfRunning()
                result.success(null)
            }

            "armAutomaticAcceptance" -> {
                store.armAutomaticAcceptanceEnable()
                result.success(null)
            }

            // Official update channel. Only https://t.me/ links are opened.
            "openTelegram" -> {
                val url = call.argument<String>("url")
                if (url == null || !url.startsWith("https://t.me/")) {
                    result.error("bad_url", "only t.me links", null)
                } else {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        result.success(true)
                    } catch (_: android.content.ActivityNotFoundException) {
                        result.success(false)
                    }
                }
            }

            // Official website / Telegram, opened in the external browser.
            // Only the ShyBlack site and t.me links are allowed.
            "openOfficialLink" -> {
                val url = call.argument<String>("url")
                val allowed = url != null && (
                    url.startsWith("https://shyblack-trading-intelli-3ce5b.web.app/") ||
                        url.startsWith("https://t.me/")
                    )
                if (!allowed) {
                    result.error("bad_url", "only official ShyBlack links", null)
                } else {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                .addCategory(Intent.CATEGORY_BROWSABLE)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        result.success(true)
                    } catch (_: android.content.ActivityNotFoundException) {
                        result.success(false)
                    }
                }
            }

            "getAppVersion" -> {
                val info = try {
                    packageManager.getPackageInfo(packageName, 0)
                } catch (_: Exception) {
                    null
                }
                result.success(
                    mapOf(
                        "versionName" to info?.versionName,
                        "versionCode" to info?.longVersionCode,
                    ),
                )
            }

            // Multi-platform engine (2026-12-19): capability diagnostics. Read-only.
            "getActionCapabilities" -> {
                val caps = com.shyblack.shyblack_smart_ride_accepter.action.ActionCapabilityProbe
                    .capabilities(this, { isAccessibilityServiceEnabled() })
                val preference = store.actionProviderPreference()
                val selection = com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderSelector.select(
                    preference = preference,
                    capabilities = caps,
                    platformAutomationAllowed = true,
                )
                result.success(
                    mapOf(
                        "androidRelease" to android.os.Build.VERSION.RELEASE,
                        "sdkInt" to android.os.Build.VERSION.SDK_INT,
                        "preference" to preference.wireName,
                        "activeProvider" to selection.provider?.wireName,
                        "activeReason" to selection.reason,
                        "providers" to caps.values.sortedBy { it.provider.ordinal }.map { it.toWire() },
                        "lastSelection" to store.lastActionProviderSelection(),
                        "platforms" to com.shyblack.shyblack_smart_ride_accepter.platform.PlatformSupportRegistry
                            .entries.map { it.toWire() },
                    ),
                )
            }

            // 2026-12-19: Shizuku connection/authorization (official API). No input.
            "getShizukuStatus" -> {
                val status = com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager.status(this)
                result.success(
                    status.toWire() + mapOf(
                        "events" to com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager
                            .recentEvents(),
                    ),
                )
            }

            "requestShizukuPermission" -> {
                val status = com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager
                    .requestPermission(this)
                result.success(status.toWire())
            }

            "setActionProviderPreference" -> {
                val wire = call.argument<String>("preference")
                val parsed = com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference.entries
                    .firstOrNull { it.wireName == wire }
                if (parsed == null) {
                    result.error("bad_preference", "Unknown action provider preference", null)
                } else {
                    store.setActionProviderPreference(parsed)
                    result.success(parsed.wireName)
                }
            }

            "getAcceptDelayMs" -> result.success(store.acceptDelayMs())

            // Owner request 2026-12-17: own minimum fare / pickup km per platform.
            "getPlatformRules" -> {
                val settings = store.loadSettings()
                result.success(
                    com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters.actionable
                        .sortedBy { it.ordinal }
                        .map { p ->
                            val rule = settings.platformRules[p]
                            mapOf<String, Any?>(
                                "platform" to p.wireName,
                                "label" to p.displayName,
                                "minimumFarePaise" to rule?.minimumFarePaise,
                                "maxPickupDistanceKm" to rule?.maxPickupDistanceKm?.let { Math.round(it * 100.0) / 100.0 },
                                "effectiveMinimumFarePaise" to settings.minimumFarePaiseFor(p),
                                "effectiveMaxPickupDistanceKm" to Math.round(settings.maxPickupKmFor(p) * 100.0) / 100.0,
                            )
                        },
                )
            }

            "setPlatformRule" -> {
                val platform = RidePlatform.fromWireName(call.argument<String>("platform") ?: "")
                if (platform == null) {
                    result.error("bad_platform", "Unknown platform", null)
                } else {
                    val saved = store.setPlatformRule(
                        platform,
                        (call.argument<Any>("minimumFarePaise") as? Number)?.toLong(),
                        (call.argument<Any>("maxPickupDistanceKm") as? Number)?.toDouble(),
                    )
                    if (saved) refreshServiceIfRunning()
                    result.success(saved)
                }
            }

            "setAcceptDelayMs" -> {
                val requested = (call.argument<Any>("ms") as? Number)?.toLong()
                if (requested == null) {
                    result.error("bad_delay", "ms is required", null)
                } else {
                    result.success(store.setAcceptDelayMs(requested))
                }
            }

            "startMonitoring" -> {
                try {
                    result.success(startMonitoringInternal())
                } catch (error: Exception) {
                    store.setStatus(DetectionStore.STATUS_ERROR)
                    result.error(
                        "service_start_failed",
                        "Unable to start the monitoring service: ${error.message}",
                        null,
                    )
                }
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
                        "maxPickupDistanceKm" to settings.maxPickupDistanceKm,
                        "enabledPlatforms" to settings.platforms.map { it.wireName },
                        "overlayVisible" to store.isOverlayVisible(),
                        "upiProtectionActive" to (
                            store.isManualUpiProtectionActive() &&
                                store.effectiveStatus() != DetectionStore.STATUS_STOPPED
                            ),
                        "secureAppActive" to store.isSecureAppActive(),
                        "secureAppPackage" to store.secureAppPackage(),
                        // M6: the UI shows the native (authoritative) value.
                        "productionAutoAcceptEnabled" to settings.automaticAcceptanceEnabled,
                        "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
                        "complianceStatus" to ComplianceGate.STATUS_LABEL,
                        "accessibilityConnected" to isAccessibilityServiceEnabled(),
                    ) + capabilityMap(),
                )
            }

            "getDiagnostics" -> result.success(diagnosticsForUi())

            // Phase 3: device compatibility report. No serial, ANDROID_ID,
            // account, phone number or screen content is read.
            "getDeviceReport" -> result.success(deviceReport())

            // Phase 3: user-initiated share of the (already redacted) export.
            "shareText" -> {
                val text = call.argument<String>("text").orEmpty()
                val subject = call.argument<String>("subject").orEmpty()
                if (text.isEmpty()) {
                    result.error("empty", "Nothing to share", null)
                } else {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, subject)
                        .putExtra(Intent.EXTRA_TEXT, text)
                    startActivity(Intent.createChooser(send, subject.ifEmpty { "Share" }))
                    result.success(true)
                }
            }

            "getPendingDetections" -> result.success(store.peekPending())

            "acknowledgeDetections" -> {
                val ids = call.argument<List<*>>("ids")
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                // H4: Flutter calls this only after its SQLite transaction
                // committed; the count lets it verify the acknowledgement.
                result.success(store.removePending(ids))
            }

            "getPendingStateEvents" -> result.success(store.peekStateEvents())

            // Detection Lab: evaluates text with the production Kotlin
            // policies (OfferEvaluator). SIMULATED: no platform interaction.
            "evaluateOfferText" -> {
                val text = call.argument<String>("text").orEmpty()
                val platform = RidePlatform.fromWireName(call.argument<String>("platform") ?: "")
                if (platform == null) {
                    result.error("bad_platform", "Unknown platform", null)
                } else {
                    val settings = store.loadSettings().forPlatform(platform)
                    result.success(
                        OfferEvaluator.evaluateText(
                            text = text,
                            platform = platform,
                            minimumFarePaise = settings.minimumFarePaise,
                            maxPickupDistanceKm = settings.maxPickupDistanceKm,
                            ocrSource = call.argument<Boolean>("ocr") ?: true,
                        ),
                    )
                }
            }

            "acknowledgeStateEvents" -> {
                val ids = call.argument<List<*>>("ids")
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                result.success(store.acknowledgeStateEvents(ids))
            }

            "enableAutoAcceptTestMode" -> {
                store.enableAutoAcceptTestMode(call.argument<String>("scenario"))
                ShyBlackAccessibilityService.refreshEventFilter()
                result.success(autoAcceptTestConfigMap())
            }

            "disableAutoAcceptTestMode" -> {
                store.disableAutoAcceptTestMode()
                result.success(null)
            }

            "getAutoAcceptTestConfig" -> result.success(autoAcceptTestConfigMap())

            "setAutoAcceptTestScenario" -> {
                store.setAutoAcceptTestScenario(call.argument<String>("scenario"))
                result.success(autoAcceptTestConfigMap())
            }

            "getAutoAcceptTestResults" -> result.success(store.peekAutoAcceptTestResults())

            "clearAutoAcceptTestResults" -> {
                store.clearAutoAcceptTestResults()
                result.success(null)
            }

            "dumpAutoAcceptState" -> {
                // Privacy: the dump writes detection data to logcat, so it is
                // available only in debuggable builds.
                val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
                if (!OperatorControlPolicy.allowsIntentControls(debuggable)) {
                    result.error("not_available", "Debug builds only", null)
                } else {
                    dumpAutoAcceptState()
                    result.success(null)
                }
            }

            else -> result.notImplemented()
        }
    }

    private fun startMonitoringInternal(): Boolean {
        val settings = store.loadSettings()
        if (settings.platforms.isEmpty() || !isAccessibilityServiceEnabled()) {
            return false
        }
        if (store.isManualUpiProtectionActive()) {
            store.setManualUpiProtection(false)
            ShyBlackAccessibilityService.onUpiProtectionChanged()
        }
        // M8: a stale STARTING/RUNNING status without a live service is
        // restarted instead of being treated as already active forever.
        when (MonitoringStatusPolicy.startAction(store.status(), store.isServiceAlive())) {
            MonitoringStatusPolicy.StartAction.ALREADY_ACTIVE,
            MonitoringStatusPolicy.StartAction.REFRESH_SERVICE -> {
                refreshServiceIfRunning()
                return true
            }
            MonitoringStatusPolicy.StartAction.START_SERVICE -> Unit
        }
        store.setStatus(DetectionStore.STATUS_STARTING)
        val intent = Intent(this, MonitoringForegroundService::class.java)
            .setAction(MonitoringActions.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
        return true
    }

    private fun autoAcceptTestConfigMap(): Map<String, Any?> {
        val config = store.autoAcceptTestConfig()
        return mapOf(
            "testMode" to config.testMode,
            "decisionEnabled" to config.decisionEnabled,
            "realPlatformActionsAllowed" to config.realPlatformActionsAllowed,
            "scenario" to config.scenario,
            "productionAutoAcceptEnabled" to store.loadSettings().automaticAcceptanceEnabled,
        )
    }

    private fun entitlementStatusMap(): Map<String, Any?> = mapOf(
        "valid" to EntitlementGate.isValid(this),
        "reason" to EntitlementGate.evaluate(this).name,
        "configured" to EntitlementGate.isConfigured,
        "sessionRevoked" to EntitlementGate.isSessionRevoked(this),
        // Not secret: a session id is useless without the account's Firebase
        // ID token, and every server call re-checks it.
        "sessionId" to EntitlementGate.sessionId(this),
        "sessionUid" to EntitlementGate.sessionUid(this),
    )

    private fun diagnosticsForUi(): Map<String, Any?> {
        val diagnostics = store.diagnostics()
        val settings = store.loadSettings()
        val latest = store.peekAutoAcceptTestResults().lastOrNull()
        val testMode = settings.autoAcceptTestMode
        val realActionsAllowed = AutoAcceptPolicy.realActionsAuthorized(
            testMode = testMode,
            testRealActionsAllowed = settings.realPlatformActionsAllowed,
            productionEnabled = settings.automaticAcceptanceEnabled,
        ) && EntitlementGate.isValid(this)
        val lastDecision = latest?.get("autoAcceptDecision") as? Boolean
        val lastDispatch = diagnostics["autoAcceptLastDispatchResult"] as? String
        val lastGate = diagnostics["autoAcceptLastGateResult"] as? String
        val status = when {
            testMode && realActionsAllowed -> "TEST_REAL_ACTIONS_ENABLED"
            testMode && lastGate == "blocked" -> "TEST_DISPATCH_BLOCKED"
            testMode && lastDecision == true -> "SIMULATED_ACCEPTANCE_ONLY"
            testMode -> "TEST_MODE_ON"
            settings.automaticAcceptanceEnabled -> "PRODUCTION_ON"
            else -> "PRODUCTION_OFF"
        }
        return diagnostics + mapOf(
            "productionAutoAcceptEnabled" to settings.automaticAcceptanceEnabled,
            "autoAcceptTestMode" to testMode,
            "autoAcceptTestDecisionEnabled" to settings.autoAcceptDecisionEnabled,
            "realPlatformActionsAllowed" to realActionsAllowed,
            "autoAcceptTestScenario" to settings.autoAcceptTestScenario,
            "autoAcceptTestResultCount" to store.autoAcceptTestResultCount(),
            "autoAcceptLastDecision" to lastDecision,
            "autoAcceptLastFare" to (latest?.get("fare") as? Number)?.toDouble(),
            "autoAcceptLastDispatchResult" to lastDispatch,
            "autoAcceptLastGateResult" to lastGate,
            "autoAcceptStatus" to status,
        )
    }

    /**
     * Operator control channel for the isolated E2E test. It is intentionally
     * restricted to non-destructive actions: test mode always forces real
     * platform actions OFF, so it can never accept a genuine ride.
     */
    private fun applyControlIntent(intent: Intent?) {
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!OperatorControlPolicy.allowsIntentControls(debuggable)) return
        val extras = intent?.extras ?: return
        var changed = false
        if (extras.containsKey("auto_accept_test_mode")) {
            if (extras.getBoolean("auto_accept_test_mode", false)) {
                store.enableAutoAcceptTestMode(extras.getString("auto_accept_test_scenario"))
            } else {
                store.disableAutoAcceptTestMode()
            }
            changed = true
        }
        if (extras.containsKey("auto_accept_test_scenario")) {
            store.setAutoAcceptTestScenario(extras.getString("auto_accept_test_scenario"))
            changed = true
        }
        if (extras.getBoolean("clear_auto_accept_test_results", false)) {
            store.clearAutoAcceptTestResults()
        }
        if (extras.getBoolean("start_monitoring", false)) {
            startMonitoringInternal()
        }
        if (extras.getBoolean("stop_monitoring", false)) {
            sendServiceAction(MonitoringActions.ACTION_STOP)
        }
        if (changed) {
            ShyBlackAccessibilityService.refreshEventFilter()
            Log.i(TEST_TAG, "CONFIG ${autoAcceptTestConfigMap()}")
        }
        if (extras.getBoolean("dump_auto_accept_state", false)) {
            dumpAutoAcceptState()
        }
    }

    private fun dumpAutoAcceptState() {
        val settings = store.loadSettings()
        val diagnostics = JSONObject()
        store.diagnostics().forEach { (key, value) ->
            diagnostics.put(key, value ?: JSONObject.NULL)
        }
        val payload = JSONObject()
            .put("productionAutoAcceptEnabled", settings.automaticAcceptanceEnabled)
            .put("testMode", settings.autoAcceptTestMode)
            .put("testDecisionEnabled", settings.autoAcceptDecisionEnabled)
            .put("realPlatformActionsAllowed", settings.realPlatformActionsAllowed)
            .put("scenario", settings.autoAcceptTestScenario)
            .put("minimumFarePaise", settings.minimumFarePaise)
            .put(
                "platforms",
                JSONArray(settings.platforms.map { it.wireName }),
            )
            .put("monitoringStatus", store.effectiveStatus())
            .put("pendingCount", store.pendingCount())
            .put("testResultCount", store.autoAcceptTestResultCount())
            .put("database", JSONObject(databaseSnapshot()))
            .put("diagnostics", diagnostics)
        Log.i(TEST_TAG, "STATE $payload")
        store.peekAutoAcceptTestResults().forEach { record ->
            val json = JSONObject()
            record.forEach { (key, value) ->
                json.put(key, value ?: JSONObject.NULL)
            }
            Log.i(TEST_TAG, "RESULT $json")
        }
    }

    private fun databaseSnapshot(): Map<String, Any?> {
        val path = getDatabasePath(DATABASE_NAME)
        if (!path.exists()) return mapOf("exists" to false)
        var database: SQLiteDatabase? = null
        return try {
            database = SQLiteDatabase.openDatabase(
                path.path,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )
            val total = DatabaseUtils.longForQuery(
                database,
                "SELECT COUNT(*) FROM offers",
                null,
            )
            val genuine = DatabaseUtils.longForQuery(
                database,
                "SELECT COUNT(*) FROM offers WHERE validity = 'genuine'",
                null,
            )
            val digest = MessageDigest.getInstance("SHA-256")
            val builder = StringBuilder()
            database.rawQuery(
                "SELECT id, detected_at, platform, fare, eligibility, validity " +
                    "FROM offers ORDER BY detected_at, id",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    builder.append(cursor.getString(0)).append('|')
                        .append(cursor.getLong(1)).append('|')
                        .append(cursor.getString(2)).append('|')
                        .append(if (cursor.isNull(3)) "" else cursor.getDouble(3)).append('|')
                        .append(cursor.getString(4)).append('|')
                        .append(cursor.getString(5)).append('\n')
                }
            }
            digest.update(builder.toString().toByteArray())
            val hash = digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            }
            mapOf(
                "exists" to true,
                "offers" to total,
                "genuine" to genuine,
                "sha256" to hash,
            )
        } catch (error: Exception) {
            mapOf("exists" to true, "error" to error.message)
        } finally {
            database?.close()
        }
    }

    private fun deviceReport(): Map<String, Any?> {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val usageStats = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val metrics = resources.displayMetrics
        val settings = store.loadSettings()
        val (a11yConnected, a11yChangedAt) = store.accessibilityBinding()
        val appInfo = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        val platforms = RidePlatform.entries.map { platform ->
            val installed = platform.packageNames.firstNotNullOfOrNull { pkg ->
                runCatching { packageManager.getPackageInfo(pkg, 0) }.getOrNull()
            }
            mapOf(
                "platform" to platform.wireName,
                "enabled" to (platform in settings.platforms),
                "installed" to (installed != null),
                "packageName" to installed?.packageName,
                "appVersion" to installed?.versionName,
                "interactionMode" to if (PlatformInteractionPolicy.autoSupported(platform)) {
                    "auto_capable"
                } else {
                    "manual_only"
                },
                "evidence" to PlatformReadiness.evidence(platform.wireName),
            )
        }
        return mapOf(
            "manufacturer" to Build.MANUFACTURER,
            "brand" to Build.BRAND,
            "model" to Build.MODEL,
            "androidRelease" to Build.VERSION.RELEASE,
            "sdkInt" to Build.VERSION.SDK_INT,
            "appVersionName" to appInfo?.versionName,
            "appVersionCode" to appInfo?.longVersionCode,
            "screenWidthPx" to metrics.widthPixels,
            "screenHeightPx" to metrics.heightPixels,
            "densityDpi" to metrics.densityDpi,
            "fontScale" to resources.configuration.fontScale.toDouble(),
            "accessibilityEnabled" to isAccessibilityServiceEnabled(),
            "accessibilityConnected" to a11yConnected,
            "accessibilityChangedAt" to a11yChangedAt,
            "overlayGranted" to Settings.canDrawOverlays(this),
            "notificationsEnabled" to
                NotificationManagerCompat.from(this).areNotificationsEnabled(),
            "batteryOptimizationIgnored" to
                powerManager.isIgnoringBatteryOptimizations(packageName),
            "backgroundRestricted" to activityManager.isBackgroundRestricted,
            "standbyBucket" to usageStats?.appStandbyBucket,
            "screenshotApiAvailable" to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R),
            "gestureApiAvailable" to true,
            "monitoringStatus" to store.status(),
            "productionAutoAcceptEnabled" to settings.automaticAcceptanceEnabled,
            "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            "debuggableBuild" to
                ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0),
            "platforms" to platforms,
            "accessibilityBound" to ShyBlackAccessibilityService.isBound(),
            "screenContext" to screenContextMap(),
        ) + capabilityMap() + eventJournalMap()
    }

    /**
     * Fix 3: the newest critical journal lines (already sanitized: ids,
     * numbers and enum codes only) for the Diagnostics export.
     */
    private fun eventJournalMap(): Map<String, Any?> = try {
        val journal = com.shyblack.shyblack_smart_ride_accepter.database.EventJournal(
            java.io.File(filesDir, com.shyblack.shyblack_smart_ride_accepter.database.EventJournal.DIRECTORY_NAME),
            synchronous = true,
        )
        val critical = com.shyblack.shyblack_smart_ride_accepter.database.EventJournal.Tier.CRITICAL
        mapOf(
            "eventJournalCritical" to journal.tail(critical, EVENT_JOURNAL_EXPORT_LINES),
            "eventJournalBytes" to journal.tierBytes(critical) +
                journal.tierBytes(com.shyblack.shyblack_smart_ride_accepter.database.EventJournal.Tier.ROUTINE),
        )
    } catch (_: Exception) {
        emptyMap()
    }

    /** Explicit monitoring state: ACTIVE only when every required component runs. */
    private fun monitoringCapability(): MonitoringCapabilityPolicy.Result {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return MonitoringCapabilityPolicy.resolve(
            MonitoringCapabilityPolicy.Inputs(
                intentStatus = store.status(),
                effectiveStatus = store.effectiveStatus(),
                accessibilityEnabledInSettings = isAccessibilityServiceEnabled(),
                accessibilityBound = ShyBlackAccessibilityService.isBound(),
                foregroundServiceAlive = store.isServiceAlive(),
                paymentProtectionActive = store.isUpiProtectionActive(),
                notificationsEnabled =
                    NotificationManagerCompat.from(this).areNotificationsEnabled(),
                screenInteractive = powerManager.isInteractive,
                keyguardLocked = keyguard.isKeyguardLocked,
                batteryOptimizationIgnored =
                    powerManager.isIgnoringBatteryOptimizations(packageName),
                backgroundRestricted = activityManager.isBackgroundRestricted,
                ocrSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                enabledPlatformCount = store.loadSettings().platforms.size,
            ),
        )
    }

    private fun capabilityMap(): Map<String, Any?> {
        val result = monitoringCapability()
        return mapOf(
            "monitoringState" to result.state.name,
            "monitoringStateReason" to result.reason,
            "monitoringIssues" to result.issues,
        )
    }

    private fun screenContextMap(): Map<String, Any?> {
        val snapshot = ShyBlackAccessibilityService.screenContext.snapshot()
        return mapOf(
            "screen" to snapshot.screen.wire,
            "counts" to snapshot.counts,
            "transitions" to snapshot.transitions.map {
                mapOf("at" to it.at, "screen" to it.screen.wire)
            },
        )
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
        private const val EVENT_JOURNAL_EXPORT_LINES = 100
        private const val CHANNEL_NAME = "com.shyblack.ride/control"
        private const val NOTIFICATION_PERMISSION_REQUEST = 9001
        private const val TEST_TAG = "ShyBlackAutoAcceptTest"
        private const val DATABASE_NAME = "shyblack_smart_ride.db"
        private const val SHYBLACK_ACCESSIBILITY_SERVICE =
            "com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService"
    }
}
