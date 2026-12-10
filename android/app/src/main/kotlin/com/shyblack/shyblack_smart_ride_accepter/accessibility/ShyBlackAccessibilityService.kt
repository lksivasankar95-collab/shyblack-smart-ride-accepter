package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppSession
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringActions
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringForegroundService
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import io.flutter.plugin.common.EventChannel
import java.util.UUID
import java.util.concurrent.Executors

@Suppress("DEPRECATION")
class ShyBlackAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val store by lazy { DetectionStore(this) }
    private val guard = OfferIntakeGuard()
    private val cadence = DetectionCadence(
        tickIntervalMs = PERIODIC_INSPECTION_MS,
        ocrMinIntervalMs = OCR_MIN_INTERVAL_MS,
    )
    private val signatureDedupe = SignatureDedupe(SIGNATURE_DEDUPE_MS)
    private var textRecognizer: TextRecognizer? = null
    private var ocrInFlight = false
    private var scheduled: Runnable? = null
    private var secureExit: Runnable? = null
    private var securePackage: String? = null
    private var eventGeneration = 0L
    private var lastDiagEventAt = 0L
    private var lastRidePackage: String? = null
    private var lastRidePlatform: RidePlatform? = null
    private var lastRideContextAt = 0L
    private var lastEventCaptureAt = 0L
    private var lastWindowLogAt = 0L
    private var lastUberWindowSignature: String? = null
    private var lastServiceHealAt = 0L
    private val periodicInspection = object : Runnable {
        override fun run() {
            try {
                ensureMonitoringService()
                val now = SystemClock.elapsedRealtime()
                if (cadence.onTick(now) && store.isMonitoringActive() &&
                    securePackage == null &&
                    !store.isSecureAppActive() &&
                    !store.isManualUpiProtectionActive()
                ) {
                    val settings = store.loadSettings()
                    val contextPlatform = lastRidePlatform
                        ?: settings.platforms.singleOrNull()
                    val contextFresh = contextPlatform != null &&
                        lastRideContextAt > 0L &&
                        System.currentTimeMillis() - lastRideContextAt <= RIDE_CONTEXT_TTL_MS
                    if (contextFresh) {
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
                handler.postDelayed(this, PERIODIC_INSPECTION_MS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        store.recordAccessibilityConnected(true)
        store.recordDetectionEngineState("ACTIVE", null)
        applyServiceInfo()
        store.lastRideContext()?.let { (packageName, at) ->
            if (System.currentTimeMillis() - at <= RIDE_CONTEXT_TTL_MS) {
                lastRidePackage = packageName
                lastRidePlatform = RidePlatform.fromPackage(packageName)
                lastRideContextAt = at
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
        ensureMonitoringService()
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
            Log.i(TIMING_TAG, "service-heal requested")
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

    private fun handleAccessibilityEvent(event: AccessibilityEvent?) {
        val source = event ?: return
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
        if (eventPlatform != null) {
            lastRidePackage = packageName
            lastRidePlatform = eventPlatform
            lastRideContextAt = System.currentTimeMillis()
            store.recordRideContext(packageName, lastRideContextAt)
        }

        if (store.isManualUpiProtectionActive()) {
            eventGeneration++
            scheduled?.let { handler.removeCallbacks(it) }
            scheduled = null
            cancelSecureExit()
            return
        }

        val settings = store.loadSettings()
        val monitoringStatus = store.effectiveStatus()
        val monitoringOn = monitoringStatus == DetectionStore.STATUS_RUNNING ||
            monitoringStatus == DetectionStore.STATUS_PAUSED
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
        instance = null
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        cadence.stop()
        handler.removeCallbacks(periodicInspection)
        cancelSecureExit()
        textRecognizer?.close()
        textRecognizer = null
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun enterSecureApp(packageName: String) {
        cancelSecureExit()
        if (securePackage == packageName) return
        securePackage = packageName
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        guard.cancelAll()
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
        val now = System.currentTimeMillis()
        lastDiagEventAt = now
        store.recordAccessibilityEvent(packageName, eventType, now)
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
        val status = store.effectiveStatus()
        val monitoringOn = status == DetectionStore.STATUS_RUNNING ||
            status == DetectionStore.STATUS_PAUSED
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
        // Listen to all packages because ride overlays can belong to an SDK or
        // appear above another application. Filtering happens on extracted windows.
        info.packageNames = null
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
        val captured = inspectRelevantWindows()
        val inspectionMs = SystemClock.elapsedRealtime() - inspectionStart
        store.recordWindowInspection(
            healthy = captured.failureReason == null,
            durationMs = inspectionMs,
            reason = captured.failureReason,
        )

        val activePackage = activeWindowPackage()
        val display = displayBounds()?.toWindowRect()
        var foundRelevant = false
        for (rootSnapshot in captured.roots) {
            val sourcePackage = rootSnapshot.packageName
            if (sourcePackage == null) {
                logNodeSkip(rootSnapshot, "unknown-source")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            val eligible = WindowInspectionPolicy.shouldInspect(
                packageName = sourcePackage,
                platform = rootSnapshot.platform,
                activePackage = activePackage,
                eventPackage = packageName,
                trigger = trigger,
                enabledPlatforms = settings.platforms,
                bounds = rootSnapshot.bounds?.toWindowRect(),
                display = display,
            )
            if (!eligible) {
                logNodeSkip(rootSnapshot, "not-visible-ride-window")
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
                )
            } else null
            val looksLikeOffer = if (detectedPlatform == RidePlatform.UBER) {
                // For Uber the strict engine is authoritative. The generic
                // currency heuristic is not used because it can accept fuel
                // prices, promos or unrelated amounts.
                UberOrderDetectionEngine.isUberOrderText(text, confirmAvailable)
            } else {
                FareExtractor.looksLikeOffer(text, detectedPlatform)
            }
            if (!looksLikeOffer) {
                logNodeSkip(rootSnapshot, "not-offer")
                rootSnapshot.actionNode?.recycle()
                continue
            }
            if (detectedPlatform == RidePlatform.UBER) {
                store.recordUberWindowEventIfPackage(
                    sourcePackage,
                    0,
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                )
            }

            foundRelevant = true
            val identifiedAt = SystemClock.elapsedRealtime()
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
            if (verified) {
                val started = tryOcrFallback(
                    packageName = planPackage,
                    platform = planPlatform,
                    crop = plan.crop.toRect(),
                    masks = plan.masks.map { it.toRect() },
                    source = plan.source,
                    windowId = plan.candidateWindowId ?: 0,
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
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        if (securePackage != null || store.isSecureAppActive()) return false
        if (!store.isMonitoringActive()) return false
        if (ocrInFlight) return true
        val now = SystemClock.elapsedRealtime()
        if (!cadence.canOcr(now)) return false
        ocrInFlight = true
        cadence.markOcr(now)
        val ocrEventAt = now
        val cropLabel = "${crop.left},${crop.top},${crop.right},${crop.bottom}"
        store.recordOcrInvocation(cropLabel, source)
        Log.d(
            DIAG_TAG,
            "ocr-start pkg=$packageName platform=${platform.wireName} " +
                "source=$source crop=$crop masks=${masks.size}",
        )
        return try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(
                        result: AccessibilityService.ScreenshotResult,
                    ) {
                        val screenshot = copyScreenshot(result)
                        if (screenshot == null) {
                            store.recordOcrCompletion(false, 0, "screenshot-null")
                            store.recordOcrRejection("screenshot-null")
                            Log.w(DIAG_TAG, "screenshot-null")
                            ocrInFlight = false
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
                            ocrInFlight = false
                            return
                        }
                        applyMasks(cropped, masks, safeCrop.left, safeCrop.top)
                        try {
                            recognizer()
                                .process(InputImage.fromBitmap(cropped, 0))
                                .addOnSuccessListener { recognized ->
                                    val rawText = recognized.text
                                    val text = OcrOfferPolicy.sanitize(rawText)
                                    val gestureTarget = findOcrActionTarget(
                                        recognized,
                                        safeCrop.left,
                                        safeCrop.top,
                                        windowId,
                                    )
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
                                            recordOcrDetection(
                                                packageName = packageName,
                                                platform = platform,
                                                text = text,
                                                eventAt = ocrEventAt,
                                                gestureTarget = gestureTarget,
                                            )
                                        }
                                    } else {
                                        store.recordOcrRejection("short-ocr-text")
                                    }
                                }
                                .addOnFailureListener { error ->
                                    store.recordOcrCompletion(false, 0, "ocr-failure")
                                    store.recordOcrRejection("ocr-failure")
                                    store.recordError("OCR failed: ${error.message}")
                                    Log.w(DIAG_TAG, "OCR failed", error)
                                }
                                .addOnCompleteListener {
                                    screenshot.recycle()
                                    cropped.recycle()
                                    ocrInFlight = false
                                }
                        } catch (error: Exception) {
                            screenshot.recycle()
                            cropped.recycle()
                            ocrInFlight = false
                            store.recordOcrCompletion(false, 0, "ocr-start-failed")
                            store.recordOcrRejection("ocr-start-failed")
                            store.recordError("OCR start failed: ${error.message}")
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        ocrInFlight = false
                        store.recordOcrCompletion(false, 0, "screenshot-failure:$errorCode")
                        store.recordOcrRejection("screenshot-failure")
                        store.recordError("Screenshot failed: code=$errorCode")
                        Log.w(DIAG_TAG, "Screenshot failed code=$errorCode")
                    }
                },
            )
            true
        } catch (error: Throwable) {
            ocrInFlight = false
            store.recordOcrCompletion(false, 0, "screenshot-exception")
            store.recordOcrRejection("screenshot-exception")
            store.recordError("Screenshot exception: ${error.message}")
            Log.w(DIAG_TAG, "Screenshot exception", error)
            false
        }
    }

    private fun findOcrActionTarget(
        recognized: Text,
        offsetX: Int,
        offsetY: Int,
        windowId: Int,
    ): GestureTarget? {
        val candidates = recognized.textBlocks
            .asSequence()
            .flatMap { it.lines.asSequence() }
            .flatMap { it.elements.asSequence() }
            .mapNotNull { element ->
                val raw = element.text.trim()
                if (raw.isEmpty() || raw.length > MAX_ACTION_LABEL_LENGTH) {
                    return@mapNotNull null
                }
                val label = actionLabelFor(raw.lowercase()) ?: return@mapNotNull null
                val box = element.boundingBox ?: return@mapNotNull null
                if (box.width() < MIN_ACTION_TARGET_WIDTH ||
                    box.height() < MIN_ACTION_TARGET_HEIGHT
                ) {
                    return@mapNotNull null
                }
                GestureTarget(
                    x = box.centerX() + offsetX,
                    y = box.centerY() + offsetY,
                    label = label,
                    windowId = windowId,
                )
            }
            .toList()
        // Ambiguous crops (for example two different action labels) are
        // rejected; several glyphs of the same label are still one target.
        if (candidates.map { it.label }.distinct().size > 1) return null
        return candidates.maxByOrNull { it.y }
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
    ) {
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
            return
        }
        if (SecureAppPolicy.isTransient(packageName)) {
            store.recordOcrRejection("transient-source")
            return
        }
        val clean = OcrOfferPolicy.sanitize(text)
        if (clean.length < MIN_TEXT_LENGTH) {
            store.recordOcrRejection("short-ocr-text")
            return
        }
        if (securePackage != null || store.isSecureAppActive()) return
        if (!store.isMonitoringActive()) return
        val settings = store.loadSettings()
        if (platform !in settings.platforms) return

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
            return
        }

        val signature = TextNormalizer.stableKey(clean)
        val inFlightKey = "ocr|${platform.wireName}|$signature"
        if (!guard.tryBegin(inFlightKey)) {
            store.recordOcrRejection("in-flight")
            return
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
            )
        } catch (error: Exception) {
            store.recordError("OCR detection: ${error.message}")
            Log.w(DIAG_TAG, "OCR detection failed", error)
        } finally {
            guard.finish(inFlightKey)
        }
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
    ) {
        fun abandon() {
            actionNode?.recycle()
        }

        if (securePackage != null || store.isSecureAppActive()) {
            abandon()
            return
        }
        if (!store.isMonitoringActive()) {
            abandon()
            return
        }
        val settings = store.loadSettings()
        if (
            settings.protectedModeEnabled &&
            SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
        ) {
            abandon()
            return
        }
        if (platform !in settings.platforms) {
            abandon()
            return
        }
        if (enforceIntakeTtl &&
            guard.isExpired(eventAt, SystemClock.elapsedRealtime())
        ) {
            abandon()
            return
        }

        val now = System.currentTimeMillis()
        if (signatureDedupe.isDuplicate(signature, now)) {
            store.recordDuplicatePrevented()
            abandon()
            return
        }

        val reading = if (platform == RidePlatform.UBER) {
            UberOrderDetectionEngine.toFareReading(text)
        } else {
            FareExtractor.extract(text, platform)
        }
        store.recordDetected(platform, now)
        val extractedAt = SystemClock.elapsedRealtime()
        store.recordFareExtracted(
            platform = platform,
            fare = reading.fare,
            farePaise = reading.farePaise,
            confidence = reading.confidence,
            reason = reading.reason,
            at = extractedAt,
        )
        val baseEligibility = FareExtractor.decide(
            farePaise = reading.farePaise,
            confidence = reading.confidence,
            minimumFarePaise = settings.minimumFarePaise,
            ambiguous = reading.ambiguous,
        )
        val pickupResult = PickupDistancePolicy.resolveResult(
            text,
            uberDetails?.pickupDistance,
            allowUnlabeledPairInference = platform == RidePlatform.UBER,
        )
        val pickupDistanceKm = pickupResult.distanceKm
        val pickupExceeds = PickupDistancePolicy.exceedsLimit(
            pickupDistanceKm,
            settings.maxPickupDistanceKm,
        )
        val offerExpired = FareExtractor.hasExpiredSignal(text)
        val eligibility = when {
            offerExpired -> Eligibility.REJECTED
            pickupExceeds -> Eligibility.REJECTED
            else -> baseEligibility
        }
        val decidedAt = SystemClock.elapsedRealtime()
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
        val decisionEnabled = AutoAcceptPolicy.decisionEnabled(
            testMode = testMode,
            testDecisionEnabled = settings.autoAcceptDecisionEnabled,
            productionEnabled = settings.automaticAcceptanceEnabled,
        )
        val fingerprint = TextNormalizer.fingerprint(platform, reading.farePaise, text)
        val dedupeKey = OfferIdentity.create(
            platform = platform.wireName,
            farePaise = reading.farePaise,
            category = uberDetails?.category,
            paymentType = uberDetails?.paymentType,
            pickupAddress = uberDetails?.pickupAddress,
            dropAddress = uberDetails?.dropAddress,
            earningPerKm = uberDetails?.earningPerKm,
            actionLabel = uberDetails?.actionLabel,
            premiumAmount = uberDetails?.premiumAmount,
        )
        val resolvedActionLabel = actionLabel ?: uberDetails?.actionLabel
        val hasActionTarget = actionNode != null || gestureTarget != null
        val duplicate = if (testMode) {
            store.isDuplicateTestOffer(platform.wireName, fingerprint, now)
        } else {
            store.isDuplicateRecentOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
            )
        }
        val realActionsAuthorized = AutoAcceptPolicy.realActionsAuthorized(
            testMode = testMode,
            testRealActionsAllowed = settings.realPlatformActionsAllowed,
            productionEnabled = settings.automaticAcceptanceEnabled,
        )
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
        val gateResult = AutoAcceptPolicy.safetyGateResult(autoAccept)
        val dispatchResult = AutoAcceptPolicy.dispatchResult(autoAccept, hasActionTarget)
        val acceptanceState = when {
            autoAccept.autoAcceptDecision && autoAccept.realPlatformActionPerformed ->
                "acceptanceUnverified"
            autoAccept.autoAcceptDecision -> "acceptancePending"
            eligibility == Eligibility.ELIGIBLE -> "acceptancePending"
            eligibility == Eligibility.IGNORED -> "ineligible"
            else -> "rejected"
        }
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
            pickupAddress = uberDetails?.pickupAddress,
            dropAddress = uberDetails?.dropAddress,
        )

        val accepted = when {
            testMode -> true
            duplicate -> {
                store.recordDuplicatePrevented()
                false
            }
            else -> store.addPending(record)
        }
        val pickupRawLog = pickupResult.rawText
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(120)
            ?: "null"
        Log.d(
            DIAG_TAG,
            "detect offerId=${record.id} pkg=$packageName platform=${platform.wireName} " +
                "farePaise=${reading.farePaise} minimumPaise=${settings.minimumFarePaise} " +
                "pickupKm=$pickupDistanceKm pickupStatus=${pickupResult.status.wireName} " +
                "pickupDiagnostic=${pickupResult.diagnosticStatus} " +
                "pickupSource=${pickupResult.source} pickupRawText=$pickupRawLog " +
                "pickupParseError=${pickupResult.parseError ?: "null"} " +
                "maxPickupKm=${settings.maxPickupDistanceKm} " +
                "eligibility=${eligibility.wireName} testMode=$testMode " +
                "expired=$offerExpired actionTarget=$hasActionTarget " +
                "duplicate=${!accepted || duplicate} " +
                "fingerprint=${record.fingerprint} dedupeKey=${record.dedupeKey} " +
                "action=${record.actionLabel} " +
                "decision=${autoAccept.autoAcceptDecision} gate=$gateResult " +
                "dispatch=$dispatchResult state=$acceptanceState " +
                "decisionReason=$decisionReason reason=$decisionReason",
        )
        if (!accepted) {
            abandon()
            return
        }
        if (!testMode) {
            store.recordRecentOffer(
                platform = platform.wireName,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
            )
            publishDetection(record, uberDetails)
        }
        val persistedAt = SystemClock.elapsedRealtime()
        store.recordPersisted(persistedAt)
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

        if (autoAccept.autoAcceptDecision) {
            when {
                autoAccept.realPlatformActionBlocked -> {
                    // Execution reached the dispatch boundary, but the safety
                    // gate refused the real Match/Accept/Confirm tap.
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "blocked_by_safety_gate",
                    )
                    abandon()
                }
                !hasActionTarget -> {
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "no_action_target",
                    )
                    abandon()
                }
                actionNode != null -> executeAcceptAction(
                    actionNode = actionNode,
                    actionLabel = resolvedActionLabel,
                    recordId = record.id,
                    platform = platform,
                )
                gestureTarget != null -> executeAcceptGesture(
                    target = gestureTarget,
                    actionLabel = resolvedActionLabel ?: gestureTarget.label,
                    recordId = record.id,
                    platform = platform,
                )
                else -> abandon()
            }
        } else {
            abandon()
        }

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

        val notifiedPaise = record.farePaise
        if (!testMode &&
            eligibility == Eligibility.ELIGIBLE &&
            !autoAccept.realPlatformActionPerformed &&
            notifiedPaise != null &&
            notifiedPaise > 0L &&
            settings.notificationsEnabled &&
            store.isMonitoringActive()
        ) {
            NotificationHelper.showEligibleOffer(this, platform, notifiedPaise, packageName)
            store.recordNotified(System.currentTimeMillis())
        }
    }

    private data class GestureTarget(
        val x: Int,
        val y: Int,
        val label: String,
        val windowId: Int,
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

    private fun inspectRelevantWindows(): WindowInspection {
        val snapshots = mutableListOf<WindowSnapshot>()
        val candidates = mutableListOf<WindowCandidate>()
        val metadata = mutableListOf<WindowMeta>()
        val rootEntries = mutableListOf<RootEntry>()
        val seenBounds = mutableSetOf<String>()
        val settings = store.loadSettings()
        var failureReason: String? = null

        try {
            val windows = getWindows()
            if (!windows.isNullOrEmpty()) {
                for (window in windows) {
                    try {
                        val bounds = try {
                            Rect().also { window.getBoundsInScreen(it) }
                        } catch (_: Exception) {
                            null
                        }
                        val root = try {
                            window.root
                        } catch (error: Exception) {
                            failureReason = "Window root unavailable: ${error.message}"
                            null
                        }
                        val packageName = root?.packageName?.toString()
                            ?.trim()
                            ?.lowercase()
                            ?.takeIf { it.isNotEmpty() }
                        // Platform identity is derived only from the verified
                        // package name. Window titles are user/app-controlled
                        // and must never be trusted to attribute a platform.
                        val platform = RidePlatform.fromPackage(packageName)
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
                        if (self && bounds != null) {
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

        val activeRoot = try {
            rootInActiveWindow
        } catch (error: Exception) {
            failureReason = "Active window unavailable: ${error.message}"
            null
        }
        if (activeRoot != null) {
            rootEntries.add(RootEntry(activeRoot, null, 0, 0))
        }

        val seenRoots = mutableSetOf<Int>()
        for (entry in rootEntries) {
            val root = entry.root
            val identity = System.identityHashCode(root)
            if (!seenRoots.add(identity)) {
                if (root !== activeRoot) root.recycle()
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
                val builder = StringBuilder()
                var confirmAvailable = false
                var actionLabel: String? = null
                var actionNode: AccessibilityNodeInfo? = null
                collectText(
                    root,
                    builder,
                    0,
                    onConfirmNode = { confirmAvailable = true },
                    onActionNode = { label, node ->
                        // The traversal root is recycled before evaluation is
                        // dispatched to the worker. Retain an independent node
                        // handle and release any earlier candidate.
                        actionNode?.recycle()
                        actionLabel = label
                        actionNode = AccessibilityNodeInfo.obtain(node)
                    },
                )
                val text = TextNormalizer.normalize(builder.toString())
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
                if (root !== activeRoot) root.recycle()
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

    private fun isInterestingSnapshot(snapshot: WindowSnapshot): Boolean {
        val lower = snapshot.text.lowercase()
        return snapshot.packageName?.contains("uber") == true ||
            snapshot.text.contains("₹") ||
            lower.contains("match") ||
            lower.contains("confirm") ||
            lower.contains("saver") ||
            lower.contains("bike") ||
            lower.contains("parcel") ||
            lower.contains("request")
    }

    private fun logWindowSnapshot(index: Int, snapshot: WindowSnapshot) {
        val lower = snapshot.text.lowercase()
        val fareLike = UBER_AMOUNT_REGEX.findAll(snapshot.text)
            .take(3)
            .map { it.groupValues[1] }
            .joinToString(",")
        Log.d(
            DIAG_TAG,
            "snap#$index pkg=${snapshot.packageName} platform=${snapshot.platform?.wireName} " +
                "len=${snapshot.text.length} bounds=${snapshot.bounds} " +
                "confirm=${snapshot.confirmAvailable} " +
                "action=${snapshot.actionLabel} fareLike=[$fareLike] " +
                "signals{uber=${lower.contains("uber")},saver=${lower.contains("saver")}," +
                "bike=${lower.contains("bike")},parcel=${lower.contains("parcel")}," +
                "match=${lower.contains("match")},confirm=${lower.contains("confirm")}," +
                "request=${lower.contains("request")},pickup=${lower.contains("pickup")}," +
                "drop=${lower.contains("drop")},currency=${snapshot.text.contains("₹")}}",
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

    private fun isDispatchAuthorized(settings: MonitoringSettings): Boolean =
        DispatchAuthorizationPolicy.isAuthorized(
            monitoringActive = store.isMonitoringActive(),
            secureAppActive = store.isSecureAppActive(),
            upiProtectionActive = store.isManualUpiProtectionActive(),
            testMode = settings.autoAcceptTestMode,
            testRealActionsAllowed = settings.realPlatformActionsAllowed,
            productionEnabled = settings.automaticAcceptanceEnabled,
        )

    private fun recordDispatchBlocked(recordId: String, reason: String) {
        store.recordAcceptanceAttempt(
            attemptedAt = System.currentTimeMillis(),
            verification = reason,
        )
        store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
        Log.w(
            TIMING_TAG,
            "accept-dispatch-blocked offerId=$recordId reason=$reason",
        )
    }

    /**
     * Snapshot of the currently visible windows with their verified package and
     * bounds. Used to prove an OCR gesture target still exists right before the
     * tap, so a coordinate captured from a dismissed offer can never be reused.
     */
    private fun currentDispatchWindows(): List<DispatchWindow> {
        return try {
            getWindows().orEmpty().mapNotNull { window ->
                var root: AccessibilityNodeInfo? = null
                try {
                    val bounds = Rect().also { window.getBoundsInScreen(it) }
                    root = try {
                        window.root
                    } catch (_: Exception) {
                        null
                    }
                    val packageName = root?.packageName?.toString()
                        ?.trim()
                        ?.lowercase()
                        ?.takeIf { it.isNotEmpty() }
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

    private fun executeAcceptAction(
        actionNode: AccessibilityNodeInfo,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
    ) {
        val attemptAt = SystemClock.elapsedRealtime()
        handler.post {
            try {
                val settings = store.loadSettings()
                if (!isDispatchAuthorized(settings)) {
                    recordDispatchBlocked(recordId, "failed_dispatch_not_authorized")
                    actionNode.recycle()
                    return@post
                }
                val activePackage = activeWindowPackage()
                if (DispatchAuthorizationPolicy.foregroundConflicts(activePackage, platform)) {
                    recordDispatchBlocked(
                        recordId,
                        "failed_foreground_platform_conflict:$activePackage",
                    )
                    actionNode.recycle()
                    return@post
                }
                // refresh() fails when the node handle no longer points at a
                // live view, which is how a stale offer button is rejected.
                if (!actionNode.refresh()) {
                    recordDispatchBlocked(recordId, "failed_stale_action_node")
                    actionNode.recycle()
                    return@post
                }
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
                    recordDispatchBlocked(recordId, "failed_node_not_actionable")
                    actionNode.recycle()
                    return@post
                }
                val refreshedLabel = actionLabelFor(
                    "${actionNode.text ?: ""} " +
                        "${actionNode.contentDescription ?: ""}".lowercase(),
                )
                if (refreshedLabel == null) {
                    recordDispatchBlocked(recordId, "failed_action_label_stale")
                    actionNode.recycle()
                    return@post
                }
                val action = normalizeActionLabel(actionLabel ?: refreshedLabel)
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "click_attempted:$action",
                )
                Log.i(
                    TIMING_TAG,
                    "accept-dispatch offerId=$recordId action=$action path=node " +
                        "pkg=$nodePackage active=$activePackage",
                )
                val clicked = actionNode.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK,
                )
                if (!clicked) {
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "failed_click_returned_false",
                    )
                    store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
                    actionNode.recycle()
                    return@post
                }
                val actionDuration = SystemClock.elapsedRealtime() - attemptAt
                Log.d(
                    TIMING_TAG,
                    "accept action=$action offerId=$recordId clickDurationMs=$actionDuration",
                )
                handler.postDelayed({
                    verifyAcceptAction(action, recordId)
                    actionNode.recycle()
                }, ACCEPTANCE_VERIFY_DELAY_MS)
            } catch (error: Exception) {
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "failed_exception:${error.message}",
                )
                store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
                actionNode.recycle()
                Log.w(TIMING_TAG, "Accept action execution failed", error)
            }
        }
    }

    private fun executeAcceptGesture(
        target: GestureTarget,
        actionLabel: String?,
        recordId: String,
        platform: RidePlatform,
    ) {
        val settings = store.loadSettings()
        if (!isDispatchAuthorized(settings)) {
            recordDispatchBlocked(recordId, "failed_dispatch_not_authorized")
            return
        }
        val activePackage = activeWindowPackage()
        if (DispatchAuthorizationPolicy.foregroundConflicts(activePackage, platform)) {
            recordDispatchBlocked(
                recordId,
                "failed_foreground_platform_conflict:$activePackage",
            )
            return
        }
        val windows = currentDispatchWindows()
        if (!DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = windows,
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
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, GESTURE_TAP_DURATION_MS))
            .build()
        Log.i(
            TIMING_TAG,
            "accept-dispatch offerId=$recordId action=$action path=gesture x=$x y=$y",
        )
        val dispatched = try {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        store.recordAcceptanceAttempt(
                            attemptedAt = System.currentTimeMillis(),
                            verification = "gesture_completed:$action",
                        )
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        store.recordAcceptanceAttempt(
                            attemptedAt = System.currentTimeMillis(),
                            verification = "gesture_cancelled:$action",
                        )
                        store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
                    }
                },
                handler,
            )
        } catch (error: Exception) {
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "failed_gesture_exception:${error.message}",
            )
            store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
            false
        }
        if (!dispatched) {
            store.recordAcceptanceAttempt(
                attemptedAt = System.currentTimeMillis(),
                verification = "failed_gesture_not_dispatched:$action",
            )
            store.updatePendingAcceptanceState(recordId, "acceptanceFailed")
            return
        }
        store.recordAcceptanceAttempt(
            attemptedAt = System.currentTimeMillis(),
            verification = "gesture_dispatched:$action@$x,$y",
        )
        handler.postDelayed(
            { verifyAcceptAction(action, recordId) },
            ACCEPTANCE_VERIFY_DELAY_MS,
        )
    }

    private fun normalizeActionLabel(actionLabel: String?): String {
        val upper = actionLabel?.trim()?.uppercase().orEmpty()
        return when (upper) {
            "MATCH", "CONFIRM", "ACCEPT" -> upper
            else -> "CONFIRM"
        }
    }

    private fun verifyAcceptAction(action: String, recordId: String, attempt: Int = 0) {
        val verifyStart = SystemClock.elapsedRealtime()
        val roots = inspectRelevantWindows().roots
        val texts = roots.map { it.text }
        val stillShowingAction = texts.any {
            AcceptanceConfirmationPolicy.actionStillVisible(it, action)
        }
        val confirmed = !stillShowingAction && texts.any {
            AcceptanceConfirmationPolicy.isConfirmed(it)
        }
        val state = when {
            confirmed -> {
                store.updatePendingAcceptanceState(recordId, "acceptedConfirmed")
                "acceptedConfirmed"
            }
            stillShowingAction -> {
                store.updatePendingAcceptanceState(recordId, "acceptancePending")
                "acceptancePending"
            }
            else -> {
                store.updatePendingAcceptanceState(recordId, "acceptanceUnverified")
                "acceptanceUnverified"
            }
        }
        val verification = when {
            confirmed -> "accepted_confirmed"
            stillShowingAction -> "pending_or_not_verified"
            else -> "action_disappeared_verification_needed"
        }
        val duration = SystemClock.elapsedRealtime() - verifyStart
        store.recordAcceptanceAttempt(
            attemptedAt = System.currentTimeMillis(),
            verification = "$verification:$action:verifyMs=$duration state=$state " +
                "attempt=$attempt",
        )
        Log.i(
            TIMING_TAG,
            "accept-verify offerId=$recordId action=$action confirmed=$confirmed " +
                "stillShowing=$stillShowingAction state=$state verifyMs=$duration " +
                "attempt=$attempt",
        )
        roots.forEach { it.actionNode?.recycle() }
        // Platform confirmation can lag the accepted tap. Poll a little longer
        // instead of recording a false "unverified" as soon as one frame still
        // shows the accept control.
        if (!confirmed &&
            stillShowingAction &&
            attempt + 1 < ACCEPTANCE_VERIFY_MAX_ATTEMPTS
        ) {
            handler.postDelayed(
                { verifyAcceptAction(action, recordId, attempt + 1) },
                ACCEPTANCE_VERIFY_RETRY_MS,
            )
        }
    }

    private fun publishDetection(record: DetectionRecord, details: UberOrderDetails?) {
        val payload = record.toMap().toMutableMap()
        payload["paymentType"] = details?.paymentType
        payload["riderRating"] = details?.riderRating
        payload["pickupTime"] = details?.pickupTime
        payload["pickupDistance"] = details?.pickupDistance
        payload["dropTime"] = details?.dropTime
        payload["dropDistance"] = details?.dropDistance
        payload["confirmAvailable"] = details?.confirmAvailable ?: false
        payload["category"] = details?.category
        payload["taxPercent"] = details?.taxPercent
        payload["earningPerKm"] = details?.earningPerKm
        payload["pickupAddress"] = details?.pickupAddress
        payload["dropAddress"] = details?.dropAddress
        payload["premiumAmount"] = details?.premiumAmount
        payload["actionLabel"] = record.actionLabel ?: details?.actionLabel
        handler.post {
            eventSink?.success(payload)
        }
    }

    private fun collectText(
        node: AccessibilityNodeInfo,
        output: StringBuilder,
        depth: Int,
        onConfirmNode: () -> Unit,
        onActionNode: (String, AccessibilityNodeInfo) -> Unit,
    ) {
        if (output.length >= MAX_TEXT_LENGTH || depth > MAX_DEPTH) return
        if (node.isPassword) return

        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        val combined = "$text $description".lowercase()
        val label = actionLabelFor(combined)
        // Only a real, clickable, enabled control counts as the Confirm/Match
        // button. Long sentences that happen to contain "confirm" must not
        // qualify, and disabled controls must never be tapped.
        if (node.isVisibleToUser && node.isEnabled && node.isClickable && label != null) {
            onConfirmNode()
            onActionNode(label, node)
        }
        if (node.isVisibleToUser) {
            appendText(output, node.text)
            appendText(output, node.contentDescription)
            appendText(output, node.hintText)
        }

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                collectText(
                    child,
                    output,
                    depth + 1,
                    onConfirmNode,
                    onActionNode,
                )
            } finally {
                // Action candidates are copied by onActionNode, so every
                // traversal-owned child can and must be released here.
                child.recycle()
            }
        }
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
        @Volatile
        private var instance: ShyBlackAccessibilityService? = null
        @Volatile
        private var eventSink: EventChannel.EventSink? = null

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
        private const val ACCEPTANCE_VERIFY_DELAY_MS = 800L
        private const val ACCEPTANCE_VERIFY_RETRY_MS = 700L
        private const val ACCEPTANCE_VERIFY_MAX_ATTEMPTS = 3
        private const val GESTURE_TAP_DURATION_MS = 60L
        private const val MAX_ACTION_LABEL_LENGTH = 24
        private const val MIN_ACTION_TARGET_WIDTH = 24
        private const val MIN_ACTION_TARGET_HEIGHT = 12
        private const val MAX_CAPTURE_ATTEMPTS = 3
        private const val DIAG_EVENT_THROTTLE_MS = 1_000L
        private const val SECURE_EXIT_GRACE_MS = 300L
        private const val SERVICE_RECONCILE_DELAY_MS = 600L
        private const val NOTIFICATION_TIMEOUT_MS = 250L
        private const val SIGNATURE_DEDUPE_MS = 20_000L
        private const val PERIODIC_INSPECTION_MS = 800L
        private const val EVENT_CAPTURE_MIN_INTERVAL_MS = 800L
        private const val OCR_MIN_INTERVAL_MS = 1_500L
        private const val WINDOW_LOG_INTERVAL_MS = 2_000L
        private const val RIDE_CONTEXT_TTL_MS = 3_600_000L
        private const val SERVICE_HEAL_INTERVAL_MS = 30_000L
        private const val OCR_MIN_CROP_PX = 32
        private const val OCR_MIN_WIDTH_PX = 300
        private const val OCR_MIN_HEIGHT_PX = 120
        private const val MAX_TEXT_LENGTH = 6_000
        private const val MAX_DEPTH = 48
        private const val MIN_TEXT_LENGTH = 6
        private const val TIMING_TAG = "ShyBlackTiming"
        private const val DIAG_TAG = "ShyBlackDiag"
        private const val AUTO_ACCEPT_TEST_TAG = "ShyBlackAutoAcceptTest"

        private val UBER_AMOUNT_REGEX = Regex(
            """(?:₹|rs\.?|inr)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
            RegexOption.IGNORE_CASE,
        )

        fun refreshEventFilter() {
            instance?.applyServiceInfo()
        }

        fun onUpiProtectionChanged() {
            instance?.handleUpiProtectionChanged()
        }

        fun setEventSink(sink: EventChannel.EventSink?) {
            eventSink = sink
        }
    }
}
