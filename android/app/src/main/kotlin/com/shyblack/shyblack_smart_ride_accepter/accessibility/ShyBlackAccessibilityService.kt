package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.shyblack.shyblack_smart_ride_accepter.database.AutoAcceptTestResult
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionRecord
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.database.EventJournal
import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementRefresher
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.floating.FloatingControlPanel
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.action.ActionProvider
import com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTap
import com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTapProtocol
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppSession
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringActions
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringForegroundService
import com.shyblack.shyblack_smart_ride_accepter.service.AutoAcceptStatusText
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import com.shyblack.shyblack_smart_ride_accepter.service.OfferNotificationPolicy
import com.shyblack.shyblack_smart_ride_accepter.reject.AutoRejectPolicy
import com.shyblack.shyblack_smart_ride_accepter.reject.AutoRejectStore
import java.util.UUID
import java.util.concurrent.Executors

@Suppress("DEPRECATION")
class ShyBlackAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    // Fix 2 (2026-12-14): result checks read the platform's accessibility
    // text on this one thread, so a check never holds the main thread that
    // receives offers and sends taps. One thread, one pending read per check.
    private val verifyThread = HandlerThread("shyblack-verify").also { it.start() }
    private val verifyHandler = Handler(verifyThread.looper)

    /**
     * SP2 (2026-12-15): the pre-tap re-validation and the tap itself run here,
     * not on the main thread. REAL DEVICE 07:43:01 (1.0.19): a queued tap
     * waited 74 ms behind a window read already running on the main thread;
     * postAtFrontOfQueue cannot pre-empt a running message. Every check is
     * unchanged; verification and later Ola steps still run on the main thread.
     */
    private val dispatchThread = HandlerThread(
        "shyblack-dispatch",
        android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY,
    ).also { it.start() }
    private val dispatchHandler = Handler(dispatchThread.looper)
    private val verificationSessions = VerificationSessions()
    /** 2026-12-19: driver-accept confirmation watches (main thread only). */
    private val manualWatches = ManualAcceptanceWatches()
    /** Offer window of each tapped record, for the after-ignored-tap watch (main thread, bounded). */
    private val tappedOfferWindows = object : LinkedHashMap<String, Int>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 32
    }

    // Fix 2 crash guard: set first in onDestroy. A read already running on
    // [verifyThread] may still post its result afterwards; that result, and
    // any final record, is dropped instead of reaching a shut-down worker.
    @Volatile
    private var destroyed = false

    // Fix 3 (2026-12-14): bounded on-phone offer journal + log rate limits.
    @Volatile
    private var journal: EventJournal? = null
    private val eventLateSummary = DiagnosticRateLimiter.LatencySummary(
        "rapido-event-late", outlierMs = EVENT_LATE_OUTLIER_MS,
    )
    private val inspectionSummary = DiagnosticRateLimiter.LatencySummary(
        "slow-inspection", outlierMs = INSPECTION_OUTLIER_MS,
    )
    private val rapidoTargetChanges = DiagnosticRateLimiter.ChangeOnly()
    private val store by lazy { DetectionStore.get(this) }
    private val guard = OfferIntakeGuard()

    /** Keeps the 1-minute subscription entitlement token fresh in the background. */
    private val entitlementRefresher by lazy {
        EntitlementRefresher(applicationContext) {
            // Fast tap needs the same proof, also while auto accept is off.
            store.loadSettings().automaticAcceptanceEnabled || FastTap.ORDER.any { FastTap.isEnabled(this, it) }
        }
    }

    /** D1: at most one physical action per offer (platform + fare). */
    private val actionGuard by lazy { ActionSingleFlightGuard(store.actionClaimStore) }

    /** Owner request 2026-12-16: simultaneous orders -> only the biggest fare is tapped. */
    private val fareArbiter = CrossPlatformFareArbiter()

    /** Owner request 2026-12-16: auto reject for non-eligible offers (Premium only). */
    private val autoRejectStore by lazy { AutoRejectStore(this) }
    private val autoRejected = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Latest History record per platform (record id, elapsedRealtime), for the Multi-clicker label. */
    private val latestRecord = java.util.concurrent.ConcurrentHashMap<RidePlatform, Pair<String, Long>>()
    private val clickerMarked = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    /**
     * AR1: record id -> the single-flight claim its attempt holds, so the
     * attempt's end (pre-tap block, delivered tap, verification) can update or
     * release exactly that claim and never another attempt's.
     */
    /** OLA-4: approved Ola records still waiting for a read that finds the accept button. */
    private val olaAwaitingTarget: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * OLA-8: what the Ola card did while an approved offer waited for its
     * button (main thread only; times only, no screen text). Reset each time
     * a new offer starts waiting.
     */
    private class OlaCountdownWatch {
        @Volatile var countdownLastSeenAt: Long? = null
        @Volatile var enabledSeen = false
        @Volatile var cardGoneAt: Long? = null

        fun reset() {
            countdownLastSeenAt = null
            enabledSeen = false
            cardGoneAt = null
        }
    }

    private val olaCountdownWatch = OlaCountdownWatch()

    private val heldActionClaims =
        java.util.concurrent.ConcurrentHashMap<String, Pair<OfferActionKey, String>>()
    // Speed fix 2026-12-18: per-offer stage timeline (numbers only).
    private val stageTimelines =
        java.util.concurrent.ConcurrentHashMap<String, OfferStageTimeline>()
    /** PT1: how to look again at an offer whose tap was not sent yet. Main thread. */
    private class PreTapRetry(val lookAgain: () -> Unit) { var used = 0 }
    private val preTapRetries =
        java.util.concurrent.ConcurrentHashMap<String, PreTapRetry>()
    // Uber screenshot sequencing: latest OCR detection frame per window.
    private val lastUberFrames =
        java.util.concurrent.ConcurrentHashMap<Int, GestureTarget>()

    private val cadence = DetectionCadence(
        tickIntervalMs = PERIODIC_INSPECTION_MS,
        ocrMinIntervalMs = OCR_MIN_INTERVAL_MS,
    )
    private val signatureDedupe = SignatureDedupe(SIGNATURE_DEDUPE_MS)
    private var textRecognizer: TextRecognizer? = null
    // H2: OCR in-flight state with a timeout watchdog and generation check.
    private val ocrTracker = OcrInFlightTracker(OCR_TIMEOUT_MS)
    // H2: suppresses re-OCR of unchanged screens that produced no offer.
    private val windowFirstSeen = WindowFirstSeen()
    private val ocrIdleGate = OcrIdleGate()
    // H1: package identity of root-less windows, from AccessibilityEvent.
    private val windowPackages = WindowPackageRegistry()
    private var scheduled: Runnable? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var secureExit: Runnable? = null
    // H5: read from the worker thread and written on the main thread.
    @Volatile
    private var securePackage: String? = null
    @Volatile
    private var eventGeneration = 0L

    // Latency (T2 - T1 proxy): uptime between the platform generating the
    // accessibility event and this service receiving it, for the most recent
    // ride-platform event that scheduled a capture. -1 when unknown.
    @Volatile
    private var scheduledEventDeliveryMs = -1L
    @Volatile
    private var lastScreenshotAt = 0L
    @Volatile
    private var lastScreenshotWallMs = 0L
    private val targetIndicator by lazy { TargetIndicatorOverlay(this) }
    // Multi-clicker (owner request 2026-12-16): same safety signals as auto-accept.
    private val multiClicker by lazy {
        com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerController(
            this,
            object : com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerController.Signals {
                override fun monitoringRunning() = store.isMonitoringActive()
                override fun phoneCallBlocks() = this@ShyBlackAccessibilityService.phoneCallBlocks()
                override fun secureAppActive() = securePackage != null || store.isSecureAppActive()
                override fun shyBlackActing() = targetIndicator.isShowing
                override fun enabledPlatforms() = store.loadSettings().platforms
                override fun packageForWindow(windowId: Int) =
                    windowPackages.packageFor(windowId, SystemClock.elapsedRealtime())
                override fun premium() = EntitlementGate.isValid(this@ShyBlackAccessibilityService)
                override fun offerPlatforms() = fareArbiter.livePlatforms(SystemClock.elapsedRealtime())
                override fun onTapDelivered(platform: RidePlatform) = markClickerTap(platform)
                override fun offerRunStart(platform: RidePlatform) =
                    fareArbiter.runStartedAt(platform, SystemClock.elapsedRealtime())
            },
        )
    }
    private val gestureDispatchedOffers: MutableSet<String> =
        java.util.Collections.synchronizedSet(LinkedHashSet())
    @Volatile
    private var lastRidePackage: String? = null
    @Volatile
    private var lastRidePlatform: RidePlatform? = null
    // elapsedRealtime of the last ride-platform accessibility event (H2).
    @Volatile
    private var lastRideEventElapsed = 0L
    private var lastEventCaptureAt = 0L
    private var lastWindowLogAt = 0L
    private var lastUberWindowSignature: String? = null
    private var lastServiceHealAt = 0L
    private var lastCadencePhase: String? = null
    private var lastLargeWindowSignature: String? = null
    @Volatile
    private var lastUberEventElapsed = 0L
    private var lastUberGateLogKey: String? = null
    /**
     * H2: adaptive periodic inspection. It runs at 800 ms only shortly after
     * ride-platform activity, slows down as the ride app stays quiet and keeps a
     * slow quiet-watch tick after [AdaptiveInspectionCadence.IDLE_STOP_MS]. A new
     * ride event restores the fast cadence. The loop itself keeps a slow beat
     * so the foreground service can still be healed.
     */
    private val periodicInspection = object : Runnable {
        override fun run() {
            var nextDelay = AdaptiveInspectionCadence.IDLE_INTERVAL_MS
            try {
                ensureMonitoringService()
                store.flushDiagnostics(force = false)
                secureTick()
                val now = SystemClock.elapsedRealtime()
                val since = lastRideEventElapsed.takeIf { it > 0L }?.let { now - it }
                val interval = AdaptiveInspectionCadence.intervalFor(
                    since,
                    monitoring = store.isMonitoringActive(),
                )
                nextDelay = interval
                val phase = AdaptiveInspectionCadence.phase(since)
                if (phase != lastCadencePhase) {
                    lastCadencePhase = phase
                    Log.i(DIAG_TAG, "periodic-cadence phase=$phase intervalMs=$interval sinceRideEventMs=${since ?: -1}")
                }
                if (cadence.onTick(now) && store.isMonitoringActive() &&
                    securePackage == null &&
                    !store.isSecureAppActive() &&
                    !store.isManualUpiProtectionActive()
                ) {
                    val settings = store.loadSettings()
                    // Quiet watch: with no remembered ride app (restart, or
                    // several platforms enabled) still inspect all windows.
                    val contextPlatform = lastRidePlatform
                        ?: settings.platforms.singleOrNull()
                        ?: settings.platforms.firstOrNull()
                    if (contextPlatform != null) {
                        captureScreen(
                            packageName = lastRidePackage
                                ?: contextPlatform.packageNames.first(),
                            eventAt = now,
                            generation = eventGeneration,
                            attempt = 0,
                            trigger = "periodic",
                            allowRetry = false,
                        )
                    }
                }
            } catch (error: Exception) {
                store.recordError("periodic inspection: ${error.message}")
                Log.w(TIMING_TAG, "Periodic inspection failed", error)
            } finally {
                handler.postDelayed(this, nextDelay)
            }
        }
    }

    override fun onServiceConnected() {
        if (journal == null) {
            journal = EventJournal(java.io.File(filesDir, EventJournal.DIRECTORY_NAME))
        }
        super.onServiceConnected()
        instance = this
        store.recordAccessibilityConnected(true)
        store.clearLegacyAcceptDelay()
        store.recordDetectionEngineState("ACTIVE", null)
        applyServiceInfo()
        entitlementRefresher.start()
        store.lastRideContext()?.let { (packageName, at) ->
            val age = System.currentTimeMillis() - at
            if (age in 0..AdaptiveInspectionCadence.IDLE_STOP_MS) {
                lastRidePackage = packageName
                lastRidePlatform = RidePlatform.fromPackage(packageName)
                lastRideEventElapsed = SystemClock.elapsedRealtime() - age
            }
        }
        SecureAppSession.packageName?.let { packageName ->
            val settings = store.loadSettings()
            if (
                settings.protectedModeEnabled &&
                SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
            ) {
                enterSecureApp(packageName)
            }
        }
        cadence.start(SystemClock.elapsedRealtime())
        startScreenTracking()
        ensureMonitoringService()
        multiClicker.start()
        // Restores the fast tap connection if the driver turned one on.
        FastTap.sync(this)
        handler.removeCallbacks(periodicInspection)
        handler.postDelayed(periodicInspection, PERIODIC_INSPECTION_MS)
        handler.postDelayed({ reconcileSecureState() }, SERVICE_RECONCILE_DELAY_MS)
    }

    /**
     * Revives the foreground service when the OEM has killed it but the
     * driver's monitoring intent is still RUNNING. Throttled so it cannot loop.
     */
    private fun ensureMonitoringService() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastServiceHealAt < SERVICE_HEAL_INTERVAL_MS) return
        lastServiceHealAt = now
        if (store.status() != DetectionStore.STATUS_RUNNING) return
        if (store.isServiceAlive()) return
        if (store.loadSettings().platforms.isEmpty()) return
        try {
            val intent = Intent(this, MonitoringForegroundService::class.java)
                .setAction(MonitoringActions.ACTION_RESTORE)
            ContextCompat.startForegroundService(this, intent)
            timingLog("service-heal requested")
        } catch (error: Exception) {
            store.recordError("service heal: ${error.message}")
            Log.w(TIMING_TAG, "Unable to restart monitoring service", error)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            handleAccessibilityEvent(event)
        } catch (error: Exception) {
            store.recordError("accessibility event: ${error.message}")
            Log.w(TIMING_TAG, "Accessibility event failed", error)
        }
    }

    /** Last time Rapido opened its in-ride screen (elapsedRealtime), see [AcceptedScreenEvidence]. */
    @Volatile private var rapidoInOrderOpenedAt: Long? = null

    private fun handleAccessibilityEvent(event: AccessibilityEvent?) {
        val source = event ?: return
        if (source.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val screen = source.className?.toString()
            val app = RidePlatform.fromPackage(source.packageName?.toString())
            if (app != null && screen != null && screen.endsWith("Activity")) rideAppScreens[app] = screen
        }
        if (source.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            AcceptedScreenEvidence.isAcceptedRideScreen(
                RidePlatform.RAPIDO,
                source.packageName?.toString(),
                source.className?.toString(),
            )
        ) {
            rapidoInOrderOpenedAt = SystemClock.elapsedRealtime()
            Log.i(DIAG_TAG, "rapido-in-order-screen-opened")
        }
        // L1 (diagnostics only): Android stamps the moment a window is added.
        // Correlating windowId with rapido-target/accept-dispatch lines gives
        // the true card-appearance -> tap latency. Numbers only, no text.
        if (source.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            (source.windowChanges and AccessibilityEvent.WINDOWS_CHANGE_ADDED) != 0 &&
            source.eventTime > 0L
        ) {
            Log.i(
                DIAG_TAG,
                "win-added windowId=${source.windowId} " +
                    "deliveryMs=${(SystemClock.uptimeMillis() - source.eventTime).coerceAtLeast(0L)}",
            )
        }
        val packageName = source.packageName?.toString()
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
            ?: rootInActiveWindow?.packageName?.toString()
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }
            ?: return

        recordDiagnosticEvent(packageName, source.eventType)

        // Never analyse our own UI. The dashboard shows the minimum fare and
        // the words "Confirm/Match"; treating that as an Uber offer created
        // fake records at exactly the configured minimum fare.
        if (isSelfPackage(packageName)) return

        val eventPlatform = RidePlatform.fromPackage(packageName)
        // H1: remember the verified package of this window id so a root-less
        // overlay window can still be attributed during inspection.
        windowPackages.record(source.windowId, source.packageName?.toString(), SystemClock.elapsedRealtime())
        if (eventPlatform == RidePlatform.UBER) lastUberEventElapsed = SystemClock.elapsedRealtime()
        if (eventPlatform != null) {
            lastRidePackage = packageName
            lastRidePlatform = eventPlatform
            lastRideEventElapsed = SystemClock.elapsedRealtime()
            store.recordRideContext(packageName, System.currentTimeMillis())
            screenContext.count(ScreenContextTracker.Signal.RIDE_EVENT)
        }

        if (store.isManualUpiProtectionActive()) {
            eventGeneration++
            scheduled?.let { handler.removeCallbacks(it) }
            scheduled = null
            cancelSecureExit()
            return
        }

        val settings = store.loadSettings()
        // M1: protection follows the monitoring intent (running/paused/
        // starting), not the foreground-service heartbeat, so a killed or
        // sleeping service can never switch payment-app protection off.
        val monitoringOn = store.isProtectionRequired()
        if (monitoringOn && settings.protectedModeEnabled) {
            if (SecureAppPolicy.isProtected(packageName, settings.protectedPackages)) {
                enterSecureApp(packageName)
                return
            }
            if (eventPlatform == null) {
                val visibleProtected = visibleProtectedPackage(settings)
                if (visibleProtected != null) {
                    enterSecureApp(visibleProtected)
                    return
                }
            }
        }

        if (securePackage == null && store.isSecureAppActive()) {
            store.setSecureAppActive(false, null)
            SecureAppSession.update(null)
            applyServiceInfo()
        }

        if (securePackage != null) {
            cancelSecureExit()
            if (eventPlatform == null) {
                scheduleSecureExit()
                return
            }
            exitSecureApp()
        }

        if (!store.isMonitoringActive()) return

        if (!isRelevantEvent(source.eventType)) return

        val platformFromEvent = eventPlatform
        if (platformFromEvent != null && platformFromEvent !in settings.platforms) return

        val eventAt = SystemClock.elapsedRealtime()
        // Ride-platform events are always processed immediately. Other apps can
        // emit hundreds of content-change events per second; throttle them to
        // the periodic cadence so window inspection and OCR stay bounded.
        if (eventPlatform == null &&
            eventAt - lastEventCaptureAt < EVENT_CAPTURE_MIN_INTERVAL_MS
        ) {
            return
        }
        lastEventCaptureAt = eventAt

        val windowId = source.windowId
        store.recordUberWindowEventIfPackage(
            packageName = packageName,
            windowId = windowId,
            eventType = source.eventType,
        )

        scheduledEventDeliveryMs = if (eventPlatform != null && source.eventTime > 0L) {
            (SystemClock.uptimeMillis() - source.eventTime).coerceAtLeast(0L)
        } else {
            -1L
        }
        // L2 (diagnostics only): a slow hand-over of a ride-app event means
        // the main thread was busy; logged only when it is large.
        if (eventPlatform == RidePlatform.RAPIDO &&
            scheduledEventDeliveryMs >= SLOW_EVENT_DELIVERY_LOG_MS
        ) {
            // Fix 3: outliers on their own line, the rest as a 5 s summary.
            if (eventLateSummary.isOutlier(scheduledEventDeliveryMs)) {
                Log.i(
                    DIAG_TAG,
                    "rapido-event-late deliveryMs=$scheduledEventDeliveryMs type=${source.eventType}",
                )
            }
            eventLateSummary.add(scheduledEventDeliveryMs, SystemClock.elapsedRealtime())
                ?.let { diagJournalLog(it) }
        }
        val generation = ++eventGeneration
        scheduled?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            captureScreen(
                packageName = packageName,
                eventAt = eventAt,
                generation = generation,
                attempt = 0,
            )
        }
        scheduled = runnable
        handler.post(runnable)
    }

    override fun onInterrupt() {
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        cadence.stop()
        handler.removeCallbacks(periodicInspection)
        cancelSecureExit()
    }

    override fun onDestroy() {
        destroyed = true
        instance = null
        journal?.recordLogLine("service-destroyed")
        journal?.close()
        journal = null
        entitlementRefresher.stop()
        multiClicker.stop()
        eventGeneration++
        scheduled = null
        cadence.stop()
        ocrTracker.cancel()
        windowPackages.clear()
        store.flushDiagnostics(force = true)
        stopScreenTracking()
        store.recordAccessibilityConnected(false)
        // H5: drop every pending runnable (retries, verification, secure exit,
        // periodic tick) so nothing runs against a destroyed service.
        handler.removeCallbacksAndMessages(null)
        verifyHandler.removeCallbacksAndMessages(null)
        verifyThread.quitSafely()
        dispatchHandler.removeCallbacksAndMessages(null)
        dispatchThread.quitSafely()
        verificationSessions.clear()
        manualWatches.clear()
        secureExit = null
        textRecognizer?.close()
        textRecognizer = null
        worker.shutdownNow()
        super.onDestroy()
    }

    /**
     * Screen-off/lock instrumentation only: records screen transitions and
     * counts ride events/detections per screen state. Changes no detection or
     * action behaviour.
     */
    private fun startScreenTracking() {
        if (!screenContextRestored) {
            screenContextRestored = true
            store.loadScreenContext()?.let { screenContext.restore(it) }
        }
        updateScreenState("connected")
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: Intent?) {
                updateScreenState(intent?.action?.substringAfterLast('.') ?: "unknown")
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiver = receiver
        } catch (error: Exception) {
            store.recordError("screen receiver: ${error.message}")
        }
    }

    private fun stopScreenTracking() {
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
        store.saveScreenContext(screenContext.snapshot())
    }

    private fun updateScreenState(trigger: String) {
        val interactive = runCatching {
            (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        }.getOrDefault(true)
        val locked = runCatching {
            (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        }.getOrDefault(false)
        if (screenContext.onScreen(interactive, locked, System.currentTimeMillis())) {
            store.saveScreenContext(screenContext.snapshot())
            Log.i(
                DIAG_TAG,
                "screen-state screen=${screenContext.screen().wire} trigger=$trigger " +
                    "monitoring=${store.status()}",
            )
        }
    }

    private fun enterSecureApp(packageName: String) {
        cancelSecureExit()
        if (securePackage == packageName) return
        securePackage = packageName
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        guard.cancelAll()
        ocrTracker.cancel()
        store.setSecureAppActive(true, packageName)
        SecureAppSession.update(packageName)
        applyServiceInfo()
    }

    private fun exitSecureApp() {
        if (securePackage == null) return
        securePackage = null
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        store.setSecureAppActive(false, null)
        SecureAppSession.update(null)
        applyServiceInfo()
    }

    private fun scheduleSecureExit() {
        if (secureExit != null) return
        val runnable = Runnable {
            secureExit = null
            exitSecureApp()
        }
        secureExit = runnable
        handler.postDelayed(runnable, SECURE_EXIT_GRACE_MS)
    }

    private fun cancelSecureExit() {
        secureExit?.let { handler.removeCallbacks(it) }
        secureExit = null
    }

    private fun recordDiagnosticEvent(packageName: String, eventType: Int) {
        store.recordAccessibilityEvent(packageName, eventType, System.currentTimeMillis())
    }

    private fun visibleProtectedPackage(settings: MonitoringSettings): String? {
        if (!settings.protectedModeEnabled) return null
        val packageName = try {
            rootInActiveWindow?.packageName?.toString()?.trim()?.lowercase()
        } catch (_: Exception) {
            null
        } ?: return null
        return if (SecureAppPolicy.isProtected(packageName, settings.protectedPackages)) {
            packageName
        } else {
            null
        }
    }

    private fun reconcileSecureState() {
        val settings = store.loadSettings()
        val monitoringOn = store.isProtectionRequired()
        if (monitoringOn && !store.isManualUpiProtectionActive()) {
            val visibleProtected = visibleProtectedPackage(settings)
            if (visibleProtected != null) {
                enterSecureApp(visibleProtected)
                return
            }
        }
        if (securePackage == null && store.isSecureAppActive()) {
            store.setSecureAppActive(false, null)
            SecureAppSession.update(null)
            applyServiceInfo()
        }
    }

    /**
     * Owner request 2026-12-24: the service no longer receives events from
     * payment apps (AccessibilityScopePolicy), so payment-app protection is
     * driven from the periodic tick: a protected app in the foreground enters
     * secure mode at once; once it is gone the usual grace period applies.
     */
    private fun secureTick() {
        if (store.isManualUpiProtectionActive()) return
        val settings = store.loadSettings()
        val visibleProtected = if (store.isProtectionRequired()) visibleProtectedPackage(settings) else null
        when {
            visibleProtected != null -> enterSecureApp(visibleProtected)
            securePackage != null -> scheduleSecureExit()
        }
    }

    private fun handleUpiProtectionChanged() {
        if (store.isUpiProtectionActive()) {
            eventGeneration++
            scheduled?.let { handler.removeCallbacks(it) }
            scheduled = null
            cancelSecureExit()
            guard.cancelAll()
        } else {
            applyServiceInfo()
            handler.postDelayed({ reconcileSecureState() }, SERVICE_RECONCILE_DELAY_MS)
        }
    }

    private fun applyServiceInfo() {
        val info = serviceInfo ?: return
        val settings = store.loadSettings()
        info.eventTypes = if (securePackage != null) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        } else {
            ACCESSIBILITY_EVENT_TYPES
        }
        // Owner request 2026-12-24: events only from the supported ride driver
        // apps (same list as accessibility_service_config.xml). Overlays from
        // other packages are still found by the periodic window inspection.
        info.packageNames = AccessibilityScopePolicy.packageNames().toTypedArray()
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = ACCESSIBILITY_FLAGS
        info.notificationTimeout = NOTIFICATION_TIMEOUT_MS
        setServiceInfo(info)
    }

    private fun captureScreen(
        packageName: String,
        eventAt: Long,
        generation: Long,
        attempt: Int,
        trigger: String = "event",
        allowRetry: Boolean = true,
    ) {
        if (generation != eventGeneration) return
        if (securePackage != null || store.isSecureAppActive()) return
        if (!store.isMonitoringActive()) return
        val settings = store.loadSettings()
        if (
            settings.protectedModeEnabled &&
            SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
        ) {
            return
        }
        if (guard.isExpired(eventAt, SystemClock.elapsedRealtime())) return

        val inspectionStart = SystemClock.elapsedRealtime()
        val captureQueueMs = inspectionStart - eventAt
        val captured = inspectRelevantWindows()
        val inspectionMs = SystemClock.elapsedRealtime() - inspectionStart
        // OLA-8: note whether the waiting Ola card is still counting down or gone.
        if (olaAwaitingTarget.isNotEmpty()) {
            val olaRoots = captured.roots.filter { it.platform == RidePlatform.OLA && it.text.isNotBlank() }
            val now = SystemClock.elapsedRealtime()
            when {
                olaRoots.any { it.actionNode != null } -> olaCountdownWatch.enabledSeen = true
                olaRoots.isNotEmpty() -> {
                    olaCountdownWatch.countdownLastSeenAt = now
                    olaCountdownWatch.cardGoneAt = null
                }
                olaCountdownWatch.countdownLastSeenAt != null && olaCountdownWatch.cardGoneAt == null ->
                    olaCountdownWatch.cardGoneAt = now
            }
        }
        if (inspectionMs >= SLOW_INSPECTION_LOG_MS) {
            // L2 (diagnostics only): main-thread time spent reading windows.
            // Fix 3: outliers on their own line, the rest as a 5 s summary.
            if (inspectionSummary.isOutlier(inspectionMs)) {
                Log.i(
                    DIAG_TAG,
                    "slow-inspection ms=$inspectionMs trigger=$trigger roots=${captured.roots.size}",
                )
            }
            inspectionSummary.add(inspectionMs, SystemClock.elapsedRealtime())
                ?.let { diagJournalLog(it) }
        }
        store.recordWindowInspection(
            healthy = captured.failureReason == null,
            durationMs = inspectionMs,
            reason = captured.failureReason,
        )

        val activePackage = activeWindowPackage()
        val display = displayBounds()?.toWindowRect()
        var foundRelevant = false
        val assistRequests = mutableListOf<OcrAssistRequest>()
        for (rootSnapshot in captured.roots) {
            val sourcePackage = rootSnapshot.packageName
            if (sourcePackage == null) {
                logNodeSkip(rootSnapshot, "unknown-source")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            val verdict = WindowInspectionPolicy.decide(
                packageName = sourcePackage,
                platform = rootSnapshot.platform,
                activePackage = activePackage,
                eventPackage = packageName,
                trigger = trigger,
                enabledPlatforms = settings.platforms,
                bounds = rootSnapshot.bounds?.toWindowRect(),
                display = display,
            )
            if (!verdict.inspect) {
                // Precise reason (was always "not-visible-ride-window").
                logNodeSkip(rootSnapshot, verdict.wire)
                rootSnapshot.actionNode?.recycle()
                continue
            }
            val text = rootSnapshot.text
            if (text.length < MIN_TEXT_LENGTH) {
                logNodeSkip(rootSnapshot, "short-text")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            if (FareExtractor.hasExpiredSignal(text)) {
                logNodeSkip(rootSnapshot, "expired")
                rootSnapshot.actionNode?.recycle()
                continue
            }

            val detectedPlatform = rootSnapshot.platform
            if (detectedPlatform == null || detectedPlatform !in settings.platforms) {
                logNodeSkip(rootSnapshot, "platform-disabled")
                rootSnapshot.actionNode?.recycle()
                continue
            }

            val confirmAvailable = rootSnapshot.confirmAvailable ||
                hasConfirmNodeText(text)
            val actionLabel = rootSnapshot.actionLabel
            val uberDetails = if (detectedPlatform == RidePlatform.UBER) {
                UberOrderDetectionEngine.extract(
                    text,
                    confirmAvailable,
                    actionLabel,
                    allowMisreadRecovery = false,
                )
            } else null
            // Uber: the strict engine; others: the platform keywords (OfferAdapter).
            val looksLikeOffer = OfferAdapters.forPlatform(detectedPlatform)
                .detectOffer(text, emptyList(), confirmAvailable)
            if (!looksLikeOffer) {
                logNodeSkip(rootSnapshot, "not-offer")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            fareArbiter.offerSeen(detectedPlatform, SystemClock.elapsedRealtime())
            if (detectedPlatform == RidePlatform.UBER) {
                store.recordUberWindowEventIfPackage(
                    sourcePackage,
                    0,
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                )
            }

            val identifiedAt = SystemClock.elapsedRealtime()
            val deliveryMs = if (trigger == "event") scheduledEventDeliveryMs else -1L
            // SP1: per-stage split of eventToIdentifiedMs (numbers only).
            if (trigger == "event" && captureStagesLimiter.allow(rootSnapshot.windowId, identifiedAt)) {
                Log.i(
                    TIMING_TAG,
                    "capture-stages platform=${detectedPlatform.wireName} windowId=${rootSnapshot.windowId} " +
                        "eventToIdentifiedMs=${identifiedAt - eventAt} queueMs=$captureQueueMs " +
                        "inspectionMs=$inspectionMs ${lastInspectionStages.describe()} " +
                        "afterInspectionMs=${identifiedAt - inspectionStart - inspectionMs} " +
                        "target=${rootSnapshot.actionNode != null}",
                )
            }
            if (settings.automaticAcceptanceEnabled && !settings.autoAcceptTestMode) {
                // Pure parsing (no I/O); decides whether OCR must supply the
                // missing accept target or pickup distance first.
                val quick = OfferEvaluator.evaluate(
                    text = text,
                    platform = detectedPlatform,
                    uberDetails = uberDetails,
                    minimumFarePaise = settings.minimumFarePaiseFor(detectedPlatform),
                    maxPickupDistanceKm = settings.maxPickupKmFor(detectedPlatform),
                    ocrSource = false,
                )
                if (OcrAssistPolicy.needsAssist(
                        productionAutoAcceptEnabled = true,
                        testMode = false,
                        ocrSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                        eligibility = quick.eligibility,
                        hasActionTarget = rootSnapshot.actionNode != null,
                        pickupDistanceKm = quick.pickup.distanceKm,
                        offerExpired = quick.offerExpired,
                        fareUnreadable = detectedPlatform != RidePlatform.UBER &&
                            quick.reading.farePaise == null &&
                            !quick.pickupExceeds,
                        awaitsEnabledButton = detectedPlatform == RidePlatform.OLA,
                    )
                ) {
                    rootSnapshot.actionNode?.recycle()
                    assistRequests.add(
                        OcrAssistRequest(
                            windowId = rootSnapshot.windowId,
                            packageName = sourcePackage,
                            platform = detectedPlatform,
                            text = text,
                            uberDetails = uberDetails,
                            actionLabel = rootSnapshot.actionLabel,
                            eventAt = eventAt,
                            identifiedAt = identifiedAt,
                            deliveryMs = deliveryMs,
                            reason = when {
                                quick.reading.farePaise == null -> "no-fare"
                                rootSnapshot.actionNode == null -> "no-target"
                                else -> "no-pickup"
                            },
                        ),
                    )
                    continue
                }
            }
            foundRelevant = true
            val signature = TextNormalizer.stableKey(text)
            val inFlightKey = "${detectedPlatform.wireName}|$signature"
            if (!guard.tryBegin(inFlightKey)) {
                logNodeSkip(rootSnapshot, "in-flight")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            worker.execute {
                try {
                    evaluateAndRecord(
                        packageName = sourcePackage,
                        platform = detectedPlatform,
                        text = text,
                        signature = signature,
                        eventAt = eventAt,
                        identifiedAt = identifiedAt,
                        uberDetails = uberDetails,
                        actionNode = rootSnapshot.actionNode,
                        actionLabel = rootSnapshot.actionLabel,
                        ocrSource = false,
                        eventDeliveryMs = deliveryMs,
                    )
                } catch (error: Exception) {
                    store.recordError("detection worker: ${error.message}")
                    store.recordDetectionEngineState("ERROR", error.message)
                    Log.w(TIMING_TAG, "Detection worker failed", error)
                } finally {
                    guard.finish(inFlightKey)
                }
            }
        }
        if (assistRequests.isNotEmpty()) {
            runOcrAssist(assistRequests.first(), captured, display, settings, allowRetry, trigger, packageName, eventAt, generation, attempt)
            return
        }
        if (!foundRelevant) {
            // Inspect every visible ride-platform window, not just the window
            // that currently owns the foreground. Home Screen and other apps
            // must not hide a ride offer overlay. Launcher/System UI windows are
            // never candidates because attribution is package-based.
            val ocrCandidates = WindowInspectionPolicy.ocrCandidates(
                captured.ocrCandidates,
                settings.platforms,
            )
            val plan = OcrTargetSelector.select(ocrCandidates, display)
            val planPackage = plan?.packageName
            val planPlatform = plan?.platform
            val verified = plan != null &&
                planPackage != null &&
                planPlatform != null &&
                RidePlatform.fromPackage(planPackage) == planPlatform &&
                planPlatform in settings.platforms
            val ocrKey = plan?.let { selected ->
                val windowText = captured.roots
                    .firstOrNull { it.windowId == selected.candidateWindowId }
                    ?.text
                OcrIdleGate.key(
                    selected.candidateWindowId,
                    selected.crop,
                    windowText?.let { TextNormalizer.stableKey(it) },
                )
            }
            val textBlind = plan != null && OcrIdleGate.isTextBlind(
                plan.platform,
                captured.roots.firstOrNull { it.windowId == plan.candidateWindowId }?.text?.length ?: 0,
                MIN_TEXT_LENGTH,
            )
            if (verified && ocrKey != null &&
                !ocrIdleGate.shouldOcr(
                    ocrKey,
                    plan.candidateRootAvailable,
                    SystemClock.elapsedRealtime(),
                    textBlind,
                )
            ) {
                // H2: same window, same text, already OCR'd without an offer.
                store.recordOcrRejection("unchanged-screen")
                if (planPlatform == RidePlatform.UBER && ocrKey != lastUberGateLogKey) {
                    lastUberGateLogKey = ocrKey
                    Log.i(DIAG_TAG, "uber-ocr-gated window=${plan.candidateWindowId} crop=${plan.crop} textBlind=$textBlind")
                }
                return
            }
            if (verified) {
                val started = tryOcrFallback(
                    packageName = planPackage,
                    platform = planPlatform,
                    crop = plan.crop.toRect(),
                    masks = plan.masks.map { it.toRect() },
                    source = plan.source,
                    windowId = plan.candidateWindowId ?: 0,
                    idleKey = ocrKey,
                )
                if (started) {
                    Log.d(
                        DIAG_TAG,
                        "ocr-trigger trigger=$trigger source=${plan.source} " +
                            "window=${plan.candidateWindowId} " +
                            "root=${plan.candidateRootAvailable} crop=${plan.crop}",
                    )
                    return
                }
                store.recordOcrRejection("ocr-not-started")
            } else {
                store.recordOcrRejection(
                    when {
                        plan == null -> "no-verified-window"
                        planPackage == null || planPlatform == null -> "no-platform"
                        RidePlatform.fromPackage(planPackage) != planPlatform ->
                            "platform-mismatch"
                        planPlatform !in settings.platforms -> "platform-disabled"
                        else -> "no-target"
                    },
                )
            }
            if (allowRetry && trigger != "periodic") {
                retryCapture(packageName, eventAt, generation, attempt)
            }
        }
    }

    private data class OcrAssistRequest(
        val windowId: Int,
        val packageName: String,
        val platform: RidePlatform,
        val text: String,
        val uberDetails: UberOrderDetails?,
        val actionLabel: String?,
        val eventAt: Long,
        val identifiedAt: Long,
        val deliveryMs: Long,
        val reason: String,
    )

    /**
     * OCR assist (see [OcrAssistPolicy]): read the offer window with OCR so the
     * accept label position and pickup distance become available. If OCR ends
     * without an offer, the accessibility reading is recorded instead, so the
     * driver alert and history entry are never lost.
     */
    private fun runOcrAssist(
        request: OcrAssistRequest,
        captured: WindowInspection,
        display: WindowRect?,
        settings: MonitoringSettings,
        allowRetry: Boolean,
        trigger: String,
        eventPackage: String,
        eventAt: Long,
        generation: Long,
        attempt: Int,
    ) {
        val fallback: () -> Unit = {
            Log.i(
                DIAG_TAG,
                "ocr-assist-fallback platform=${request.platform.wireName} reason=${request.reason}",
            )
            recordAccessibilityOffer(request)
        }
        val candidates = WindowInspectionPolicy.ocrCandidates(
            captured.ocrCandidates.filter { it.windowId == request.windowId },
            settings.platforms,
        )
        val plan = OcrTargetSelector.select(candidates, display)
        if (plan == null || plan.platform != request.platform) {
            store.recordOcrRejection("assist-no-window")
            fallback()
            return
        }
        val ocrKey = OcrIdleGate.key(
            plan.candidateWindowId,
            plan.crop,
            TextNormalizer.stableKey(request.text),
        )
        if (!ocrIdleGate.shouldOcr(ocrKey, plan.candidateRootAvailable, SystemClock.elapsedRealtime())) {
            // This exact screen was already OCR'd without an offer.
            store.recordOcrRejection("assist-unchanged-screen")
            fallback()
            return
        }
        Log.i(
            DIAG_TAG,
            "ocr-assist-start platform=${request.platform.wireName} reason=${request.reason}",
        )
        val started = tryOcrFallback(
            packageName = request.packageName,
            platform = request.platform,
            crop = plan.crop.toRect(),
            masks = plan.masks.map { it.toRect() },
            source = "assist:${plan.source}",
            windowId = plan.candidateWindowId ?: request.windowId,
            idleKey = ocrKey,
            onNoOffer = fallback,
            ocrEventAt = request.eventAt,
        )
        if (!started) {
            // OCR is cooling down; the offer stays on screen, so retry soon
            // instead of recording a target-less copy that would later be
            // treated as a duplicate of the OCR reading.
            store.recordOcrRejection("assist-deferred")
            if (allowRetry && trigger != "periodic") {
                retryCapture(eventPackage, eventAt, generation, attempt)
            }
        }
    }

    private fun recordAccessibilityOffer(request: OcrAssistRequest) {
        val signature = TextNormalizer.stableKey(request.text)
        val inFlightKey = "${request.platform.wireName}|$signature"
        if (!guard.tryBegin(inFlightKey)) return
        worker.execute {
            try {
                evaluateAndRecord(
                    packageName = request.packageName,
                    platform = request.platform,
                    text = request.text,
                    signature = signature,
                    eventAt = request.eventAt,
                    identifiedAt = request.identifiedAt,
                    uberDetails = request.uberDetails,
                    actionNode = null,
                    actionLabel = request.actionLabel,
                    enforceIntakeTtl = false,
                    ocrSource = false,
                    eventDeliveryMs = request.deliveryMs,
                )
            } catch (error: Exception) {
                store.recordError("assist fallback: ${error.message}")
                Log.w(TIMING_TAG, "Assist fallback failed", error)
            } finally {
                guard.finish(inFlightKey)
            }
        }
    }

    /** MC1: last activity each ride app opened (class name only). */
    private val rideAppScreens = java.util.concurrent.ConcurrentHashMap<RidePlatform, String>()

    /**
     * MC1: null when no other ride app is active, or when the offer's own card
     * is proven to be on top of it at the button; otherwise the block reason.
     */
    private fun foregroundBlock(
        recordId: String?,
        activePackage: String?,
        platform: RidePlatform,
        offerWindowId: Int,
        x: Int,
        y: Int,
    ): String? {
        if (!DispatchAuthorizationPolicy.foregroundConflicts(activePackage, platform)) return null
        val screen = RidePlatform.fromPackage(activePackage)?.let { rideAppScreens[it] }
        val onTop = DispatchAuthorizationPolicy.offerCardOnTop(
            currentDispatchWindows(), platform, offerWindowId, x, y, activePackage, screen,
        )
        timingLog("accept-over-other-app offerId=${recordId ?: "-"} active=$activePackage " +
            "screen=${screen?.substringAfterLast('.') ?: "unknown"} offerWindow=$offerWindowId allowed=$onTop")
        return if (onTop) null else "failed_foreground_platform_conflict:$activePackage"
    }

    /** [foregroundBlock] for a button node; its position is re-read only when another ride app is active. */
    private fun foregroundBlock(
        recordId: String,
        activePackage: String?,
        platform: RidePlatform,
        node: AccessibilityNodeInfo,
    ): String? {
        if (!DispatchAuthorizationPolicy.foregroundConflicts(activePackage, platform)) return null
        val bounds = Rect()
        if (node.refresh()) node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return "failed_foreground_platform_conflict:$activePackage"
        return foregroundBlock(recordId, activePackage, platform, node.windowId, bounds.centerX(), bounds.centerY())
    }

    private fun activeWindowPackage(): String? = try {
        rootInActiveWindow?.packageName
            ?.toString()
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    private fun retryCapture(
        packageName: String,
        eventAt: Long,
        generation: Long,
        attempt: Int,
    ) {
        if (attempt + 1 >= MAX_CAPTURE_ATTEMPTS) return
        if (generation != eventGeneration) return
        val retry = Runnable {
            captureScreen(
                packageName = packageName,
                eventAt = eventAt,
                generation = generation,
                attempt = attempt + 1,
                trigger = "retry",
                allowRetry = true,
            )
        }
        scheduled = retry
        handler.postDelayed(retry, RETRY_SETTLE_MS)
    }

    private fun logNodeSkip(snapshot: WindowSnapshot, reason: String) {
        Log.d(
            DIAG_TAG,
            "node-skip win=${snapshot.windowId} pkg=${snapshot.packageName} " +
                "platform=${snapshot.platform?.wireName} len=${snapshot.text.length} " +
                "bounds=${snapshot.bounds} reason=$reason",
        )
    }

    private fun recognizer(): TextRecognizer {
        return textRecognizer ?: TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS,
        ).also { textRecognizer = it }
    }

    /**
     * Fallback for ride overlays whose accessibility tree is empty or too small.
     * Takes a supported Android screenshot, crops it to the best offer window
     * (or the lower display band), masks ShyBlack's own floating panel, runs
     * on-device ML Kit OCR and feeds the sanitized text into the normal
     * pipeline. The bitmap is transient and never stored.
     */
    private fun tryOcrFallback(
        packageName: String,
        platform: RidePlatform,
        crop: Rect,
        masks: List<Rect>,
        source: String,
        windowId: Int,
        idleKey: String? = null,
        onNoOffer: (() -> Unit)? = null,
        ocrEventAt: Long? = null,
    ): Boolean {
        // OCR assist: [onNoOffer] runs exactly once if this job ends without
        // recording an offer (any failure, no-offer text or watchdog timeout).
        val settled = java.util.concurrent.atomic.AtomicBoolean(onNoOffer == null)
        val noOffer: () -> Unit = {
            if (settled.compareAndSet(false, true)) onNoOffer?.invoke()
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        if (securePackage != null || store.isSecureAppActive()) return false
        if (!store.isMonitoringActive()) return false
        val now = SystemClock.elapsedRealtime()
        if (ocrTracker.inFlight && !cadence.canOcr(now)) return true
        if (!cadence.canOcr(now)) return false
        // H2: a job that never called back times out instead of blocking OCR forever.
        val job = ocrTracker.tryStart(now) ?: return true
        cadence.markOcr(now)
        if (onNoOffer != null) handler.postDelayed({ noOffer() }, OCR_TIMEOUT_MS)
        val ocrEventAt = ocrEventAt ?: now
        val cropLabel = "${crop.left},${crop.top},${crop.right},${crop.bottom}"
        store.recordOcrInvocation(cropLabel, source)
        Log.d(
            DIAG_TAG,
            "ocr-start pkg=$packageName platform=${platform.wireName} " +
                "source=$source crop=$crop masks=${masks.size}",
        )
        return try {
            lastScreenshotAt = SystemClock.elapsedRealtime()
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(
                        result: AccessibilityService.ScreenshotResult,
                    ) {
                        if (!ocrTracker.isCurrent(job)) {
                            // Cancelled (secure app) or timed out: discard.
                            result.hardwareBuffer.close()
                            return
                        }
                        val screenshot = copyScreenshot(result)
                        if (screenshot == null) {
                            store.recordOcrCompletion(false, 0, "screenshot-null")
                            store.recordOcrRejection("screenshot-null")
                            Log.w(DIAG_TAG, "screenshot-null")
                            ocrTracker.finish(job)
                            noOffer()
                            return
                        }
                        val safeCrop = Rect(crop).apply {
                            left = left.coerceIn(0, screenshot.width - 1)
                            top = top.coerceIn(0, screenshot.height - 1)
                            right = right.coerceIn(left + 1, screenshot.width)
                            bottom = bottom.coerceIn(top + 1, screenshot.height)
                        }
                        val cropped = cropBitmap(screenshot, safeCrop)
                        if (cropped == null) {
                            store.recordOcrCompletion(false, 0, "crop-failed")
                            store.recordOcrRejection("crop-failed")
                            Log.w(
                                DIAG_TAG,
                                "screenshot-crop-failed bounds=$safeCrop " +
                                    "size=${screenshot.width}x${screenshot.height}",
                            )
                            screenshot.recycle()
                            ocrTracker.finish(job)
                            noOffer()
                            return
                        }
                        applyMasks(cropped, masks, safeCrop.left, safeCrop.top)
                        try {
                            recognizer()
                                .process(InputImage.fromBitmap(cropped, 0))
                                .addOnSuccessListener { recognized ->
                                    if (!ocrTracker.isCurrent(job)) return@addOnSuccessListener
                                    val rawText = recognized.text
                                    val text = OcrOfferPolicy.sanitize(rawText)
                                    val gestureTarget = findOcrActionTarget(
                                        recognized,
                                        safeCrop.left,
                                        safeCrop.top,
                                        windowId,
                                        Rect(safeCrop),
                                        masks,
                                    )?.let { found ->
                                        if (platform == RidePlatform.UBER) {
                                            rememberUberFrame(found, text, cropped, safeCrop)
                                        } else {
                                            found
                                        }
                                    }
                                    store.recordOcrCompletion(
                                        success = true,
                                        textLength = text.length,
                                        reason = "ocr-success",
                                    )
                                    Log.d(
                                        DIAG_TAG,
                                        "ocr-text pkg=$packageName " +
                                            "platform=${platform.wireName} " +
                                            "rawLen=${rawText.length} cleanLen=${text.length} " +
                                            "source=$source crop=$safeCrop",
                                    )
                                    if (text.length >= MIN_TEXT_LENGTH &&
                                        store.isMonitoringActive()
                                    ) {
                                        worker.execute {
                                            if (platform == RidePlatform.UBER && windowId > 0 &&
                                                windowPackages.packageFor(windowId, SystemClock.elapsedRealtime()) == null &&
                                                UberOrderDetectionEngine.isUberOrderText(text, gestureTarget != null)
                                            ) {
                                                // U5: a provisional (package-less) window passed the strict
                                                // Uber offer check on its own pixels. Register it before the
                                                // offer is evaluated so dispatch ownership can verify it.
                                                windowPackages.record(windowId, packageName, SystemClock.elapsedRealtime())
                                                Log.i(DIAG_TAG, "uber-window-attributed window=$windowId crop=$safeCrop")
                                            }
                                            val offer = recordOcrDetection(
                                                packageName = packageName,
                                                platform = platform,
                                                text = text,
                                                eventAt = ocrEventAt,
                                                gestureTarget = gestureTarget,
                                            )
                                            if (offer) settled.set(true) else noOffer()
                                            if (!offer && platform == RidePlatform.UBER) {
                                                // Release-visible evidence for Uber misses:
                                                // lengths and flags only, never offer text.
                                                Log.i(
                                                    DIAG_TAG,
                                                    "uber-ocr-no-offer cleanLen=${text.length} " +
                                                        "rupee=${text.contains('₹')} " +
                                                        "km=${text.contains("km", ignoreCase = true)} " +
                                                        "nums=${UberPickupTokens.numbers(text)} " +
                                                        "${OcrOfferPolicy.uberGateBreakdown(text)} " +
                                                        "source=$source crop=$safeCrop",
                                                )
                                            }
                                            idleKey?.let { key ->
                                                if (offer) {
                                                    ocrIdleGate.recordOffer(key)
                                                } else {
                                                    ocrIdleGate.recordNoOffer(
                                                        key,
                                                        SystemClock.elapsedRealtime(),
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        store.recordOcrRejection("short-ocr-text")
                                        if (platform == RidePlatform.UBER) {
                                            Log.i(DIAG_TAG, "uber-ocr-short-text cleanLen=${text.length} rawLen=${rawText.length} crop=$safeCrop")
                                        }
                                        idleKey?.let {
                                            ocrIdleGate.recordNoOffer(it, SystemClock.elapsedRealtime())
                                        }
                                        noOffer()
                                    }
                                }
                                .addOnFailureListener { error ->
                                    store.recordOcrCompletion(false, 0, "ocr-failure")
                                    store.recordOcrRejection("ocr-failure")
                                    store.recordError("OCR failed: ${error.message}")
                                    Log.w(DIAG_TAG, "OCR failed", error)
                                    noOffer()
                                }
                                .addOnCompleteListener {
                                    screenshot.recycle()
                                    cropped.recycle()
                                    ocrTracker.finish(job)
                                }
                        } catch (error: Exception) {
                            screenshot.recycle()
                            cropped.recycle()
                            ocrTracker.finish(job)
                            store.recordOcrCompletion(false, 0, "ocr-start-failed")
                            store.recordOcrRejection("ocr-start-failed")
                            store.recordError("OCR start failed: ${error.message}")
                            noOffer()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        ocrTracker.finish(job)
                        store.recordOcrCompletion(false, 0, "screenshot-failure:$errorCode")
                        store.recordOcrRejection("screenshot-failure")
                        screenContext.count(ScreenContextTracker.Signal.OCR_CAPTURE_FAILED)
                        store.recordError("Screenshot failed: code=$errorCode")
                        Log.w(DIAG_TAG, "Screenshot failed code=$errorCode")
                        noOffer()
                    }
                },
            )
            true
        } catch (error: Throwable) {
            ocrTracker.finish(job)
            store.recordOcrCompletion(false, 0, "screenshot-exception")
            store.recordOcrRejection("screenshot-exception")
            store.recordError("Screenshot exception: ${error.message}")
            Log.w(DIAG_TAG, "Screenshot exception", error)
            noOffer()
            // Unchanged for plain OCR (false = not started); an assist job has
            // already fallen back through noOffer().
            onNoOffer != null
        }
    }

    private fun findOcrActionTarget(
        recognized: Text,
        offsetX: Int,
        offsetY: Int,
        windowId: Int,
        crop: Rect? = null,
        masks: List<Rect> = emptyList(),
    ): GestureTarget? {
        // M3: whole OCR *lines* are matched against the strict label allowlist,
        // so "Confirm cancel" or "Don't accept" can never qualify. More than one
        // qualifying line is ambiguous and yields no target; the lowest or last
        // match is never picked.
        val candidates = recognized.textBlocks
            .asSequence()
            .flatMap { it.lines.asSequence() }
            .mapNotNull { line ->
                val raw = line.text.trim()
                if (raw.isEmpty() || raw.length > MAX_ACTION_LABEL_LENGTH) {
                    return@mapNotNull null
                }
                // OLA-6: a countdown button is disabled; OCR cannot see that.
                if (ActionLabelPolicy.isCountdownLabel(raw)) return@mapNotNull null
                val label = actionLabelFor(raw) ?: return@mapNotNull null
                val box = line.boundingBox ?: return@mapNotNull null
                if (box.width() < MIN_ACTION_TARGET_WIDTH ||
                    box.height() < MIN_ACTION_TARGET_HEIGHT
                ) {
                    return@mapNotNull null
                }
                ActionTargetSelector.Candidate(
                    label = label,
                    boundsKey = "${box.left},${box.top},${box.right},${box.bottom}",
                    handle = GestureTarget(
                        x = box.centerX() + offsetX,
                        y = box.centerY() + offsetY,
                        label = label,
                        windowId = windowId,
                        crop = crop,
                        masks = masks,
                        labelBox = Rect(box).apply { offset(offsetX, offsetY) },
                    ),
                )
            }
            .toList()
        return when (val selected = ActionTargetSelector.select(candidates)) {
            is ActionTargetSelector.Result.Selected -> selected.candidate.handle
            else -> null
        }
    }

    private fun applyMasks(
        bitmap: Bitmap,
        masks: List<Rect>,
        offsetX: Int,
        offsetY: Int,
    ) {
        if (masks.isEmpty() || bitmap.isRecycled) return
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        for (mask in masks) {
            val left = (mask.left - offsetX).coerceIn(0, bitmap.width)
            val top = (mask.top - offsetY).coerceIn(0, bitmap.height)
            val right = (mask.right - offsetX).coerceIn(0, bitmap.width)
            val bottom = (mask.bottom - offsetY).coerceIn(0, bitmap.height)
            if (right > left && bottom > top) {
                canvas.drawRect(
                    left.toFloat(),
                    top.toFloat(),
                    right.toFloat(),
                    bottom.toFloat(),
                    paint,
                )
            }
        }
    }

    private fun copyScreenshot(
        result: AccessibilityService.ScreenshotResult,
    ): Bitmap? {
        val buffer = result.hardwareBuffer
        var hardware: Bitmap? = null
        return try {
            hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                ?: return null
            hardware.copy(Bitmap.Config.ARGB_8888, false)
        } catch (error: Exception) {
            Log.w(DIAG_TAG, "Screenshot copy failed", error)
            null
        } finally {
            hardware?.recycle()
            buffer.close()
        }
    }

    private fun cropBitmap(source: Bitmap, bounds: Rect): Bitmap? {
        val left = bounds.left.coerceIn(0, source.width - 1)
        val top = bounds.top.coerceIn(0, source.height - 1)
        val right = bounds.right.coerceIn(left + 1, source.width)
        val bottom = bounds.bottom.coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        if (width < OCR_MIN_CROP_PX || height < OCR_MIN_CROP_PX) {
            return null
        }
        return try {
            val cropped = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888,
            )
            Canvas(cropped).drawBitmap(
                source,
                Rect(left, top, right, bottom),
                Rect(0, 0, width, height),
                null,
            )
            cropped
        } catch (error: Exception) {
            Log.w(DIAG_TAG, "Screenshot crop failed", error)
            null
        }
    }

    private fun displayBounds(): Rect? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val manager = getSystemService(WindowManager::class.java)
                manager?.currentWindowMetrics?.bounds?.let { Rect(it) }
            } else {
                val metrics = resources.displayMetrics
                Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
            }
        } catch (error: Exception) {
            Log.w(DIAG_TAG, "Display bounds unavailable", error)
            null
        }
    }

    private fun Rect.toWindowRect(): WindowRect =
        WindowRect(left, top, right, bottom)

    private fun WindowRect.toRect(): Rect =
        Rect(left, top, right, bottom)

    private fun recordOcrDetection(
        packageName: String,
        platform: RidePlatform,
        text: String,
        eventAt: Long,
        gestureTarget: GestureTarget?,
    ): Boolean {
        // The OCR source package must map to the same platform it is being
        // attributed to. This blocks system UI, IMEs and unrelated foreground
        // apps from ever being reported as a ride offer.
        val sourcePlatform = RidePlatform.fromPackage(packageName)
        if (sourcePlatform == null || sourcePlatform != platform) {
            store.recordOcrRejection("source-platform-mismatch")
            Log.d(
                DIAG_TAG,
                "ocr-reject pkg=$packageName platform=${platform.wireName} " +
                    "reason=source-platform-mismatch",
            )
            return false
        }
        if (SecureAppPolicy.isTransient(packageName)) {
            store.recordOcrRejection("transient-source")
            return false
        }
        val clean = OcrOfferPolicy.sanitize(text)
        if (clean.length < MIN_TEXT_LENGTH) {
            store.recordOcrRejection("short-ocr-text")
            return false
        }
        if (securePackage != null || store.isSecureAppActive()) return false
        if (!store.isMonitoringActive()) return false
        val settings = store.loadSettings()
        if (platform !in settings.platforms) return false
        if (OfferAdapters.isCaptureOnly(platform)) return false

        val confirmAvailable = OcrOfferPolicy.hasAction(clean)
        val actionLabel = OcrOfferPolicy.actionLabel(clean)
        val details = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.extract(clean, confirmAvailable, actionLabel)
        } else {
            null
        }
        val looksLikeOffer = OcrOfferPolicy.isGenuineCandidate(clean, platform)
        Log.d(
            DIAG_TAG,
            "ocr-candidate pkg=$packageName platform=${platform.wireName} " +
                "len=${clean.length} confirm=$confirmAvailable fare=${details?.fare} " +
                "label=$actionLabel offer=$looksLikeOffer",
        )
        if (!looksLikeOffer) {
            store.recordOcrRejection("not-offer")
            Log.d(
                DIAG_TAG,
                "ocr-no-offer pkg=$packageName platform=${platform.wireName} " +
                    "len=${clean.length} confirm=$confirmAvailable",
            )
            return false
        }
        fareArbiter.offerSeen(platform, SystemClock.elapsedRealtime())

        val signature = TextNormalizer.stableKey(clean)
        val inFlightKey = "ocr|${platform.wireName}|$signature"
        if (!guard.tryBegin(inFlightKey)) {
            store.recordOcrRejection("in-flight")
            return true
        }
        try {
            evaluateAndRecord(
                packageName = packageName,
                platform = platform,
                text = clean,
                signature = signature,
                eventAt = eventAt,
                identifiedAt = SystemClock.elapsedRealtime(),
                uberDetails = details,
                actionNode = null,
                actionLabel = gestureTarget?.label ?: actionLabel,
                gestureTarget = gestureTarget,
                enforceIntakeTtl = false,
                ocrSource = true,
            )
        } catch (error: Exception) {
            store.recordError("OCR detection: ${error.message}")
            Log.w(DIAG_TAG, "OCR detection failed", error)
        } finally {
            guard.finish(inFlightKey)
        }
        return true
    }

    private fun evaluateAndRecord(
        packageName: String,
        platform: RidePlatform,
        text: String,
        signature: String,
        eventAt: Long,
        identifiedAt: Long,
        uberDetails: UberOrderDetails?,
        actionNode: AccessibilityNodeInfo?,
        actionLabel: String? = null,
        gestureTarget: GestureTarget? = null,
        enforceIntakeTtl: Boolean = true,
        ocrSource: Boolean = false,
        eventDeliveryMs: Long = -1L,
        // F2: wall time of a fare-less Rapido frame released after its hold.
        deferredFrameAt: Long? = null,
    ) {
        // Set once the action node is handed to the dispatcher, which then
        // owns (and recycles) it.
        var nodeHandedOff = false
        fun abandon() {
            if (!nodeHandedOff) actionNode?.recycle()
        }

        if (securePackage != null || store.isSecureAppActive()) {
            abandon()
            return
        }
        if (!store.isMonitoringActive()) {
            abandon()
            return
        }
        // Owner request 2026-12-17: this platform's own fare / pickup limits.
        val settings = store.loadSettings().forPlatform(platform)
        if (
            settings.protectedModeEnabled &&
            SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
        ) {
            abandon()
            return
        }
        if (platform !in settings.platforms || OfferAdapters.isCaptureOnly(platform)) {
            abandon()
            return
        }
        if (enforceIntakeTtl &&
            guard.isExpired(eventAt, SystemClock.elapsedRealtime())
        ) {
            abandon()
            return
        }

        // A released F2 frame keeps its original detection time; its signature
        // was committed when it was held, so it skips the signature check.
        val now = deferredFrameAt ?: System.currentTimeMillis()
        if (deferredFrameAt == null && signatureDedupe.isDuplicate(signature, now)) {
            store.recordDuplicatePrevented()
            abandon()
            return
        }

        val evaluation = OfferEvaluator.evaluate(
            text = text,
            platform = platform,
            uberDetails = uberDetails,
            minimumFarePaise = settings.minimumFarePaise,
            maxPickupDistanceKm = settings.maxPickupDistanceKm,
            ocrSource = ocrSource,
        )
        val reading = evaluation.reading
        val extractedAt = SystemClock.elapsedRealtime()
        // A released F2 frame was already counted when it was held.
        if (deferredFrameAt == null) {
            store.recordDetected(platform, now)
            store.recordFareExtracted(
                platform = platform,
                fare = reading.fare,
                farePaise = reading.farePaise,
                confidence = reading.confidence,
                reason = reading.reason,
                at = extractedAt,
            )
        }
        val pickupResult = evaluation.pickup
        val pickupDistanceKm = pickupResult.distanceKm
        if (platform == RidePlatform.UBER && pickupDistanceKm == null) {
            // Privacy: only ETA/distance tokens such as "<1 min (0 km)", never addresses.
            Log.i(
                DIAG_TAG,
                "uber-pickup-unread status=${pickupResult.status.wireName} " +
                    "error=${pickupResult.parseError} source=${pickupResult.source} " +
                    "tokens=${UberPickupTokens.of(text)}",
            )
        }
        // R1 (Rapido only): the fare-less exit frame of an offer seen moments
        // ago is not a new offer. Fail-safe: it could never be accepted.
        if (platform == RidePlatform.RAPIDO &&
            store.isRapidoExitFrame(reading.farePaise, pickupDistanceKm, now)
        ) {
            store.recordDuplicatePrevented()
            Log.i(
                DIAG_TAG,
                "rapido-exit-frame-skipped pickupKm=$pickupDistanceKm " +
                    "confidence=${reading.confidence} ocr=$ocrSource",
            )
            abandon()
            return
        }
        // OLA-4 (Ola only): a fare-less read (typically OCR) of the card whose
        // fare-bearing read was just recorded is not a new offer. Fail-safe:
        // it could never be accepted; only the false "rejected" row is dropped.
        if (platform == RidePlatform.OLA &&
            store.isOlaRepeatFarelessFrame(reading.farePaise, pickupDistanceKm, now)
        ) {
            store.recordDuplicatePrevented()
            Log.i(
                DIAG_TAG,
                "ola-fareless-frame-skipped pickupKm=$pickupDistanceKm " +
                    "confidence=${reading.confidence} ocr=$ocrSource",
            )
            abandon()
            return
        }
        // F2 (Rapido only): a fare-less frame no recent offer explains may be
        // the opening frame of a card whose fare is not drawn yet. Hold it;
        // when released, drop it if its card's fare-bearing frame was seen,
        // otherwise persist it exactly as before (fail-safe: an unreadable
        // fare can never be accepted, and a genuinely unreadable card still
        // gets its "rejected" history row).
        if (RapidoExitFramePolicy.shouldDefer(platform, reading.farePaise, deferredFrameAt != null)) {
            signatureDedupe.commit(signature, now)
            holdRapidoFarelessFrame(
                packageName = packageName,
                platform = platform,
                text = text,
                signature = signature,
                eventAt = eventAt,
                identifiedAt = identifiedAt,
                actionLabel = actionLabel,
                gestureTarget = gestureTarget,
                ocrSource = ocrSource,
                eventDeliveryMs = eventDeliveryMs,
                frameAt = now,
                pickupKm = pickupDistanceKm,
            )
            abandon()
            return
        }
        if (deferredFrameAt != null &&
            store.isRapidoEntryFrame(reading.farePaise, pickupDistanceKm, deferredFrameAt, System.currentTimeMillis())
        ) {
            store.recordDuplicatePrevented()
            Log.i(
                DIAG_TAG,
                "rapido-entry-frame-skipped pickupKm=$pickupDistanceKm " +
                    "confidence=${reading.confidence} ocr=$ocrSource",
            )
            abandon()
            return
        }
        val pickupExceeds = evaluation.pickupExceeds
        val offerExpired = evaluation.offerExpired
        val eligibility = evaluation.eligibility
        val decidedAt = SystemClock.elapsedRealtime()
        fareArbiter.evaluated(
            platform = platform,
            farePaise = reading.farePaise,
            eligible = eligibility == Eligibility.ELIGIBLE && !offerExpired && !pickupExceeds,
            now = decidedAt,
        )
        val fareLabel = reading.fare?.let {
            String.format(java.util.Locale.US, "₹%.2f", it)
        } ?: "UNKNOWN"
        val minimumLabel = String.format(java.util.Locale.US, "₹%.2f", settings.minimumFare)
        val decisionReason = when (eligibility) {
            Eligibility.ELIGIBLE -> "Fare $fareLabel meets minimum $minimumLabel"
            Eligibility.IGNORED -> "Fare $fareLabel is below minimum $minimumLabel"
            Eligibility.REJECTED -> when {
                offerExpired -> "Offer expired before it could be accepted"
                pickupExceeds && pickupDistanceKm != null ->
                    "Pickup ${PickupDistancePolicy.formatKm(pickupDistanceKm)} km exceeds " +
                        "configured ${PickupDistancePolicy.formatKm(settings.maxPickupDistanceKm)} km"
                else -> reading.reason.ifBlank {
                    "Extraction failed: fare could not be read"
                }
            }
            Eligibility.MANUAL_REVIEW -> "Multiple conflicting fare amounts; manual review required"
        }
        store.recordDecision(
            platform = platform,
            fare = reading.fare,
            farePaise = reading.farePaise,
            minimumFare = settings.minimumFare,
            minimumFarePaise = settings.minimumFarePaise,
            decision = eligibility.wireName,
            reason = decisionReason,
            at = decidedAt,
            totalMs = decidedAt - eventAt,
        )

        if (!store.isMonitoringActive()) {
            abandon()
            return
        }

        signatureDedupe.commit(signature, now)

        val testMode = settings.autoAcceptTestMode
        // 2026-12-19: decided MANUAL up front (ELIGIBLE_MANUAL + driver
        // highlight) instead of being blocked later at dispatch when
        //  - the driver chose Manual only (or a provider that is never usable), or
        //  - Uber has ignored the last taps on this app version (UC1).
        // The dispatch-time checks stay as the second guard.
        val decisionAutoAllowed =
            com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderSelector
                .permitsAutomaticDecision(store.actionProviderPreference()) &&
                uberTapsAllowed(platform)
        val productionOn = settings.automaticAcceptanceEnabled && decisionAutoAllowed
        // Every platform follows the confirmed switch (no manual-only platform since 2026-12-13).
        val platformProductionEnabled = PlatformInteractionPolicy.productionEnabledFor(
            platform,
            productionOn,
        )
        val interactionMode = PlatformInteractionPolicy.mode(
            platform = platform,
            productionEnabled = productionOn,
            testMode = testMode,
        )
        val decisionEnabled = AutoAcceptPolicy.decisionEnabled(
            testMode = testMode,
            testDecisionEnabled = settings.autoAcceptDecisionEnabled,
            productionEnabled = platformProductionEnabled,
        )
        val fingerprint = TextNormalizer.fingerprint(platform, reading.farePaise, text)
        val resolvedActionLabel = actionLabel ?: uberDetails?.actionLabel
        // Privacy: only a one-way digest of the identity (which contains
        // addresses) is persisted, logged or sent to Flutter.
        // D1: Rapido/Ola have no uberDetails, so their key used to be "" and
        // dedupe fell back to the text fingerprint (a re-rendered frame became
        // a new offer). They now use the same inputs Dart's OfferIdentity uses
        // (the record's action label), and dedupe additionally requires a
        // compatible pickup distance (OfferDedupePolicy.pickupCompatible).
        val dedupeKey = OfferIdentity.forDetection(
            platform = platform.wireName,
            farePaise = reading.farePaise,
            uber = uberDetails,
            resolvedActionLabel = resolvedActionLabel,
        )
        val hasActionTarget = actionNode != null || gestureTarget != null
        // Auto reject looks for the Reject button in the offer's own window.
        val offerWindowId = actionNode?.windowId ?: gestureTarget?.windowId ?: -1
        val acceptBox = actionNode?.let { node ->
            runCatching { Rect().also { node.getBoundsInScreen(it) } }.getOrNull()
                ?.let { AutoRejectPolicy.Box(it.left, it.top, it.right, it.bottom) }
        }
        val duplicate = if (testMode) {
            store.isDuplicateTestOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                detectedAt = now,
                dedupeKey = dedupeKey,
                pickupKm = pickupDistanceKm,
            )
        } else {
            store.isDuplicateRecentOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
                pickupKm = pickupDistanceKm,
            )
        }
        // Subscription entitlement is required for any real action; the
        // dispatch boundary re-checks it immediately before the tap.
        val entitled = EntitlementGate.isValid(this)
        // SE1: a tap withheld for the pass says so in History.
        val gateReason = if (entitled) AutoAcceptPolicy.SAFETY_GATE_REASON else EntitlementGate.blockReason(this)
        val realActionsAuthorized = AutoAcceptPolicy.realActionsAuthorized(
            testMode = testMode,
            testRealActionsAllowed = settings.realPlatformActionsAllowed,
            productionEnabled = platformProductionEnabled,
        ) && entitled
        val autoAccept = AutoAcceptPolicy.evaluate(
            eligibility = eligibility,
            platform = platform,
            farePaise = reading.farePaise,
            pickupDistanceKm = pickupDistanceKm,
            maxPickupDistanceKm = settings.maxPickupDistanceKm,
            decisionEnabled = decisionEnabled,
            duplicate = duplicate,
            offerExpired = offerExpired,
            realPlatformActionsAllowed = realActionsAuthorized,
            hasActionTarget = hasActionTarget,
        )
        // Fix 4: the same rules with every switch on: "would this offer pass
        // all filters?" Drives the driver highlight; never authorises a tap.
        val filterDecision = AutoAcceptPolicy.evaluate(
            eligibility = eligibility,
            platform = platform,
            farePaise = reading.farePaise,
            pickupDistanceKm = pickupDistanceKm,
            maxPickupDistanceKm = settings.maxPickupDistanceKm,
            decisionEnabled = true,
            duplicate = duplicate,
            offerExpired = offerExpired,
            realPlatformActionsAllowed = true,
            hasActionTarget = hasActionTarget,
        )
        val gateResult = AutoAcceptPolicy.safetyGateResult(autoAccept)
        val dispatchResult = AutoAcceptPolicy.dispatchResult(autoAccept, hasActionTarget, gateReason)
        // OLA-4: approved but the accept button is not readable yet.
        val olaAwaitingButton = OlaOfferFramePolicy.awaitingActionTarget(
            platform = platform,
            testMode = testMode,
            eligibility = eligibility,
            decision = autoAccept,
            hasActionTarget = hasActionTarget,
            offerExpired = offerExpired,
        )
        // Speed 2026-12-20: hide our panel as soon as a tap is approved, so the
        // window is gone before the first click (live 22:36 the hide landed
        // 18 ms after it). Only our own window; nothing else changes.
        // A fast tap lands on the topmost window, so our panel must be out of the way on every platform.
        if (!testMode && autoAccept.autoAcceptDecision &&
            (TapOverlayPolicy.hidePanelBeforeTap(platform) || fastTapMethod(platform) != null)
        ) {
            handler.post { FloatingControlPanel.hideActiveForTap(PANEL_HIDE_FOR_TAP_MS) }
        }
        // Phase 2: report why the decision came out this way (reporting only;
        // reads the decision above, changes nothing).
        val decisionCode = DecisionReason.code(
            eligibility = eligibility,
            decision = autoAccept,
            offerExpired = offerExpired,
            pickupExceeds = pickupExceeds,
            testMode = testMode,
            platformAutoSupported = PlatformInteractionPolicy.autoSupported(platform) && decisionAutoAllowed,
            productionEnabled = settings.automaticAcceptanceEnabled,
        )
        // H3: the persisted state reflects only what is known before any
        // dispatch. Attempt/execution/blocked states are recorded afterwards.
        val acceptanceState = AcceptancePipeline.initialState(eligibility, autoAccept)
        val legAddresses = com.shyblack.shyblack_smart_ride_accepter.platform.OfferAddressExtractor.extract(text)
        val record = DetectionRecord(
            id = UUID.randomUUID().toString(),
            platform = platform,
            fare = reading.fare,
            farePaise = reading.farePaise,
            detectedAt = now,
            eligibility = eligibility.wireName,
            confidence = reading.confidence,
            fingerprint = fingerprint,
            acceptanceState = acceptanceState,
            minimumFarePaise = settings.minimumFarePaise,
            decisionReason = decisionReason,
            category = uberDetails?.category,
            paymentType = uberDetails?.paymentType,
            riderRating = uberDetails?.riderRating,
            earningPerKm = uberDetails?.earningPerKm,
            premiumAmount = uberDetails?.premiumAmount,
            actionLabel = resolvedActionLabel,
            dedupeKey = dedupeKey,
            // Display only (History card); never part of dedupe or decisions.
            pickupAddress = uberDetails?.pickupAddress ?: legAddresses.pickup,
            dropAddress = uberDetails?.dropAddress ?: legAddresses.drop,
            dropDistanceKm = legAddresses.dropDistanceKm,
            pickupDistanceKm = pickupDistanceKm,
            pickupStatus = pickupResult.status.wireName,
            pickupSource = StateEventDetail.sanitize(pickupResult.source),
            decisionCode = decisionCode,
            autoDecision = autoAccept.autoAcceptDecision,
            safetyResult = gateResult,
            dispatchResult = dispatchResult,
            interactionMode = interactionMode.wireName,
        )

        // Latency: a real accept is dispatched before any disk write (pending
        // commit, notification, diagnostics). Duplicate safety is unchanged:
        // the recent-offer and pending-queue dedupe both ran above/here, the
        // offer is recorded as recent immediately, and the single-threaded
        // worker serialises every later evaluation of the same offer behind
        // this one. Native state events are durable and Flutter retries events
        // whose row is not ingested yet, so recording order is safe.
        // Re-evaluation: a later frame of an offer whose first frame failed
        // closed only on an unreadable pickup may dispatch once, under the
        // original record id (so the one-tap-per-offer guard still applies).
        if (duplicate && !testMode) {
            val fresh = AutoAcceptPolicy.evaluate(
                eligibility = eligibility,
                platform = platform,
                farePaise = reading.farePaise,
                pickupDistanceKm = pickupDistanceKm,
                maxPickupDistanceKm = settings.maxPickupDistanceKm,
                decisionEnabled = decisionEnabled,
                duplicate = false,
                offerExpired = offerExpired,
                realPlatformActionsAllowed = realActionsAuthorized,
                hasActionTarget = hasActionTarget,
            )
            if (AcceptancePipeline.dispatchOutcome(fresh, hasActionTarget)?.realDispatch == true) {
                val originalId = store.claimReevaluation(
                    platform = platform.wireName,
                    fingerprint = fingerprint,
                    dedupeKey = dedupeKey,
                    now = now,
                    pickupKm = pickupDistanceKm,
                )
                Log.i(
                    DIAG_TAG,
                    "reevaluate offerId=${originalId ?: "none"} platform=${platform.wireName} " +
                        "farePaise=${reading.farePaise} pickupKm=$pickupDistanceKm " +
                        "pickupStatus=${pickupResult.status.wireName} " +
                        "claimed=${originalId != null}",
                )
                if (originalId != null) {
                    // OLA-4: the button was found; the fallback block must not fire.
                    olaAwaitingTarget.remove(originalId)
                    store.recordDuplicatePrevented()
                    store.updatePendingAcceptanceState(
                        originalId,
                        AcceptanceLifecycle.ACCEPTANCE_AUTHORIZED.wireName,
                        StateEventDetail(
                            stage = OutcomeStage.DECISION,
                            reason = "approved_on_reevaluation",
                        ),
                    )
                    nodeHandedOff = true
                    dispatchRealAccept(
                        actionNode = actionNode,
                        gestureTarget = gestureTarget,
                        actionLabel = resolvedActionLabel,
                        recordId = originalId,
                        platform = platform,
                        expectedFarePaise = reading.farePaise,
                        confidence = reading.confidence,
                        timing = AcceptTiming(
                            eventAt = eventAt,
                            identifiedAt = identifiedAt,
                            extractedAt = extractedAt,
                            decidedAt = decidedAt,
                            dispatchQueuedAt = SystemClock.elapsedRealtime(),
                            eventDeliveryMs = eventDeliveryMs,
                            ocrSource = ocrSource,
                        ),
                    )
                    return
                }
            } else if (interactionMode == PlatformInteractionPolicy.Mode.MANUAL && hasActionTarget) {
                val freshFilters = AutoAcceptPolicy.evaluate(
                    eligibility = eligibility,
                    platform = platform,
                    farePaise = reading.farePaise,
                    pickupDistanceKm = pickupDistanceKm,
                    maxPickupDistanceKm = settings.maxPickupDistanceKm,
                    decisionEnabled = true,
                    duplicate = false,
                    offerExpired = offerExpired,
                    realPlatformActionsAllowed = true,
                    hasActionTarget = true,
                )
                if (freshFilters.autoAcceptDecision) {
                    val originalId = store.claimReevaluation(
                        platform = platform.wireName,
                        fingerprint = fingerprint,
                        dedupeKey = dedupeKey,
                        now = now,
                        pickupKm = pickupDistanceKm,
                    )
                    Log.i(
                        DIAG_TAG,
                        "reevaluate offerId=${originalId ?: "none"} platform=${platform.wireName} " +
                            "farePaise=${reading.farePaise} pickupKm=$pickupDistanceKm " +
                            "pickupStatus=${pickupResult.status.wireName} " +
                            "claimed=${originalId != null} purpose=highlight",
                    )
                    if (originalId != null) {
                        store.recordDuplicatePrevented()
                        val nodeBounds = actionNode?.let { node ->
                            runCatching { Rect().also { node.getBoundsInScreen(it) } }.getOrNull()
                                ?.takeIf { it.width() > 0 && it.height() > 0 }
                        }
                        requestDriverHighlight(
                            recordId = originalId,
                            platform = platform,
                            nodeBounds = nodeBounds,
                            nodeWindowId = actionNode?.windowId ?: -1,
                            gestureTarget = gestureTarget,
                            actionLabel = resolvedActionLabel,
                            fareLabel = fareLabel,
                            pickupKm = pickupDistanceKm,
                        )
                        abandon()
                        return
                    }
                }
            }
        }

        val earlyOutcome = AcceptancePipeline.dispatchOutcome(autoAccept, hasActionTarget)
        val earlyDispatch = !testMode &&
            !duplicate &&
            earlyOutcome?.realDispatch == true &&
            !store.isPendingDuplicate(record)
        if (earlyDispatch) {
            nodeHandedOff = true
            dispatchRealAccept(
                actionNode = actionNode,
                gestureTarget = gestureTarget,
                actionLabel = resolvedActionLabel,
                recordId = record.id,
                platform = platform,
                expectedFarePaise = reading.farePaise,
                confidence = reading.confidence,
                timing = AcceptTiming(
                    eventAt = eventAt,
                    identifiedAt = identifiedAt,
                    extractedAt = extractedAt,
                    decidedAt = decidedAt,
                    dispatchQueuedAt = SystemClock.elapsedRealtime(),
                    eventDeliveryMs = eventDeliveryMs,
                    ocrSource = ocrSource,
                ),
            )
            store.recordRecentOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
                pickupKm = pickupDistanceKm,
            )
        }

        // O1: test-mode decisions also go to history (they used to reach only
        // the test-result log), so the safety-locked pipeline can be validated
        // end to end. Their state is the gate's real result (actionBlocked),
        // which is never counted as a tap or an acceptance.
        val persisted = when {
            duplicate -> {
                store.recordDuplicatePrevented()
                false
            }
            else -> store.addPending(record)
        }
        if (persisted) latestRecord[platform] = record.id to SystemClock.elapsedRealtime()
        // Test mode keeps logging every frame, duplicates included.
        val accepted = testMode || persisted
        // Privacy: no screen text, addresses or identity keys in logcat.
        // Info level so every release-build decision (including fail-closed
        // non-dispatches) is auditable; only numbers, flags and enums.
        diagJournalLog(
            "detect offerId=${record.id} platform=${platform.wireName} " +
                "ocr=$ocrSource farePaise=${reading.farePaise} " +
                "minimumPaise=${settings.minimumFarePaise} " +
                "pickupKm=$pickupDistanceKm pickupStatus=${pickupResult.status.wireName} " +
                "pickupSource=${pickupResult.source} " +
                "maxPickupKm=${settings.maxPickupDistanceKm} " +
                "eligibility=${eligibility.wireName} testMode=$testMode " +
                "expired=$offerExpired actionTarget=$hasActionTarget " +
                "duplicate=${!accepted || duplicate} action=${record.actionLabel} " +
                "decision=${autoAccept.autoAcceptDecision} gate=$gateResult " +
                "dispatch=$dispatchResult state=$acceptanceState mode=${interactionMode.wireName} " +
                "screen=${screenContext.screen().wire}",
        )
        screenContext.count(
            if (ocrSource) ScreenContextTracker.Signal.DETECTION_OCR else ScreenContextTracker.Signal.DETECTION_NODE,
        )
        if (!accepted) {
            abandon()
            return
        }
        if (!testMode && !earlyDispatch) {
            store.recordRecentOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
                pickupKm = pickupDistanceKm,
                recordId = record.id,
                reevaluable = OfferReevaluationPolicy.markReevaluable(
                    testMode = testMode,
                    eligibility = eligibility,
                    pickupStatus = pickupResult.status,
                    decision = if (interactionMode == PlatformInteractionPolicy.Mode.MANUAL) {
                        filterDecision
                    } else {
                        autoAccept
                    },
                    offerExpired = offerExpired,
                ) || olaAwaitingButton,
            )
        }
        val persistedAt = SystemClock.elapsedRealtime()
        // Diagnostics show this as a wall-clock time (Dart reads epoch millis);
        // persistedAt stays monotonic for the latency arithmetic below.
        store.recordPersisted(System.currentTimeMillis())
        val totalLatencyMs = (persistedAt - eventAt).coerceAtLeast(0L)
        store.recordDetectionLatency(totalLatencyMs)
        store.recordDetectionEngineState("ACTIVE", null)
        store.recordAutoAcceptDispatch(
            dispatchResult = dispatchResult,
            gateResult = gateResult,
            blocked = autoAccept.realPlatformActionBlocked,
        )

        Log.d(
            TIMING_TAG,
            "platform=${platform.wireName} eventToIdentifiedMs=" +
                "${identifiedAt - eventAt} identifiedToExtractedMs=${extractedAt - identifiedAt} " +
                "extractedToDecidedMs=${decidedAt - extractedAt} " +
                "decidedToPersistedMs=${persistedAt - decidedAt} " +
                "totalMs=${persistedAt - eventAt}",
        )

        // H3: the offer is already durable (addPending committed). The
        // eligible-offer notification depends only on eligibility and the
        // driver's settings; no action outcome can suppress it. Since
        // 2026-12-12 test mode no longer suppresses it (it governs simulated
        // actions only); `persisted` keeps it to one alert per unique offer,
        // even though test mode processes duplicate frames further.
        val notifiedPaise = record.farePaise
        if (OfferNotificationPolicy.isCandidate(
                eligible = eligibility == Eligibility.ELIGIBLE,
                farePaise = notifiedPaise,
                monitoringActive = store.isMonitoringActive(),
                uniqueOffer = persisted,
            ) && notifiedPaise != null
        ) {
            val notificationId = OfferNotificationPolicy.notificationId(record.dedupeKey, record.id)
            val tapRequested = earlyDispatch ||
                (AcceptancePipeline.dispatchOutcome(autoAccept, hasActionTarget)?.realDispatch == true &&
                    hasActionTarget)
            val status = if (!settings.notificationsEnabled) {
                OfferNotificationPolicy.Status.DISABLED_IN_SETTINGS
            } else {
                NotificationHelper.showEligibleOffer(
                    context = this,
                    platform = platform,
                    farePaise = notifiedPaise,
                    sourcePackage = packageName,
                    notificationId = notificationId,
                    minimumPaise = settings.minimumFarePaise,
                    pickupKm = pickupDistanceKm,
                    // NT1: say whether a tap is really coming for this offer.
                    acceptLineOverride = AutoAcceptStatusText.eligibleOfferLine(
                        state = AutoAcceptStatusText.state(
                            platformAuthorized = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
                            testMode = testMode,
                            switchOn = platformProductionEnabled,
                            entitled = EntitlementGate.isValid(this),
                        ),
                        tapRequested = tapRequested,
                        platformIgnoresTaps = !uberTapsAllowed(platform),
                        platformName = platform.displayName,
                        awaitingButton = olaAwaitingButton,
                    ),
                    // OLA-5: no banner over the Ola card while ShyBlack is tapping it.
                    noHeadsUp = OlaOfferFramePolicy.quietAlert(platform, tapRequested, olaAwaitingButton),
                )
            }
            if (status == OfferNotificationPolicy.Status.POSTED) {
                store.recordNotified(System.currentTimeMillis())
            } else {
                store.recordNotificationFailed(status.wire)
            }
            val recorded = store.updatePendingNotificationStatus(record.id, status.wire)
            // Privacy: ids, platform, fare and status only.
            Log.i(
                DIAG_TAG,
                "notify-eligible offerId=${record.id} platform=${platform.wireName} " +
                    "farePaise=$notifiedPaise status=${status.wire} notificationId=$notificationId " +
                    "recordedOnOffer=$recorded testMode=$testMode",
            )
        }

        val outcome = AcceptancePipeline.dispatchOutcome(autoAccept, hasActionTarget, gateReason = gateReason)
        // Fix 4: offers that pass every filter but get no real interaction
        // (MANUAL platform, or auto-accept off) get the green highlight on the
        // real accept control so the driver can tap it. Display only.
        val passesAllFilters = filterDecision.autoAcceptDecision
        val realDispatch = earlyDispatch || (outcome?.realDispatch == true && hasActionTarget)
        if (PlatformInteractionPolicy.shouldHighlightForDriver(
                testMode = testMode,
                passesAllFilters = passesAllFilters,
                realDispatch = realDispatch,
                hasTarget = hasActionTarget,
            )
        ) {
            val nodeBounds = actionNode?.let { node ->
                runCatching { Rect().also { node.getBoundsInScreen(it) } }.getOrNull()
                    ?.takeIf { it.width() > 0 && it.height() > 0 }
            }
            requestDriverHighlight(
                recordId = record.id,
                platform = platform,
                nodeBounds = nodeBounds,
                nodeWindowId = actionNode?.windowId ?: -1,
                gestureTarget = gestureTarget,
                actionLabel = resolvedActionLabel,
                fareLabel = fareLabel,
                pickupKm = pickupDistanceKm,
            )
        }
        // 2026-12-19: an eligible offer ShyBlack does not tap now (manual,
        // auto-accept off, blocked, simulated, or Ola waiting for its button)
        // is watched so the driver's own acceptance can be recorded from the
        // platform's confirmation screen (ManualAcceptancePolicy).
        if (eligibility == Eligibility.ELIGIBLE && persisted && !realDispatch) {
            beginManualAcceptanceWatch(
                recordId = record.id,
                platform = platform,
                action = resolvedActionLabel,
                offerWindowId = offerWindowId,
                origin = ManualAcceptancePolicy.Origin.MANUAL_OFFER,
            )
        }
        when {
            // Already dispatched above, before persistence.
            earlyDispatch -> Unit
            outcome == null -> abandon()
            !outcome.realDispatch -> {
                // Mock dispatcher: record what would have been tapped. No
                // gesture, no click, no platform interaction.
                val target = when {
                    actionNode != null -> "node:${resolvedActionLabel ?: "UNKNOWN"}"
                    gestureTarget != null ->
                        "ocr:${gestureTarget.label}@${gestureTarget.x},${gestureTarget.y}"
                    else -> "none"
                }
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "${outcome.reason} target=$target",
                )
                if (persisted && olaAwaitingButton) {
                    // OLA-4: keep the row open for a later read of the same card
                    // that finds the button (one History row per Ola popup).
                    olaAwaitingTarget.add(record.id)
                    olaCountdownWatch.reset()
                    timingLog("ola-awaiting-target offerId=${record.id} waitMs=${OlaOfferFramePolicy.TARGET_WAIT_MS}")
                    probeOlaButton(record.id)
                    startOlaEnableWatch(record.id)
                    scheduleOlaTargetFallback(record.id, outcome.state, outcome.reason)
                } else if (persisted) {
                    store.updatePendingAcceptanceState(
                        record.id,
                        outcome.state.wireName,
                        StateEventDetail(
                            stage = if (outcome.state == AcceptanceLifecycle.ACTION_BLOCKED) {
                                OutcomeStage.DISPATCH_BLOCKED
                            } else {
                                OutcomeStage.DECISION
                            },
                            reason = StateEventDetail.sanitize(outcome.reason),
                        ),
                    )
                }
                timingLog("accept-simulated offerId=${record.id} state=${outcome.state.wireName} " +
                        "reason=${outcome.reason} target=$target",
                )
                abandon()
            }
            actionNode != null || gestureTarget != null -> {
                nodeHandedOff = true
                dispatchRealAccept(
                    actionNode = actionNode,
                    gestureTarget = gestureTarget,
                    actionLabel = resolvedActionLabel,
                    recordId = record.id,
                    platform = platform,
                    expectedFarePaise = reading.farePaise,
                    confidence = reading.confidence,
                    timing = AcceptTiming(
                        eventAt = eventAt,
                        identifiedAt = identifiedAt,
                        extractedAt = extractedAt,
                        decidedAt = decidedAt,
                        dispatchQueuedAt = SystemClock.elapsedRealtime(),
                        eventDeliveryMs = eventDeliveryMs,
                        ocrSource = ocrSource,
                    ),
                )
            }
            else -> abandon()
        }

        maybeAutoReject(
            recordId = record.id,
            platform = platform,
            windowId = offerWindowId,
            acceptBox = acceptBox,
            offerKey = "${platform.wireName}|${reading.farePaise}|$dedupeKey",
            eligibility = eligibility,
            farePaise = reading.farePaise,
            pickupExceeds = pickupExceeds,
            pickupDistanceKm = pickupDistanceKm,
            offerExpired = offerExpired,
            ocrSource = ocrSource,
            duplicate = duplicate,
            testMode = testMode,
        )

        if (testMode) {
            val decisionWallAt = System.currentTimeMillis()
            store.addAutoAcceptTestResult(
                AutoAcceptTestResult(
                    id = record.id,
                    scenario = settings.autoAcceptTestScenario,
                    platform = platform.wireName,
                    fare = reading.fare,
                    farePaise = reading.farePaise,
                    confidence = reading.confidence,
                    eligibility = eligibility.wireName,
                    autoAcceptDecision = autoAccept.autoAcceptDecision,
                    dispatchReached = autoAccept.dispatchReached,
                    safetyGateResult = gateResult,
                    realPlatformActionBlocked = autoAccept.realPlatformActionBlocked,
                    realPlatformActionPerformed = autoAccept.realPlatformActionPerformed,
                    duplicate = duplicate,
                    detectedAt = now,
                    decisionAt = decisionWallAt,
                    detectionLatencyMs = (decidedAt - eventAt).coerceAtLeast(0L),
                    decisionLatencyMs = (decidedAt - extractedAt).coerceAtLeast(0L),
                    sourcePackage = packageName,
                    fingerprint = record.fingerprint,
                    reason = decisionReason,
                    actionLabel = resolvedActionLabel,
                    dedupeKey = dedupeKey,
                    pickupDistanceKm = pickupDistanceKm,
                ),
            )
            Log.i(
                AUTO_ACCEPT_TEST_TAG,
                "RESULT scenario=${settings.autoAcceptTestScenario} " +
                    "platform=${platform.wireName} farePaise=${reading.farePaise} " +
                    "confidence=${reading.confidence} eligibility=${eligibility.wireName} " +
                    "decision=${autoAccept.autoAcceptDecision} " +
                    "dispatch=${autoAccept.dispatchReached} gate=$gateResult " +
                    "blocked=${autoAccept.realPlatformActionBlocked} " +
                    "duplicate=$duplicate recordId=${record.id}",
            )
        }
    }

    /**
     * F2: release a held fare-less Rapido frame on the worker after
     * [RapidoExitFramePolicy.ENTRY_HOLD_MS]. The accessibility node is not
     * kept (it is recycled now); a fare-less frame can never be dispatched.
     */
    private fun holdRapidoFarelessFrame(
        packageName: String,
        platform: RidePlatform,
        text: String,
        signature: String,
        eventAt: Long,
        identifiedAt: Long,
        actionLabel: String?,
        gestureTarget: GestureTarget?,
        ocrSource: Boolean,
        eventDeliveryMs: Long,
        frameAt: Long,
        pickupKm: Double?,
    ) {
        Log.i(DIAG_TAG, "rapido-fareless-frame-held pickupKm=$pickupKm ocr=$ocrSource")
        handler.postDelayed({
            try {
                worker.execute {
                    try {
                        evaluateAndRecord(
                            packageName = packageName,
                            platform = platform,
                            text = text,
                            signature = signature,
                            eventAt = eventAt,
                            identifiedAt = identifiedAt,
                            uberDetails = null,
                            actionNode = null,
                            actionLabel = actionLabel,
                            gestureTarget = gestureTarget,
                            enforceIntakeTtl = false,
                            ocrSource = ocrSource,
                            eventDeliveryMs = eventDeliveryMs,
                            deferredFrameAt = frameAt,
                        )
                    } catch (error: Exception) {
                        store.recordError("held Rapido frame: ${error.message}")
                        Log.w(DIAG_TAG, "Held Rapido frame failed", error)
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // Service destroyed during the hold: nothing to record.
            }
        }, RapidoExitFramePolicy.ENTRY_HOLD_MS)
    }

    /**
     * Monotonic (elapsedRealtime) stage timestamps for one accept attempt.
     * T2 = eventAt, T3 = extractedAt, T4 = decidedAt, T5 = dispatchQueuedAt
     * and dispatch start on the main thread, T6 = click/gesture executed,
     * T7 = platform confirmation observed by verification.
     */
    private data class AcceptTiming(
        val eventAt: Long,
        val identifiedAt: Long,
        val extractedAt: Long,
        val decidedAt: Long,
        val dispatchQueuedAt: Long,
        val eventDeliveryMs: Long,
        val ocrSource: Boolean,
    ) {
        /** Release-visible, PII-free timing line (numbers only). */
        fun describe(dispatchStartAt: Long, executedAt: Long): String =
            "deliveryMs=$eventDeliveryMs ocr=$ocrSource " +
                "eventToIdentifiedMs=${identifiedAt - eventAt} " +
                "identifiedToExtractedMs=${extractedAt - identifiedAt} " +
                "extractedToDecidedMs=${decidedAt - extractedAt} " +
                "decidedToQueuedMs=${dispatchQueuedAt - decidedAt} " +
                "queuedToStartMs=${dispatchStartAt - dispatchQueuedAt} " +
                "startToExecutedMs=${executedAt - dispatchStartAt} " +
                "eventToExecutedMs=${executedAt - eventAt}"
    }

    /**
     * OLA-4: if no later read of the card found the accept button, record the
     * original outcome (actionBlocked, no_action_target) exactly as before.
     */
    /**
     * OLA-5 diagnostics: how Ola's accept button appears in the accessibility
     * tree when no accept target was found. Privacy: only nodes whose text or
     * description mentions "accept"; their text is logged only when it is a
     * short button-like string (letters, spaces, up to 3 digits). Never
     * addresses, names or other screen text.
     */
    /** Speed: the disabled Ola accept button found by [probeOlaButton], for [startOlaEnableWatch]. */
    private val olaWatchedButton = java.util.concurrent.atomic.AtomicReference<Pair<String, AccessibilityNodeInfo>?>(null)

    /** Main thread. See [OlaEnableWatchPolicy]. */
    private fun startOlaEnableWatch(recordId: String) {
        val startedAt = SystemClock.elapsedRealtime()
        fun tick() {
            if (destroyed) return
            val watched = olaWatchedButton.get()?.takeIf { it.first == recordId }
            val node = watched?.second
            val live = try { node?.refresh() == true } catch (_: Exception) { false }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            when (OlaEnableWatchPolicy.next(elapsed, recordId in olaAwaitingTarget, live, live && node!!.isEnabled)) {
                OlaEnableWatchPolicy.Step.CONTINUE -> handler.postDelayed({ tick() }, OlaEnableWatchPolicy.POLL_MS)
                OlaEnableWatchPolicy.Step.FIRE -> {
                    timingLog("ola-enabled-seen offerId=$recordId sinceWatchMs=$elapsed")
                    clearOlaWatch(recordId)
                    captureScreen(
                        packageName = node?.packageName?.toString() ?: RidePlatform.OLA.packageNames.first(),
                        eventAt = SystemClock.elapsedRealtime(),
                        generation = eventGeneration,
                        attempt = 0,
                        trigger = "ola-enabled",
                    )
                }
                OlaEnableWatchPolicy.Step.STOP -> clearOlaWatch(recordId)
            }
        }
        handler.post { tick() }
    }

    private fun clearOlaWatch(recordId: String) {
        val current = olaWatchedButton.get()
        if (current?.first == recordId && olaWatchedButton.compareAndSet(current, null)) {
            try { current.second.recycle() } catch (_: Exception) {}
        }
    }

    private fun probeOlaButton(recordId: String) {
        try {
            var scanned = 0
            var clickable = 0
            var clickableNoText = 0
            val found = mutableListOf<String>()
            for (window in windows.orEmpty()) {
                val root = try { window.root } catch (_: Exception) { null }
                try {
                    if (root == null ||
                        RidePlatform.fromPackage(root.packageName?.toString()) != RidePlatform.OLA
                    ) {
                        continue
                    }
                    val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
                    stack.addLast(root to 0)
                    while (stack.isNotEmpty() && scanned < OLA_PROBE_MAX_NODES) {
                        val (node, depth) = stack.removeLast()
                        scanned++
                        val text = node.text?.toString().orEmpty()
                        val desc = node.contentDescription?.toString().orEmpty()
                        if (node.isClickable) {
                            clickable++
                            if (text.isBlank() && desc.isBlank()) clickableNoText++
                        }
                        val mentionsAccept = text.contains("accept", ignoreCase = true) ||
                            desc.contains("accept", ignoreCase = true)
                        if (mentionsAccept && node.isClickable && !node.isEnabled &&
                            ActionLabelPolicy.labelForNode(text, desc, MAX_ACTION_LABEL_LENGTH) != null
                        ) {
                            olaWatchedButton.getAndSet(recordId to AccessibilityNodeInfo.obtain(node))
                                ?.second?.recycle()
                        }
                        if (mentionsAccept && found.size < 6) {
                            val r = Rect().also { node.getBoundsInScreen(it) }
                            found += "{cls=${node.className?.toString()?.substringAfterLast('.')} " +
                                "text=${OlaOfferFramePolicy.safeButtonText(text)} " +
                                "desc=${OlaOfferFramePolicy.safeButtonText(desc)} " +
                                "label=${ActionLabelPolicy.labelForNode(text, desc, MAX_ACTION_LABEL_LENGTH)} " +
                                "clickable=${node.isClickable} enabled=${node.isEnabled} " +
                                "visible=${node.isVisibleToUser} depth=$depth children=${node.childCount} " +
                                "w=${r.width()} h=${r.height()} parentClickable=${node.parent?.isClickable}}"
                        }
                        for (i in 0 until node.childCount) {
                            node.getChild(i)?.let { stack.addLast(it to depth + 1) }
                        }
                    }
                } finally {
                    root?.recycle()
                }
            }
            diagJournalLog(
                "ola-button-probe offerId=$recordId scanned=$scanned clickable=$clickable " +
                    "clickableNoText=$clickableNoText acceptNodes=${found.size} ${found.joinToString(" ")}",
            )
        } catch (error: Exception) {
            Log.w(DIAG_TAG, "ola-button-probe failed offerId=$recordId ${error.javaClass.simpleName}")
        }
    }

    private fun scheduleOlaTargetFallback(recordId: String, state: AcceptanceLifecycle, reason: String) {
        handler.postDelayed({
            if (destroyed || !olaAwaitingTarget.remove(recordId)) return@postDelayed
            val now = SystemClock.elapsedRealtime()
            val watch = olaCountdownWatch
            val finalReason = OlaOfferFramePolicy.expiryReason(
                originalReason = reason,
                countdownLastSeenAt = watch.countdownLastSeenAt,
                enabledSeen = watch.enabledSeen,
                cardGoneAt = watch.cardGoneAt,
            )
            timingLog(
                "ola-awaiting-target-expired offerId=$recordId reason=$finalReason " +
                    "countdownAgoMs=${watch.countdownLastSeenAt?.let { now - it } ?: -1} " +
                    "goneAgoMs=${watch.cardGoneAt?.let { now - it } ?: -1} enabledSeen=${watch.enabledSeen}",
            )
            try {
                worker.execute {
                    store.updatePendingAcceptanceState(
                        recordId,
                        state.wireName,
                        StateEventDetail(
                            stage = if (state == AcceptanceLifecycle.ACTION_BLOCKED) {
                                OutcomeStage.DISPATCH_BLOCKED
                            } else {
                                OutcomeStage.DECISION
                            },
                            reason = StateEventDetail.sanitize(finalReason),
                        ),
                    )
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // Service stopping: the row keeps its last durable state.
            }
        }, OlaOfferFramePolicy.TARGET_WAIT_MS)
    }

    private fun dispatchRealAccept(
        actionNode: AccessibilityNodeInfo?,
        gestureTarget: GestureTarget?,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        expectedFarePaise: Long? = null,
        confidence: Double? = null,
        arbitrationHeld: Boolean = false,
    ) {
        // Owner request 2026-12-24: the accept delay setting is gone; the tap
        // is never delayed (fixed 0 ms). Every gate below runs as before.
        timelineStart(recordId, platform, timing)
        // UC1: Uber has left the card on screen after the last taps on this app
        // version; another synthetic tap is futile. No claim is taken.
        if (!uberTapsAllowed(platform)) {
            actionNode?.recycle()
            Log.w(
                TIMING_TAG,
                "accept-platform-rejected offerId=$recordId platform=${platform.wireName} " +
                    "streak=${store.uberCapabilityState(tapMethodName(platform)).rejectedStreak} " +
                    "reason=${UberInteractionCapabilityPolicy.BLOCK_REASON}",
            )
            recordDispatchBlocked(recordId, UberInteractionCapabilityPolicy.BLOCK_REASON)
            return
        }
        // Owner request 2026-12-16: orders on several platforms at once ->
        // only the biggest eligible fare is tapped (numbers only in the log).
        val arbitration = fareArbiter.decide(
            platform = platform,
            farePaise = expectedFarePaise,
            now = SystemClock.elapsedRealtime(),
            holdUsed = arbitrationHeld,
        )
        when (arbitration) {
            is CrossPlatformFareArbiter.Decision.Hold -> {
                Log.i(
                    DIAG_TAG,
                    "fare-arbiter hold offerId=$recordId platform=${platform.wireName} " +
                        "farePaise=$expectedFarePaise waitingFor=${arbitration.waitingFor.wireName} " +
                        "ms=${arbitration.delayMs}",
                )
                handler.postDelayed({
                    worker.execute {
                        dispatchRealAccept(
                            actionNode = actionNode,
                            gestureTarget = gestureTarget,
                            actionLabel = actionLabel,
                            recordId = recordId,
                            platform = platform,
                            timing = timing,
                            expectedFarePaise = expectedFarePaise,
                            confidence = confidence,
                            arbitrationHeld = true,
                        )
                    }
                }, arbitration.delayMs)
                return
            }
            is CrossPlatformFareArbiter.Decision.Outbid -> {
                actionNode?.recycle()
                Log.i(
                    DIAG_TAG,
                    "fare-arbiter outbid offerId=$recordId platform=${platform.wireName} " +
                        "farePaise=$expectedFarePaise by=${arbitration.by.wireName} " +
                        "byFarePaise=${arbitration.farePaise}",
                )
                recordDispatchBlocked(recordId, CrossPlatformFareArbiter.OUTBID_REASON)
                return
            }
            is CrossPlatformFareArbiter.Decision.Locked -> {
                actionNode?.recycle()
                Log.i(
                    DIAG_TAG,
                    "fare-arbiter locked offerId=$recordId platform=${platform.wireName} " +
                        "farePaise=$expectedFarePaise by=${arbitration.by.wireName}",
                )
                recordDispatchBlocked(recordId, CrossPlatformFareArbiter.LOCKED_REASON)
                return
            }
            CrossPlatformFareArbiter.Decision.Proceed -> Unit
        }
        // D1: claim the offer before anything else. A refused claim means this
        // offer (same platform and fare, seen within the hold window) already
        // had an action attempt; the attempt is recorded, never repeated.
        val actionKey = OfferActionKey.of(platform, expectedFarePaise)
        val offerWindowId = gestureTarget?.windowId ?: actionNode?.windowId
        val claim = actionGuard.tryClaim(actionKey, SystemClock.elapsedRealtime(), offerWindowId) {
            val screenHeight = displayBounds()?.height() ?: 0
            val window = currentDispatchWindows().firstOrNull { it.windowId == offerWindowId }
            val card = window != null && RidePlatform.fromPackage(window.packageName) == platform &&
                RepostPolicy.isBottomCard(window.top, screenHeight)
            timingLog("accept-repost-check offerId=$recordId window=$offerWindowId top=${window?.top} " +
                "screenH=$screenHeight newCard=$card")
            card
        }
        if (claim is ActionSingleFlightGuard.Result.Refused) {
            actionNode?.recycle()
            store.recordDuplicatePrevented()
            Log.w(
                TIMING_TAG,
                "accept-single-flight-refused offerId=$recordId platform=${platform.wireName} " +
                    "farePaise=$expectedFarePaise heldBy=${claim.heldBy} " +
                    "heldStatus=${claim.heldStatus} actionEventId=${claim.actionEventId}",
            )
            recordDispatchBlocked(recordId, SINGLE_FLIGHT_REFUSED_REASON)
            return
        }
        timingLog("accept-single-flight-granted offerId=$recordId platform=${platform.wireName} " +
                "farePaise=$expectedFarePaise actionEventId=${claim.actionEventId}",
        )
        heldActionClaims[recordId] = actionKey to claim.actionEventId
        if (autoAcceptCallBlocks(recordId)) {
            actionNode?.recycle()
            recordDispatchBlocked(recordId, CallSafetyPolicy.BLOCK_REASON)
            return
        }
        // This offer won: other platforms wait while it is being accepted.
        fareArbiter.committed(platform, recordId, SystemClock.elapsedRealtime())
        timelineSafety(recordId)
        if (arbitrationHeld) {
            Log.i(DIAG_TAG, "fare-arbiter proceed-after-hold offerId=$recordId platform=${platform.wireName}")
        }
        when {
            // Ola only: step-by-step fallback chain (OlaAcceptStrategy).
            // Uber and Rapido keep the single node click below.
            actionNode != null && platform == RidePlatform.OLA -> executeOlaAccept(
                node = actionNode,
                label = actionLabel,
                recordId = recordId,
                timing = timing,
            )
            actionNode != null -> executeAcceptAction(
                actionNode = actionNode,
                actionLabel = actionLabel,
                recordId = recordId,
                platform = platform,
                timing = timing,
            )
            // Uber Match fix: an OCR target is re-captured and must be settled
            // (same label, same position, same fare) before the single tap.
            gestureTarget != null -> {
                val located = SystemClock.elapsedRealtime()
                if (preTapRetries.size > MAX_TRACKED_DISPATCHES) preTapRetries.clear()
                preTapRetries[recordId] = PreTapRetry {
                    // Authorization, foreground and window ownership first: a
                    // still covered button is not read, and only the very same
                    // window may continue (two offers can have the same fare).
                    val sameWindow = currentDispatchWindows().any { it.windowId == gestureTarget.windowId }
                    val blocked = gestureWindowPrecheck(gestureTarget, platform)
                        ?: PreTapRetryPolicy.STALE_WINDOW.takeIf { !sameWindow }
                    if (blocked != null) {
                        retryOrBlock(recordId, blocked)
                    } else {
                        settleAndDispatchGesture(
                            target = gestureTarget,
                            actionLabel = actionLabel ?: gestureTarget.label,
                            recordId = recordId,
                            platform = platform,
                            timing = timing,
                            expectedFarePaise = expectedFarePaise,
                            recheck = 0,
                            locatedAt = SystemClock.elapsedRealtime(),
                            confidence = confidence,
                        )
                    }
                }
                val startGesture = startGesture@{
                    val premeasured = gestureTarget.measured
                    if (premeasured != null && gestureTarget.reference != null &&
                        GestureSettlePolicy.canSkipSettle(
                            prior = gestureTarget.prior,
                            priorFarePaise = gestureTarget.priorFarePaise,
                            priorAgeMs = gestureTarget.priorAt?.let { gestureTarget.frameAt - it },
                            current = GestureSettlePolicy.Frame(gestureTarget.x, gestureTarget.y, gestureTarget.label),
                            expectedFarePaise = expectedFarePaise,
                        )
                    ) {
                        // Two detection frames already agree (label, position,
                        // fare): no settle screenshot. The final confirmation
                        // screenshot in confirmLabelThenTap still runs.
                        timingLog("accept-settle-skipped offerId=$recordId reason=prior_frame_agrees " +
                            "priorAgeMs=${gestureTarget.priorAt?.let { gestureTarget.frameAt - it }}",
                        )
                        showTargetThenTap(
                            target = gestureTarget,
                            region = null,
                            bitmap = null,
                            shotWallMs = lastScreenshotWallMs,
                            confidence = confidence,
                            actionLabel = actionLabel ?: gestureTarget.label,
                            recordId = recordId,
                            platform = platform,
                            timing = timing,
                            reference = gestureTarget.reference,
                            premeasured = premeasured,
                        )
                        return@startGesture
                    }
                    settleAndDispatchGesture(
                        target = gestureTarget,
                        actionLabel = actionLabel ?: gestureTarget.label,
                        recordId = recordId,
                        platform = platform,
                        timing = timing,
                        expectedFarePaise = expectedFarePaise,
                        recheck = 0,
                        locatedAt = located,
                        confidence = confidence,
                    )
                }
                if (platform == RidePlatform.UBER) {
                    // U10 (owner request 2026-12-13): a second, legitimate accept
                    // flow. Uber ignores the synthetic gesture; try the proper
                    // accessibility click on the button's own node first. The node
                    // is routed through executeAcceptAction, which re-validates it
                    // (package, clickable, visible, fresh). Falls back to the
                    // gesture when Uber exposes no clickable node (common: its
                    // card hides its controls from accessibility).
                    handler.post {
                        val node = findClickableNodeAt(
                            gestureTarget.windowId, gestureTarget.x, gestureTarget.y,
                        )
                        Log.i(
                            DIAG_TAG,
                            "uber-node-probe window=${gestureTarget.windowId} found=${node != null} " +
                                "cls=${node?.className} clickable=${node?.isClickable}",
                        )
                        if (node != null) {
                            executeAcceptAction(
                                actionNode = node,
                                actionLabel = actionLabel ?: gestureTarget.label,
                                recordId = recordId,
                                platform = platform,
                                timing = timing,
                                // PT1: a replaced node is not a gone offer.
                                onNodeUnusable = { startGesture() },
                            )
                        } else {
                            startGesture()
                        }
                    }
                } else {
                    handler.post { startGesture() }
                }
            }
        }
    }

    /**
     * One screenshot + OCR of [crop] (masks applied), separate from detection
     * OCR. [callback] runs on the main thread: ok=false means the capture
     * itself failed (e.g. screenshot rate limit), not that the offer is gone.
     */
    private fun ocrRegion(
        crop: Rect,
        masks: List<Rect>,
        callback: (ok: Boolean, recognized: Text?, text: String?, region: Rect?, bitmap: Bitmap?) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            callback(false, null, null, null, null)
            return
        }
        val wait = (lastScreenshotAt + SCREENSHOT_MIN_INTERVAL_MS - SystemClock.elapsedRealtime())
            .coerceAtLeast(0L)
        handler.postDelayed({
            if (securePackage != null || store.isSecureAppActive()) {
                callback(false, null, null, null, null)
                return@postDelayed
            }
            lastScreenshotAt = SystemClock.elapsedRealtime()
            lastScreenshotWallMs = System.currentTimeMillis()
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            val shot = copyScreenshot(result)
                            if (shot == null) {
                                callback(false, null, null, null, null)
                                return
                            }
                            val region = Rect(crop).apply {
                                left = left.coerceIn(0, shot.width - 1)
                                top = top.coerceIn(0, shot.height - 1)
                                right = right.coerceIn(left + 1, shot.width)
                                bottom = bottom.coerceIn(top + 1, shot.height)
                            }
                            val cropped = cropBitmap(shot, region)
                            if (cropped == null) {
                                shot.recycle()
                                callback(false, null, null, null, null)
                                return
                            }
                            applyMasks(cropped, masks, region.left, region.top)
                            try {
                                recognizer().process(InputImage.fromBitmap(cropped, 0))
                                    .addOnSuccessListener { recognized ->
                                        callback(
                                            true,
                                            recognized,
                                            OcrOfferPolicy.sanitize(recognized.text),
                                            region,
                                            cropped,
                                        )
                                    }
                                    .addOnFailureListener { callback(false, null, null, null, null) }
                                    .addOnCompleteListener {
                                        shot.recycle()
                                        cropped.recycle()
                                    }
                            } catch (error: Exception) {
                                shot.recycle()
                                cropped.recycle()
                                callback(false, null, null, null, null)
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            callback(false, null, null, null, null)
                        }
                    },
                )
            } catch (error: Throwable) {
                callback(false, null, null, null, null)
            }
        }, wait)
    }

    /**
     * Uber screenshot sequencing: records this detection frame (fare, label
     * pixels, measured button) while its bitmap is still alive, and links the
     * previous frame of the same window so dispatch can prove the card has
     * settled without another screenshot (GestureSettlePolicy.canSkipSettle).
     */
    private fun rememberUberFrame(target: GestureTarget, text: String, bitmap: Bitmap, region: Rect): GestureTarget {
        return try {
            val now = SystemClock.elapsedRealtime()
            lastUberFrames.entries.removeIf { now - it.value.frameAt > 5_000L }
            val previous = lastUberFrames[target.windowId]
            val frame = target.copy(
                frameFarePaise = ocrFarePaise(text, RidePlatform.UBER),
                frameAt = now,
                reference = labelLuma(bitmap, region, target.labelBox),
                measured = measureButton(target.labelBox, region, bitmap),
                prior = previous?.let { GestureSettlePolicy.Frame(it.x, it.y, it.label) },
                priorFarePaise = previous?.frameFarePaise,
                priorAt = previous?.frameAt,
            )
            lastUberFrames[target.windowId] = frame.copy(reference = null, prior = null)
            frame
        } catch (error: Exception) {
            Log.w(TIMING_TAG, "uber-frame-remember-failed", error)
            target
        }
    }

    private fun ocrFarePaise(text: String, platform: RidePlatform): Long? {
        val settings = store.loadSettings().forPlatform(platform)
        val label = OcrOfferPolicy.actionLabel(text)
        val details = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.extract(text, OcrOfferPolicy.hasAction(text), label)
        } else null
        return OfferEvaluator.evaluate(
            text = text,
            platform = platform,
            uberDetails = details,
            minimumFarePaise = settings.minimumFarePaise,
            maxPickupDistanceKm = settings.maxPickupDistanceKm,
            ocrSource = true,
        ).reading.farePaise
    }

    private fun settleAndDispatchGesture(
        target: GestureTarget,
        actionLabel: String,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        expectedFarePaise: Long?,
        recheck: Int,
        locatedAt: Long,
        confidence: Double? = null,
        fareReadings: List<Long> = emptyList(),
    ) {
        val crop = target.crop
        if (crop == null) {
            recordDispatchBlocked(recordId, "failed_target_not_revalidated")
            return
        }
        ocrRegion(crop, target.masks) { ok, recognized, text, region, bitmap ->
            val current = if (ok && recognized != null && region != null) {
                findOcrActionTarget(recognized, region.left, region.top, target.windowId, Rect(crop), target.masks)
            } else null
            val currentFare = text?.let { ocrFarePaise(it, platform) }
            val readings = fareReadings + listOfNotNull(currentFare)
            val decision = if (!ok) {
                if (recheck + 1 < GestureSettlePolicy.MAX_RECHECKS) {
                    GestureSettlePolicy.Decision.RECHECK
                } else {
                    GestureSettlePolicy.Decision.CANCEL
                }
            } else {
                GestureSettlePolicy.decide(
                    previous = GestureSettlePolicy.Frame(target.x, target.y, target.label),
                    current = current?.let { GestureSettlePolicy.Frame(it.x, it.y, it.label) },
                    expectedFarePaise = expectedFarePaise,
                    fareReadings = readings,
                    recheck = recheck,
                )
            }
            timingLog("accept-settle offerId=$recordId recheck=$recheck ok=$ok decision=$decision " +
                    "prevX=${target.x} prevY=${target.y} curX=${current?.x} curY=${current?.y} " +
                    "fareMatch=${currentFare != null && currentFare == expectedFarePaise} " +
                    "fareVerdict=${GestureSettlePolicy.fareVerdict(expectedFarePaise, readings)} " +
                    "fareReadings=${readings.size} " +
                    "locatedToNowMs=${SystemClock.elapsedRealtime() - locatedAt}",
            )
            when (decision) {
                GestureSettlePolicy.Decision.DISPATCH -> showTargetThenTap(
                    target = current!!,
                    region = region,
                    bitmap = bitmap,
                    shotWallMs = lastScreenshotWallMs,
                    confidence = confidence,
                    actionLabel = actionLabel,
                    recordId = recordId,
                    platform = platform,
                    timing = timing,
                    // Fix 2: label pixels of the settle frame, compared again
                    // in a fresh screenshot immediately before the tap.
                    reference = labelLuma(bitmap, region, current.labelBox),
                )
                GestureSettlePolicy.Decision.RECHECK -> settleAndDispatchGesture(
                    target = current ?: target,
                    actionLabel = actionLabel,
                    recordId = recordId,
                    platform = platform,
                    timing = timing,
                    expectedFarePaise = expectedFarePaise,
                    recheck = recheck + 1,
                    locatedAt = locatedAt,
                    confidence = confidence,
                    fareReadings = readings,
                )
                GestureSettlePolicy.Decision.CANCEL ->
                    recordDispatchBlocked(recordId, "failed_offer_not_stable_or_gone")
            }
        }
    }

    /**
     * Measures the real accept button around the OCR label (pixels of the
     * frame [bitmap] covering [region]). Falls back to the label box.
     * Returns null when no box is known.
     */
    private fun measureButton(
        labelBox: Rect?,
        region: Rect?,
        bitmap: Bitmap?,
    ): Pair<MatchButtonBounds.Box, String>? {
        val label = labelBox ?: return null
        var source = "label"
        var button = MatchButtonBounds.Box(label.left, label.top, label.right, label.bottom)
        if (region != null && bitmap != null && !bitmap.isRecycled) {
            val local = MatchButtonBounds.Box(
                label.left - region.left,
                label.top - region.top,
                label.right - region.left,
                label.bottom - region.top,
            )
            MatchButtonBounds.detect(bitmap.width, bitmap.height, local) { x, y ->
                lumaOf(bitmap.getPixel(x, y))
            }?.let {
                button = MatchButtonBounds.Box(
                    it.left + region.left,
                    it.top + region.top,
                    it.right + region.left,
                    it.bottom + region.top,
                )
                source = "button"
            }
        }
        return button to source
    }

    private fun lumaOf(c: Int): Int =
        (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    /** Luma of [labelBox] (screen coords) inside the frame [bitmap] covering [region]. */
    private fun labelLuma(bitmap: Bitmap?, region: Rect?, labelBox: Rect?): IntArray? {
        if (bitmap == null || bitmap.isRecycled || region == null || labelBox == null) return null
        return lumaRect(bitmap, labelBox.left - region.left, labelBox.top - region.top, labelBox.width(), labelBox.height())
    }

    private fun lumaRect(bitmap: Bitmap, left: Int, top: Int, width: Int, height: Int): IntArray? {
        if (width <= 0 || height <= 0 || left < 0 || top < 0 ||
            left + width > bitmap.width || top + height > bitmap.height
        ) {
            return null
        }
        return try {
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, left, top, width, height)
            IntArray(pixels.size) { lumaOf(pixels[it]) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fix 2: one raw screenshot (no OCR) of [labelBox] taken as late as the
     * screenshot rate limit allows. [callback] runs on the main thread with
     * the label luma and the capture time (SystemClock.uptimeMillis base).
     */
    private fun captureLabelLuma(
        labelBox: Rect,
        callback: (luma: IntArray?, capturedAtUptime: Long?) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            callback(null, null)
            return
        }
        val wait = (lastScreenshotAt + SCREENSHOT_MIN_INTERVAL_MS - SystemClock.elapsedRealtime())
            .coerceAtLeast(0L)
        handler.postDelayed({
            if (securePackage != null || store.isSecureAppActive()) {
                callback(null, null)
                return@postDelayed
            }
            lastScreenshotAt = SystemClock.elapsedRealtime()
            lastScreenshotWallMs = System.currentTimeMillis()
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            // Capture time of the pixels themselves, in uptime ms.
                            val capturedAt = DispatchFreshnessPolicy.captureUptimeMs(
                                result.timestamp,
                                SystemClock.uptimeMillis(),
                            )
                            val shot = copyScreenshot(result)
                            if (shot == null) {
                                callback(null, null)
                                return
                            }
                            val luma = lumaRect(shot, labelBox.left, labelBox.top, labelBox.width(), labelBox.height())
                            shot.recycle()
                            callback(luma, capturedAt)
                        }

                        override fun onFailure(errorCode: Int) {
                            callback(null, null)
                        }
                    },
                )
            } catch (_: Throwable) {
                callback(null, null)
            }
        }, wait)
    }

    /**
     * Measures the real accept button in the settle frame (logged, nothing is
     * drawn since 2026-12-24), re-confirms the label in a fresh screenshot
     * (fix 2), then taps. The tap point is unchanged (label centre).
     */
    private fun showTargetThenTap(
        target: GestureTarget,
        region: Rect?,
        bitmap: Bitmap?,
        shotWallMs: Long,
        confidence: Double?,
        actionLabel: String,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        reference: IntArray?,
        premeasured: Pair<MatchButtonBounds.Box, String>? = null,
    ) {
        if (TapOverlayPolicy.hidePanelBeforeTap(platform)) {
            // U8: no untrusted ShyBlack overlay over the card while tapping.
            FloatingControlPanel.hideActiveForTap(PANEL_HIDE_FOR_TAP_MS)
        }
        val label = target.labelBox
        val measured = premeasured ?: measureButton(label, region, bitmap)
        if (measured == null || label == null) {
            recordDispatchBlocked(recordId, "failed_target_bounds_unknown")
            return
        }
        val (box, source) = measured
        val conf = confidence?.let { if (it <= 1.0) "${(it * 100).toInt()}%" else "${it.toInt()}%" } ?: "?"
        val info = "SHYBLACK TAP ATTEMPT #1  ${platform.displayName}  offer ${recordId.take(8)}  conf $conf\n" +
            "target (${target.x},${target.y})  $source ${box.width}x${box.height} " +
            "[${box.left},${box.top},${box.right},${box.bottom}]\n" +
            "screenshot ${clock(shotWallMs)}"
        indicatorDetails[recordId] = "attempt=1 tapX=${target.x} tapY=${target.y} boundsSource=$source " +
            "left=${box.left} top=${box.top} right=${box.right} bottom=${box.bottom} " +
            "w=${box.width} h=${box.height} labelW=${label.width()} labelH=${label.height()} " +
            "screenshotWall=$shotWallMs conf=$conf"
        // The label is re-captured below with this indicator on screen; keep it clear.
        val labelClear = MatchButtonBounds.Box(label.left, label.top, label.right, label.bottom)
        // Owner request 2026-12-24: nothing is drawn (no green box, no strip);
        // show() only marks the acting state and returns at once.
        targetIndicator.show(recordId, box, target.x, target.y, info, keepClear = labelClear) { _ ->
            indicatorDetails[recordId] = "${indicatorDetails[recordId]} indicator=none"
            confirmLabelThenTap(target, actionLabel, recordId, platform, timing, label, reference, attempt = 1)
        }
    }

    /**
     * U7 (REAL DEVICE 11:03:38, Uber ₹130.38: failed_confirmation_stale:ageMs=135).
     * The window-ownership checks (getWindows + roots, the slow part) now run
     * *before* the confirming screenshot, so only the label comparison and the
     * cheap last gates sit between that capture and the tap; the 100 ms limit
     * is unchanged. If the confirmation still goes stale, nothing was tapped,
     * so one fresh re-confirmation (every check again) is allowed.
     */
    private fun confirmLabelThenTap(
        target: GestureTarget,
        actionLabel: String,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        label: Rect,
        reference: IntArray?,
        attempt: Int,
    ) {
        val precheck = gestureWindowPrecheck(target, platform)
        if (precheck != null) {
            if (precheck == "failed_stale_offer_window") logCoveringWindow(recordId, target)
            retryOrBlock(recordId, precheck)
            return
        }
        captureLabelLuma(label) { current, capturedAt ->
            val callbackAgeMs = capturedAt?.let { SystemClock.uptimeMillis() - it } ?: -1L
            when {
                current == null || capturedAt == null ->
                    retryOrBlock(recordId, DispatchFreshnessPolicy.CAPTURE_REASON)
                !DispatchFreshnessPolicy.regionMatches(reference, current) ->
                    recordDispatchBlocked(recordId, DispatchFreshnessPolicy.CHANGED_REASON)
                else -> executeAcceptGestureOnMain(
                    target,
                    actionLabel,
                    recordId,
                    platform,
                    timing,
                    confirmedAtUptime = capturedAt,
                    windowsPrechecked = true,
                    staleDetail = "attempt=$attempt callbackAgeMs=$callbackAgeMs",
                    onStale = if (attempt < MAX_CONFIRMATION_ATTEMPTS) {
                        {
                            timingLog("accept-reconfirm offerId=$recordId attempt=${attempt + 1} callbackAgeMs=$callbackAgeMs",
                            )
                            confirmLabelThenTap(
                                target, actionLabel, recordId, platform, timing, label, reference, attempt + 1,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }

    /** PT1 (diagnostics): which app's window was over the button. Package and ids only. */
    private fun logCoveringWindow(recordId: String, target: GestureTarget) {
        val top = currentDispatchWindows().filter { it.contains(target.x, target.y) }.maxByOrNull { it.layer }
        timingLog("accept-covered offerId=$recordId by=${top?.packageName ?: "none"} " +
            "window=${top?.windowId ?: -1} layer=${top?.layer ?: -1} offerWindow=${target.windowId}")
    }

    /** Slow dispatch-ownership checks, run before the confirming capture (U7). */
    private fun gestureWindowPrecheck(target: GestureTarget, platform: RidePlatform): String? {
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) return ComplianceGate.BLOCKED_REASON
        val settings = store.loadSettings()
        if (!isDispatchAuthorized(settings, platform)) return "failed_dispatch_not_authorized"
        foregroundBlock(null, activeWindowPackage(), platform, target.windowId, target.x, target.y)?.let { return it }
        if (!DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = currentDispatchWindows(),
                platform = platform,
                targetWindowId = target.windowId,
                x = target.x,
                y = target.y,
            )
        ) {
            return "failed_stale_offer_window"
        }
        return null
    }

    /**
     * Fix 4: locates the real accept control for the driver (MANUAL platform
     * or auto-accept off) and logs it. Nothing is tapped, and since the owner
     * request of 2026-12-24 nothing is drawn either (no green highlight).
     */
    private fun requestDriverHighlight(
        recordId: String,
        platform: RidePlatform,
        nodeBounds: Rect?,
        nodeWindowId: Int,
        gestureTarget: GestureTarget?,
        actionLabel: String?,
        fareLabel: String,
        pickupKm: Double?,
    ) {
        val label = normalizeActionLabel(actionLabel ?: gestureTarget?.label)
        val why = if (PlatformInteractionPolicy.autoSupported(platform)) {
            "auto-accept off"
        } else {
            "${platform.displayName}: manual only"
        }
        val header = "SHYBLACK \u2713 ${platform.displayName}  $fareLabel  pickup " +
            "${pickupKm?.let { PickupDistancePolicy.formatKm(it) } ?: "?"} km\n" +
            "TAP $label YOURSELF  ($why)"
        handler.post {
            when {
                nodeBounds != null -> showDriverTarget(
                    recordId = recordId,
                    platform = platform,
                    box = MatchButtonBounds.Box(nodeBounds.left, nodeBounds.top, nodeBounds.right, nodeBounds.bottom),
                    source = "node",
                    x = nodeBounds.centerX(),
                    y = nodeBounds.centerY(),
                    windowId = nodeWindowId,
                    header = header,
                )
                gestureTarget?.crop != null -> {
                    val crop = gestureTarget.crop
                    ocrRegion(crop, gestureTarget.masks) { ok, recognized, _, region, bitmap ->
                        val current = if (ok && recognized != null && region != null) {
                            findOcrActionTarget(
                                recognized, region.left, region.top,
                                gestureTarget.windowId, Rect(crop), gestureTarget.masks,
                            )
                        } else null
                        val measured = current?.let { measureButton(it.labelBox, region, bitmap) }
                        if (current == null || measured == null) {
                            timingLog("manual-target offerId=$recordId platform=${platform.wireName} " +
                                    "outcome=target_not_found ok=$ok",
                            )
                        } else {
                            showDriverTarget(
                                recordId = recordId,
                                platform = platform,
                                box = measured.first,
                                source = measured.second,
                                x = current.x,
                                y = current.y,
                                windowId = current.windowId,
                                header = header,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Main thread. */
    private fun showDriverTarget(
        recordId: String,
        platform: RidePlatform,
        box: MatchButtonBounds.Box,
        source: String,
        x: Int,
        y: Int,
        windowId: Int,
        header: String,
    ) {
        if (store.isSecureAppActive() || !store.isMonitoringActive()) return
        // Owner request 2026-12-24: no green highlight is drawn any more; the
        // target is only logged.
        timingLog("manual-target offerId=$recordId platform=${platform.wireName} boundsSource=$source " +
                "left=${box.left} top=${box.top} right=${box.right} bottom=${box.bottom} " +
                "w=${box.width} h=${box.height} x=$x y=$y window=$windowId indicator=none",
        )
    }

    private val indicatorDetails = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun clock(wallMs: Long): String =
        if (wallMs <= 0L) {
            "?"
        } else {
            java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date(wallMs))
        }

    /** Main thread. Logs the full target record and updates the on-screen strip. */
    private fun reportTargetOutcome(recordId: String, outcome: String, dispatchWallMs: Long?) {
        val details = indicatorDetails.remove(recordId) ?: return
        timingLog("accept-target offerId=$recordId $details dispatchWall=${dispatchWallMs ?: -1} outcome=$outcome",
        )
        if (targetIndicator.isShowingFor(recordId)) {
            val line = if (dispatchWallMs != null) {
                "tap ${clock(dispatchWallMs)}  $outcome"
            } else {
                "NOT TAPPED: $outcome"
            }
            targetIndicator.update(recordId, line)
        }
    }

    private data class GestureTarget(
        val x: Int,
        val y: Int,
        val label: String,
        val windowId: Int,
        /** Screen region that was OCR'd; re-captured to revalidate before the tap. */
        val crop: Rect? = null,
        val masks: List<Rect> = emptyList(),
        /** OCR bounding box of the label line, screen coordinates. */
        val labelBox: Rect? = null,
        // Uber screenshot sequencing (2026-12-18): this detection frame's own
        // fare, time, label pixels and measured button, and the previous
        // detection frame of the same window (if any).
        val frameFarePaise: Long? = null,
        val frameAt: Long = 0L,
        val reference: IntArray? = null,
        val measured: Pair<MatchButtonBounds.Box, String>? = null,
        val prior: GestureSettlePolicy.Frame? = null,
        val priorFarePaise: Long? = null,
        val priorAt: Long? = null,
    )

    private data class WindowSnapshot(
        val text: String,
        val packageName: String?,
        val platform: RidePlatform?,
        val confirmAvailable: Boolean,
        val actionLabel: String?,
        val actionNode: AccessibilityNodeInfo?,
        val bounds: Rect?,
        val windowId: Int,
        val windowType: Int,
    )

    private data class RootEntry(
        val root: AccessibilityNodeInfo,
        val bounds: Rect?,
        val windowId: Int,
        val windowType: Int,
    )

    private data class WindowMeta(
        val windowId: Int,
        val windowType: Int,
        val packageName: String?,
        val bounds: Rect?,
        val rootAvailable: Boolean,
        val isSelf: Boolean,
        val platform: RidePlatform?,
        var skipReason: String,
        var textLength: Int = -1,
    )

    private data class WindowInspection(
        val roots: List<WindowSnapshot>,
        val ocrCandidates: List<WindowCandidate>,
        val windows: List<WindowMeta>,
        val failureReason: String?,
    )

    /**
     * SP1 (2026-12-15, diagnostics only): where one window inspection spends
     * its time. Main thread only. Numbers only, never screen text.
     */
    private class InspectionStages {
        var windowsMs = 0L
        var windowCount = 0
        var rootFetchMs = 0L
        var rootCount = 0
        var activeRootMs = 0L
        var traverseMs = 0L
        var rideRoots = 0

        fun describe(): String =
            "windowsMs=$windowsMs windows=$windowCount rootFetchMs=$rootFetchMs roots=$rootCount " +
                "activeRootMs=$activeRootMs traverseMs=$traverseMs rideRoots=$rideRoots"
    }

    private var lastInspectionStages = InspectionStages()

    /** SP1: at most one capture-stages line per window per 500 ms (logcat only, no disk). */
    private class StageLogLimiter(private val intervalMs: Long = 500L) {
        private val last = HashMap<Int, Long>()
        fun allow(windowId: Int, now: Long): Boolean {
            val prev = last[windowId]
            if (prev != null && now - prev < intervalMs) return false
            if (last.size > 16) last.clear()
            last[windowId] = now
            return true
        }
    }

    private val captureStagesLimiter = StageLogLimiter()

    private fun inspectRelevantWindows(): WindowInspection {
        val stages = InspectionStages().also { lastInspectionStages = it }
        val snapshots = mutableListOf<WindowSnapshot>()
        val candidates = mutableListOf<WindowCandidate>()
        val metadata = mutableListOf<WindowMeta>()
        val rootEntries = mutableListOf<RootEntry>()
        val seenBounds = mutableSetOf<String>()
        val settings = store.loadSettings()
        var failureReason: String? = null
        val inspectNow = SystemClock.elapsedRealtime()
        val visibleWindowIds = mutableSetOf<Int>()

        try {
            val windowsStart = SystemClock.elapsedRealtime()
            val windows = getWindows()
            stages.windowsMs = SystemClock.elapsedRealtime() - windowsStart
            stages.windowCount = windows?.size ?: 0
            if (!windows.isNullOrEmpty()) {
                for (window in windows) {
                    visibleWindowIds.add(window.id)
                    try {
                        val bounds = try {
                            Rect().also { window.getBoundsInScreen(it) }
                        } catch (_: Exception) {
                            null
                        }
                        val rootStart = SystemClock.elapsedRealtime()
                        val root = try {
                            window.root
                        } catch (error: Exception) {
                            failureReason = "Window root unavailable: ${error.message}"
                            null
                        }
                        stages.rootFetchMs += SystemClock.elapsedRealtime() - rootStart
                        if (root != null) stages.rootCount++
                        // H1: the root's package wins. When the root is null
                        // the package comes from the system-populated
                        // AccessibilityEvent.packageName recorded for this
                        // window id, so root-less overlays are not lost.
                        val packageName = WindowPackageRegistry.resolve(
                            root?.packageName?.toString(),
                            if (root == null) windowPackages.packageFor(window.id, inspectNow) else null,
                        )
                        // Platform identity is derived only from the verified
                        // package name. Window titles are user/app-controlled
                        // and must never be trusted to attribute a platform.
                        val platform = RidePlatform.fromPackage(packageName)
                        if (platform != null) windowFirstSeen.note(window.id, inspectNow)
                        val self = isSelfPackage(packageName) ||
                            isSelfWindowTitle(window.title)
                        val skipReason = when {
                            self -> "self"
                            root == null -> "null-root"
                            packageName != null &&
                                SecureAppPolicy.isTransient(packageName) -> "transient"
                            platform == null -> "non-ride"
                            platform !in settings.platforms -> "platform-disabled"
                            bounds == null -> "no-bounds"
                            else -> "root"
                        }
                        metadata.add(
                            WindowMeta(
                                windowId = window.id,
                                windowType = window.type,
                                packageName = packageName,
                                bounds = bounds,
                                rootAvailable = root != null,
                                isSelf = self,
                                platform = platform,
                                skipReason = skipReason,
                            ),
                        )
                        val indicatorBox = self && bounds != null &&
                            TargetIndicatorGeometry.isIndicatorWindow(
                                bounds.left, bounds.top, bounds.right, bounds.bottom,
                                targetIndicator.boxWindowBounds,
                            )
                        if (self && bounds != null && !indicatorBox) {
                            candidates.add(
                                WindowCandidate(
                                    windowId = window.id,
                                    windowType = window.type,
                                    packageName = packageName,
                                    platform = null,
                                    bounds = bounds.toWindowRect(),
                                    rootAvailable = root != null,
                                    textLength = -1,
                                    isSelf = true,
                                ),
                            )
                        }
                        // Overlay offer windows frequently expose no
                        // accessibility root. Keep the window metadata so the
                        // screenshot/OCR fallback can still inspect it even when
                        // the launcher or another app owns the foreground.
                        if (!self &&
                            root == null &&
                            platform != null &&
                            platform in settings.platforms &&
                            bounds != null &&
                            isOcrAreaEligible(bounds)
                        ) {
                            candidates.add(
                                WindowCandidate(
                                    windowId = window.id,
                                    windowType = window.type,
                                    packageName = packageName,
                                    platform = platform,
                                    bounds = bounds.toWindowRect(),
                                    rootAvailable = false,
                                    textLength = -1,
                                    isSelf = false,
                                ),
                            )
                        }
                        if (root != null) {
                            rootEntries.add(
                                RootEntry(root, bounds, window.id, window.type),
                            )
                        }
                    } catch (error: Exception) {
                        failureReason = "Window metadata failed: ${error.message}"
                    } finally {
                        window.recycle()
                    }
                }
            }
        } catch (error: Exception) {
            failureReason = "Window enumeration failed: ${error.message}"
        }
        if (visibleWindowIds.isNotEmpty()) windowPackages.retainOnly(visibleWindowIds)

        // U5: root-less, package-less overlay that may be Uber's offer card.
        val uberOnScreen = metadata.any { it.platform == RidePlatform.UBER }
        // ShyBlack's own floating panel is root-less here too; never a candidate.
        val ownPanel = FloatingControlPanel.activeScreenRect()
        val sinceUberEvent = lastUberEventElapsed.takeIf { it > 0L }?.let { inspectNow - it }
        for (meta in metadata) {
            val provisional = UnattributedOverlayPolicy.provisionalPlatform(
                windowType = meta.windowType,
                rootAvailable = meta.rootAvailable,
                packageName = meta.packageName,
                isSelf = meta.isSelf,
                bounds = meta.bounds?.toWindowRect(),
                enabledPlatforms = settings.platforms,
                uberWindowOnScreen = uberOnScreen,
                sinceUberEventMs = sinceUberEvent,
            ) ?: continue
            val bounds = meta.bounds ?: continue
            if (ownPanel != null && Rect.intersects(ownPanel, bounds) &&
                bounds.width() <= ownPanel.width() + 4 && bounds.height() <= ownPanel.height() + 4
            ) {
                meta.skipReason = "own-panel"
                continue
            }
            meta.skipReason = "provisional-${provisional.wireName}"
            candidates.add(
                WindowCandidate(
                    windowId = meta.windowId,
                    windowType = meta.windowType,
                    packageName = UnattributedOverlayPolicy.UBER_PACKAGE,
                    platform = provisional,
                    bounds = bounds.toWindowRect(),
                    rootAvailable = false,
                    textLength = -1,
                    isSelf = false,
                ),
            )
        }

        val activeRootStart = SystemClock.elapsedRealtime()
        val activeRoot = try {
            rootInActiveWindow
        } catch (error: Exception) {
            failureReason = "Active window unavailable: ${error.message}"
            null
        }
        stages.activeRootMs = SystemClock.elapsedRealtime() - activeRootStart
        // The active window is normally already in getWindows(); traversing
        // it twice doubles the work, so it is added only when missing.
        if (activeRoot != null) {
            if (rootEntries.none { it.windowId == activeRoot.windowId }) {
                // The active window appeared after getWindows() was read (a
                // window-change race). It used to be added with null bounds, so
                // on a periodic tick it could only pass inspection through a
                // separately re-read active package and was otherwise skipped
                // (device: 2 Rapido windows, 108/512 chars, bounds=null). Its
                // root node's own screen bounds are used instead.
                val rootBounds = try {
                    Rect().also { activeRoot.getBoundsInScreen(it) }
                        .takeIf { it.width() > 0 && it.height() > 0 }
                } catch (_: Exception) {
                    null
                }
                rootEntries.add(RootEntry(activeRoot, rootBounds, activeRoot.windowId, 0))
            } else {
                activeRoot.recycle()
            }
        }

        val seenRoots = mutableSetOf<Int>()
        for (entry in rootEntries) {
            val root = entry.root
            val identity = System.identityHashCode(root)
            if (!seenRoots.add(identity)) {
                root.recycle()
                continue
            }
            var treeTextLength = -1
            try {
                val packageName = root.packageName?.toString()
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.isNotEmpty() }
                // Only ride-hailing apps are inspected. This is the fix for the
                // self-detection that fabricated offers at the minimum fare.
                val platform = RidePlatform.fromPackage(packageName)
                if (platform == null ||
                    isSelfPackage(packageName) ||
                    platform !in settings.platforms
                ) {
                    continue
                }
                // Capture-only platform (Porter): dump the node tree for
                // capture, never evaluate, tap, reject or multi-click it.
                if (OfferAdapters.isCaptureOnly(platform)) {
                    captureDump(root, platform, entry.windowId)
                    continue
                }
                val builder = StringBuilder()
                var confirmAvailable = false
                val actionCandidates =
                    mutableListOf<ActionTargetSelector.Candidate<AccessibilityNodeInfo>>()
                val textPieces = if (platform == RidePlatform.RAPIDO) {
                    mutableListOf<RapidoMultiCardPolicy.TextPiece>()
                } else {
                    null
                }
                val traverseStart = SystemClock.elapsedRealtime()
                stages.rideRoots++
                collectText(
                    root,
                    builder,
                    0,
                    onTextPiece = textPieces?.let { list -> { piece -> list.add(piece) } },
                    adapter = OfferAdapters.forPlatform(platform),
                    onConfirmNode = { confirmAvailable = true },
                    onActionNode = { label, node ->
                        // The traversal root is recycled before evaluation is
                        // dispatched to the worker; retain independent copies.
                        val bounds = Rect().also { node.getBoundsInScreen(it) }
                        actionCandidates.add(
                            ActionTargetSelector.Candidate(
                                label = label,
                                boundsKey = "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}",
                                handle = AccessibilityNodeInfo.obtain(node),
                            ),
                        )
                    },
                )
                stages.traverseMs += SystemClock.elapsedRealtime() - traverseStart
                // M3: exactly one distinct accept control, or none. Several
                // candidates are ambiguous; the last match is never used.
                var actionLabel: String? = null
                var actionNode: AccessibilityNodeInfo? = null
                var selection = ActionTargetSelector.select(actionCandidates)
                // Only windows with at least one Accept candidate: idle bubbles
                // and non-offer screens are traversed several times a second.
                if (platform == RidePlatform.RAPIDO && actionCandidates.isNotEmpty()) {
                    logRapidoTarget(selection, actionCandidates, entry.windowId)
                }
                // Rapido multi-order: several Accept buttons. Judge each card on
                // its own and keep only the chosen card's text and button.
                var cardText: String? = null
                if (platform == RidePlatform.RAPIDO && selection is ActionTargetSelector.Result.Ambiguous && textPieces != null) {
                    val picked = pickRapidoCard(actionCandidates, textPieces, settings, entry.windowId)
                    if (picked != null) {
                        cardText = picked.second
                        selection = ActionTargetSelector.Result.Selected(picked.first)
                    }
                }
                when (val selected = selection) {
                    is ActionTargetSelector.Result.Selected -> {
                        actionLabel = selected.candidate.label
                        actionNode = selected.candidate.handle
                        actionCandidates.filter { it.handle !== actionNode }
                            .forEach { it.handle.recycle() }
                    }
                    else -> actionCandidates.forEach { it.handle.recycle() }
                }
                val text = TextNormalizer.normalize(cardText ?: builder.toString())
                treeTextLength = text.length
                val meta = metadata.firstOrNull {
                    it.windowId == entry.windowId
                }
                meta?.textLength = treeTextLength
                if (meta != null && meta.skipReason == "root") {
                    meta.skipReason = if (treeTextLength < MIN_TEXT_LENGTH) {
                        "short-text"
                    } else {
                        "root"
                    }
                }
                snapshots.add(
                    WindowSnapshot(
                        text = text,
                        packageName = packageName,
                        platform = platform,
                        confirmAvailable = confirmAvailable,
                        actionLabel = actionLabel,
                        actionNode = actionNode,
                        bounds = entry.bounds,
                        windowId = entry.windowId,
                        windowType = entry.windowType,
                    ),
                )
                if (entry.bounds != null && isOcrAreaEligible(entry.bounds)) {
                    val key = "${entry.bounds.left},${entry.bounds.top}," +
                        "${entry.bounds.right},${entry.bounds.bottom}"
                    if (seenBounds.add(key)) {
                        candidates.add(
                            WindowCandidate(
                                windowId = entry.windowId,
                                windowType = entry.windowType,
                                packageName = packageName,
                                platform = platform,
                                bounds = entry.bounds.toWindowRect(),
                                rootAvailable = true,
                                textLength = treeTextLength,
                                isSelf = false,
                            ),
                        )
                    }
                }
            } catch (error: Exception) {
                failureReason = "Node traversal failed: ${error.message}"
                metadata.firstOrNull { it.windowId == entry.windowId }
                    ?.textLength = treeTextLength
            } finally {
                root.recycle()
            }
        }

        logWindowDiagnostics(metadata, candidates, failureReason)
        return WindowInspection(
            roots = snapshots,
            ocrCandidates = candidates,
            windows = metadata,
            failureReason = if (snapshots.isEmpty() && candidates.isEmpty()) {
                failureReason ?: "No window content"
            } else {
                null
            },
        )
    }

    private fun area(bounds: Rect?): Int {
        if (bounds == null) return 0
        return (bounds.width().coerceAtLeast(0) * bounds.height().coerceAtLeast(0))
    }

    private fun isOcrAreaEligible(bounds: Rect?): Boolean {
        if (bounds == null) return false
        return bounds.width() >= OCR_MIN_WIDTH_PX &&
            bounds.height() >= OCR_MIN_HEIGHT_PX
    }

    private fun logWindowDiagnostics(
        metadata: List<WindowMeta>,
        candidates: List<WindowCandidate>,
        failureReason: String?,
    ) {
        // Release-visible, change-triggered: every large window that is a ride
        // window or has no readable root (a possible root-less offer overlay).
        // Ids, types, bounds, flags and lengths only; never any text.
        val large = metadata.filter { meta ->
            val b = meta.bounds
            !meta.isSelf && b != null && b.width() >= OCR_MIN_WIDTH_PX && b.height() >= OCR_MIN_HEIGHT_PX &&
                (meta.platform != null || !meta.rootAvailable)
        }
        val largeSignature = large.joinToString(";") {
            "${it.windowId}|${it.windowType}|${it.packageName}|${it.bounds}|${it.rootAvailable}|${it.skipReason}"
        }
        if (largeSignature != lastLargeWindowSignature) {
            lastLargeWindowSignature = largeSignature
            val candidateIds = candidates.filter { !it.isSelf }.map { it.windowId }
            large.forEach { meta ->
                // PT1: journaled so a late first read can be explained afterwards.
                diagJournalLog(
                    "win-large id=${meta.windowId} type=${meta.windowType} pkg=${meta.packageName} " +
                        "bounds=${meta.bounds} root=${meta.rootAvailable} len=${meta.textLength} " +
                        "platform=${meta.platform?.wireName} skip=${meta.skipReason} " +
                        "ocrCandidate=${meta.windowId in candidateIds} uberEventAgoMs=${lastUberEventElapsed.takeIf { it > 0L }?.let { SystemClock.elapsedRealtime() - it } ?: -1}",
                )
            }
            if (large.isEmpty()) Log.i(DIAG_TAG, "win-large none")
        }
        val uber = metadata.asSequence()
            .filter { it.platform == RidePlatform.UBER && it.bounds != null }
            .maxByOrNull { area(it.bounds) }
        if (uber != null) {
            val bounds = uber.bounds!!
            val signature = "${uber.windowId}|${uber.windowType}|" +
                "${uber.packageName}|${bounds.left},${bounds.top}," +
                "${bounds.right},${bounds.bottom}|${uber.rootAvailable}|" +
                "${uber.textLength}"
            if (signature != lastUberWindowSignature) {
                lastUberWindowSignature = signature
                store.recordUberWindowSeen(
                    windowId = uber.windowId,
                    windowType = uber.windowType,
                    packageName = uber.packageName,
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                    rootAvailable = uber.rootAvailable,
                    textLength = uber.textLength,
                )
            }
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastWindowLogAt < WINDOW_LOG_INTERVAL_MS) return
        lastWindowLogAt = now
        Log.d(
            DIAG_TAG,
            "win-summary windows=${metadata.size} " +
                "roots=${metadata.count { it.rootAvailable }} " +
                "ride=${metadata.count { it.platform != null }} " +
                "ocrCandidates=${candidates.size} " +
                "self=${metadata.count { it.isSelf }} " +
                "failure=${failureReason ?: "none"}",
        )
        metadata.forEachIndexed { index, window ->
            if (!window.isSelf &&
                window.platform == null &&
                window.rootAvailable
            ) {
                return@forEachIndexed
            }
            Log.d(
                DIAG_TAG,
                "win#$index id=${window.windowId} type=${window.windowType} " +
                    "pkg=${window.packageName} bounds=${window.bounds} " +
                    "root=${window.rootAvailable} len=${window.textLength} " +
                    "platform=${window.platform?.wireName} " +
                    "skip=${window.skipReason}",
            )
        }
        candidates.forEachIndexed { index, candidate ->
            Log.d(
                DIAG_TAG,
                "ocr-target#$index id=${candidate.windowId} " +
                    "type=${candidate.windowType} " +
                    "pkg=${candidate.packageName} " +
                    "platform=${candidate.platform?.wireName} " +
                    "bounds=${candidate.bounds} " +
                    "root=${candidate.rootAvailable} " +
                    "textLen=${candidate.textLength} self=${candidate.isSelf}",
            )
        }
    }

    private fun isSelfWindowTitle(title: CharSequence?): Boolean {
        val lower = title?.toString()?.trim()?.lowercase().orEmpty()
        return lower.contains("shyblack")
    }

    private fun isSelfPackage(packageName: String?): Boolean {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        return normalized == applicationContext.packageName.lowercase() ||
            normalized.startsWith("com.shyblack.")
    }

    private fun hasConfirmNodeText(text: String): Boolean =
        ActionLabelPolicy.hasAction(text)

    private fun isDispatchAuthorized(settings: MonitoringSettings, platform: RidePlatform): Boolean =
        actionProviderAllows(platform) && DispatchAuthorizationPolicy.isAuthorized(
            monitoringActive = store.isMonitoringActive(),
            secureAppActive = store.isSecureAppActive(),
            upiProtectionActive = store.isManualUpiProtectionActive(),
            testMode = settings.autoAcceptTestMode,
            testRealActionsAllowed = settings.realPlatformActionsAllowed,
            productionEnabled = PlatformInteractionPolicy.productionEnabledFor(
                platform,
                settings.automaticAcceptanceEnabled,
            ),
            // Re-verified now (signature, uid, session, boot, 1-minute age):
            // a cached "true" can never outlive logout, expiry or revocation.
            entitlementValid = entitlementValidForTap(),
        )

    /** Journals why a tap had no valid subscription proof (e.g. EXPIRED after a network change). */
    private fun entitlementValidForTap(): Boolean {
        val result = EntitlementGate.evaluate(this)
        val valid = result == com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementPolicy.Result.VALID
        if (!valid) diagJournalLog("accept-entitlement result=$result")
        return valid
    }

    /**
     * Multi-platform engine (2026-12-19): the driver's action-provider choice.
     * This can only BLOCK a dispatch, never authorize one. AUTOMATIC (default)
     * and ACCESSIBILITY pass; MANUAL_ONLY and privileged input block. Which
     * method sends the tap is [fastTapMethod].
     */
    private fun actionProviderAllows(platform: RidePlatform): Boolean {
        val preference = store.actionProviderPreference()
        val capabilities = com.shyblack.shyblack_smart_ride_accepter.action.ActionCapabilityProbe
            .capabilities(this, { true })
        val selection = com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderSelector.select(
            preference = preference,
            capabilities = capabilities,
            platformAutomationAllowed = PlatformInteractionPolicy.autoSupported(platform),
        )
        store.recordActionProviderSelection(selection.provider?.wireName, selection.reason, System.currentTimeMillis())
        if (!selection.usable) {
            Log.i(TAG_PROVIDER, "provider-block platform=${platform.wireName} reason=${selection.reason}")
            return false
        }
        return true
    }

    /**
     * The fast tap method for the next tap; null = accessibility. Uber skips a
     * method whose last taps it ignored (UC1, counted per method).
     */
    private fun fastTapMethod(platform: RidePlatform): ActionProvider? {
        val ready = FastTap.readyMethods()
        if (ready.isEmpty() || store.actionProviderPreference() !=
            com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference.AUTOMATIC
        ) {
            return null
        }
        if (platform != RidePlatform.UBER) return ready.first()
        val version = uberVersionCode()
        return ready.firstOrNull {
            UberInteractionCapabilityPolicy.mayDispatch(store.uberCapabilityState(it.wireName), platform, version)
        }
    }

    private fun tapMethodName(platform: RidePlatform): String =
        (fastTapMethod(platform) ?: ActionProvider.ACCESSIBILITY).wireName

    /** Which method tapped each Uber offer, so its result is counted for that method. */
    private val uberTapMethods = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Fix 1: AudioManager mode needs no permission; null (unreadable) blocks. */
    private fun audioModeOrNull(): Int? = try {
        (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode
    } catch (_: Exception) {
        null
    }

    private fun phoneCallBlocks(): Boolean = CallSafetyPolicy.blocksDispatch(audioModeOrNull())

    /**
     * Automatic acceptance during a call (owner decision 2026-12-22): allowed;
     * every other dispatch check still runs. Logged so a tap sent during a
     * call is visible in diagnostics.
     */
    private fun autoAcceptCallBlocks(recordId: String): Boolean {
        val mode = audioModeOrNull()
        if (CallSafetyPolicy.blocksAutoAccept(mode)) return true
        if (CallSafetyPolicy.callActive(mode)) {
            Log.i(DIAG_TAG, "accept-during-call-allowed offerId=$recordId audioMode=${mode ?: -99}")
        }
        return false
    }

    private fun timelineStart(recordId: String, platform: RidePlatform, timing: AcceptTiming) {
        val now = SystemClock.elapsedRealtime()
        if (stageTimelines.size > 32) {
            stageTimelines.entries.removeIf { now - it.value.detectedAt > 120_000L }
        }
        stageTimelines.putIfAbsent(
            recordId,
            OfferStageTimeline(
                recordId = recordId,
                platform = platform.wireName,
                appearedAt = OfferStageTimeline.appearedAt(timing.eventAt, timing.eventDeliveryMs),
                detectedAt = timing.eventAt,
                ocrAt = if (timing.ocrSource) timing.identifiedAt else null,
                fareReadAt = timing.extractedAt,
                fareValidatedAt = timing.decidedAt,
            ),
        )
    }

    private fun timelineSafety(recordId: String) =
        stageTimelines[recordId]?.markSafety(SystemClock.elapsedRealtime())

    private fun timelineAttempt(recordId: String) =
        stageTimelines[recordId]?.markAttempt(SystemClock.elapsedRealtime())

    private fun timelineResult(recordId: String, outcome: String) {
        val timeline = stageTimelines.remove(recordId) ?: return
        if (timeline.markResult(SystemClock.elapsedRealtime(), outcome)) {
            Log.i(TIMING_TAG, timeline.line())
        }
    }

    /**
     * PT1: a momentary pre-tap block looks again (bounded, every check on a
     * fresh screenshot); any other reason, or no look left, is final.
     */
    private fun retryOrBlock(recordId: String, reason: String) {
        val retry = preTapRetries[recordId]
        if (destroyed || retry == null || !PreTapRetryPolicy.gestureRetries(reason, retry.used)) {
            recordDispatchBlocked(recordId, reason)
            return
        }
        retry.used++
        timingLog("accept-pretap-retry offerId=$recordId reason=$reason look=${retry.used}")
        handler.postDelayed({ if (!destroyed) retry.lookAgain() }, PreTapRetryPolicy.RETRY_DELAY_MS)
    }

    private fun recordDispatchBlocked(recordId: String, reason: String) {
        preTapRetries.remove(recordId)
        timelineResult(recordId, "blocked:$reason")
        store.recordAcceptanceAttempt(
            attemptedAt = System.currentTimeMillis(),
            verification = reason,
        )
        // AR1: a single-flight refusal is a suppressed duplicate ("Action
        // blocked"), not a failed action.
        store.updatePendingAcceptanceState(
            recordId,
            ActionClaimLifecyclePolicy.blockedState(reason),
            StateEventDetail.blocked(reason),
        )
        Log.w(
            TIMING_TAG,
            "accept-dispatch-blocked offerId=$recordId reason=$reason",
        )
        // AR1: this attempt stopped before any tap, so its claim must not
        // block a later, fully re-validated attempt at the same offer.
        if (ActionClaimLifecyclePolicy.releaseAfterBlock(reason)) {
            releaseActionClaim(recordId, "pre_tap_block:$reason")
            // Nothing was tapped: other platforms may be accepted again.
            fareArbiter.release(recordId)
        }
        handler.post { reportTargetOutcome(recordId, reason, null) }
    }

    /** AR1: ends this record's own single-flight claim (see [ActionClaimLifecyclePolicy]). */
    /** UC1: versionCode of the installed Uber driver app; -1 if unknown. */
    private fun uberVersionCode(): Long = RidePlatform.UBER.packageNames.firstNotNullOfOrNull { pkg ->
        runCatching {
            val info = packageManager.getPackageInfo(pkg, 0)
            if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        }.getOrNull()
    } ?: -1L

    private fun uberTapsAllowed(platform: RidePlatform): Boolean =
        platform != RidePlatform.UBER ||
            UberInteractionCapabilityPolicy.mayDispatch(
                store.uberCapabilityState(tapMethodName(platform)), platform, uberVersionCode(),
            )

    private fun releaseActionClaim(recordId: String, why: String) {
        val (key, eventId) = heldActionClaims.remove(recordId) ?: return
        val released = actionGuard.release(key, eventId)
        timingLog("accept-single-flight-released offerId=$recordId key=${key.value} " +
                "actionEventId=$eventId released=$released why=${StateEventDetail.sanitize(why)}",
        )
    }

    /** AR1: records whether this record's tap was delivered (claim stays held). */
    private fun markActionClaim(recordId: String, delivered: Boolean) {
        val (key, eventId) = heldActionClaims[recordId] ?: return
        actionGuard.markDispatched(key, eventId, delivered)
    }

    /**
     * Snapshot of the currently visible windows with their verified package and
     * bounds. Used to prove an OCR gesture target still exists right before the
     * tap, so a coordinate captured from a dismissed offer can never be reused.
     */
    private fun currentDispatchWindows(): List<DispatchWindow> {
        val clickerRings = com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerController.active
            ?.markerBounds.orEmpty()
        return try {
            getWindows().orEmpty().mapNotNull { window ->
                var root: AccessibilityNodeInfo? = null
                try {
                    val bounds = Rect().also { window.getBoundsInScreen(it) }
                    // A multi-clicker green ring (ShyBlack's own non-touchable
                    // overlay) is not a cover over the offer's button.
                    if (window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                        com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerPolicy.isTargetMarker(
                            bounds.left, bounds.top, bounds.right, bounds.bottom, clickerRings,
                        )
                    ) {
                        return@mapNotNull null
                    }
                    root = try {
                        window.root
                    } catch (_: Exception) {
                        null
                    }
                    val packageName = WindowPackageRegistry.resolve(
                        root?.packageName?.toString(),
                        if (root == null) {
                            windowPackages.packageFor(window.id, SystemClock.elapsedRealtime())
                        } else {
                            null
                        },
                    )
                    DispatchWindow(
                        windowId = window.id,
                        packageName = packageName,
                        left = bounds.left,
                        top = bounds.top,
                        right = bounds.right,
                        bottom = bounds.bottom,
                        layer = window.layer,
                    )
                } catch (_: Exception) {
                    null
                } finally {
                    root?.recycle()
                    window.recycle()
                }
            }
        } catch (error: Exception) {
            Log.w(DIAG_TAG, "Dispatch window snapshot failed", error)
            emptyList()
        }
    }

    /**
     * U10: the deepest (smallest-area) clickable, visible, enabled node in
     * window [windowId] whose on-screen bounds contain ([x],[y]) — i.e. the
     * Confirm/Match button under the OCR target, when Uber exposes it as a node.
     * Returns null when the window has no readable node tree (Uber usually
     * hides it), so the caller falls back to the gesture. Main thread only.
     */
    /**
     * Auto reject (owner request 2026-12-16, Premium only): for an offer that
     * clearly fails the driver's filters, tap the ride app's own Reject /
     * Decline / Skip button once. Every rule is in [AutoRejectPolicy]; the
     * gates are checked again right before the tap. Only numbers and enums
     * are logged.
     */
    private fun maybeAutoReject(
        recordId: String,
        platform: RidePlatform,
        windowId: Int,
        acceptBox: AutoRejectPolicy.Box?,
        offerKey: String,
        eligibility: Eligibility,
        farePaise: Long?,
        pickupExceeds: Boolean,
        pickupDistanceKm: Double?,
        offerExpired: Boolean,
        ocrSource: Boolean,
        duplicate: Boolean,
        testMode: Boolean,
    ) {
        if (!autoRejectStore.isEnabled()) return
        val now = SystemClock.elapsedRealtime()
        autoRejected.entries.removeIf { now - it.value > AUTO_REJECT_MEMORY_MS }
        val reason = AutoRejectPolicy.decide(
            AutoRejectPolicy.Inputs(
                enabled = true,
                premium = EntitlementGate.isValid(this),
                complianceAuthorized = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
                monitoringActive = store.isMonitoringActive(),
                secureAppActive = securePackage != null || store.isSecureAppActive(),
                phoneCallBlocks = phoneCallBlocks(),
                testMode = testMode,
                eligibility = eligibility,
                farePaise = farePaise,
                pickupExceeds = pickupExceeds,
                pickupDistanceKm = pickupDistanceKm,
                offerExpired = offerExpired,
                ocrSource = ocrSource,
                duplicate = duplicate,
                alreadyHandled = autoRejected.containsKey(offerKey),
            ),
        )
        if (reason != AutoRejectPolicy.Reason.REJECT) {
            if (reason != AutoRejectPolicy.Reason.ELIGIBLE && reason != AutoRejectPolicy.Reason.DUPLICATE) {
                Log.i(
                    DIAG_TAG,
                    "auto-reject skip offerId=$recordId platform=${platform.wireName} " +
                        "reason=${reason.wireName} eligibility=${eligibility.wireName}",
                )
            }
            return
        }
        autoRejected[offerKey] = now
        handler.post { tryAutoReject(recordId, platform, windowId, acceptBox, attempt = 0) }
    }

    private fun tryAutoReject(
        recordId: String,
        platform: RidePlatform,
        windowId: Int,
        acceptBox: AutoRejectPolicy.Box?,
        attempt: Int,
    ) {
        fun finish(result: String, tapped: Boolean) {
            autoRejectStore.recordAttempt(result, tapped, System.currentTimeMillis())
            Log.i(
                DIAG_TAG,
                "auto-reject offerId=$recordId platform=${platform.wireName} result=$result attempt=$attempt",
            )
        }
        // Same gates again, immediately before the tap.
        if (!autoRejectStore.isEnabled() ||
            !ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED ||
            !EntitlementGate.isValid(this) ||
            !store.isMonitoringActive() ||
            securePackage != null || store.isSecureAppActive() ||
            phoneCallBlocks()
        ) {
            finish("blocked_gate", false)
            return
        }
        if (DispatchAuthorizationPolicy.foregroundConflicts(activeWindowPackage(), platform)) {
            finish("blocked_foreground", false)
            return
        }
        var buttons = findRejectButtons(platform, windowId)
        var strategy = "label"
        if (buttons.isEmpty() && platform == RidePlatform.RAPIDO && acceptBox != null) {
            findIconBesideAccept(platform, windowId, acceptBox)?.let {
                buttons = listOf(it)
                strategy = "icon_beside_accept"
            }
        }
        when {
            buttons.isEmpty() && attempt + 1 < AUTO_REJECT_ATTEMPTS -> {
                // The card may still be drawing its buttons.
                handler.postDelayed(
                    { tryAutoReject(recordId, platform, windowId, acceptBox, attempt + 1) },
                    AUTO_REJECT_RETRY_MS,
                )
            }
            buttons.isEmpty() -> {
                finish("no_button", false)
                logRejectCandidates(platform, windowId)
            }
            buttons.size > 1 -> finish("ambiguous_${buttons.size}", false)
            else -> {
                val clicked = try {
                    buttons.single().performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } catch (_: Exception) {
                    false
                }
                finish(if (clicked) "tapped_$strategy" else "click_refused_$strategy", clicked)
                if (clicked) {
                    // History: this offer was rejected by ShyBlack.
                    store.updatePendingAcceptanceState(
                        recordId,
                        AcceptanceLifecycle.ACTION_EXECUTED.wireName,
                        StateEventDetail(
                            stage = OutcomeStage.DISPATCH,
                            reason = AUTO_REJECTED_REASON,
                            actionMethod = AUTO_REJECT_METHOD,
                        ),
                    )
                }
            }
        }
    }

    private val captureDumps = CaptureDumpPolicy()

    /**
     * Capture-only platform: one node dump per distinct screen (see
     * [CaptureDumpPolicy]) to logcat tag ShyBlackCapture. Read only: no
     * action is ever performed on these nodes.
     */
    private fun captureDump(root: AccessibilityNodeInfo, platform: RidePlatform, windowId: Int) {
        val nodes = ArrayList<NodeSnapshot>()
        val r = Rect()
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(root to 0)
        while (stack.isNotEmpty() && nodes.size < CaptureDumpPolicy.MAX_NODES) {
            val (node, depth) = stack.removeLast()
            if (node.isPassword || depth > MAX_DEPTH) continue
            node.getBoundsInScreen(r)
            nodes += NodeSnapshot(
                className = node.className?.toString(),
                viewId = node.viewIdResourceName,
                text = node.text?.toString(),
                description = node.contentDescription?.toString(),
                left = r.left, top = r.top, right = r.right, bottom = r.bottom,
                clickable = node.isClickable,
                enabled = node.isEnabled,
                visible = node.isVisibleToUser,
                depth = depth,
            )
            for (i in node.childCount - 1 downTo 0) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                stack.addLast(child to depth + 1)
            }
        }
        if (!captureDumps.shouldDump(platform, nodes, SystemClock.elapsedRealtime())) return
        val dumpId = java.lang.Long.toString(System.currentTimeMillis() % 100_000_000L, 36)
        Log.i(CaptureDumpPolicy.TAG, CaptureDumpPolicy.header(dumpId, platform, root.packageName?.toString(), windowId, nodes))
        nodes.forEachIndexed { index, node -> Log.i(CaptureDumpPolicy.TAG, CaptureDumpPolicy.line(dumpId, index, node)) }
        Log.i(CaptureDumpPolicy.TAG, "capture-end dump=$dumpId")
    }

    /** Rapido: the one icon-only control beside the Accept slider ([AutoRejectPolicy.iconBesideAccept]). */
    private fun findIconBesideAccept(
        platform: RidePlatform,
        windowId: Int,
        accept: AutoRejectPolicy.Box,
    ): AccessibilityNodeInfo? {
        val windows = try { getWindows() } catch (_: Exception) { return null } ?: return null
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val boxes = mutableListOf<AutoRejectPolicy.Box>()
        val r = Rect()
        for (window in windows) {
            if (windowId > 0 && window.id != windowId) continue
            val root = try { window.root } catch (_: Exception) { null } ?: continue
            if (RidePlatform.fromPackage(root.packageName?.toString()) != platform) continue
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.addLast(root)
            var scanned = 0
            while (stack.isNotEmpty() && scanned < MAX_NODE_SCAN) {
                val node = stack.removeLast()
                scanned++
                if (node.isClickable && node.isEnabled && node.isVisibleToUser && node.text.isNullOrBlank()) {
                    node.getBoundsInScreen(r)
                    nodes += node
                    boxes += AutoRejectPolicy.Box(r.left, r.top, r.right, r.bottom)
                }
                for (i in 0 until node.childCount) {
                    val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                    stack.addLast(child)
                }
            }
        }
        val index = AutoRejectPolicy.iconBesideAccept(accept, boxes) ?: return null
        return nodes[index]
    }

    /**
     * Diagnostics only (no screen text): the tappable controls of the offer
     * window when no Reject button was recognised, so the real reject control
     * of each ride app can be identified. Logs class, bounds, whether text
     * exists, and a short icon description only when it has no digits.
     */
    private fun logRejectCandidates(platform: RidePlatform, windowId: Int) {
        val windows = try { getWindows() } catch (_: Exception) { return } ?: return
        val r = Rect()
        val items = mutableListOf<String>()
        for (window in windows) {
            if (windowId > 0 && window.id != windowId) continue
            val root = try { window.root } catch (_: Exception) { null } ?: continue
            if (RidePlatform.fromPackage(root.packageName?.toString()) != platform) continue
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.addLast(root)
            var scanned = 0
            while (stack.isNotEmpty() && scanned < MAX_NODE_SCAN && items.size < 12) {
                val node = stack.removeLast()
                scanned++
                if (node.isClickable && node.isVisibleToUser) {
                    node.getBoundsInScreen(r)
                    val desc = node.contentDescription?.toString()?.trim()
                        ?.takeIf { it.length in 1..20 && it.none(Char::isDigit) }
                    items += "cls=${node.className?.toString()?.substringAfterLast('.')} " +
                        "b=${r.left},${r.top},${r.right},${r.bottom} " +
                        "text=${!node.text.isNullOrBlank()} desc=${desc ?: "-"}"
                }
                for (i in 0 until node.childCount) {
                    val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                    stack.addLast(child)
                }
            }
        }
        Log.i(DIAG_TAG, "auto-reject-controls platform=${platform.wireName} n=${items.size} ${items.joinToString(" | ")}")
    }

    /**
     * Multi-clicker delivered a tap over [platform]: label that platform's
     * offer, if it is the one on screen now, as "tapped by Multi-clicker" in
     * History (once per offer). Not proof of acceptance.
     */
    private fun markClickerTap(platform: RidePlatform) {
        val now = SystemClock.elapsedRealtime()
        if (platform !in fareArbiter.livePlatforms(now)) return
        val (recordId, at) = latestRecord[platform] ?: return
        if (now - at > CLICKER_LABEL_WINDOW_MS) return
        if (!clickerMarked.add(recordId)) return
        while (clickerMarked.size > 50) clickerMarked.remove(clickerMarked.first())
        worker.execute {
            store.updatePendingAcceptanceState(
                recordId,
                AcceptanceLifecycle.ACTION_EXECUTED.wireName,
                StateEventDetail(
                    stage = OutcomeStage.DISPATCH,
                    reason = "multiclicker_tap",
                    actionMethod = MULTICLICKER_METHOD,
                ),
            )
            Log.i(DIAG_TAG, "multiclicker-labelled offerId=$recordId platform=${platform.wireName}")
        }
    }

    /**
     * Distinct, visible, enabled Reject / Decline / Skip buttons of [platform]
     * (in [windowId] when known). More than one means the screen is not a
     * single offer; the caller then does nothing.
     */
    private fun findRejectButtons(platform: RidePlatform, windowId: Int): List<AccessibilityNodeInfo> {
        val windows = try { getWindows() } catch (_: Exception) { return emptyList() } ?: return emptyList()
        val found = mutableMapOf<String, AccessibilityNodeInfo>()
        val r = Rect()
        for (window in windows) {
            if (windowId > 0 && window.id != windowId) continue
            val root = try { window.root } catch (_: Exception) { null } ?: continue
            if (RidePlatform.fromPackage(root.packageName?.toString()) != platform) continue
            val stack = ArrayDeque<AccessibilityNodeInfo>()
            stack.addLast(root)
            var scanned = 0
            while (stack.isNotEmpty() && scanned < MAX_NODE_SCAN) {
                val node = stack.removeLast()
                scanned++
                val label = node.text?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.contentDescription?.toString()
                if (node.isVisibleToUser && AutoRejectPolicy.isRejectLabel(label)) {
                    var target: AccessibilityNodeInfo? = node
                    var depth = 0
                    while (target != null && !target.isClickable && depth < 4) {
                        target = target.parent
                        depth++
                    }
                    if (target != null && target.isClickable && target.isEnabled && target.isVisibleToUser) {
                        target.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0) found["${r.left},${r.top},${r.right},${r.bottom}"] = target
                    }
                }
                for (i in 0 until node.childCount) {
                    val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                    stack.addLast(child)
                }
            }
        }
        return found.values.toList()
    }

    private fun findClickableNodeAt(windowId: Int, x: Int, y: Int): AccessibilityNodeInfo? {
        val windows = try { getWindows() } catch (_: Exception) { return null } ?: return null
        val root = windows.firstOrNull { it.id == windowId }
            ?.let { try { it.root } catch (_: Exception) { null } } ?: return null
        var best: AccessibilityNodeInfo? = null
        var bestArea = Int.MAX_VALUE
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        val r = Rect()
        var scanned = 0
        while (stack.isNotEmpty() && scanned < MAX_NODE_SCAN) {
            val node = stack.removeLast()
            scanned++
            node.getBoundsInScreen(r)
            if (r.contains(x, y) && node.isClickable && node.isVisibleToUser && node.isEnabled) {
                val area = r.width() * r.height()
                if (area in 1 until bestArea) {
                    bestArea = area
                    best = node
                }
            }
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                stack.addLast(child)
            }
        }
        return best
    }

    private fun executeAcceptAction(
        actionNode: AccessibilityNodeInfo,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        /** PT1: screenshot-checked tap to use when only the node is unusable (nothing tapped yet). */
        onNodeUnusable: (() -> Unit)? = null,
    ) {
        fun nodeBlocked(reason: String) {
            if (onNodeUnusable != null && !destroyed && PreTapRetryPolicy.nodeFallsBack(reason)) {
                timingLog("accept-node-fallback offerId=$recordId reason=$reason")
                handler.post { onNodeUnusable() }
            } else {
                recordDispatchBlocked(recordId, reason)
            }
        }
        // Compliance hard stop: no code path may click a ride-platform
        // control while platform authorization is absent.
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
            recordDispatchBlocked(recordId, ComplianceGate.BLOCKED_REASON)
            actionNode.recycle()
            return
        }
        // SP2: dedicated dispatch thread; never waits behind a main-thread window read.
        dispatchHandler.post {
            val dispatchStartAt = SystemClock.elapsedRealtime()
            try {
                // Every pre-dispatch re-validation is kept (safety invariant);
                // only bookkeeping is moved after the click.
                val settings = store.loadSettings()
                // SP1: per-check split of startToExecutedMs (numbers only).
                var mark = dispatchStartAt
                fun lap(): Long = SystemClock.elapsedRealtime().let { now -> (now - mark).also { mark = now } }
                if (!isDispatchAuthorized(settings, platform)) {
                    recordDispatchBlocked(recordId, "failed_dispatch_not_authorized")
                    actionNode.recycle()
                    return@post
                }
                if (autoAcceptCallBlocks(recordId)) {
                    recordDispatchBlocked(recordId, CallSafetyPolicy.BLOCK_REASON)
                    actionNode.recycle()
                    return@post
                }
                val authMs = lap()
                val activePackage = activeWindowPackage()
                val activeMs = lap()
                val foreground = foregroundBlock(recordId, activePackage, platform, actionNode)
                if (foreground != null) {
                    recordDispatchBlocked(recordId, foreground)
                    actionNode.recycle()
                    return@post
                }
                // refresh() fails when the node handle no longer points at a
                // live view, which is how a stale offer button is rejected.
                if (!actionNode.refresh()) {
                    nodeBlocked("failed_stale_action_node")
                    actionNode.recycle()
                    return@post
                }
                val refreshMs = lap()
                val nodePackage = actionNode.packageName?.toString()
                if (!DispatchAuthorizationPolicy.nodeMatchesPlatform(nodePackage, platform)) {
                    recordDispatchBlocked(
                        recordId,
                        "failed_action_node_package:$nodePackage",
                    )
                    actionNode.recycle()
                    return@post
                }
                if (!actionNode.isVisibleToUser ||
                    !actionNode.isEnabled ||
                    !actionNode.isClickable
                ) {
                    nodeBlocked("failed_node_not_actionable")
                    actionNode.recycle()
                    return@post
                }
                // The label may sit on a child of the clickable control (see
                // collectText); the detection-time label is authoritative then.
                val refreshedLabel = ActionLabelPolicy.labelForNode(
                    actionNode.text?.toString(),
                    actionNode.contentDescription?.toString(),
                    MAX_ACTION_LABEL_LENGTH,
                ) ?: actionLabel?.takeIf { clickableAncestorStillLabelled(actionNode) }
                if (refreshedLabel == null) {
                    nodeBlocked("failed_action_label_stale")
                    actionNode.recycle()
                    return@post
                }
                val action = normalizeActionLabel(actionLabel ?: refreshedLabel)
                if (autoAcceptCallBlocks(recordId)) {
                    recordDispatchBlocked(recordId, CallSafetyPolicy.BLOCK_REASON)
                    actionNode.recycle()
                    return@post
                }
                val offerWindowId = actionNode.windowId
                val fastTap = fastTapMethod(platform)
                if (platform == RidePlatform.UBER) {
                    uberTapMethods[recordId] = (fastTap ?: ActionProvider.ACCESSIBILITY).wireName
                }
                val bounds = Rect().also { actionNode.getBoundsInScreen(it) }
                // A touch lands on whatever is on top, so the button must be the topmost window there.
                if (fastTap != null && (bounds.isEmpty() || !DispatchAuthorizationPolicy.gestureWindowStillPresent(
                        windows = currentDispatchWindows(),
                        platform = platform,
                        targetWindowId = offerWindowId,
                        x = bounds.centerX(),
                        y = bounds.centerY(),
                    ))
                ) {
                    nodeBlocked("failed_stale_offer_window")
                    actionNode.recycle()
                    return@post
                }
                val checksMs = lap()
                val clicked = if (fastTap != null) {
                    FastTap.touch(
                        fastTap,
                        FastTapProtocol.Touch(
                            bounds.centerX(), bounds.centerY(), bounds.centerX(), bounds.centerY(),
                            GESTURE_TAP_DURATION_MS,
                        ),
                    )
                } else {
                    actionNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                val clickMs = lap()
                val executedAt = SystemClock.elapsedRealtime()
                timelineAttempt(recordId)
                val timingLine = timing.describe(dispatchStartAt, executedAt)
                timingLog("accept-dispatch offerId=$recordId action=$action path=${fastTap?.wireName ?: "node"} " +
                        "pkg=$nodePackage active=$activePackage clicked=$clicked $timingLine " +
                        "authMs=$authMs activeMs=$activeMs refreshMs=$refreshMs checksMs=$checksMs clickMs=$clickMs",
                )
                // Bookkeeping (synchronous prefs commits) runs off the main
                // thread, after the tap. The single worker keeps it ordered.
                worker.execute {
                    markActionClaim(recordId, clicked)
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = if (clicked) {
                            if (fastTap != null) "fast_tap_sent:$action" else "click_executed:$action"
                        } else {
                            "failed_click_returned_false"
                        },
                    )
                    store.updatePendingAcceptanceState(
                        recordId,
                        AcceptanceLifecycle.ACTION_ATTEMPTED.wireName,
                        StateEventDetail.dispatch(ActionMethod.NODE, "click_started"),
                    )
                    store.updatePendingAcceptanceState(
                        recordId,
                        if (clicked) {
                            AcceptanceLifecycle.ACTION_EXECUTED.wireName
                        } else {
                            "acceptanceFailed"
                        },
                        StateEventDetail.dispatch(
                            ActionMethod.NODE,
                            if (clicked) "click_executed" else "failed_click_returned_false",
                        ),
                    )
                }
                if (!clicked) {
                    actionNode.recycle()
                    return@post
                }
                // A successful click only means the tap was delivered; it is
                // not evidence that the ride was accepted.
                actionNode.recycle()
                handler.postDelayed({
                    verifyAcceptAction(action, recordId, platform, executedAt, offerWindowId = offerWindowId)
                }, ACCEPTANCE_VERIFY_DELAY_MS)
            } catch (error: Exception) {
                worker.execute {
                    // Unknown whether the click reached the app: keep holding.
                    markActionClaim(recordId, false)
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "failed_exception:${error.message}",
                    )
                    store.updatePendingAcceptanceState(
                        recordId,
                        "acceptanceFailed",
                        StateEventDetail.dispatch(ActionMethod.NODE, "failed_exception"),
                    )
                }
                actionNode.recycle()
                Log.w(TIMING_TAG, "Accept action execution failed", error)
            }
        }
    }

    /** Ola fallback chain state (OlaAcceptStrategy). Main thread only. */
    private class OlaChain(
        val node: AccessibilityNodeInfo,
        val label: String?,
        val action: String,
        val recordId: String,
        val timing: AcceptTiming,
        val plan: List<OlaAcceptStrategy.OlaAcceptStep>,
        val startedAt: Long,
        val offerWindowId: Int,
    ) {
        var firstExecutedAt = -1L
        var lastExecutedAt = -1L
        var stepsRun = 0
        var finished = false
        private var recycled = false
        val anyRan: Boolean get() = stepsRun > 0

        fun recycleOnce() {
            if (recycled) return
            recycled = true
            try {
                node.recycle()
            } catch (_: Exception) {
                // Already recycled by the platform.
            }
        }
    }

    /**
     * Ola only: tries accept steps a–f one at a time (see [OlaAcceptStrategy]).
     * Every step re-runs the whole dispatch gate first; the chain stops for
     * good once the offer is confirmed, fails explicitly, or leaves the screen.
     * The single-flight claim was taken by [dispatchRealAccept] and covers the
     * whole chain, so no second chain can start for the same offer.
     */
    private fun executeOlaAccept(
        node: AccessibilityNodeInfo,
        label: String?,
        recordId: String,
        timing: AcceptTiming,
    ) {
        // Compliance hard stop (see executeAcceptAction).
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
            recordDispatchBlocked(recordId, ComplianceGate.BLOCKED_REASON)
            node.recycle()
            return
        }
        if (TapOverlayPolicy.hidePanelBeforeTap(RidePlatform.OLA)) {
            // 2026-12-20: our panel window sat over Ola's card for the whole
            // chain; Ola may drop partially-obscured touches. Main thread only.
            val offerWindowId = node.windowId
            handler.post {
                FloatingControlPanel.hideActiveForTap(PANEL_HIDE_FOR_TAP_MS)
                timingLog("panel-hidden-for-tap offerId=$recordId platform=ola ms=$PANEL_HIDE_FOR_TAP_MS")
                logCoveringWindows(recordId, offerWindowId)
            }
        }
        dispatchHandler.post {
            val chain = try {
                val swipe = OlaAcceptStrategy.isSwipeLabel(label, node.text, node.contentDescription)
                // The policy label is normalised ("CONFIRM"); the node's own text
                // ("ACCEPT IN 6") is what the Ola screen shows.
                val shownLabel = listOfNotNull(node.text, node.contentDescription, label).joinToString(" ")
                OlaChain(
                    node = node,
                    label = label,
                    action = olaActionLabel(shownLabel),
                    recordId = recordId,
                    timing = timing,
                    plan = OlaAcceptStrategy.plan(swipe, touchOnly = fastTapMethod(RidePlatform.OLA) != null),
                    startedAt = SystemClock.elapsedRealtime(),
                    offerWindowId = node.windowId,
                ).also {
                    timingLog("ola-accept-start offerId=$recordId swipe=$swipe " +
                        "plan=${it.plan.joinToString(",") { step -> step.wireName }}",
                    )
                }
            } catch (error: Exception) {
                Log.w(TIMING_TAG, "ola-accept-start-failed offerId=$recordId", error)
                node.recycle()
                recordDispatchBlocked(recordId, "failed_ola_chain_setup")
                return@post
            }
            runOlaStep(chain, 0)
        }
    }

    private fun olaActionLabel(label: String?): String {
        val upper = label?.uppercase().orEmpty()
        return when {
            "ACCEPT" in upper -> "ACCEPT"
            "CONFIRM" in upper -> "CONFIRM"
            else -> normalizeActionLabel(label)
        }
    }

    /** Service gone: drop the chain silently (nothing may be recorded or tapped). */
    private fun olaAbortIfDestroyed(chain: OlaChain): Boolean {
        if (!destroyed) return false
        chain.finished = true
        chain.recycleOnce()
        return true
    }

    private fun olaWorker(recordId: String, block: () -> Unit) {
        try {
            worker.execute(block)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            timingLog("ola-accept-dropped offerId=$recordId reason=service_stopping")
        }
    }

    /** Diagnostic: which windows sit above the offer card at tap time (main thread). */
    private fun logCoveringWindows(recordId: String, offerWindowId: Int) {
        try {
            val boxes = getWindows().orEmpty().map { w ->
                val r = Rect().also { w.getBoundsInScreen(it) }
                val pkg = try { w.root?.packageName?.toString() } catch (_: Exception) { null }
                TapOverlayPolicy.WindowBox(w.id, w.layer, r.left, r.top, r.right, r.bottom, pkg)
            }
            val offer = boxes.firstOrNull { it.id == offerWindowId } ?: return
            val covering = TapOverlayPolicy.coveringWindows(offer, boxes)
            timingLog("tap-covering-windows offerId=$recordId count=${covering.size} windows=" +
                covering.joinToString(",") { "${it.id}:${it.pkg ?: "?"}@${it.left},${it.top},${it.right},${it.bottom}" },
            )
        } catch (error: Exception) {
            Log.w(TIMING_TAG, "tap-covering-windows-failed offerId=$recordId", error)
        }
    }

    private fun runOlaStep(chain: OlaChain, index: Int) {
        if (chain.finished || olaAbortIfDestroyed(chain)) return
        val step = chain.plan[index]
        try {
            val gate = olaGateFailure(chain, step)
            if (gate != null) {
                val elapsed = SystemClock.elapsedRealtime() - chain.startedAt
                if (OlaAcceptStrategy.shouldWaitForEnabled(gate, elapsed)) {
                    // "ACCEPT IN <n>" countdown: never tap a disabled node; re-run
                    // the whole gate (this same step) after the poll interval.
                    timingLog("ola-accept-step offerId=${chain.recordId} step=${step.wireName} index=$index " +
                        "${OlaAcceptStrategy.WAIT_ENABLED_LOG} elapsedMs=$elapsed",
                    )
                    handler.postDelayed({ runOlaStep(chain, index) }, OlaAcceptStrategy.ENABLE_POLL_MS)
                    return
                }
                stopOlaOnGate(chain, index, step, gate)
                return
            }
            if (step == OlaAcceptStrategy.OlaAcceptStep.RETRY_TAP_AND_CLICK) {
                // Step f waits first, then re-runs the gate: the screen may have changed.
                handler.postDelayed({
                    if (chain.finished || olaAbortIfDestroyed(chain)) return@postDelayed
                    try {
                        val again = olaGateFailure(chain, step)
                        if (again != null) {
                            stopOlaOnGate(chain, index, step, again)
                        } else {
                            afterOlaStep(chain, index, step, performOlaStep(chain, step))
                        }
                    } catch (error: Exception) {
                        failOlaChain(chain, step, error)
                    }
                }, OlaAcceptStrategy.RETRY_DELAY_MS)
                return
            }
            afterOlaStep(chain, index, step, performOlaStep(chain, step))
        } catch (error: Exception) {
            failOlaChain(chain, step, error)
        }
    }

    /**
     * The full pre-dispatch gate, re-run before every Ola step. Returns the
     * block reason, or null when the step may run. Main thread.
     */
    private fun olaGateFailure(chain: OlaChain, step: OlaAcceptStrategy.OlaAcceptStep): String? {
        val platform = RidePlatform.OLA
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) return ComplianceGate.BLOCKED_REASON
        if (!isDispatchAuthorized(store.loadSettings(), platform)) return "failed_dispatch_not_authorized"
        if (autoAcceptCallBlocks(chain.recordId)) return CallSafetyPolicy.BLOCK_REASON
        val node = chain.node
        foregroundBlock(chain.recordId, activeWindowPackage(), platform, node)?.let { return it }
        if (!node.refresh()) return "failed_stale_action_node"
        val nodePackage = node.packageName?.toString()
        if (!DispatchAuthorizationPolicy.nodeMatchesPlatform(nodePackage, platform)) {
            return "failed_action_node_package:$nodePackage"
        }
        if (!node.isVisibleToUser) return "failed_node_not_actionable"
        if (node.windowId != chain.offerWindowId) return "failed_stale_offer_window"
        val label = ActionLabelPolicy.labelForNode(
            node.text?.toString(),
            node.contentDescription?.toString(),
            MAX_ACTION_LABEL_LENGTH,
        ) ?: chain.label?.takeIf { clickableAncestorStillLabelled(node) }
        if (label == null) return "failed_action_label_stale"
        // OLA-3: checked after freshness, package, window and label, so a
        // disabled node is only waited on while it is still this offer's button.
        if (!node.isEnabled) return OlaAcceptStrategy.NOT_ENABLED_REASON
        if (step.requiresClickableNode && !node.isClickable) return "failed_node_not_actionable"
        if (step.isGesture) {
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            if (!OlaAcceptStrategy.usableBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)) {
                return "failed_node_bounds_empty"
            }
            val windows = currentDispatchWindows()
            val points = OlaAcceptStrategy.gesturePoints(step, bounds.left, bounds.top, bounds.right, bounds.bottom)
            if (points.any { point ->
                    !DispatchAuthorizationPolicy.gestureWindowStillPresent(
                        windows = windows,
                        platform = platform,
                        targetWindowId = node.windowId,
                        x = point.x,
                        y = point.y,
                    )
                }
            ) {
                return "failed_stale_offer_window"
            }
        }
        return null
    }

    private fun stopOlaOnGate(
        chain: OlaChain,
        index: Int,
        step: OlaAcceptStrategy.OlaAcceptStep,
        reason: String,
    ) {
        timingLog("ola-accept-step offerId=${chain.recordId} step=${step.wireName} index=$index " +
            "ran=false gate=${StateEventDetail.sanitize(reason)}",
        )
        olaWorker(chain.recordId) {
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "ola_gate_blocked:$reason ola_step=${step.wireName}",
            )
        }
        if (!chain.anyRan) {
            // Nothing was tapped: a pre-tap block, recorded like every other path.
            chain.finished = true
            chain.recycleOnce()
            timingLog("ola-accept-finish offerId=${chain.recordId} result=blocked " +
                "reason=${StateEventDetail.sanitize(reason)} lastStep=${step.wireName} stepsRun=0 " +
                "elapsedMs=${SystemClock.elapsedRealtime() - chain.startedAt}",
            )
            recordDispatchBlocked(chain.recordId, reason)
            return
        }
        // A step already reached Ola: the gate failing now usually means the
        // offer card closed. Never tap again; let the result check decide.
        finishOla(
            chain, step,
            OlaAcceptStrategy.Decision.StopUnverified("ola_gate_after_tap:$reason"),
            OlaAcceptStrategy.StepOutcome.OFFER_GONE,
            windowCount = 0,
        )
    }

    /** Runs one step. True when the action was delivered (not proof of acceptance). */
    private fun performOlaStep(chain: OlaChain, step: OlaAcceptStrategy.OlaAcceptStep): Boolean {
        val node = chain.node
        return when (step) {
            OlaAcceptStrategy.OlaAcceptStep.NODE_CLICK ->
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            OlaAcceptStrategy.OlaAcceptStep.FOCUS_SELECT_CLICK -> {
                val focused = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val selected = node.performAction(AccessibilityNodeInfo.ACTION_SELECT)
                val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                timingLog("ola-accept-step-detail offerId=${chain.recordId} step=${step.wireName} " +
                    "focus=$focused select=$selected click=$clicked",
                )
                clicked
            }
            OlaAcceptStrategy.OlaAcceptStep.PARENT_CLICK -> clickOlaParent(chain, node)
            OlaAcceptStrategy.OlaAcceptStep.CENTER_TAP,
            OlaAcceptStrategy.OlaAcceptStep.SWIPE -> olaGesture(chain, step, node)
            OlaAcceptStrategy.OlaAcceptStep.RETRY_TAP_AND_CLICK -> {
                val tapped = olaGesture(chain, step, node)
                val clicked = fastTapMethod(RidePlatform.OLA) == null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                timingLog("ola-accept-step-detail offerId=${chain.recordId} step=${step.wireName} " +
                    "tap=$tapped click=$clicked",
                )
                tapped || clicked
            }
        }
    }

    /**
     * Step c: ACTION_CLICK on the nearest clickable ancestor, at most
     * [OlaAcceptStrategy.MAX_PARENT_LEVELS] levels up, that belongs to Ola,
     * is visible and enabled, and contains the accept node. Every ancestor
     * fetched is recycled.
     */
    private fun clickOlaParent(chain: OlaChain, node: AccessibilityNodeInfo): Boolean {
        val nodeBounds = Rect().also { node.getBoundsInScreen(it) }
        val fetched = mutableListOf<AccessibilityNodeInfo>()
        try {
            var current: AccessibilityNodeInfo? = node.parent
            var depth = 1
            while (current != null) {
                val candidate: AccessibilityNodeInfo = current
                fetched += candidate
                if (depth > OlaAcceptStrategy.MAX_PARENT_LEVELS) break
                val bounds = Rect().also { candidate.getBoundsInScreen(it) }
                if (candidate.isClickable &&
                    candidate.isVisibleToUser &&
                    candidate.isEnabled &&
                    DispatchAuthorizationPolicy.nodeMatchesPlatform(
                        candidate.packageName?.toString(),
                        RidePlatform.OLA,
                    ) &&
                    bounds.contains(nodeBounds)
                ) {
                    val clicked = candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    timingLog("ola-accept-step-detail offerId=${chain.recordId} " +
                        "step=${OlaAcceptStrategy.OlaAcceptStep.PARENT_CLICK.wireName} " +
                        "parentDepth=$depth click=$clicked",
                    )
                    return clicked
                }
                current = candidate.parent
                depth++
            }
            return false
        } finally {
            fetched.forEach { parent ->
                try {
                    parent.recycle()
                } catch (_: Exception) {
                    // Already recycled.
                }
            }
        }
    }

    /** Steps d, e, f: one tap or swipe inside the node bounds. True when dispatched. */
    private fun olaGesture(
        chain: OlaChain,
        step: OlaAcceptStrategy.OlaAcceptStep,
        node: AccessibilityNodeInfo,
    ): Boolean {
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        val points = OlaAcceptStrategy.gesturePoints(step, bounds.left, bounds.top, bounds.right, bounds.bottom)
        if (points.isEmpty()) return false
        val fastTap = fastTapMethod(RidePlatform.OLA)
        if (fastTap != null) {
            return FastTap.touchAsync(
                fastTap,
                FastTapProtocol.Touch(
                    points.first().x, points.first().y, points.last().x, points.last().y,
                    OlaAcceptStrategy.gestureDurationMs(step),
                ),
            ) { sent ->
                timingLog("ola-accept-fasttap offerId=${chain.recordId} step=${step.wireName} sent=$sent")
            }
        }
        val path = Path().apply {
            moveTo(points.first().x.toFloat(), points.first().y.toFloat())
            points.drop(1).forEach { lineTo(it.x.toFloat(), it.y.toFloat()) }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, OlaAcceptStrategy.gestureDurationMs(step)))
            .build()
        return try {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        timingLog("ola-accept-gesture offerId=${chain.recordId} step=${step.wireName} result=completed")
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        timingLog("ola-accept-gesture offerId=${chain.recordId} step=${step.wireName} result=cancelled")
                    }
                },
                handler,
            )
        } catch (error: Exception) {
            Log.w(TIMING_TAG, "ola-accept-gesture-exception offerId=${chain.recordId} step=${step.wireName}", error)
            false
        }
    }

    private fun afterOlaStep(
        chain: OlaChain,
        index: Int,
        step: OlaAcceptStrategy.OlaAcceptStep,
        ran: Boolean,
    ) {
        val now = SystemClock.elapsedRealtime()
        val firstRun = ran && !chain.anyRan
        if (ran) {
            chain.stepsRun++
            if (chain.firstExecutedAt < 0) chain.firstExecutedAt = now
            chain.lastExecutedAt = now
        }
        timingLog("ola-accept-step offerId=${chain.recordId} step=${step.wireName} index=$index " +
            "ran=$ran elapsedMs=${now - chain.startedAt}",
        )
        if (firstRun) {
            timelineAttempt(chain.recordId)
            timingLog("accept-dispatch offerId=${chain.recordId} action=${chain.action} path=ola_chain " +
                "step=${step.wireName} ${chain.timing.describe(chain.startedAt, now)}",
            )
        }
        val method = if (step.isGesture) ActionMethod.GESTURE else ActionMethod.NODE
        val recordId = chain.recordId
        val action = chain.action
        olaWorker(recordId) {
            if (firstRun) markActionClaim(recordId, true)
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "ola_step=${step.wireName} ran=$ran:$action",
            )
            if (ran) {
                store.updatePendingAcceptanceState(
                    recordId,
                    AcceptanceLifecycle.ACTION_ATTEMPTED.wireName,
                    StateEventDetail.dispatch(method, "ola_step=${step.wireName} started"),
                )
                store.updatePendingAcceptanceState(
                    recordId,
                    AcceptanceLifecycle.ACTION_EXECUTED.wireName,
                    StateEventDetail.dispatch(method, "ola_step=${step.wireName} executed"),
                )
            }
        }
        if (ran) {
            handler.postDelayed({ verifyOlaStep(chain, index, step) }, OlaAcceptStrategy.verifyWaitMs(step))
        } else {
            decideOla(chain, index, step, OlaAcceptStrategy.StepOutcome.NOT_RUN, windowCount = -1)
        }
    }

    /** Reads the Ola windows after a step and decides the next move. Main thread. */
    private fun verifyOlaStep(chain: OlaChain, index: Int, step: OlaAcceptStrategy.OlaAcceptStep) {
        if (chain.finished || olaAbortIfDestroyed(chain)) return
        try {
            val captured = inspectRelevantWindows()
            val olaRoots = captured.roots.filter { it.platform == RidePlatform.OLA }
            val texts = olaRoots.map { it.text }
            val confirmable = olaRoots.filter {
                ConfirmationWindowPolicy.mayConfirm(
                    windowId = it.windowId,
                    offerWindowId = chain.offerWindowId,
                    firstSeenAt = windowFirstSeen.firstSeenAt(it.windowId),
                    actionAt = chain.firstExecutedAt,
                )
            }.map { it.text }
            captured.roots.forEach { it.actionNode?.recycle() }
            val classified = AcceptanceConfirmationPolicy.classify(RidePlatform.OLA, texts, chain.action, confirmable)
            logFailurePhrase(chain.recordId, texts, "a11y")
            val nodeLive = olaAcceptNodeStillLive(chain)
            val outcome = OlaAcceptStrategy.fromVerification(classified, olaRoots.size, nodeLive)
            timingLog("ola-accept-verify offerId=${chain.recordId} step=${step.wireName} index=$index " +
                "classified=$classified outcome=$outcome windows=${olaRoots.size} nodeLive=$nodeLive " +
                "sinceStepMs=${SystemClock.elapsedRealtime() - chain.lastExecutedAt}",
            )
            decideOla(chain, index, step, outcome, olaRoots.size)
        } catch (error: Exception) {
            failOlaChain(chain, step, error)
        }
    }

    /** The chain's accept node still refreshes, is visible, Ola's, and labelled. Main thread. */
    private fun olaAcceptNodeStillLive(chain: OlaChain): Boolean = try {
        val node = chain.node
        node.refresh() &&
            node.isVisibleToUser &&
            node.windowId == chain.offerWindowId &&
            DispatchAuthorizationPolicy.nodeMatchesPlatform(node.packageName?.toString(), RidePlatform.OLA) &&
            (
                ActionLabelPolicy.labelForNode(
                    node.text?.toString(),
                    node.contentDescription?.toString(),
                    MAX_ACTION_LABEL_LENGTH,
                ) != null || (chain.label != null && clickableAncestorStillLabelled(node))
                )
    } catch (_: Exception) {
        false
    }

    private fun decideOla(
        chain: OlaChain,
        index: Int,
        step: OlaAcceptStrategy.OlaAcceptStep,
        outcome: OlaAcceptStrategy.StepOutcome,
        windowCount: Int,
    ) {
        val elapsed = SystemClock.elapsedRealtime() - chain.startedAt
        when (val decision = OlaAcceptStrategy.next(outcome, index, chain.plan.size, elapsed)) {
            is OlaAcceptStrategy.Decision.RunNext -> runOlaStep(chain, decision.index)
            else -> finishOla(chain, step, decision, outcome, windowCount)
        }
    }

    private fun finishOla(
        chain: OlaChain,
        lastStep: OlaAcceptStrategy.OlaAcceptStep,
        decision: OlaAcceptStrategy.Decision,
        outcome: OlaAcceptStrategy.StepOutcome,
        windowCount: Int,
    ) {
        if (chain.finished) return
        chain.finished = true
        chain.recycleOnce()
        val now = SystemClock.elapsedRealtime()
        val (result, reason) = when (decision) {
            is OlaAcceptStrategy.Decision.StopConfirmed -> "confirmed" to decision.reason
            is OlaAcceptStrategy.Decision.StopUnverified -> "unverified" to decision.reason
            is OlaAcceptStrategy.Decision.StopFailed -> "failed" to decision.reason
            is OlaAcceptStrategy.Decision.RunNext -> return
        }
        val detailReason = "$reason ola_step=${lastStep.wireName}"
        timingLog("ola-accept-finish offerId=${chain.recordId} result=$result " +
            "reason=${StateEventDetail.sanitize(reason)} lastStep=${lastStep.wireName} " +
            "stepsRun=${chain.stepsRun} elapsedMs=${now - chain.startedAt}",
        )
        val recordId = chain.recordId
        if (!chain.anyRan) {
            // No step reached Ola: nothing was tapped (claim released as a pre-tap block).
            recordDispatchBlocked(recordId, "failed_ola_no_step_ran:$reason")
            return
        }
        val executedToObservedMs = now - chain.lastExecutedAt
        when {
            decision is OlaAcceptStrategy.Decision.StopConfirmed -> finalizeVerification(
                AcceptanceConfirmationPolicy.Outcome.CONFIRMED, detailReason,
                chain.action, recordId, RidePlatform.OLA, executedToObservedMs, chain.stepsRun,
                windowCount, source = "a11y", learnUber = false,
            )
            // Explicit Ola failure text (expired / taken): same handling as the
            // standard result check, which also ends the claim.
            outcome == OlaAcceptStrategy.StepOutcome.PLATFORM_FAILED -> finalizeVerification(
                AcceptanceConfirmationPolicy.Outcome.FAILED, detailReason,
                chain.action, recordId, RidePlatform.OLA, executedToObservedMs, chain.stepsRun,
                windowCount, source = "a11y", learnUber = false,
            )
            decision is OlaAcceptStrategy.Decision.StopFailed -> olaWorker(recordId) {
                // Every step ran and the offer is still showing (or time ran out).
                // The claim stays held so the same offer is never chained again.
                heldActionClaims.remove(recordId)
                store.updatePendingAcceptanceState(
                    recordId,
                    AcceptanceLifecycle.ACCEPTANCE_FAILED.wireName,
                    StateEventDetail(
                        stage = OutcomeStage.VERIFICATION,
                        reason = StateEventDetail.sanitize(detailReason),
                        verificationSource = "a11y",
                        verificationResult = outcome.name,
                        evidence = "stepsRun=${chain.stepsRun} executedToObservedMs=$executedToObservedMs",
                    ),
                )
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "ola_chain_failed:$detailReason",
                )
            }
            else -> {
                // Offer left the screen without a confirmation: unverified, never
                // tapped again. The standard result check keeps watching and may
                // still upgrade it to confirmed or failed (it never taps).
                olaWorker(recordId) {
                    store.updatePendingAcceptanceState(
                        recordId,
                        AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED.wireName,
                        StateEventDetail(
                            stage = OutcomeStage.VERIFICATION,
                            reason = StateEventDetail.sanitize(detailReason),
                            verificationSource = "a11y",
                            verificationResult = outcome.name,
                            evidence = "stepsRun=${chain.stepsRun} executedToObservedMs=$executedToObservedMs",
                        ),
                    )
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "ola_chain_unverified:$detailReason",
                    )
                }
                val action = chain.action
                val executedAt = chain.lastExecutedAt
                val offerWindowId = chain.offerWindowId
                handler.postDelayed({
                    verifyAcceptAction(action, recordId, RidePlatform.OLA, executedAt, offerWindowId = offerWindowId)
                }, ACCEPTANCE_VERIFY_DELAY_MS)
            }
        }
    }

    private fun failOlaChain(chain: OlaChain, step: OlaAcceptStrategy.OlaAcceptStep, error: Exception) {
        if (chain.finished) return
        chain.finished = true
        chain.recycleOnce()
        Log.w(TIMING_TAG, "ola-accept-exception offerId=${chain.recordId} step=${step.wireName}", error)
        timingLog("ola-accept-finish offerId=${chain.recordId} result=exception " +
            "error=${error.javaClass.simpleName} lastStep=${step.wireName} stepsRun=${chain.stepsRun}",
        )
        val recordId = chain.recordId
        val anyRan = chain.anyRan
        olaWorker(recordId) {
            // Unknown whether the step reached Ola: keep holding the claim.
            if (!anyRan) markActionClaim(recordId, false)
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "failed_exception:ola_step=${step.wireName}",
            )
            store.updatePendingAcceptanceState(
                recordId,
                AcceptanceLifecycle.ACCEPTANCE_FAILED.wireName,
                StateEventDetail.dispatch(
                    if (step.isGesture) ActionMethod.GESTURE else ActionMethod.NODE,
                    "failed_exception ola_step=${step.wireName}",
                ),
            )
        }
    }

    /**
     * When the accept label was found on a non-clickable child, the clickable
     * ancestor carries no text itself. Re-check that a labelled descendant is
     * still present so a recycled/reused container is never clicked.
     */
    private fun clickableAncestorStillLabelled(node: AccessibilityNodeInfo): Boolean {
        fun search(current: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > ANCESTOR_LABEL_SEARCH_DEPTH) return false
            for (index in 0 until current.childCount) {
                val child = current.getChild(index) ?: continue
                try {
                    if (child.isVisibleToUser &&
                        ActionLabelPolicy.labelForNode(
                            child.text?.toString(),
                            child.contentDescription?.toString(),
                            MAX_ACTION_LABEL_LENGTH,
                        ) != null
                    ) {
                        return true
                    }
                    if (search(child, depth + 1)) return true
                } finally {
                    child.recycle()
                }
            }
            return false
        }
        return try {
            search(node, 1)
        } catch (_: Exception) {
            false
        }
    }

    private fun executeAcceptGesture(
        target: GestureTarget,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        confirmedAtUptime: Long?,
    ) {
        // Compliance hard stop (see executeAcceptAction).
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
            recordDispatchBlocked(recordId, ComplianceGate.BLOCKED_REASON)
            return
        }
        // H5: window queries and dispatchGesture run on the main thread, like
        // every other AccessibilityService API call. Latency: front of queue.
        handler.postAtFrontOfQueue {
            executeAcceptGestureOnMain(target, actionLabel, recordId, platform, timing, confirmedAtUptime)
        }
    }

    private fun executeAcceptGestureOnMain(
        target: GestureTarget,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
        timing: AcceptTiming,
        confirmedAtUptime: Long?,
        windowsPrechecked: Boolean = false,
        staleDetail: String? = null,
        onStale: (() -> Unit)? = null,
    ) {
        val dispatchStartAt = SystemClock.elapsedRealtime()
        if (!ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
            recordDispatchBlocked(recordId, ComplianceGate.BLOCKED_REASON)
            return
        }
        val settings = store.loadSettings()
        if (!isDispatchAuthorized(settings, platform)) {
            recordDispatchBlocked(recordId, "failed_dispatch_not_authorized")
            return
        }
        val activePackage = if (windowsPrechecked) null else activeWindowPackage()
        if (!windowsPrechecked) {
            foregroundBlock(recordId, activePackage, platform, target.windowId, target.x, target.y)?.let {
                recordDispatchBlocked(recordId, it)
                return
            }
        }
        // Exactly one tap per offer, whatever path reached here.
        if (!gestureDispatchedOffers.add(recordId)) {
            recordDispatchBlocked(recordId, "failed_duplicate_dispatch_suppressed")
            return
        }
        if (gestureDispatchedOffers.size > MAX_TRACKED_DISPATCHES) {
            gestureDispatchedOffers.iterator().let { it.next(); it.remove() }
        }
        if (!windowsPrechecked && !DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = currentDispatchWindows(),
                platform = platform,
                targetWindowId = target.windowId,
                x = target.x,
                y = target.y,
            )
        ) {
            recordDispatchBlocked(recordId, "failed_stale_offer_window")
            return
        }
        val action = normalizeActionLabel(actionLabel)
        val screen = displayBounds()
        val minX = screen?.left ?: 0
        val minY = screen?.top ?: 0
        val maxX = ((screen?.right ?: (target.x + 1)) - 1).coerceAtLeast(minX)
        val maxY = ((screen?.bottom ?: (target.y + 1)) - 1).coerceAtLeast(minY)
        val x = target.x.coerceIn(minX, maxX)
        val y = target.y.coerceIn(minY, maxY)
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }
        // U9 (owner request 2026-12-13): Uber ignored 100 ms taps; try a 300 ms
        // press, still under the 400 ms long-press timeout, so it remains a click.
        val tapDurationMs = if (platform == RidePlatform.UBER) UBER_TAP_DURATION_MS else GESTURE_TAP_DURATION_MS
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, tapDurationMs))
            .build()
        // Fix 1 + fix 2: last gates, immediately before dispatch.
        if (autoAcceptCallBlocks(recordId)) {
            recordDispatchBlocked(recordId, CallSafetyPolicy.BLOCK_REASON)
            return
        }
        val confirmationAgeMs = confirmedAtUptime?.let { SystemClock.uptimeMillis() - it }
        if (!DispatchFreshnessPolicy.fresh(confirmedAtUptime, SystemClock.uptimeMillis())) {
            if (onStale != null) {
                // Nothing was tapped: release this offer's one-tap slot for the re-confirmation.
                gestureDispatchedOffers.remove(recordId)
                timingLog("accept-confirmation-stale offerId=$recordId ageMs=${confirmationAgeMs ?: -1} ${staleDetail.orEmpty()}",
                )
                onStale()
                return
            }
            recordDispatchBlocked(
                recordId,
                "${DispatchFreshnessPolicy.STALE_REASON}:ageMs=${confirmationAgeMs ?: -1} ${staleDetail.orEmpty()}".trim(),
            )
            return
        }
        // PT1: from here a touch may have been sent; never look again.
        preTapRetries.remove(recordId)
        val fastTap = fastTapMethod(platform)
        // Owner request 2026-12-24 (1.0.53): fast tap presses 50 ms (was 300 ms
        // on Uber). Accessibility gestures keep 300 ms on Uber: U9 showed Uber
        // ignoring short accessibility taps.
        val pressMs = if (fastTap != null) FAST_TAP_PRESS_MS else tapDurationMs
        if (platform == RidePlatform.UBER) {
            if (uberTapMethods.size > MAX_TRACKED_DISPATCHES) uberTapMethods.clear()
            uberTapMethods[recordId] = (fastTap ?: ActionProvider.ACCESSIBILITY).wireName
        }
        fun onTouchCompleted() {
            val completedAt = SystemClock.elapsedRealtime()
            timingLog("accept-gesture-completed offerId=$recordId " +
                    "dispatchToCompletedMs=${completedAt - dispatchStartAt}",
            )
            worker.execute {
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "gesture_completed:$action",
                )
                store.updatePendingAcceptanceState(
                    recordId,
                    AcceptanceLifecycle.ACTION_EXECUTED.wireName,
                    StateEventDetail.dispatch(ActionMethod.GESTURE, "gesture_completed"),
                )
            }
            handler.postDelayed(
                {
                    verifyAcceptAction(
                        action, recordId, platform, completedAt, ocrVerify = true,
                        offerWindowId = target.windowId,
                    )
                },
                ACCEPTANCE_VERIFY_DELAY_MS,
            )
        }
        fun onTouchCancelled() {
            Log.w(TIMING_TAG, "accept-gesture-cancelled offerId=$recordId")
            worker.execute {
                markActionClaim(recordId, false)
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "gesture_cancelled:$action",
                )
                store.updatePendingAcceptanceState(
                    recordId,
                    "acceptanceFailed",
                    StateEventDetail.dispatch(ActionMethod.GESTURE, "gesture_cancelled"),
                )
            }
        }
        val dispatched = try {
            if (fastTap != null) {
                FastTap.touchAsync(fastTap, FastTapProtocol.Touch(x, y, x, y, pressMs)) { sent ->
                    handler.post { if (sent) onTouchCompleted() else onTouchCancelled() }
                }
            } else {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) = onTouchCompleted()

                        override fun onCancelled(gestureDescription: GestureDescription?) = onTouchCancelled()
                    },
                    handler,
                )
            }
        } catch (error: Exception) {
            Log.w(TIMING_TAG, "accept-gesture-exception offerId=$recordId", error)
            false
        }
        val executedAt = SystemClock.elapsedRealtime()
        timelineAttempt(recordId)
        timingLog("accept-dispatch offerId=$recordId action=$action path=${fastTap?.wireName ?: "gesture"} x=$x y=$y " +
                "dispatched=$dispatched confirmationAgeMs=$confirmationAgeMs pressMs=$pressMs " +
                timing.describe(dispatchStartAt, executedAt),
        )
        reportTargetOutcome(
            recordId,
            if (dispatched) "gesture_dispatched" else "gesture_not_dispatched",
            System.currentTimeMillis(),
        )
        worker.execute {
            markActionClaim(recordId, dispatched)
            store.updatePendingAcceptanceState(
                recordId,
                AcceptanceLifecycle.ACTION_ATTEMPTED.wireName,
                StateEventDetail.dispatch(
                    ActionMethod.GESTURE,
                    if (dispatched) "gesture_dispatched" else "failed_gesture_not_dispatched",
                ),
            )
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = if (dispatched) {
                    "gesture_dispatched:$action@$x,$y"
                } else {
                    "failed_gesture_not_dispatched:$action"
                },
            )
            if (!dispatched) {
                store.updatePendingAcceptanceState(
                    recordId,
                    "acceptanceFailed",
                    StateEventDetail.dispatch(ActionMethod.GESTURE, "failed_gesture_not_dispatched"),
                )
            }
        }
    }

    private fun normalizeActionLabel(actionLabel: String?): String {
        val upper = actionLabel?.trim()?.uppercase().orEmpty()
        return when (upper) {
            "MATCH", "CONFIRM", "ACCEPT" -> upper
            else -> "CONFIRM"
        }
    }

    /**
     * M4: verification only reads windows of the platform that produced the
     * offer, never other apps. CONFIRMED requires a strong post-acceptance
     * phrase; anything else is FAILED (explicit failure text) or UNVERIFIED.
     */
    /**
     * Fix 2 (2026-12-14): one result-check attempt.
     *
     * Node path (Rapido/Ola): the accessibility text of the platform's own
     * windows is read on [verifyThread]; only the classification (a few
     * string checks) and the next scheduling run on the main thread. Attempts
     * that may OCR, and the Uber gesture path (OCR every attempt), still need
     * window candidates and a screenshot and run [verifyOnMain] as before.
     * Every step first checks that this record still owns the platform's
     * screen ([VerificationSessions]); a superseded check ends as "result
     * unknown".
     */
    private fun verifyAcceptAction(
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedAt: Long,
        attempt: Int = 0,
        ocrVerify: Boolean = false,
        offerWindowId: Int? = null,
    ) {
        if (destroyed) return
        if (attempt == 0) {
            // ShyBlack tapped this record after all (e.g. Ola button became
            // readable): its own post-tap check owns the result now.
            offerWindowId?.let { tappedOfferWindows[recordId] = it }
            if (manualWatches.isActive(platform, recordId)) {
                manualWatches.end(platform, recordId)
                timingLog("manual-accept-watch-end offerId=$recordId result=handed_to_tap_verification")
            }
            verificationSessions.begin(platform, recordId, executedAt)?.let { previous ->
                timingLog("accept-verify-superseded offerId=$previous by=$recordId platform=${platform.wireName}",
                )
            }
        }
        if (endIfSuperseded(action, recordId, platform, executedAt, attempt)) return
        if (ocrVerify || VerificationRetryPolicy.isNodeOcrAttempt(attempt)) {
            verifyOnMain(action, recordId, platform, executedAt, attempt, ocrVerify, offerWindowId)
            return
        }
        val posted = verifyHandler.post {
            if (destroyed) return@post
            val read = readPlatformTexts(platform)
            if (destroyed) return@post
            handler.post {
                onVerificationRead(read, action, recordId, platform, executedAt, attempt, offerWindowId)
            }
        }
        if (!posted) verifyOnMain(action, recordId, platform, executedAt, attempt, ocrVerify, offerWindowId)
    }

    // ---- Driver-accept confirmation (2026-12-19, ManualAcceptancePolicy) ----

    /**
     * Starts a bounded watch for [recordId]. The baseline (was the platform
     * already showing an in-trip screen?) is read off the main thread first.
     */
    private fun beginManualAcceptanceWatch(
        recordId: String,
        platform: RidePlatform,
        action: String?,
        offerWindowId: Int?,
        origin: ManualAcceptancePolicy.Origin,
    ) {
        if (destroyed) return
        val label = action?.takeIf { it.isNotBlank() } ?: DEFAULT_MANUAL_ACTION
        val posted = verifyHandler.post {
            if (destroyed) return@post
            val read = readPlatformTexts(platform)
            handler.post { startManualWatch(read, recordId, platform, label, offerWindowId, origin) }
        }
        if (!posted) timingLog("manual-accept-watch-skipped offerId=$recordId reason=verify_thread_gone")
    }

    private fun startManualWatch(
        read: VerifyRead,
        recordId: String,
        platform: RidePlatform,
        action: String,
        offerWindowId: Int?,
        origin: ManualAcceptancePolicy.Origin,
    ) {
        if (destroyed) return
        // A newer post-tap check for this record already owns the result.
        if (verificationSessions.status(platform, recordId) == VerificationSessions.Status.ACTIVE) return
        val now = SystemClock.elapsedRealtime()
        read.windows.forEach { (windowId, _) -> windowFirstSeen.note(windowId, read.startedAt) }
        // Fail closed: an unreadable baseline counts as "already in trip".
        val baseline = read.error != null ||
            ManualAcceptancePolicy.baselineConfirmed(platform, read.windows.map { it.second })
        val watch = ManualAcceptancePolicy.start(
            recordId, platform, action, offerWindowId, origin, now, baseline,
        )
        manualWatches.begin(watch)?.let { previous ->
            timingLog("manual-accept-watch-end offerId=${previous.recordId} " +
                    "result=${ManualAcceptancePolicy.Result.SUPERSEDED.wire} by=$recordId")
        }
        timingLog("manual-accept-watch-start offerId=$recordId platform=${platform.wireName} " +
                "origin=${origin.wire} baselineConfirmed=$baseline windows=${read.windows.size} " +
                "windowMs=${ManualAcceptancePolicy.WATCH_WINDOW_MS}")
        handler.postDelayed({ pollManualWatch(platform, recordId) }, ManualAcceptancePolicy.POLL_INTERVAL_MS)
    }

    private fun pollManualWatch(platform: RidePlatform, recordId: String) {
        if (destroyed) return
        val watch = manualWatches.get(platform)?.takeIf { it.recordId == recordId } ?: return
        val now = SystemClock.elapsedRealtime()
        if (verificationSessions.hasActive(platform)) {
            // ShyBlack's own post-tap check owns this platform's screen; wait.
            if (now >= watch.deadline) {
                finishManualWatch(watch, ManualAcceptancePolicy.Result.NO_ACCEPTANCE_OBSERVED, "a11y")
            } else {
                handler.postDelayed({ pollManualWatch(platform, recordId) }, ManualAcceptancePolicy.POLL_INTERVAL_MS)
            }
            return
        }
        val posted = verifyHandler.post {
            if (destroyed) return@post
            val read = readPlatformTexts(platform)
            handler.post { onManualRead(read, platform, recordId) }
        }
        if (!posted) finishManualWatch(watch, ManualAcceptancePolicy.Result.NO_ACCEPTANCE_OBSERVED, "a11y")
    }

    private fun onManualRead(read: VerifyRead, platform: RidePlatform, recordId: String) {
        if (destroyed) return
        val watch = manualWatches.get(platform)?.takeIf { it.recordId == recordId } ?: return
        val now = SystemClock.elapsedRealtime()
        if (read.error != null) {
            applyManualOutcome(watch, AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING, "read_error", now)
            return
        }
        read.windows.forEach { (windowId, _) -> windowFirstSeen.note(windowId, read.startedAt) }
        val texts = read.windows.map { it.second }
        fun mayConfirm(windowId: Int?) = ConfirmationWindowPolicy.mayConfirm(
            windowId = windowId,
            offerWindowId = watch.offerWindowId,
            firstSeenAt = windowId?.let { windowFirstSeen.firstSeenAt(it) },
            actionAt = watch.startedAt,
        )
        val confirmable = read.windows.filter { (windowId, _) -> mayConfirm(windowId) }.map { it.second }
        val a11y = AcceptanceConfirmationPolicy.classify(platform, texts, watch.action, confirmable)
        val detectionOcrBusy = ocrTracker.inFlight ||
            now - lastScreenshotAt < ManualAcceptancePolicy.DETECTION_OCR_QUIET_MS
        if (ManualAcceptancePolicy.mayOcr(watch, now, texts.size, a11y, detectionOcrBusy)) {
            // Uber's screens carry little accessibility text: OCR the platform's
            // own window region (same scope as post-tap verification).
            val ocrWatch = watch.copy(lastOcrAt = now)
            manualWatches.update(ocrWatch)
            val captured = inspectRelevantWindows()
            captured.roots.forEach { it.actionNode?.recycle() }
            val plan = OcrTargetSelector.select(
                WindowInspectionPolicy.ocrCandidates(captured.ocrCandidates, setOf(platform)),
                displayBounds()?.toWindowRect(),
            )
            if (plan != null && plan.platform == platform) {
                ocrRegion(plan.crop.toRect(), plan.masks.map { it.toRect() }) { ok, _, text, _, _ ->
                    val current = manualWatches.get(platform)?.takeIf { it.recordId == recordId }
                        ?: return@ocrRegion
                    val outcome = if (ok && text != null) {
                        AcceptanceConfirmationPolicy.classify(
                            platform,
                            texts + text,
                            current.action,
                            if (mayConfirm(plan.candidateWindowId)) confirmable + text else confirmable,
                        )
                    } else {
                        a11y
                    }
                    applyManualOutcome(current, outcome, if (ok) "ocr" else "a11y", SystemClock.elapsedRealtime())
                }
                return
            }
            applyManualOutcome(ocrWatch, a11y, "a11y", now)
            return
        }
        applyManualOutcome(watch, a11y, "a11y", now)
    }

    private fun applyManualOutcome(
        watch: ManualAcceptancePolicy.Watch,
        outcome: AcceptanceConfirmationPolicy.Outcome,
        source: String,
        now: Long,
    ) {
        if (!manualWatches.isActive(watch.platform, watch.recordId)) return
        val step = ManualAcceptancePolicy.observe(watch, outcome, now)
        manualWatches.update(step.watch)
        if (step.result == ManualAcceptancePolicy.Result.PENDING) {
            handler.postDelayed(
                { pollManualWatch(watch.platform, watch.recordId) },
                ManualAcceptancePolicy.POLL_INTERVAL_MS,
            )
            return
        }
        finishManualWatch(step.watch, step.result, source)
    }

    private fun finishManualWatch(
        watch: ManualAcceptancePolicy.Watch,
        result: ManualAcceptancePolicy.Result,
        source: String,
    ) {
        manualWatches.end(watch.platform, watch.recordId)
        val watchedMs = SystemClock.elapsedRealtime() - watch.startedAt
        timingLog("manual-accept-watch-end offerId=${watch.recordId} platform=${watch.platform.wireName} " +
                "origin=${watch.origin.wire} result=${result.wire} source=$source polls=${watch.polls} " +
                "watchedMs=$watchedMs")
        if (result != ManualAcceptancePolicy.Result.DRIVER_CONFIRMED) return
        if (targetIndicator.isShowingFor(watch.recordId)) targetIndicator.hideBox(watch.recordId)
        val detail = StateEventDetail(
            stage = OutcomeStage.VERIFICATION,
            reason = "driver_accept_confirmed",
            verificationSource = StateEventDetail.sanitize(source),
            verificationResult = AcceptanceConfirmationPolicy.Outcome.CONFIRMED.name,
            evidence = "actor=${ManualAcceptancePolicy.driverActor(watch.origin)} origin=${watch.origin.wire} " +
                "polls=${watch.polls} watchedMs=$watchedMs",
        )
        worker.execute {
            store.updatePendingAcceptanceState(
                watch.recordId,
                AcceptanceLifecycle.DRIVER_ACCEPTED_CONFIRMED.wireName,
                detail,
            )
        }
    }

    /**
     * Main thread. ShyBlack's tap was delivered but the offer is still on
     * screen: the platform ignored it. Tell the driver immediately and watch
     * for their own acceptance.
     */
    private fun onTapIgnored(recordId: String, platform: RidePlatform, action: String) {
        if (destroyed) return
        val settings = store.loadSettings()
        val status = if (!settings.notificationsEnabled || !store.isMonitoringActive()) {
            OfferNotificationPolicy.Status.DISABLED_IN_SETTINGS
        } else {
            NotificationHelper.showTapIgnoredAlert(
                this,
                platform,
                NotificationHelper.tapIgnoredNotificationId(OfferNotificationPolicy.notificationId("", recordId)),
            )
        }
        timingLog("tap-ignored-alert offerId=$recordId platform=${platform.wireName} status=${status.wire}")
        beginManualAcceptanceWatch(
            recordId = recordId,
            platform = platform,
            action = action,
            offerWindowId = tappedOfferWindows.remove(recordId),
            origin = ManualAcceptancePolicy.Origin.AFTER_IGNORED_TAP,
        )
    }

    /** Fix 2: what the off-main reader saw (window id → normalized text). */
    private class VerifyRead(
        val windows: List<Pair<Int, String>>,
        val startedAt: Long,
        val error: String?,
    )

    /**
     * Fix 2: runs on [verifyThread]. Reads only windows whose root belongs to
     * [platform] (never ShyBlack's own or another app's text), and touches no
     * main-thread state. Accessibility node calls are thread-safe IPC.
     */
    private fun readPlatformTexts(platform: RidePlatform): VerifyRead {
        val startedAt = SystemClock.elapsedRealtime()
        val found = mutableListOf<Pair<Int, String>>()
        val seen = mutableSetOf<Int>()
        fun readRoot(windowId: Int, root: AccessibilityNodeInfo) {
            val packageName = root.packageName?.toString()?.trim()?.lowercase()
            if (RidePlatform.fromPackage(packageName) != platform || isSelfPackage(packageName)) return
            if (!seen.add(windowId)) return
            val builder = StringBuilder()
            collectText(root, builder, 0, onConfirmNode = {}, onActionNode = { _, _ -> })
            found += windowId to TextNormalizer.normalize(builder.toString())
        }
        return try {
            for (window in windows.orEmpty()) {
                try {
                    val root = window.root ?: continue
                    try {
                        readRoot(window.id, root)
                    } finally {
                        root.recycle()
                    }
                } finally {
                    window.recycle()
                }
            }
            rootInActiveWindow?.let { active ->
                try {
                    readRoot(active.windowId, active)
                } finally {
                    active.recycle()
                }
            }
            VerifyRead(found, startedAt, null)
        } catch (error: Exception) {
            VerifyRead(emptyList(), startedAt, error.javaClass.simpleName)
        }
    }

    /** Fix 2: main thread, after an off-main read. Classification only. */
    private fun onVerificationRead(
        read: VerifyRead,
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedAt: Long,
        attempt: Int,
        offerWindowId: Int?,
    ) {
        if (destroyed) return
        if (endIfSuperseded(action, recordId, platform, executedAt, attempt)) return
        if (read.error != null) {
            // Never guess from a failed read: fall back to the original path.
            timingLog("accept-verify-read-error offerId=$recordId error=${read.error}")
            verifyOnMain(action, recordId, platform, executedAt, attempt, false, offerWindowId)
            return
        }
        read.windows.forEach { (windowId, _) -> windowFirstSeen.note(windowId, read.startedAt) }
        val texts = read.windows.map { it.second }
        val confirmable = read.windows.filter { (windowId, _) ->
            ConfirmationWindowPolicy.mayConfirm(
                windowId = windowId,
                offerWindowId = offerWindowId,
                firstSeenAt = windowFirstSeen.firstSeenAt(windowId),
                actionAt = executedAt,
            )
        }.map { it.second }
        val outcome = AcceptanceConfirmationPolicy.classify(platform, texts, action, confirmable)
        logFailurePhrase(recordId, texts, "a11y")
        completeVerify(
            outcome, action, recordId, platform, executedAt, attempt,
            read.startedAt, texts.size, source = "a11y", ocrVerify = false,
            offerWindowId = offerWindowId, offMain = true,
        )
    }

    /**
     * Fix 2: a check whose platform screen now belongs to a newer tap ends
     * here, once, as "result unknown". Returns true when it ended.
     */
    private fun endIfSuperseded(
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedAt: Long,
        attempt: Int,
    ): Boolean {
        if (verificationSessions.status(platform, recordId) != VerificationSessions.Status.SUPERSEDED) {
            return false
        }
        verificationSessions.end(platform, recordId)
        val executedToObservedMs = SystemClock.elapsedRealtime() - executedAt
        if (targetIndicator.isShowingFor(recordId)) {
            targetIndicator.hideBox(recordId)
            targetIndicator.update(recordId, "verify #${attempt + 1}: newer tap — result unknown  FINAL")
        }
        timingLog("accept-verify offerId=$recordId action=$action outcome=UNVERIFIED final=true " +
                "reason=${VerificationRetryPolicy.REASON_SUPERSEDED} " +
                "executedToObservedMs=$executedToObservedMs attempt=$attempt",
        )
        finalizeVerification(
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
            VerificationRetryPolicy.REASON_SUPERSEDED,
            action, recordId, platform, executedToObservedMs, attempt,
            windowCount = 0, source = "none", learnUber = false,
        )
        return true
    }

    private fun verifyOnMain(
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedAt: Long,
        attempt: Int,
        ocrVerify: Boolean,
        offerWindowId: Int?,
    ) {
        val verifyStart = SystemClock.elapsedRealtime()
        val captured = inspectRelevantWindows()
        val roots = captured.roots
        val platformRoots = roots.filter { it.platform == platform }
        val platformTexts = platformRoots.map { it.text }
        fun mayConfirm(windowId: Int?) = ConfirmationWindowPolicy.mayConfirm(
            windowId = windowId,
            offerWindowId = offerWindowId,
            firstSeenAt = windowId?.let { windowFirstSeen.firstSeenAt(it) },
            actionAt = executedAt,
        )
        val confirmableTexts = platformRoots.filter { mayConfirm(it.windowId) }.map { it.text }
        val a11yOutcome = AcceptanceConfirmationPolicy.classify(
            platform, platformTexts, action, confirmableTexts,
        )
        logFailurePhrase(recordId, platformTexts, "a11y")
        roots.forEach { it.actionNode?.recycle() }
        // Uber's offer card has no accessibility text: after a gesture, OCR
        // only the offer platform's own window region (M4 scope unchanged).
        // Node path: a visible window whose text proves nothing is OCR'd on a
        // few attempts only (VerificationRetryPolicy.shouldOcrVerify).
        if (VerificationRetryPolicy.shouldOcrVerify(
                gestureOcr = ocrVerify,
                outcome = a11yOutcome,
                platformWindowCount = platformTexts.size,
                attempt = attempt,
            )
        ) {
            val plan = OcrTargetSelector.select(
                WindowInspectionPolicy.ocrCandidates(captured.ocrCandidates, setOf(platform)),
                displayBounds()?.toWindowRect(),
            )
            if (plan != null && plan.platform == platform) {
                ocrRegion(plan.crop.toRect(), plan.masks.map { it.toRect() }) { ok, _, text, _, _ ->
                    if (ok && text != null) logFailurePhrase(recordId, listOf(text), "ocr")
                    val outcome = if (ok && text != null) {
                        AcceptanceConfirmationPolicy.classify(
                            platform,
                            platformTexts + text,
                            action,
                            if (mayConfirm(plan.candidateWindowId)) confirmableTexts + text else confirmableTexts,
                        )
                    } else {
                        a11yOutcome
                    }
                    completeVerify(
                        outcome, action, recordId, platform, executedAt, attempt,
                        verifyStart, platformTexts.size, source = if (ok) "ocr" else "a11y",
                        ocrVerify = ocrVerify, offerWindowId = offerWindowId,
                    )
                }
                return
            }
        }
        completeVerify(
            a11yOutcome, action, recordId, platform, executedAt, attempt,
            verifyStart, platformTexts.size, source = "a11y", ocrVerify = ocrVerify,
            offerWindowId = offerWindowId,
        )
    }

    /** Fix 3: a timing line to logcat and to the bounded offer journal. */
    private fun timingLog(message: String) {
        Log.i(TIMING_TAG, message)
        journal?.recordLogLine(message)
    }

    /** Fix 3: a diagnostic line that is also offer evidence (journaled). */
    private fun diagJournalLog(message: String) {
        Log.i(DIAG_TAG, message)
        journal?.recordLogLine(message)
    }

    /** L3 (diagnostics only): which fixed failure phrase ended an attempt. */
    private fun logFailurePhrase(recordId: String, texts: List<String>, source: String) {
        val phrase = texts.firstNotNullOfOrNull { AcceptanceConfirmationPolicy.failurePhrase(it) }
            ?: return
        timingLog("accept-verify-failure-phrase offerId=$recordId phrase=\"$phrase\" source=$source")
    }

    private fun completeVerify(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedAt: Long,
        attempt: Int,
        verifyStart: Long,
        windowCount: Int,
        source: String,
        ocrVerify: Boolean = true,
        offerWindowId: Int? = null,
        offMain: Boolean = false,
    ) {
        if (destroyed) return
        if (endIfSuperseded(action, recordId, platform, executedAt, attempt)) return
        val outcome = if (
            platform == RidePlatform.RAPIDO &&
            outcome != AcceptanceConfirmationPolicy.Outcome.CONFIRMED &&
            outcome != AcceptanceConfirmationPolicy.Outcome.FAILED &&
            AcceptedScreenEvidence.confirmsTap(rapidoInOrderOpenedAt, executedAt)
        ) {
            timingLog("accept-verify-screen-evidence offerId=$recordId evidence=${AcceptedScreenEvidence.EVIDENCE} " +
                "openedAfterTapMs=${rapidoInOrderOpenedAt?.let { it - executedAt }}",
            )
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED
        } else {
            outcome
        }
        // The screen is usually mid-transition right after the tap, so both
        // STILL_OFFERING and UNVERIFIED are re-polled; CONFIRMED and FAILED are
        // final immediately. Cadence: VerificationRetryPolicy (300 ms fast, 2 s late).
        val executedToObservedMs = verifyStart - executedAt
        val retryDelayMs = VerificationRetryPolicy.nextDelayMs(
            outcome = outcome,
            attempt = attempt,
            platformWindowCount = windowCount,
            sinceActionMs = executedToObservedMs,
        )
        val retry = retryDelayMs != null
        val duration = SystemClock.elapsedRealtime() - verifyStart
        if (targetIndicator.isShowingFor(recordId)) {
            // The box marks a live target only; once the offer is no longer
            // seen on screen it is removed (the strip keeps the history).
            val targetVisible = outcome == AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING
            if (!targetVisible) targetIndicator.hideBox(recordId)
            targetIndicator.update(
                recordId,
                "verify #${attempt + 1} +${executedToObservedMs}ms: $outcome ($source)" +
                    (if (!targetVisible) "  target gone" else "") +
                    if (!retry) "  FINAL" else "",
            )
        }
        timingLog("accept-verify offerId=$recordId action=$action outcome=$outcome " +
                "final=${!retry} executedToObservedMs=$executedToObservedMs " +
                "verifyMs=$duration attempt=$attempt windows=$windowCount source=$source" +
                (if (offMain) " offMain=true" else "") +
                if (!retry) " reason=${VerificationRetryPolicy.finalReason(outcome)}" else "",
        )
        if (retryDelayMs != null) {
            handler.postDelayed(
                { verifyAcceptAction(action, recordId, platform, executedAt, attempt + 1, ocrVerify, offerWindowId) },
                retryDelayMs,
            )
            return
        }
        verificationSessions.end(platform, recordId)
        finalizeVerification(
            outcome, VerificationRetryPolicy.finalReason(outcome),
            action, recordId, platform, executedToObservedMs, attempt,
            windowCount, source, learnUber = true,
        )
    }

    /** The final record of a result check (worker thread). */
    private fun finalizeVerification(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        reason: String,
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedToObservedMs: Long,
        attempt: Int,
        windowCount: Int,
        source: String,
        learnUber: Boolean,
    ) {
        timelineResult(recordId, "${outcome.name}:$reason")
        if (destroyed) return
        try {
            worker.execute { finalizeOnWorker(outcome, reason, action, recordId, platform, executedToObservedMs, attempt, windowCount, source, learnUber) }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Service shutting down: the record keeps its last durable state.
            timingLog("accept-verify-dropped offerId=$recordId reason=service_stopping")
        }
    }

    private fun finalizeOnWorker(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        reason: String,
        action: String,
        recordId: String,
        platform: RidePlatform,
        executedToObservedMs: Long,
        attempt: Int,
        windowCount: Int,
        source: String,
        learnUber: Boolean,
    ) {
        run {
            // AR1: only an explicit platform failure ends the claim early; any
            // other final outcome keeps it until the offer is gone.
            if (ActionClaimLifecyclePolicy.releaseAfterVerification(outcome)) {
                releaseActionClaim(recordId, "verify_${outcome.name.lowercase()}")
            } else {
                heldActionClaims.remove(recordId)
            }
            if (learnUber && platform == RidePlatform.UBER) {
                // UC1: learn whether Uber honours the taps it receives.
                val version = uberVersionCode()
                val method = uberTapMethods.remove(recordId) ?: ActionProvider.ACCESSIBILITY.wireName
                val next = UberInteractionCapabilityPolicy.afterVerification(
                    store.uberCapabilityState(method), platform, version, outcome,
                )
                store.saveUberCapabilityState(next, method)
                timingLog("uber-capability offerId=$recordId method=$method outcome=$outcome streak=${next.rejectedStreak} " +
                        "versionCode=$version capability=" +
                        UberInteractionCapabilityPolicy.capability(next, platform, version),
                )
            }
            // 2026-12-19: the acceptance verifier decides the final state.
            // Lifecycle result is the same as AcceptancePipeline.verificationState
            // (tested); the verdict adds EXPIRED / PLATFORM_IGNORED / UNKNOWN.
            val verdict = com.shyblack.shyblack_smart_ride_accepter.action.RideAcceptanceVerifier.finalVerdict(
                outcome = outcome,
                executedToObservedMs = executedToObservedMs,
                platformWindowCount = windowCount,
            )
            val state = verdict.verdict.lifecycle
            // 2026-12-19: Uber/Ola were seen ignoring accessibility input, so a
            // confirmation inside the window may be the driver's own tap.
            val actorAmbiguous = verdict.verdict ==
                com.shyblack.shyblack_smart_ride_accepter.action.RideAcceptanceVerifier.Verdict.CONFIRMED &&
                ManualAcceptancePolicy.actorAmbiguous(platform)
            timingLog("accept-verdict offerId=$recordId outcome=$outcome verdict=${verdict.verdict} " +
                    "status=${verdict.verdict.status} evidence=${verdict.evidence} state=${state.wireName} " +
                    "actor=${if (actorAmbiguous) "ambiguous" else "shyblack"}",
            )
            if (verdict.verdict ==
                com.shyblack.shyblack_smart_ride_accepter.action.RideAcceptanceVerifier.Verdict.PLATFORM_IGNORED
            ) {
                handler.post { onTapIgnored(recordId, platform, action) }
            }
            store.updatePendingAcceptanceState(
                recordId,
                state.wireName,
                StateEventDetail(
                    stage = OutcomeStage.VERIFICATION,
                    reason = reason,
                    verificationSource = StateEventDetail.sanitize(source),
                    verificationResult = outcome.name,
                    evidence = "attempt=$attempt executedToObservedMs=$executedToObservedMs " +
                        "windows=$windowCount verdict=${verdict.verdict.name} " +
                        "verdictEvidence=${verdict.evidence}" +
                        if (actorAmbiguous) " actor=ambiguous_platform_ignores_a11y_input" else "",
                ),
            )
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "verify:${reason.removePrefix("verify_")}:$action:" +
                    "executedToObservedMs=$executedToObservedMs attempt=$attempt",
            )
        }
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val labelBounds = Rect().also { node.getBoundsInScreen(it) }
        var current: AccessibilityNodeInfo? = node.parent
        var depth = 1
        while (current != null && depth <= CLICKABLE_ANCESTOR_MAX_DEPTH) {
            if (current.isClickable) {
                val bounds = Rect().also { current!!.getBoundsInScreen(it) }
                return if (current.isVisibleToUser &&
                    current.isEnabled &&
                    bounds.contains(labelBounds)
                ) {
                    current
                } else {
                    current.recycle()
                    null
                }
            }
            val parent = current.parent
            current.recycle()
            current = parent
            depth++
        }
        current?.recycle()
        return null
    }

    private fun collectText(
        node: AccessibilityNodeInfo,
        output: StringBuilder,
        depth: Int,
        onConfirmNode: () -> Unit,
        onActionNode: (String, AccessibilityNodeInfo) -> Unit,
        onTextPiece: ((RapidoMultiCardPolicy.TextPiece) -> Unit)? = null,
        adapter: OfferAdapter? = null,
    ) {
        if (output.length >= MAX_TEXT_LENGTH || depth > MAX_DEPTH) return
        if (node.isPassword) return

        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        // The platform adapter matches the accept label (same ActionLabelPolicy
        // for Rapido, Uber and Ola); without one, the shared policy.
        val label = adapter?.acceptLabel(text, description, MAX_ACTION_LABEL_LENGTH)
            ?: if (adapter == null) ActionLabelPolicy.labelForNode(text, description, MAX_ACTION_LABEL_LENGTH) else null
        // Only a real, clickable, enabled control counts as the Confirm/Match
        // button. Long sentences that happen to contain "confirm" must not
        // qualify, and disabled controls must never be tapped.
        if (node.isVisibleToUser && node.isEnabled && node.isClickable && label != null) {
            onConfirmNode()
            onActionNode(label, node)
        } else if (node.isVisibleToUser && label != null) {
            // Many driver apps draw the "Accept"/"Match" text in a plain text
            // view inside a clickable container. Use the nearest clickable,
            // enabled, visible ancestor that fully contains the label.
            clickableAncestor(node)?.let { ancestor ->
                try {
                    onConfirmNode()
                    onActionNode(label, ancestor)
                } finally {
                    ancestor.recycle()
                }
            }
        }
        if (node.isVisibleToUser) {
            appendText(output, node.text)
            appendText(output, node.contentDescription)
            appendText(output, node.hintText)
            // Rapido multi-order split: the same visible text, with where it is.
            if (onTextPiece != null && (text.isNotBlank() || description.isNotBlank())) {
                val rect = Rect().also { node.getBoundsInScreen(it) }
                val pieceText = listOf(text, description).filter { it.isNotBlank() }.distinct().joinToString("\n")
                onTextPiece(RapidoMultiCardPolicy.TextPiece(pieceText, rect.toCardBox()))
            }
        }

        for (index in 0 until node.childCount) {
            // SP3 (2026-12-15): when a child is not cached, fetch its whole
            // subtree in the same call (up to Android's 50-node prefetch cap)
            // so the next children come from the cache instead of one IPC each.
            // REAL DEVICE 1.0.19: reading the 35-node Ola card took p50 19 ms.
            // The nodes read are identical; only how many are fetched per call changes.
            val child = (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    node.getChild(index, AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_DEPTH_FIRST)
                } else {
                    node.getChild(index)
                }
                ) ?: continue
            try {
                collectText(
                    child,
                    output,
                    depth + 1,
                    onConfirmNode,
                    onActionNode,
                    onTextPiece,
                    adapter,
                )
            } finally {
                // Action candidates are copied by onActionNode, so every
                // traversal-owned child can and must be released here.
                child.recycle()
            }
        }
    }

    /**
     * Rapido multi-order (RapidoMultiCardPolicy): finds each Accept button's
     * card, judges each card with the normal evaluator and returns the chosen
     * button with its card text, or null (stay ambiguous, nothing tapped).
     * Logs counts and indexes only, never screen text.
     */
    private fun pickRapidoCard(
        candidates: List<ActionTargetSelector.Candidate<AccessibilityNodeInfo>>,
        pieces: List<RapidoMultiCardPolicy.TextPiece>,
        settings: MonitoringSettings,
        windowId: Int,
    ): Pair<ActionTargetSelector.Candidate<AccessibilityNodeInfo>, String>? {
        val distinct = candidates.distinctBy { it.boundsKey }
        val buttons = distinct.map { c -> Rect().also { c.handle.getBoundsInScreen(it) }.toCardBox() }
        val containers = distinct.indices.map { i -> cardContainer(distinct[i].handle, buttons, i) }
        val cards = RapidoMultiCardPolicy.split(buttons, containers, pieces)
        if (cards == null) {
            rapidoTargetChanges.changed(-windowId - 1, "split-failed|${buttons.size}")?.let {
                Log.i(DIAG_TAG, "rapido-multi-card result=split-failed buttons=${buttons.size} window=$windowId")
            }
            return null
        }
        val verdicts = cards.map { card ->
            val evaluation = OfferEvaluator.evaluate(
                text = TextNormalizer.normalize(card.text),
                platform = RidePlatform.RAPIDO,
                uberDetails = null,
                minimumFarePaise = settings.minimumFarePaiseFor(RidePlatform.RAPIDO),
                maxPickupDistanceKm = settings.maxPickupKmFor(RidePlatform.RAPIDO),
                ocrSource = false,
            )
            RapidoMultiCardPolicy.Verdict(
                buttonIndex = card.buttonIndex,
                eligibility = evaluation.eligibility,
                farePaise = evaluation.reading.farePaise,
                pickupKm = evaluation.pickup.distanceKm,
                top = card.box.top,
            )
        }
        val chosen = RapidoMultiCardPolicy.choose(verdicts) ?: return null
        val summary = verdicts.joinToString(",") { "${it.buttonIndex}:${it.eligibility.wireName}" }
        rapidoTargetChanges.changed(-windowId - 1, "chosen|${chosen.buttonIndex}|$summary")?.let {
            Log.i(
                DIAG_TAG,
                "rapido-multi-card result=split cards=${cards.size} chosen=${chosen.buttonIndex} " +
                    "verdicts=[$summary] window=$windowId",
            )
        }
        return distinct[chosen.buttonIndex] to cards[chosen.buttonIndex].text
    }

    /** Largest ancestor of [button] (max 12 levels) that holds no other Accept button. */
    private fun cardContainer(
        button: AccessibilityNodeInfo,
        buttons: List<RapidoMultiCardPolicy.Box>,
        self: Int,
    ): RapidoMultiCardPolicy.Box? {
        val owned = mutableListOf<AccessibilityNodeInfo>()
        try {
            var current = button
            var best = Rect().also { button.getBoundsInScreen(it) }.toCardBox()
            repeat(MAX_CARD_DEPTH) {
                val parent = current.parent ?: return best
                owned += parent
                val box = Rect().also { parent.getBoundsInScreen(it) }.toCardBox()
                if (buttons.withIndex().any { (j, b) -> j != self && box.containsCentreOf(b) }) return best
                best = box
                current = parent
            }
            return best
        } catch (_: Exception) {
            return null
        } finally {
            owned.forEach { runCatching { it.recycle() } }
        }
    }

    private fun Rect.toCardBox() = RapidoMultiCardPolicy.Box(left, top, right, bottom)

    /**
     * RAPIDO FIRST target diagnostics (no screen text: the label is an
     * allowlisted control word; bounds, class and flags only).
     */
    private fun logRapidoTarget(
        selection: ActionTargetSelector.Result<AccessibilityNodeInfo>,
        candidates: List<ActionTargetSelector.Candidate<AccessibilityNodeInfo>>,
        windowId: Int,
    ) {
        val result = when (selection) {
            is ActionTargetSelector.Result.Selected -> "selected"
            is ActionTargetSelector.Result.Ambiguous -> "ambiguous:${selection.count}"
            else -> "none"
        }
        val detail = candidates.distinctBy { it.boundsKey }.joinToString(";") { c ->
            val n = c.handle
            "label=${c.label} class=${n.className?.toString()?.substringAfterLast('.')} " +
                "clickable=${n.isClickable} enabled=${n.isEnabled} visible=${n.isVisibleToUser} " +
                "hasText=${!n.text.isNullOrBlank()} hasDesc=${!n.contentDescription.isNullOrBlank()} " +
                "bounds=${c.boundsKey}"
        }
        // Fix 3: the same selection is re-logged on every pass; log changes only.
        val repeats = rapidoTargetChanges.changed(windowId, "$result|$detail") ?: return
        Log.i(
            DIAG_TAG,
            "rapido-target result=$result window=$windowId candidates=[$detail]" +
                if (repeats > 0) " unchangedRepeats=$repeats" else "",
        )
    }

    private fun actionLabelFor(combined: String): String? =
        ActionLabelPolicy.labelFor(combined, MAX_ACTION_LABEL_LENGTH)

    private fun appendText(output: StringBuilder, value: CharSequence?) {
        if (value.isNullOrBlank()) return
        if (output.length + value.length + 1 > MAX_TEXT_LENGTH) return
        output.append(value).append('\n')
    }

    private fun isRelevantEvent(eventType: Int): Boolean {
        val mask =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or
                AccessibilityEvent.TYPE_VIEW_CLICKED
        return (eventType and mask) != 0
    }

    companion object {
        /** Accept-control word used when the offer's own label was not read. */
        private const val DEFAULT_MANUAL_ACTION = "accept"

        @Volatile
        private var instance: ShyBlackAccessibilityService? = null

        /** Process-wide screen-state instrumentation (see ScreenContextTracker). */
        val screenContext = ScreenContextTracker()

        @Volatile
        private var screenContextRestored = false

        /** True only while a live service instance is bound in this process. */
        fun isBound(): Boolean = instance != null

        private val ACCESSIBILITY_EVENT_TYPES =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or
                AccessibilityEvent.TYPE_VIEW_CLICKED

        private val ACCESSIBILITY_FLAGS =
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS

        private const val RETRY_SETTLE_MS = 80L
        private const val ACCEPTANCE_VERIFY_DELAY_MS = 200L
        private const val ANCESTOR_LABEL_SEARCH_DEPTH = 4
        private const val CLICKABLE_ANCESTOR_MAX_DEPTH = 3
        // A normal single finger tap (~100 ms down/up), well below long-press.
        private const val GESTURE_TAP_DURATION_MS = 100L
        private const val UBER_TAP_DURATION_MS = 300L
        /** Fast tap press, every platform (owner request 2026-12-24). */
        private const val FAST_TAP_PRESS_MS = 50L
        /** Fix 4: driver highlight polling, maximum lifetime and post-close linger. */
        // takeScreenshot() rejects calls closer than ~333 ms apart.
        private const val SCREENSHOT_MIN_INTERVAL_MS = 350L
        private const val MAX_CONFIRMATION_ATTEMPTS = 2
        private const val PANEL_HIDE_FOR_TAP_MS = 12_000L
        private const val MAX_CARD_DEPTH = 12
        private const val MAX_NODE_SCAN = 800
        private const val AUTO_REJECT_ATTEMPTS = 3
        private const val AUTO_REJECT_RETRY_MS = 300L
        private const val AUTO_REJECT_MEMORY_MS = 60_000L
        private const val CLICKER_LABEL_WINDOW_MS = 30_000L
        const val AUTO_REJECT_METHOD = "auto_reject"
        const val AUTO_REJECTED_REASON = "auto_rejected"
        const val MULTICLICKER_METHOD = "multiclicker"
        private const val MAX_TRACKED_DISPATCHES = 200
        private const val MAX_ACTION_LABEL_LENGTH = 24
        private const val MIN_ACTION_TARGET_WIDTH = 24
        private const val MIN_ACTION_TARGET_HEIGHT = 12
        private const val MAX_CAPTURE_ATTEMPTS = 3
        private const val SECURE_EXIT_GRACE_MS = 300L
        private const val SERVICE_RECONCILE_DELAY_MS = 600L
        // Latency: 0 = deliver events as they happen. Non-ride apps are still
        // throttled in onAccessibilityEvent (EVENT_CAPTURE_MIN_INTERVAL_MS).
        private const val NOTIFICATION_TIMEOUT_MS = 0L

        /** D1: dispatch refused because this offer already had an action. */
        const val SINGLE_FLIGHT_REFUSED_REASON = ActionClaimLifecyclePolicy.REFUSED_REASON
        private const val SIGNATURE_DEDUPE_MS = 20_000L
        private const val PERIODIC_INSPECTION_MS = 800L
        private const val EVENT_CAPTURE_MIN_INTERVAL_MS = 800L
        private const val OCR_MIN_INTERVAL_MS = 1_500L
        private const val WINDOW_LOG_INTERVAL_MS = 2_000L
        private const val OCR_TIMEOUT_MS = 6_000L
        private const val SERVICE_HEAL_INTERVAL_MS = 30_000L
        private const val OCR_MIN_CROP_PX = 32
        private const val OCR_MIN_WIDTH_PX = 300
        private const val OCR_MIN_HEIGHT_PX = 120
        private const val MAX_TEXT_LENGTH = 6_000
        private const val MAX_DEPTH = 48
        private const val MIN_TEXT_LENGTH = 6
        private const val TIMING_TAG = "ShyBlackTiming"
        private const val OLA_PROBE_MAX_NODES = 400
        private const val EVENT_LATE_OUTLIER_MS = 1_000L
        private const val INSPECTION_OUTLIER_MS = 200L
        private const val DIAG_TAG = "ShyBlackDiag"
        private const val TAG_PROVIDER = "ShyBlackProvider"
        private const val SLOW_EVENT_DELIVERY_LOG_MS = 100L
        private const val SLOW_INSPECTION_LOG_MS = 40L
        private const val AUTO_ACCEPT_TEST_TAG = "ShyBlackAutoAcceptTest"

        fun refreshEventFilter() {
            instance?.applyServiceInfo()
        }

        fun onUpiProtectionChanged() {
            instance?.handleUpiProtectionChanged()
        }
    }
}
