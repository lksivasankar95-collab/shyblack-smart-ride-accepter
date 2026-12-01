package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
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
import io.flutter.plugin.common.EventChannel
import java.util.UUID
import java.util.concurrent.Executors

@Suppress("DEPRECATION")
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
        store.recordAccessibilityConnected(true)
        store.recordDetectionEngineState("ACTIVE", null)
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

        if (!isRelevantEvent(source.eventType)) return

        val platformFromEvent = RidePlatform.fromPackage(packageName)
        if (platformFromEvent != null && platformFromEvent !in settings.platforms) return

        val windowId = source.windowId
        store.recordUberWindowEventIfPackage(
            packageName = packageName,
            windowId = windowId,
            eventType = source.eventType,
        )

        val eventAt = SystemClock.elapsedRealtime()
        val generation = ++eventGeneration
        scheduled?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            captureScreen(
                packageName = packageName,
                platform = platformFromEvent,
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
        cancelSecureExit()
        store.recordAccessibilityConnected(false)
        store.recordDetectionEngineState("ERROR", "Accessibility service interrupted")
    }

    override fun onDestroy() {
        instance = null
        eventGeneration++
        scheduled?.let { handler.removeCallbacks(it) }
        scheduled = null
        cancelSecureExit()
        store.recordAccessibilityConnected(false)
        store.recordDetectionEngineState("ERROR", "Accessibility service stopped")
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
        platform: RidePlatform?,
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
        if (guard.isExpired(eventAt, SystemClock.elapsedRealtime())) return

        val inspectionStart = SystemClock.elapsedRealtime()
        val captured = inspectRelevantWindows()
        val inspectionMs = SystemClock.elapsedRealtime() - inspectionStart
        store.recordWindowInspection(
            healthy = captured.failureReason == null,
            durationMs = inspectionMs,
            reason = captured.failureReason,
        )

        if (captured.roots.isEmpty()) {
            retryCapture(packageName, platform, eventAt, generation, attempt)
            return
        }
        var foundRelevant = false
        for (rootSnapshot in captured.roots) {
            val text = rootSnapshot.text
            if (text.length < MIN_TEXT_LENGTH) continue
            if (FareExtractor.hasExpiredSignal(text)) continue

            val detectedPlatform = rootSnapshot.platform
                ?: platform
                ?: RidePlatform.fromPackage(rootSnapshot.packageName)
                ?: inferPlatform(text)
            if (detectedPlatform == null || detectedPlatform !in settings.platforms) continue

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
                UberOrderDetectionEngine.isUberOrderText(text, confirmAvailable) ||
                    FareExtractor.looksLikeOffer(text, detectedPlatform)
            } else {
                FareExtractor.looksLikeOffer(text, detectedPlatform)
            }
            if (!looksLikeOffer) continue
            if (detectedPlatform == RidePlatform.UBER) {
                store.recordUberWindowEventIfPackage(
                    rootSnapshot.packageName ?: "com.ubercab",
                    0,
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                )
            }

            foundRelevant = true
            val identifiedAt = SystemClock.elapsedRealtime()
            val signature = TextNormalizer.signature(text)
            val inFlightKey = "$detectedPlatform|$signature"
            if (!guard.tryBegin(inFlightKey)) {
                rootSnapshot.actionNode?.recycle()
                continue
            }
            worker.execute {
                try {
                    evaluateAndRecord(
                        packageName = rootSnapshot.packageName ?: packageName,
                        platform = detectedPlatform,
                        text = text,
                        signature = signature,
                        eventAt = eventAt,
                        identifiedAt = identifiedAt,
                        uberDetails = uberDetails,
                        actionNode = rootSnapshot.actionNode,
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
            for (snapshot in captured.roots) {
                snapshot.actionNode?.recycle()
            }
            retryCapture(packageName, platform, eventAt, generation, attempt)
        }
    }

    private fun retryCapture(
        packageName: String,
        platform: RidePlatform?,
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
        uberDetails: UberOrderDetails?,
        actionNode: AccessibilityNodeInfo?,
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
        publishDetection(record, uberDetails)
        val persistedAt = SystemClock.elapsedRealtime()
        store.recordPersisted(persistedAt)
        val totalLatencyMs = (persistedAt - eventAt).coerceAtLeast(0L)
        store.recordDetectionLatency(totalLatencyMs)
        store.recordDetectionEngineState("ACTIVE", null)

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
            platform == RidePlatform.UBER &&
            settings.automaticAcceptanceEnabled &&
            actionNode != null
        ) {
            executeUberAction(actionNode, uberDetails?.actionLabel)
        }

        if (eligibility == Eligibility.ELIGIBLE &&
            reading.fare != null &&
            settings.notificationsEnabled &&
            store.isMonitoringActive()
        ) {
            NotificationHelper.showEligibleOffer(this, platform, reading.fare, packageName)
            store.recordNotified(System.currentTimeMillis())
        }
    }

    private data class WindowSnapshot(
        val text: String,
        val packageName: String?,
        val platform: RidePlatform?,
        val confirmAvailable: Boolean,
        val actionLabel: String?,
        val actionNode: AccessibilityNodeInfo?,
    )

    private data class WindowInspection(
        val roots: List<WindowSnapshot>,
        val failureReason: String?,
    )

    private fun inspectRelevantWindows(): WindowInspection {
        val snapshots = mutableListOf<WindowSnapshot>()
        val roots = mutableListOf<AccessibilityNodeInfo>()
        var failureReason: String? = null

        try {
            val windows = getWindows()
            if (!windows.isNullOrEmpty()) {
                for (window in windows) {
                    try {
                        window.root?.let(roots::add)
                    } catch (error: Exception) {
                        failureReason = "Window root unavailable: ${error.message}"
                    } finally {
                        window.recycle()
                    }
                }
            }
        } catch (error: Exception) {
            failureReason = "Window enumeration failed: ${error.message}"
        }

        try {
            rootInActiveWindow?.let(roots::add)
        } catch (error: Exception) {
            failureReason = "Active window unavailable: ${error.message}"
        }

        if (roots.isEmpty()) {
            return WindowInspection(emptyList(), failureReason ?: "No accessible windows")
        }

        val seenRoots = mutableSetOf<Int>()
        for (root in roots) {
            val identity = System.identityHashCode(root)
            if (!seenRoots.add(identity)) continue
            val builder = StringBuilder()
            var confirmAvailable = false
            var actionLabel: String? = null
            var actionNode: AccessibilityNodeInfo? = null
            try {
                collectText(
                    root,
                    builder,
                    0,
                    onConfirmNode = { confirmAvailable = true },
                    onActionNode = { label, node ->
                        actionLabel = label
                        actionNode = node
                    },
                )
                val packageName = root.packageName?.toString()
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.isNotEmpty() }
                val text = TextNormalizer.normalize(builder.toString())
                val platform = RidePlatform.fromPackage(packageName)
                    ?: inferPlatform(text)
                snapshots.add(
                    WindowSnapshot(
                        text = text,
                        packageName = packageName,
                        platform = platform,
                        confirmAvailable = confirmAvailable,
                        actionLabel = actionLabel,
                        actionNode = actionNode,
                    ),
                )
            } catch (error: Exception) {
                failureReason = "Node traversal failed: ${error.message}"
            } finally {
                if (root !== rootInActiveWindow) root.recycle()
            }
        }
        return WindowInspection(
            snapshots,
            if (snapshots.isEmpty()) failureReason ?: "No window content" else null,
        )
    }

    private fun inferPlatform(text: String): RidePlatform? {
        val lower = text.lowercase()
        return when {
            lower.contains("uber") || lower.contains("trip request") ||
                lower.contains("new request") -> RidePlatform.UBER
            lower.contains("rapido") || lower.contains("ride request") ||
                lower.contains("new ride") -> RidePlatform.RAPIDO
            lower.contains("ola") -> RidePlatform.OLA
            else -> null
        }
    }

    private fun hasConfirmNodeText(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("uber confirm") ||
            lower.contains("confirm") ||
            lower.contains("match") ||
            lower.contains("accept ride")
    }

    private fun executeUberAction(
        actionNode: AccessibilityNodeInfo,
        actionLabel: String?,
    ) {
        val attemptAt = SystemClock.elapsedRealtime()
        handler.post {
            try {
                if (!actionNode.isVisibleToUser ||
                    !actionNode.isEnabled ||
                    !actionNode.isClickable
                ) {
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "failed_node_not_actionable",
                    )
                    actionNode.recycle()
                    return@post
                }
                val action = actionLabel?.uppercase()
                    ?.takeIf { it == "MATCH" || it == "CONFIRM" }
                    ?: "CONFIRM/MATCH"
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "click_attempted:$action",
                )
                val clicked = actionNode.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK,
                )
                if (!clicked) {
                    store.recordAcceptanceAttempt(
                        attemptedAt = System.currentTimeMillis(),
                        verification = "failed_click_returned_false",
                    )
                    actionNode.recycle()
                    return@post
                }
                val actionDuration = SystemClock.elapsedRealtime() - attemptAt
                Log.d(
                    TIMING_TAG,
                    "Uber action=$action clickDurationMs=$actionDuration",
                )
                handler.postDelayed({
                    verifyUberAction(action)
                    actionNode.recycle()
                }, ACCEPTANCE_VERIFY_DELAY_MS)
            } catch (error: Exception) {
                store.recordAcceptanceAttempt(
                    attemptedAt = System.currentTimeMillis(),
                    verification = "failed_exception:${error.message}",
                )
                actionNode.recycle()
                Log.w(TIMING_TAG, "Uber action execution failed", error)
            }
        }
    }

    private fun verifyUberAction(action: String) {
        val verifyStart = SystemClock.elapsedRealtime()
        val roots = inspectRelevantWindows().roots
        val stillShowingAction = roots.any { snapshot ->
            val lower = snapshot.text.lowercase()
            lower.contains(action.lowercase()) &&
                (lower.contains("new request") ||
                    lower.contains("trip request") ||
                    lower.contains("bike") ||
                    lower.contains("parcel"))
        }
        val verification = if (stillShowingAction) {
            "pending_or_not_verified"
        } else {
            "action_disappeared_verification_needed"
        }
        val duration = SystemClock.elapsedRealtime() - verifyStart
        store.recordAcceptanceAttempt(
            attemptedAt = System.currentTimeMillis(),
            verification = "$verification:$action:verifyMs=$duration",
        )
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
        payload["actionLabel"] = details?.actionLabel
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
        val isAction = combined.contains("confirm") ||
            combined.contains("match") ||
            combined.contains("accept ride")
        if (node.isVisibleToUser && isAction) {
            onConfirmNode()
            val label = when {
                combined.contains("match") -> "MATCH"
                combined.contains("confirm") -> "CONFIRM"
                else -> "CONFIRM"
            }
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
                val childText = (
                    child.text?.toString().orEmpty() + " " +
                        child.contentDescription?.toString().orEmpty()
                    ).lowercase()
                if (!(
                    childText.contains("confirm") ||
                        childText.contains("match") ||
                        childText.contains("accept ride")
                    )
                ) {
                    child.recycle()
                }
            }
        }
    }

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
        private const val ACCEPTANCE_VERIFY_DELAY_MS = 120L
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

        fun setEventSink(sink: EventChannel.EventSink?) {
            eventSink = sink
        }
    }
}
