package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionRecord
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppSession
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import java.util.UUID
import java.util.concurrent.Executors

class ShyBlackAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val store by lazy { DetectionStore(this) }
    private val guard = OfferIntakeGuard()
    private var scheduled: Runnable? = null
    private var secureExit: Runnable? = null
    private var securePackage: String? = null
    private var eventGeneration = 0L
    private var lastSignature: String? = null
    private var lastSignatureAt = 0L
    private var lastDiagEventAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        applyServiceInfo()
        SecureAppSession.packageName?.let { packageName ->
            val settings = store.loadSettings()
            if (
                settings.protectedModeEnabled &&
                SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
            ) {
                enterSecureApp(packageName)
            }
        }
        handler.postDelayed({ reconcileSecureState() }, SERVICE_RECONCILE_DELAY_MS)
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
            if (RidePlatform.fromPackage(packageName) == null) {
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
            if (RidePlatform.fromPackage(packageName) == null) {
                scheduleSecureExit()
                return
            }
            exitSecureApp()
        }

        if (!store.isMonitoringActive()) return

        val platform = RidePlatform.fromPackage(packageName) ?: return
        if (platform !in settings.platforms) return

        if (source.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            source.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val eventAt = SystemClock.elapsedRealtime()
        val generation = ++eventGeneration
        scheduled?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            captureScreen(
                packageName = packageName,
                platform = platform,
                eventAt = eventAt,
                generation = generation,
                attempt = 0,
            )
        }
        scheduled = runnable
        handler.postDelayed(runnable, SCREEN_SETTLE_MS)
    }

    override fun onInterrupt() {
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        cancelSecureExit()
    }

    override fun onDestroy() {
        instance = null
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        cancelSecureExit()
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
        if (now - lastDiagEventAt < DIAG_EVENT_THROTTLE_MS) return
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
        info.packageNames = SecureAppPolicy.packagesForFilter(
            protectedPackages = settings.protectedPackages,
            protectionEnabled = settings.protectedModeEnabled,
        ).toTypedArray()
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = ACCESSIBILITY_FLAGS
        info.notificationTimeout = NOTIFICATION_TIMEOUT_MS
        setServiceInfo(info)
    }

    private fun captureScreen(
        packageName: String,
        platform: RidePlatform,
        eventAt: Long,
        generation: Long,
        attempt: Int,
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
        if (platform !in settings.platforms) return
        if (guard.isExpired(eventAt, SystemClock.elapsedRealtime())) return

        val root = activeRoot()
        if (root == null) {
            retryCapture(packageName, platform, eventAt, generation, attempt)
            return
        }
        val activePackage = root.packageName?.toString()
        if (activePackage != null && activePackage != packageName) return

        val builder = StringBuilder()
        collectText(root, builder, 0)
        val text = TextNormalizer.normalize(builder.toString())
        if (text.length < MIN_TEXT_LENGTH) {
            retryCapture(packageName, platform, eventAt, generation, attempt)
            return
        }
        if (FareExtractor.hasExpiredSignal(text)) return

        if (!FareExtractor.looksLikeOffer(text, platform)) {
            retryCapture(packageName, platform, eventAt, generation, attempt)
            return
        }

        val identifiedAt = SystemClock.elapsedRealtime()
        val signature = TextNormalizer.signature(text)
        val inFlightKey = "$packageName|$signature"
        if (!guard.tryBegin(inFlightKey)) return
        worker.execute {
            try {
                evaluateAndRecord(
                    packageName = packageName,
                    platform = platform,
                    text = text,
                    signature = signature,
                    eventAt = eventAt,
                    identifiedAt = identifiedAt,
                )
            } catch (error: Exception) {
                store.recordError("detection worker: ${error.message}")
                Log.w(TIMING_TAG, "Detection worker failed", error)
            } finally {
                guard.finish(inFlightKey)
            }
        }
    }

    private fun retryCapture(
        packageName: String,
        platform: RidePlatform,
        eventAt: Long,
        generation: Long,
        attempt: Int,
    ) {
        if (attempt + 1 >= MAX_CAPTURE_ATTEMPTS) return
        if (generation != eventGeneration) return
        val retry = Runnable {
            captureScreen(packageName, platform, eventAt, generation, attempt + 1)
        }
        scheduled = retry
        handler.postDelayed(retry, RETRY_SETTLE_MS)
    }

    private fun evaluateAndRecord(
        packageName: String,
        platform: RidePlatform,
        text: String,
        signature: String,
        eventAt: Long,
        identifiedAt: Long,
    ) {
        if (securePackage != null || store.isSecureAppActive()) return
        if (!store.isMonitoringActive()) return
        val settings = store.loadSettings()
        if (
            settings.protectedModeEnabled &&
            SecureAppPolicy.isProtected(packageName, settings.protectedPackages)
        ) {
            return
        }
        if (platform !in settings.platforms) return
        if (guard.isExpired(eventAt, SystemClock.elapsedRealtime())) return

        val now = System.currentTimeMillis()
        if (signature == lastSignature && now - lastSignatureAt < SIGNATURE_DEDUPE_MS) {
            return
        }

        store.recordDetected(platform, now)
        val reading = FareExtractor.extract(text, platform)
        val extractedAt = SystemClock.elapsedRealtime()
        store.recordFareExtracted(
            platform = platform,
            fare = reading.fare,
            farePaise = reading.farePaise,
            confidence = reading.confidence,
            reason = reading.reason,
            at = extractedAt,
        )
        val eligibility = FareExtractor.decide(
            farePaise = reading.farePaise,
            confidence = reading.confidence,
            minimumFarePaise = settings.minimumFarePaise,
            ambiguous = reading.ambiguous,
        )
        val decidedAt = SystemClock.elapsedRealtime()
        val decisionReason = when (eligibility) {
            Eligibility.ELIGIBLE -> "Fare meets or exceeds the configured minimum"
            Eligibility.IGNORED -> "Fare is below the configured minimum"
            Eligibility.REJECTED -> reading.reason.ifBlank {
                "Fare was rejected by the fail-closed safety rules"
            }
            Eligibility.MANUAL_REVIEW -> "Screen required manual review"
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

        if (!store.isMonitoringActive()) return

        lastSignature = signature
        lastSignatureAt = now

        val acceptanceState = if (eligibility == Eligibility.ELIGIBLE) {
            "driverActionRequired"
        } else {
            "rejected"
        }
        val record = DetectionRecord(
            id = UUID.randomUUID().toString(),
            platform = platform,
            fare = reading.fare,
            farePaise = reading.farePaise,
            detectedAt = now,
            eligibility = eligibility.wireName,
            confidence = reading.confidence,
            fingerprint = TextNormalizer.fingerprint(platform, reading.fare, text),
            acceptanceState = acceptanceState,
            minimumFarePaise = settings.minimumFarePaise,
            decisionReason = decisionReason,
        )

        if (!store.addPending(record)) return
        val persistedAt = SystemClock.elapsedRealtime()
        store.recordPersisted(persistedAt)

        Log.d(
            TIMING_TAG,
            "platform=${platform.wireName} eventToIdentifiedMs=" +
                "${identifiedAt - eventAt} identifiedToExtractedMs=${extractedAt - identifiedAt} " +
                "extractedToDecidedMs=${decidedAt - extractedAt} " +
                "decidedToPersistedMs=${persistedAt - decidedAt} " +
                "totalMs=${persistedAt - eventAt}",
        )

        if (eligibility == Eligibility.ELIGIBLE &&
            reading.fare != null &&
            settings.notificationsEnabled &&
            store.isMonitoringActive()
        ) {
            NotificationHelper.showEligibleOffer(this, platform, reading.fare, packageName)
            store.recordNotified(System.currentTimeMillis())
        }
    }

    private fun activeRoot(): AccessibilityNodeInfo? = rootInActiveWindow

    private fun collectText(
        node: AccessibilityNodeInfo,
        output: StringBuilder,
        depth: Int,
    ) {
        if (output.length >= MAX_TEXT_LENGTH || depth > MAX_DEPTH) return
        if (node.isPassword) return

        if (node.isVisibleToUser) {
            appendText(output, node.text)
            appendText(output, node.contentDescription)
            appendText(output, node.hintText)
        }

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            collectText(child, output, depth + 1)
        }
    }

    private fun appendText(output: StringBuilder, value: CharSequence?) {
        if (value.isNullOrBlank()) return
        if (output.length + value.length + 1 > MAX_TEXT_LENGTH) return
        output.append(value).append('\n')
    }

    companion object {
        @Volatile
        private var instance: ShyBlackAccessibilityService? = null

        private val ACCESSIBILITY_EVENT_TYPES =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED

        private val ACCESSIBILITY_FLAGS =
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS

        private const val SCREEN_SETTLE_MS = 300L
        private const val RETRY_SETTLE_MS = 350L
        private const val MAX_CAPTURE_ATTEMPTS = 3
        private const val DIAG_EVENT_THROTTLE_MS = 1_000L
        private const val SECURE_EXIT_GRACE_MS = 300L
        private const val SERVICE_RECONCILE_DELAY_MS = 600L
        private const val NOTIFICATION_TIMEOUT_MS = 250L
        private const val SIGNATURE_DEDUPE_MS = 20_000L
        private const val MAX_TEXT_LENGTH = 6_000
        private const val MAX_DEPTH = 48
        private const val MIN_TEXT_LENGTH = 6
        private const val TIMING_TAG = "ShyBlackTiming"

        fun refreshEventFilter() {
            instance?.applyServiceInfo()
        }

        fun onUpiProtectionChanged() {
            instance?.handleUpiProtectionChanged()
        }
    }
}
