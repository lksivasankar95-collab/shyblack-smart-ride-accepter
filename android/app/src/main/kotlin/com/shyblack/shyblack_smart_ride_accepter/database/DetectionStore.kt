package com.shyblack.shyblack_smart_ride_accepter.database

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MonitoringSettings(
    val minimumFarePaise: Long,
    val maxPickupDistanceKm: Double = DetectionStore.DEFAULT_MAX_PICKUP_DISTANCE_KM,
    val platforms: Set<RidePlatform>,
    val notificationsEnabled: Boolean,
    val overlayEnabled: Boolean,
    val protectedPackages: Set<String> = SecureAppPolicy.defaultPackages,
    val protectedModeEnabled: Boolean = true,
    val automaticAcceptanceEnabled: Boolean = false,
    val autoAcceptTestMode: Boolean = false,
    val autoAcceptDecisionEnabled: Boolean = false,
    val realPlatformActionsAllowed: Boolean = false,
    val autoAcceptTestScenario: String = "unset",
) {
    val minimumFare: Double
        get() = minimumFarePaise / 100.0
}

data class AutoAcceptTestConfig(
    val testMode: Boolean,
    val decisionEnabled: Boolean,
    val realPlatformActionsAllowed: Boolean,
    val scenario: String,
)

data class AutoAcceptTestResult(
    val id: String,
    val scenario: String,
    val platform: String,
    val fare: Double?,
    val farePaise: Long?,
    val confidence: Double,
    val eligibility: String,
    val autoAcceptDecision: Boolean,
    val dispatchReached: Boolean,
    val safetyGateResult: String,
    val realPlatformActionBlocked: Boolean,
    val realPlatformActionPerformed: Boolean,
    val duplicate: Boolean,
    val detectedAt: Long,
    val decisionAt: Long,
    val detectionLatencyMs: Long,
    val decisionLatencyMs: Long,
    val sourcePackage: String?,
    val fingerprint: String,
    val reason: String?,
    val actionLabel: String?,
) {
    fun toJson(): JSONObject {
        return JSONObject()
            .put("id", id)
            .put("scenario", scenario)
            .put("platform", platform)
            .put("fare", fare ?: JSONObject.NULL)
            .put("farePaise", farePaise ?: JSONObject.NULL)
            .put("confidence", confidence)
            .put("eligibility", eligibility)
            .put("autoAcceptDecision", autoAcceptDecision)
            .put("dispatchReached", dispatchReached)
            .put("safetyGateResult", safetyGateResult)
            .put("realPlatformActionBlocked", realPlatformActionBlocked)
            .put("realPlatformActionPerformed", realPlatformActionPerformed)
            .put("duplicate", duplicate)
            .put("detectedAt", detectedAt)
            .put("decisionAt", decisionAt)
            .put("detectionLatencyMs", detectionLatencyMs)
            .put("decisionLatencyMs", decisionLatencyMs)
            .put("sourcePackage", sourcePackage ?: JSONObject.NULL)
            .put("fingerprint", fingerprint)
            .put("reason", reason ?: JSONObject.NULL)
            .put("actionLabel", actionLabel ?: JSONObject.NULL)
    }

    fun toMap(): Map<String, Any?> {
        return mapOf(
            "id" to id,
            "scenario" to scenario,
            "platform" to platform,
            "fare" to fare,
            "farePaise" to farePaise,
            "confidence" to confidence,
            "eligibility" to eligibility,
            "autoAcceptDecision" to autoAcceptDecision,
            "dispatchReached" to dispatchReached,
            "safetyGateResult" to safetyGateResult,
            "realPlatformActionBlocked" to realPlatformActionBlocked,
            "realPlatformActionPerformed" to realPlatformActionPerformed,
            "duplicate" to duplicate,
            "detectedAt" to detectedAt,
            "decisionAt" to decisionAt,
            "detectionLatencyMs" to detectionLatencyMs,
            "decisionLatencyMs" to decisionLatencyMs,
            "sourcePackage" to sourcePackage,
            "fingerprint" to fingerprint,
            "reason" to reason,
            "actionLabel" to actionLabel,
        )
    }

    companion object {
        fun fromJson(json: JSONObject): AutoAcceptTestResult {
            return AutoAcceptTestResult(
                id = json.optString("id"),
                scenario = json.optString("scenario", "unset"),
                platform = json.optString("platform"),
                fare = if (json.isNull("fare")) null else json.optDouble("fare"),
                farePaise = if (json.isNull("farePaise")) null else json.optLong("farePaise"),
                confidence = json.optDouble("confidence", 0.0),
                eligibility = json.optString("eligibility", "rejected"),
                autoAcceptDecision = json.optBoolean("autoAcceptDecision", false),
                dispatchReached = json.optBoolean("dispatchReached", false),
                safetyGateResult = json.optString("safetyGateResult", "not_reached"),
                realPlatformActionBlocked = json.optBoolean("realPlatformActionBlocked", false),
                realPlatformActionPerformed = json.optBoolean(
                    "realPlatformActionPerformed",
                    false,
                ),
                duplicate = json.optBoolean("duplicate", false),
                detectedAt = json.optLong("detectedAt", 0L),
                decisionAt = json.optLong("decisionAt", 0L),
                detectionLatencyMs = json.optLong("detectionLatencyMs", 0L),
                decisionLatencyMs = json.optLong("decisionLatencyMs", 0L),
                sourcePackage = if (json.isNull("sourcePackage")) {
                    null
                } else {
                    json.optString("sourcePackage")
                },
                fingerprint = json.optString("fingerprint", ""),
                reason = if (json.isNull("reason")) null else json.optString("reason"),
                actionLabel = if (json.isNull("actionLabel")) {
                    null
                } else {
                    json.optString("actionLabel")
                },
            )
        }
    }
}

data class DetectionRecord(
    val id: String,
    val platform: RidePlatform,
    val fare: Double?,
    val farePaise: Long?,
    val detectedAt: Long,
    val eligibility: String,
    val confidence: Double,
    val fingerprint: String,
    val source: String = "accessibility",
    val acceptanceState: String = if (eligibility == "eligible") {
        "driverActionRequired"
    } else {
        "rejected"
    },
    val minimumFarePaise: Long? = null,
    val decisionReason: String? = null,
    val category: String? = null,
    val paymentType: String? = null,
    val riderRating: Double? = null,
    val earningPerKm: String? = null,
    val premiumAmount: String? = null,
    val actionLabel: String? = null,
    val dedupeKey: String = "",
    val pickupAddress: String? = null,
    val dropAddress: String? = null,
) {
    fun toJson(): JSONObject {
        return JSONObject()
            .put("id", id)
            .put("platform", platform.wireName)
            .put("fare", fare ?: JSONObject.NULL)
            .put("farePaise", farePaise ?: JSONObject.NULL)
            .put("detectedAt", detectedAt)
            .put("eligibility", eligibility)
            .put("confidence", confidence)
            .put("fingerprint", fingerprint)
            .put("source", source)
            .put("acceptanceState", acceptanceState)
            .put("minimumFarePaise", minimumFarePaise ?: JSONObject.NULL)
            .put("decisionReason", decisionReason ?: JSONObject.NULL)
            .put("category", category ?: JSONObject.NULL)
            .put("paymentType", paymentType ?: JSONObject.NULL)
            .put("riderRating", riderRating ?: JSONObject.NULL)
            .put("earningPerKm", earningPerKm ?: JSONObject.NULL)
            .put("premiumAmount", premiumAmount ?: JSONObject.NULL)
            .put("actionLabel", actionLabel ?: JSONObject.NULL)
            .put("dedupeKey", dedupeKey)
            .put("pickupAddress", pickupAddress ?: JSONObject.NULL)
            .put("dropAddress", dropAddress ?: JSONObject.NULL)
    }

    fun toMap(): Map<String, Any?> {
        return mapOf(
            "id" to id,
            "platform" to platform.wireName,
            "fare" to fare,
            "farePaise" to farePaise,
            "detectedAt" to detectedAt,
            "eligibility" to eligibility,
            "confidence" to confidence,
            "fingerprint" to fingerprint,
            "source" to source,
            "acceptanceState" to acceptanceState,
            "minimumFarePaise" to minimumFarePaise,
            "decisionReason" to decisionReason,
            "category" to category,
            "paymentType" to paymentType,
            "riderRating" to riderRating,
            "earningPerKm" to earningPerKm,
            "premiumAmount" to premiumAmount,
            "actionLabel" to actionLabel,
            "dedupeKey" to dedupeKey,
            "pickupAddress" to pickupAddress,
            "dropAddress" to dropAddress,
        )
    }

    companion object {
        fun fromJson(json: JSONObject): DetectionRecord {
            val platform = RidePlatform.fromWireName(json.optString("platform"))
                ?: RidePlatform.RAPIDO
            val eligibility = json.optString("eligibility", "rejected")
            return DetectionRecord(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                platform = platform,
                fare = if (json.isNull("fare")) null else json.optDouble("fare"),
                farePaise = if (json.isNull("farePaise")) null else json.optLong("farePaise"),
                detectedAt = json.optLong("detectedAt", System.currentTimeMillis()),
                eligibility = eligibility,
                confidence = json.optDouble("confidence", 0.0),
                fingerprint = json.optString("fingerprint", ""),
                source = json.optString("source", "accessibility"),
                acceptanceState = normalizeAcceptanceState(
                    json.optString("acceptanceState"),
                    eligibility,
                ),
                minimumFarePaise = if (json.isNull("minimumFarePaise")) {
                    null
                } else {
                    json.optLong("minimumFarePaise")
                },
                decisionReason = if (json.isNull("decisionReason")) {
                    null
                } else {
                    json.optString("decisionReason")
                },
                category = if (json.isNull("category")) null else json.optString("category"),
                paymentType = if (json.isNull("paymentType")) {
                    null
                } else {
                    json.optString("paymentType")
                },
                riderRating = if (json.isNull("riderRating")) {
                    null
                } else {
                    json.optDouble("riderRating")
                },
                earningPerKm = if (json.isNull("earningPerKm")) {
                    null
                } else {
                    json.optString("earningPerKm")
                },
                premiumAmount = if (json.isNull("premiumAmount")) {
                    null
                } else {
                    json.optString("premiumAmount")
                },
                actionLabel = if (json.isNull("actionLabel")) {
                    null
                } else {
                    json.optString("actionLabel")
                },
                dedupeKey = json.optString("dedupeKey", ""),
                pickupAddress = if (json.isNull("pickupAddress")) {
                    null
                } else {
                    json.optString("pickupAddress")
                },
                dropAddress = if (json.isNull("dropAddress")) {
                    null
                } else {
                    json.optString("dropAddress")
                },
            )
        }

        private fun normalizeAcceptanceState(value: String?, eligibility: String): String {
            return when (value) {
                "waitingForDriverAction" -> "driverActionRequired"
                "driverConfirmed" -> "acceptedConfirmed"
                "failed" -> "acceptanceFailed"
                "detected" -> "offerDetected"
                null, "" -> if (eligibility == "eligible") {
                    "driverActionRequired"
                } else {
                    "rejected"
                }
                else -> value
            }
        }
    }
}

class DetectionStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadSettings(): MonitoringSettings {
        val minimumFarePaise = if (prefs.contains(KEY_MINIMUM_FARE_PAISE)) {
            prefs.getLong(KEY_MINIMUM_FARE_PAISE, DEFAULT_MINIMUM_FARE_PAISE)
                .takeIf { it > 0 } ?: DEFAULT_MINIMUM_FARE_PAISE
        } else {
            prefs.getFloat(KEY_MINIMUM_FARE, DEFAULT_MINIMUM_FARE.toFloat())
                .toDouble()
                .takeIf { it > 0 && it.isFinite() }
                ?.let { rupeesToPaise(it) }
                ?: DEFAULT_MINIMUM_FARE_PAISE
        }

        val platforms = if (prefs.contains(KEY_PLATFORMS)) {
            val csv = prefs.getString(KEY_PLATFORMS, "") ?: ""
            csv.split(",")
                .mapNotNull { RidePlatform.fromWireName(it) }
                .toSet()
        } else {
            RidePlatform.entries.toSet()
        }

        val protectedPackages = if (prefs.contains(KEY_PROTECTED_PACKAGES)) {
            val csv = prefs.getString(KEY_PROTECTED_PACKAGES, "") ?: ""
            SecureAppPolicy.sanitize(csv.split(","))
        } else {
            SecureAppPolicy.defaultPackages
        }

        val maxPickupDistanceKm = prefs
            .getFloat(
                KEY_MAX_PICKUP_DISTANCE_KM,
                DEFAULT_MAX_PICKUP_DISTANCE_KM.toFloat(),
            )
            .toDouble()
            .takeIf { it.isFinite() && it > 0.0 && it <= MAX_PICKUP_DISTANCE_KM }
            ?: DEFAULT_MAX_PICKUP_DISTANCE_KM

        return MonitoringSettings(
            minimumFarePaise = minimumFarePaise,
            maxPickupDistanceKm = maxPickupDistanceKm,
            platforms = platforms,
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            overlayEnabled = prefs.getBoolean(KEY_OVERLAY, true),
            protectedPackages = protectedPackages,
            protectedModeEnabled = prefs.getBoolean(KEY_PROTECTED_MODE, true),
            automaticAcceptanceEnabled =
                prefs.getBoolean(KEY_AUTOMATIC_ACCEPTANCE, false),
            autoAcceptTestMode = prefs.getBoolean(KEY_TEST_MODE, false),
            autoAcceptDecisionEnabled = prefs.getBoolean(KEY_TEST_DECISION, false),
            // Never allow real taps unless the isolated test configuration has
            // explicitly opted in. Defaults to false and is forced false by
            // enableAutoAcceptTestMode().
            realPlatformActionsAllowed =
                prefs.getBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false),
            autoAcceptTestScenario = prefs.getString(KEY_TEST_SCENARIO, "unset") ?: "unset",
        )
    }

    @Synchronized
    fun saveSettings(
        minimumFare: Double,
        platforms: Set<RidePlatform>,
        notificationsEnabled: Boolean,
        overlayEnabled: Boolean,
        protectedPackages: Set<String> = SecureAppPolicy.defaultPackages,
        protectedModeEnabled: Boolean = true,
        minimumFarePaise: Long? = null,
        automaticAcceptanceEnabled: Boolean = false,
        maxPickupDistanceKm: Double? = null,
    ) {
        val previousPaise = prefs.getLong(KEY_MINIMUM_FARE_PAISE, 0L)
        val fallbackPaise = previousPaise.takeIf { it > 0L }
            ?: DEFAULT_MINIMUM_FARE_PAISE
        val safeFarePaise = if (minimumFarePaise != null && minimumFarePaise > 0L) {
            minimumFarePaise
        } else if (minimumFare > 0 && minimumFare.isFinite()) {
            rupeesToPaise(minimumFare).takeIf { it > 0L } ?: fallbackPaise
        } else {
            fallbackPaise
        }
        val safePackages = SecureAppPolicy.sanitize(protectedPackages)
        val previousPickupKm = prefs
            .getFloat(
                KEY_MAX_PICKUP_DISTANCE_KM,
                DEFAULT_MAX_PICKUP_DISTANCE_KM.toFloat(),
            )
            .toDouble()
            .takeIf { it.isFinite() && it > 0.0 && it <= MAX_PICKUP_DISTANCE_KM }
            ?: DEFAULT_MAX_PICKUP_DISTANCE_KM
        val safePickupKm = if (
            maxPickupDistanceKm != null &&
            maxPickupDistanceKm.isFinite() &&
            maxPickupDistanceKm > 0.0 &&
            maxPickupDistanceKm <= MAX_PICKUP_DISTANCE_KM
        ) {
            maxPickupDistanceKm
        } else {
            previousPickupKm
        }
        prefs.edit()
            .putLong(KEY_MINIMUM_FARE_PAISE, safeFarePaise)
            .putFloat(KEY_MINIMUM_FARE, (safeFarePaise / 100.0).toFloat())
            .putFloat(KEY_MAX_PICKUP_DISTANCE_KM, safePickupKm.toFloat())
            .putString(KEY_PLATFORMS, platforms.joinToString(",") { it.wireName })
            .putBoolean(KEY_NOTIFICATIONS, notificationsEnabled)
            .putBoolean(KEY_OVERLAY, overlayEnabled)
            .putString(KEY_PROTECTED_PACKAGES, safePackages.sorted().joinToString(","))
            .putBoolean(KEY_PROTECTED_MODE, protectedModeEnabled)
            .putBoolean(KEY_AUTOMATIC_ACCEPTANCE, automaticAcceptanceEnabled)
            .apply()
    }

    @Synchronized
    fun autoAcceptTestConfig(): AutoAcceptTestConfig = AutoAcceptTestConfig(
        testMode = prefs.getBoolean(KEY_TEST_MODE, false),
        decisionEnabled = prefs.getBoolean(KEY_TEST_DECISION, false),
        realPlatformActionsAllowed =
            prefs.getBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false),
        scenario = prefs.getString(KEY_TEST_SCENARIO, "unset") ?: "unset",
    )

    /**
     * Enables the isolated Auto Accept test decision. Real platform actions are
     * always forced OFF, so the pipeline can reach the execution-dispatch
     * boundary while the safety gate blocks every real Match/Accept/Confirm tap.
     * Production preferences are not modified by this method.
     */
    @Synchronized
    fun enableAutoAcceptTestMode(scenario: String? = null) {
        prefs.edit()
            .putBoolean(KEY_TEST_MODE, true)
            .putBoolean(KEY_TEST_DECISION, true)
            .putBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false)
            .putString(KEY_TEST_SCENARIO, scenario?.takeIf { it.isNotBlank() } ?: "unset")
            .apply()
    }

    @Synchronized
    fun setAutoAcceptTestScenario(scenario: String?) {
        prefs.edit()
            .putString(KEY_TEST_SCENARIO, scenario?.takeIf { it.isNotBlank() } ?: "unset")
            .apply()
    }

    @Synchronized
    fun disableAutoAcceptTestMode() {
        prefs.edit()
            .putBoolean(KEY_TEST_MODE, false)
            .putBoolean(KEY_TEST_DECISION, false)
            .putBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false)
            .apply()
    }

    @Synchronized
    fun isDuplicateTestOffer(
        platform: String,
        fingerprint: String,
        detectedAt: Long,
    ): Boolean {
        val existing = readTestResultsJson()
        val entries = sequence {
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                yield(
                    OfferDedupePolicy.Entry(
                        platform = item.optString("platform"),
                        fingerprint = item.optString("fingerprint"),
                        dedupeKey = item.optString("dedupeKey"),
                        detectedAt = item.optLong("detectedAt", 0L),
                    ),
                )
            }
        }
        return OfferDedupePolicy.isDuplicate(
            platform = platform,
            fingerprint = fingerprint,
            dedupeKey = "",
            detectedAt = detectedAt,
            existing = entries,
        )
    }

    @Synchronized
    fun isDuplicateRecentOffer(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
    ): Boolean {
        val existing = readRecentOffersJson()
        val entries = sequence {
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                yield(
                    OfferDedupePolicy.Entry(
                        platform = item.optString("platform"),
                        fingerprint = item.optString("fingerprint"),
                        dedupeKey = item.optString("dedupeKey"),
                        detectedAt = item.optLong("detectedAt", 0L),
                    ),
                )
            }
        }
        return OfferDedupePolicy.isDuplicate(
            platform = platform,
            fingerprint = fingerprint,
            dedupeKey = dedupeKey,
            detectedAt = detectedAt,
            existing = entries,
            ttlMs = PROCESSED_OFFER_TTL_MS,
        )
    }

    @Synchronized
    fun recordRecentOffer(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
    ) {
        if (fingerprint.isBlank() && dedupeKey.isBlank()) return
        val existing = readRecentOffersJson()
        existing.put(
            JSONObject()
                .put("platform", platform)
                .put("fingerprint", fingerprint)
                .put("dedupeKey", dedupeKey)
                .put("detectedAt", detectedAt),
        )
        while (existing.length() > MAX_RECENT_OFFERS) {
            existing.remove(0)
        }
        prefs.edit().putString(KEY_RECENT_OFFERS, existing.toString()).apply()
    }

    private fun readRecentOffersJson(): JSONArray {
        val raw = prefs.getString(KEY_RECENT_OFFERS, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    @Synchronized
    fun addAutoAcceptTestResult(result: AutoAcceptTestResult) {
        val existing = readTestResultsJson()
        existing.put(result.toJson())
        while (existing.length() > MAX_TEST_RESULTS) {
            existing.remove(0)
        }
        prefs.edit().putString(KEY_TEST_RESULTS, existing.toString()).apply()
    }

    @Synchronized
    fun peekAutoAcceptTestResults(limit: Int = MAX_TEST_RESULTS): List<Map<String, Any?>> {
        val array = readTestResultsJson()
        val result = mutableListOf<Map<String, Any?>>()
        val count = minOf(array.length(), limit)
        for (index in 0 until count) {
            val item = array.optJSONObject(index) ?: continue
            result.add(AutoAcceptTestResult.fromJson(item).toMap())
        }
        return result
    }

    @Synchronized
    fun clearAutoAcceptTestResults() {
        prefs.edit().putString(KEY_TEST_RESULTS, "[]").apply()
    }

    @Synchronized
    fun autoAcceptTestResultCount(): Int = readTestResultsJson().length()

    private fun readTestResultsJson(): JSONArray {
        val raw = prefs.getString(KEY_TEST_RESULTS, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    @Synchronized
    fun status(): String {
        return prefs.getString(KEY_STATUS, STATUS_STOPPED) ?: STATUS_STOPPED
    }

    @Synchronized
    fun setStatus(status: String) {
        prefs.edit().putString(KEY_STATUS, status).apply()
    }

    @Synchronized
    fun touchHeartbeat(now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_SERVICE_HEARTBEAT, now).apply()
    }

    @Synchronized
    fun clearHeartbeat() {
        prefs.edit().remove(KEY_SERVICE_HEARTBEAT).apply()
    }

    @Synchronized
    fun isServiceAlive(now: Long = System.currentTimeMillis()): Boolean {
        val heartbeat = prefs.getLong(KEY_SERVICE_HEARTBEAT, 0L)
        if (heartbeat <= 0L) return false
        val age = now - heartbeat
        return age in 0..HEARTBEAT_TIMEOUT_MS
    }

    /**
     * Detection is governed by the driver's explicit monitoring intent and the
     * UPI/secure-app safety lock, not by the foreground service heartbeat. The
     * heartbeat pauses while the CPU sleeps and must never make the detection
     * pipeline silently stop; the foreground service is revived separately.
     */
    @Synchronized
    fun isMonitoringActive(): Boolean =
        status() == STATUS_RUNNING && !isUpiProtectionActive()

    @Synchronized
    fun effectiveStatus(): String {
        val current = status()
        return if (
            current != STATUS_STOPPED &&
            current != STATUS_ERROR &&
            !isServiceAlive()
        ) {
            STATUS_STOPPED
        } else {
            current
        }
    }

    @Synchronized
    fun setOverlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY, enabled).apply()
    }

    @Synchronized
    fun isOverlayVisible(): Boolean = prefs.getBoolean(KEY_OVERLAY_VISIBLE, false)

    @Synchronized
    fun setOverlayVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY_VISIBLE, visible).apply()
    }

    @Synchronized
    fun setSecureAppActive(active: Boolean, packageName: String? = null) {
        prefs.edit()
            .putBoolean(KEY_SECURE_APP_ACTIVE, active)
            .putString(KEY_SECURE_APP_PACKAGE, if (active) packageName else null)
            .apply()
    }

    @Synchronized
    fun isSecureAppActive(): Boolean = prefs.getBoolean(KEY_SECURE_APP_ACTIVE, false)

    @Synchronized
    fun secureAppPackage(): String? = prefs.getString(KEY_SECURE_APP_PACKAGE, null)

    @Synchronized
    fun setManualUpiProtection(active: Boolean) {
        prefs.edit().putBoolean(KEY_MANUAL_UPI_PROTECTION, active).apply()
    }

    @Synchronized
    fun isManualUpiProtectionActive(): Boolean =
        prefs.getBoolean(KEY_MANUAL_UPI_PROTECTION, false)

    @Synchronized
    fun isUpiProtectionActive(): Boolean =
        isManualUpiProtectionActive() || isSecureAppActive()

    @Synchronized
    fun recordAccessibilityEvent(packageName: String?, eventType: Int, at: Long) {
        val isRideEvent = RidePlatform.fromPackage(packageName) != null
        prefs.edit()
            .putLong(KEY_DIAG_LAST_EVENT_AT, at)
            .putString(KEY_DIAG_LAST_EVENT_PACKAGE, packageName)
            .putInt(KEY_DIAG_LAST_EVENT_TYPE, eventType)
            .putLong(
                KEY_DIAG_EVENT_COUNT,
                prefs.getLong(KEY_DIAG_EVENT_COUNT, 0L) + 1L,
            )
            .putLong(
                KEY_DIAG_RIDE_EVENT_COUNT,
                prefs.getLong(KEY_DIAG_RIDE_EVENT_COUNT, 0L) + if (isRideEvent) 1L else 0L,
            )
            .apply()
    }

    /**
     * Reads the live accessibility enablement instead of trusting a persisted
     * flag that can be clobbered by the outgoing process during an app update.
     */
    @Synchronized
    fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "${appContext.packageName}/" +
            "com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService"
        val enabled = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        if (enabled.split(':').any { it.equals(expected, ignoreCase = true) }) {
            return true
        }
        val manager = appContext.getSystemService(AccessibilityManager::class.java)
            ?: return false
        return manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        ).any { info ->
            info.resolveInfo?.serviceInfo?.packageName == appContext.packageName
        }
    }

    @Synchronized
    fun recordAccessibilityConnected(connected: Boolean) {
        prefs.edit()
            .putBoolean(KEY_HEALTH_ACCESSIBILITY_CONNECTED, connected)
            .putLong(KEY_HEALTH_ACCESSIBILITY_CHANGED_AT, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun recordDetectionEngineState(state: String, reason: String?) {
        prefs.edit()
            .putString(KEY_HEALTH_DETECTION_ENGINE, state)
            .putString(KEY_HEALTH_DETECTION_FAILURE, reason)
            .apply()
    }

    @Synchronized
    fun recordUberWindowEventIfPackage(
        packageName: String?,
        windowId: Int,
        eventType: Int,
    ) {
        val normalized = packageName?.lowercase().orEmpty()
        val isUber = normalized == "com.ubercab" ||
            normalized == "com.ubercab.driver" ||
            normalized.startsWith("com.ubercab.")
        if (!isUber) return
        prefs.edit()
            .putLong(KEY_HEALTH_LAST_UBER_EVENT_AT, System.currentTimeMillis())
            .putInt(KEY_HEALTH_LAST_UBER_WINDOW_ID, windowId)
            .putInt(KEY_HEALTH_LAST_UBER_EVENT_TYPE, eventType)
            .putString(KEY_HEALTH_UBER_EVENT_RECEPTION, "ACTIVE")
            .apply()
    }

    @Synchronized
    fun recordWindowInspection(healthy: Boolean, durationMs: Long, reason: String?) {
        prefs.edit()
            .putString(
                KEY_HEALTH_WINDOW_INSPECTION,
                if (healthy) "HEALTHY" else "FAILED",
            )
            .putLong(KEY_HEALTH_WINDOW_INSPECTION_DURATION_MS, durationMs)
            .putString(KEY_HEALTH_WINDOW_FAILURE, reason)
            .putLong(
                KEY_DIAG_WINDOW_INSPECTION_COUNT,
                prefs.getLong(KEY_DIAG_WINDOW_INSPECTION_COUNT, 0L) + 1L,
            )
            .apply()
    }

    @Synchronized
    fun recordRideContext(packageName: String?, at: Long = System.currentTimeMillis()) {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        if (normalized.isBlank() || RidePlatform.fromPackage(normalized) == null) return
        prefs.edit()
            .putString(KEY_RIDE_CONTEXT_PACKAGE, normalized)
            .putLong(KEY_RIDE_CONTEXT_AT, at)
            .apply()
    }

    @Synchronized
    fun lastRideContext(): Pair<String, Long>? {
        val packageName = prefs.getString(KEY_RIDE_CONTEXT_PACKAGE, null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val at = prefs.getLong(KEY_RIDE_CONTEXT_AT, 0L)
        if (at <= 0L) return null
        return packageName to at
    }

    @Synchronized
    fun recordUberWindowSeen(
        windowId: Int,
        windowType: Int,
        packageName: String?,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        rootAvailable: Boolean,
        textLength: Int,
    ) {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        val isUber = normalized == "com.ubercab.driver" ||
            normalized.startsWith("com.ubercab.driver.")
        if (!isUber) return
        prefs.edit()
            .putString(KEY_HEALTH_LAST_UBER_WINDOW_BOUNDS, "$left,$top,$right,$bottom")
            .putInt(KEY_HEALTH_LAST_UBER_WINDOW_ID, windowId)
            .putInt(KEY_HEALTH_LAST_UBER_WINDOW_TYPE, windowType)
            .putString(KEY_HEALTH_LAST_UBER_WINDOW_PACKAGE, normalized)
            .putBoolean(KEY_HEALTH_LAST_UBER_WINDOW_ROOT, rootAvailable)
            .putInt(KEY_HEALTH_LAST_UBER_WINDOW_TEXT_LEN, textLength)
            .putLong(KEY_HEALTH_LAST_UBER_WINDOW_AT, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun recordOcrInvocation(crop: String, source: String) {
        prefs.edit()
            .putLong(
                KEY_DIAG_OCR_INVOCATION_COUNT,
                prefs.getLong(KEY_DIAG_OCR_INVOCATION_COUNT, 0L) + 1L,
            )
            .putString(KEY_DIAG_LAST_OCR_CROP, crop)
            .putString(KEY_DIAG_LAST_OCR_SOURCE, source)
            .putLong(KEY_DIAG_LAST_OCR_AT, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun recordOcrCompletion(success: Boolean, textLength: Int, reason: String?) {
        val editor = prefs.edit()
            .putLong(
                KEY_DIAG_OCR_COMPLETION_COUNT,
                prefs.getLong(KEY_DIAG_OCR_COMPLETION_COUNT, 0L) + 1L,
            )
            .putInt(KEY_DIAG_LAST_OCR_TEXT_LEN, textLength)
            .putString(KEY_DIAG_LAST_OCR_REASON, reason)
            .putLong(KEY_DIAG_LAST_OCR_COMPLETION_AT, System.currentTimeMillis())
        if (success) {
            editor.putLong(
                KEY_DIAG_OCR_SUCCESS_COUNT,
                prefs.getLong(KEY_DIAG_OCR_SUCCESS_COUNT, 0L) + 1L,
            )
        } else {
            editor.putLong(
                KEY_DIAG_OCR_FAILURE_COUNT,
                prefs.getLong(KEY_DIAG_OCR_FAILURE_COUNT, 0L) + 1L,
            )
        }
        editor.apply()
    }

    @Synchronized
    fun recordOcrRejection(reason: String) {
        prefs.edit()
            .putLong(
                KEY_DIAG_OCR_REJECTION_COUNT,
                prefs.getLong(KEY_DIAG_OCR_REJECTION_COUNT, 0L) + 1L,
            )
            .putString(KEY_DIAG_LAST_OCR_REJECTION, reason)
            .putLong(KEY_DIAG_LAST_OCR_REJECTION_AT, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun recordDetectionLatency(latencyMs: Long) {
        val raw = prefs.getString(KEY_HEALTH_LATENCY_HISTORY, "") ?: ""
        val history = raw.split(',')
            .mapNotNull { it.toLongOrNull() }
            .toMutableList()
        history.add(latencyMs.coerceAtLeast(0L))
        while (history.size > 500) history.removeAt(0)
        val sorted = history.sorted()
        fun percentile(percentile: Double): Long {
            if (sorted.isEmpty()) return 0L
            val index = ((percentile * (sorted.size - 1)).toInt())
                .coerceIn(0, sorted.size - 1)
            return sorted[index]
        }
        prefs.edit()
            .putString(KEY_HEALTH_LATENCY_HISTORY, history.joinToString(","))
            .putLong(KEY_HEALTH_LAST_LATENCY_MS, latencyMs)
            .putLong(KEY_HEALTH_P50_LATENCY_MS, percentile(0.50))
            .putLong(KEY_HEALTH_P95_LATENCY_MS, percentile(0.95))
            .putLong(KEY_HEALTH_P99_LATENCY_MS, percentile(0.99))
            .putLong(KEY_HEALTH_MAX_LATENCY_MS, sorted.last())
            .apply()
    }

    @Synchronized
    fun recordDetectionFailure(reason: String) {
        prefs.edit()
            .putString(KEY_HEALTH_DETECTION_FAILURE, reason)
            .putString(KEY_HEALTH_DETECTION_ENGINE, "ERROR")
            .apply()
    }

    @Synchronized
    fun recordAcceptanceAttempt(attemptedAt: Long, verification: String) {
        prefs.edit()
            .putLong(KEY_HEALTH_LAST_ACCEPTANCE_ATTEMPT, attemptedAt)
            .putString(KEY_HEALTH_ACCEPTANCE_VERIFICATION, verification)
            .apply()
    }

    @Synchronized
    fun recordDetected(platform: RidePlatform, at: Long) {
        prefs.edit()
            .putString(KEY_DIAG_LAST_PLATFORM, platform.wireName)
            .putLong(KEY_DIAG_LAST_DETECTED_AT, at)
            .putLong(
                KEY_DIAG_DETECTION_COUNT,
                prefs.getLong(KEY_DIAG_DETECTION_COUNT, 0L) + 1L,
            )
            .apply()
    }

    @Synchronized
    fun recordFareExtracted(
        platform: RidePlatform,
        fare: Double?,
        farePaise: Long?,
        confidence: Double,
        reason: String,
        at: Long,
    ) {
        prefs.edit()
            .putString(KEY_DIAG_LAST_PLATFORM, platform.wireName)
            .putLong(KEY_DIAG_LAST_FARE_PAISE, farePaise ?: 0L)
            .putBoolean(KEY_DIAG_HAS_FARE, fare != null)
            .putFloat(KEY_DIAG_LAST_CONFIDENCE, confidence.toFloat())
            .putString(KEY_DIAG_LAST_FARE_REASON, reason)
            .putLong(KEY_DIAG_LAST_EXTRACTED_AT, at)
            .apply()
    }

    @Synchronized
    fun recordDecision(
        platform: RidePlatform,
        fare: Double?,
        farePaise: Long?,
        minimumFare: Double,
        minimumFarePaise: Long,
        decision: String,
        reason: String,
        at: Long,
        totalMs: Long,
    ) {
        val editor = prefs.edit()
            .putString(KEY_DIAG_LAST_PLATFORM, platform.wireName)
            .putLong(KEY_DIAG_LAST_FARE_PAISE, farePaise ?: 0L)
            .putBoolean(KEY_DIAG_HAS_FARE, fare != null)
            .putLong(KEY_DIAG_LAST_MINIMUM_PAISE, minimumFarePaise)
            .putString(KEY_DIAG_LAST_DECISION, decision)
            .putString(KEY_DIAG_LAST_DECISION_REASON, reason)
            .putLong(KEY_DIAG_LAST_DECIDED_AT, at)
            .putLong(KEY_DIAG_LAST_DURATION_MS, totalMs)
        when (decision) {
            "eligible" -> editor.putLong(
                KEY_DIAG_ELIGIBLE_COUNT,
                prefs.getLong(KEY_DIAG_ELIGIBLE_COUNT, 0L) + 1L,
            )
            "ignored" -> editor.putLong(
                KEY_DIAG_IGNORED_COUNT,
                prefs.getLong(KEY_DIAG_IGNORED_COUNT, 0L) + 1L,
            )
            else -> editor.putLong(
                KEY_DIAG_REJECTED_COUNT,
                prefs.getLong(KEY_DIAG_REJECTED_COUNT, 0L) + 1L,
            )
        }
        editor.apply()
    }

    @Synchronized
    fun recordPersisted(at: Long) {
        prefs.edit()
            .putLong(KEY_DIAG_LAST_PERSISTED_AT, at)
            .putLong(
                KEY_DIAG_PERSISTED_COUNT,
                prefs.getLong(KEY_DIAG_PERSISTED_COUNT, 0L) + 1L,
            )
            .apply()
    }

    @Synchronized
    fun recordNotified(at: Long) {
        prefs.edit()
            .putLong(KEY_DIAG_LAST_NOTIFIED_AT, at)
            .putLong(
                KEY_DIAG_NOTIFICATION_COUNT,
                prefs.getLong(KEY_DIAG_NOTIFICATION_COUNT, 0L) + 1L,
            )
            .apply()
    }

    @Synchronized
    fun recordServiceStart(restart: Boolean) {
        val editor = prefs.edit().putLong(
            KEY_DIAG_SERVICE_START_COUNT,
            prefs.getLong(KEY_DIAG_SERVICE_START_COUNT, 0L) + 1L,
        )
        if (restart) {
            editor.putLong(
                KEY_DIAG_SERVICE_RESTART_COUNT,
                prefs.getLong(KEY_DIAG_SERVICE_RESTART_COUNT, 0L) + 1L,
            )
        }
        editor.apply()
    }

    @Synchronized
    fun recordDuplicatePrevented() {
        prefs.edit().putLong(
            KEY_DIAG_DUPLICATE_COUNT,
            prefs.getLong(KEY_DIAG_DUPLICATE_COUNT, 0L) + 1L,
        ).apply()
    }

    @Synchronized
    fun recordRestoreAttempt(source: String, success: Boolean) {
        prefs.edit()
            .putString(KEY_HEALTH_LAST_RESTORE_SOURCE, source)
            .putBoolean(KEY_HEALTH_LAST_RESTORE_SUCCESS, success)
            .putLong(KEY_HEALTH_LAST_RESTORE_AT, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun recordError(message: String, at: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_DIAG_LAST_ERROR, message)
            .putLong(KEY_DIAG_LAST_ERROR_AT, at)
            .putLong(
                KEY_DIAG_ERROR_COUNT,
                prefs.getLong(KEY_DIAG_ERROR_COUNT, 0L) + 1L,
            )
            .apply()
    }

    @Synchronized
    fun diagnostics(): Map<String, Any?> {
        val hasFare = prefs.getBoolean(KEY_DIAG_HAS_FARE, false)
        val farePaise = prefs.getLong(KEY_DIAG_LAST_FARE_PAISE, 0L)
        return mapOf(
            "lastEventAt" to prefs.getLong(KEY_DIAG_LAST_EVENT_AT, 0L),
            "lastEventPackage" to prefs.getString(KEY_DIAG_LAST_EVENT_PACKAGE, null),
            "lastEventType" to prefs.getInt(KEY_DIAG_LAST_EVENT_TYPE, 0),
            "eventCount" to prefs.getLong(KEY_DIAG_EVENT_COUNT, 0L),
            "rideEventCount" to prefs.getLong(KEY_DIAG_RIDE_EVENT_COUNT, 0L),
            "windowInspectionCount" to prefs.getLong(KEY_DIAG_WINDOW_INSPECTION_COUNT, 0L),
            "ocrInvocationCount" to prefs.getLong(KEY_DIAG_OCR_INVOCATION_COUNT, 0L),
            "ocrCompletionCount" to prefs.getLong(KEY_DIAG_OCR_COMPLETION_COUNT, 0L),
            "ocrSuccessCount" to prefs.getLong(KEY_DIAG_OCR_SUCCESS_COUNT, 0L),
            "ocrFailureCount" to prefs.getLong(KEY_DIAG_OCR_FAILURE_COUNT, 0L),
            "ocrRejectionCount" to prefs.getLong(KEY_DIAG_OCR_REJECTION_COUNT, 0L),
            "lastOcrAt" to prefs.getLong(KEY_DIAG_LAST_OCR_AT, 0L),
            "lastOcrSource" to prefs.getString(KEY_DIAG_LAST_OCR_SOURCE, null),
            "lastOcrCrop" to prefs.getString(KEY_DIAG_LAST_OCR_CROP, null),
            "lastOcrTextLength" to prefs.getInt(KEY_DIAG_LAST_OCR_TEXT_LEN, 0),
            "lastOcrReason" to prefs.getString(KEY_DIAG_LAST_OCR_REASON, null),
            "lastOcrCompletionAt" to prefs.getLong(KEY_DIAG_LAST_OCR_COMPLETION_AT, 0L),
            "lastOcrRejection" to prefs.getString(KEY_DIAG_LAST_OCR_REJECTION, null),
            "lastOcrRejectionAt" to prefs.getLong(KEY_DIAG_LAST_OCR_REJECTION_AT, 0L),
            "lastUberWindowBounds" to prefs.getString(KEY_HEALTH_LAST_UBER_WINDOW_BOUNDS, null),
            "lastUberWindowType" to prefs.getInt(KEY_HEALTH_LAST_UBER_WINDOW_TYPE, 0),
            "lastUberWindowPackage" to prefs.getString(
                KEY_HEALTH_LAST_UBER_WINDOW_PACKAGE,
                null,
            ),
            "lastUberWindowRootAvailable" to prefs.getBoolean(
                KEY_HEALTH_LAST_UBER_WINDOW_ROOT,
                false,
            ),
            "lastUberWindowTextLength" to prefs.getInt(
                KEY_HEALTH_LAST_UBER_WINDOW_TEXT_LEN,
                -1,
            ),
            "lastUberWindowAt" to prefs.getLong(KEY_HEALTH_LAST_UBER_WINDOW_AT, 0L),
            "rideContextPackage" to prefs.getString(KEY_RIDE_CONTEXT_PACKAGE, null),
            "rideContextAt" to prefs.getLong(KEY_RIDE_CONTEXT_AT, 0L),
            "lastDetectedAt" to prefs.getLong(KEY_DIAG_LAST_DETECTED_AT, 0L),
            "lastPlatform" to prefs.getString(KEY_DIAG_LAST_PLATFORM, null),
            "detectionCount" to prefs.getLong(KEY_DIAG_DETECTION_COUNT, 0L),
            "lastFare" to if (hasFare) farePaise / 100.0 else null,
            "lastFarePaise" to if (hasFare) farePaise else null,
            "lastConfidence" to prefs.getFloat(KEY_DIAG_LAST_CONFIDENCE, 0f).toDouble(),
            "lastFareReason" to prefs.getString(KEY_DIAG_LAST_FARE_REASON, null),
            "lastExtractedAt" to prefs.getLong(KEY_DIAG_LAST_EXTRACTED_AT, 0L),
            "lastDecision" to prefs.getString(KEY_DIAG_LAST_DECISION, null),
            "lastDecisionReason" to prefs.getString(KEY_DIAG_LAST_DECISION_REASON, null),
            "lastDecidedAt" to prefs.getLong(KEY_DIAG_LAST_DECIDED_AT, 0L),
            "lastMinimumFare" to prefs.getLong(KEY_DIAG_LAST_MINIMUM_PAISE, 0L) / 100.0,
            "lastMinimumFarePaise" to prefs.getLong(KEY_DIAG_LAST_MINIMUM_PAISE, 0L),
            "lastDurationMs" to prefs.getLong(KEY_DIAG_LAST_DURATION_MS, 0L),
            "lastPersistedAt" to prefs.getLong(KEY_DIAG_LAST_PERSISTED_AT, 0L),
            "persistedCount" to prefs.getLong(KEY_DIAG_PERSISTED_COUNT, 0L),
            "lastNotifiedAt" to prefs.getLong(KEY_DIAG_LAST_NOTIFIED_AT, 0L),
            "notificationCount" to prefs.getLong(KEY_DIAG_NOTIFICATION_COUNT, 0L),
            "eligibleCount" to prefs.getLong(KEY_DIAG_ELIGIBLE_COUNT, 0L),
            "ignoredCount" to prefs.getLong(KEY_DIAG_IGNORED_COUNT, 0L),
            "rejectedCount" to prefs.getLong(KEY_DIAG_REJECTED_COUNT, 0L),
            "errorCount" to prefs.getLong(KEY_DIAG_ERROR_COUNT, 0L),
            "lastError" to prefs.getString(KEY_DIAG_LAST_ERROR, null),
            "lastErrorAt" to prefs.getLong(KEY_DIAG_LAST_ERROR_AT, 0L),
            "serviceStartCount" to prefs.getLong(KEY_DIAG_SERVICE_START_COUNT, 0L),
            "serviceRestartCount" to prefs.getLong(KEY_DIAG_SERVICE_RESTART_COUNT, 0L),
            "duplicatePreventedCount" to prefs.getLong(KEY_DIAG_DUPLICATE_COUNT, 0L),
            "foregroundServiceAlive" to isServiceAlive(),
            "monitoringIntentActive" to (status() == STATUS_RUNNING),
            "lastRestoreSource" to prefs.getString(KEY_HEALTH_LAST_RESTORE_SOURCE, null),
            "lastRestoreSuccess" to prefs.getBoolean(KEY_HEALTH_LAST_RESTORE_SUCCESS, false),
            "lastRestoreAt" to prefs.getLong(KEY_HEALTH_LAST_RESTORE_AT, 0L),
            "accessibilityConnected" to isAccessibilityServiceEnabled(),
            "accessibilityChangedAt" to prefs.getLong(KEY_HEALTH_ACCESSIBILITY_CHANGED_AT, 0L),
            "uberEventReception" to prefs.getString(KEY_HEALTH_UBER_EVENT_RECEPTION, "INACTIVE"),
            "lastUberWindowEventAt" to prefs.getLong(KEY_HEALTH_LAST_UBER_EVENT_AT, 0L),
            "lastUberWindowId" to prefs.getInt(KEY_HEALTH_LAST_UBER_WINDOW_ID, 0),
            "windowInspection" to prefs.getString(KEY_HEALTH_WINDOW_INSPECTION, "FAILED"),
            "windowInspectionMs" to prefs.getLong(KEY_HEALTH_WINDOW_INSPECTION_DURATION_MS, 0L),
            "detectionEngine" to prefs.getString(KEY_HEALTH_DETECTION_ENGINE, "ACTIVE"),
            "detectionFailureReason" to prefs.getString(KEY_HEALTH_DETECTION_FAILURE, null),
            "lastDetectionLatencyMs" to prefs.getLong(KEY_HEALTH_LAST_LATENCY_MS, 0L),
            "p50LatencyMs" to prefs.getLong(KEY_HEALTH_P50_LATENCY_MS, 0L),
            "p95LatencyMs" to prefs.getLong(KEY_HEALTH_P95_LATENCY_MS, 0L),
            "p99LatencyMs" to prefs.getLong(KEY_HEALTH_P99_LATENCY_MS, 0L),
            "maxLatencyMs" to prefs.getLong(KEY_HEALTH_MAX_LATENCY_MS, 0L),
            "lastAcceptanceAttempt" to prefs.getLong(KEY_HEALTH_LAST_ACCEPTANCE_ATTEMPT, 0L),
            "acceptanceVerification" to prefs.getString(
                KEY_HEALTH_ACCEPTANCE_VERIFICATION,
                "not_attempted",
            ),
            "productionAutoAcceptEnabled" to prefs.getBoolean(
                KEY_AUTOMATIC_ACCEPTANCE,
                false,
            ),
            "autoAcceptTestMode" to prefs.getBoolean(KEY_TEST_MODE, false),
            "autoAcceptTestDecisionEnabled" to prefs.getBoolean(KEY_TEST_DECISION, false),
            "realPlatformActionsAllowed" to if (prefs.getBoolean(KEY_TEST_MODE, false)) {
                prefs.getBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false)
            } else {
                prefs.getBoolean(KEY_AUTOMATIC_ACCEPTANCE, false)
            },
            "autoAcceptTestScenario" to prefs.getString(KEY_TEST_SCENARIO, "unset"),
            "autoAcceptTestResultCount" to readTestResultsJson().length(),
            "autoAcceptDispatchCount" to prefs.getLong(KEY_DIAG_AUTO_ACCEPT_DISPATCH, 0L),
            "autoAcceptSafetyGateBlockedCount" to prefs.getLong(
                KEY_DIAG_AUTO_ACCEPT_BLOCKED,
                0L,
            ),
            "autoAcceptLastDispatchResult" to prefs.getString(
                KEY_DIAG_AUTO_ACCEPT_LAST_DISPATCH,
                null,
            ),
            "autoAcceptLastGateResult" to prefs.getString(
                KEY_DIAG_AUTO_ACCEPT_LAST_GATE,
                null,
            ),
        )
    }

    @Synchronized
    fun recordAutoAcceptDispatch(
        dispatchResult: String,
        gateResult: String,
        blocked: Boolean,
    ) {
        val editor = prefs.edit()
            .putString(KEY_DIAG_AUTO_ACCEPT_LAST_DISPATCH, dispatchResult)
            .putString(KEY_DIAG_AUTO_ACCEPT_LAST_GATE, gateResult)
        if (dispatchResult != "not_reached") {
            editor.putLong(
                KEY_DIAG_AUTO_ACCEPT_DISPATCH,
                prefs.getLong(KEY_DIAG_AUTO_ACCEPT_DISPATCH, 0L) + 1L,
            )
        }
        if (blocked) {
            editor.putLong(
                KEY_DIAG_AUTO_ACCEPT_BLOCKED,
                prefs.getLong(KEY_DIAG_AUTO_ACCEPT_BLOCKED, 0L) + 1L,
            )
        }
        editor.apply()
    }

    @Synchronized
    fun addPending(record: DetectionRecord): Boolean {
        val existing = readPendingJson()
        val now = record.detectedAt
        val entries = sequence {
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                yield(
                    OfferDedupePolicy.Entry(
                        platform = item.optString("platform"),
                        fingerprint = item.optString("fingerprint"),
                        dedupeKey = item.optString("dedupeKey"),
                        detectedAt = item.optLong("detectedAt", 0L),
                    ),
                )
            }
        }
        if (OfferDedupePolicy.isDuplicate(
                platform = record.platform.wireName,
                fingerprint = record.fingerprint,
                dedupeKey = record.dedupeKey,
                detectedAt = now,
                existing = entries,
            )
        ) {
            recordDuplicatePrevented()
            return false
        }

        existing.put(record.toJson())
        while (existing.length() > MAX_PENDING) {
            existing.remove(0)
        }
        prefs.edit().putString(KEY_PENDING, existing.toString()).apply()
        return true
    }

    @Synchronized
    fun peekPending(limit: Int = MAX_PENDING): List<Map<String, Any?>> {
        val array = readPendingJson()
        val result = mutableListOf<Map<String, Any?>>()
        val count = minOf(array.length(), limit)
        for (index in 0 until count) {
            val item = array.optJSONObject(index) ?: continue
            result.add(DetectionRecord.fromJson(item).toMap())
        }
        return result
    }

    @Synchronized
    fun removePending(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        val existing = readPendingJson()
        val remaining = JSONArray()
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            if (item.optString("id") in idSet) continue
            remaining.put(item)
        }
        prefs.edit().putString(KEY_PENDING, remaining.toString()).apply()
    }

    @Synchronized
    fun updatePendingAcceptanceState(id: String, state: String): Boolean {
        val existing = readPendingJson()
        var changed = false
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            if (item.optString("id") != id) continue
            item.put("acceptanceState", state)
            changed = true
        }
        if (changed) {
            prefs.edit().putString(KEY_PENDING, existing.toString()).apply()
        }
        return changed
    }

    @Synchronized
    fun clearPending() {
        prefs.edit().putString(KEY_PENDING, "[]").apply()
    }

    @Synchronized
    fun pendingCount(): Int = readPendingJson().length()

    private fun readPendingJson(): JSONArray {
        val raw = prefs.getString(KEY_PENDING, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    companion object {
        const val STATUS_STOPPED = "stopped"
        const val STATUS_STARTING = "starting"
        const val STATUS_RUNNING = "running"
        const val STATUS_PAUSED = "paused"
        const val STATUS_ERROR = "error"

        const val DEFAULT_MINIMUM_FARE = 50.0
        const val DEFAULT_MINIMUM_FARE_PAISE = 5_000L
        const val DEFAULT_MAX_PICKUP_DISTANCE_KM = 2.0
        const val MAX_PICKUP_DISTANCE_KM = 50.0
        private const val MAX_PENDING = 200
        private const val MAX_TEST_RESULTS = 300
        private const val MAX_RECENT_OFFERS = 100
        private const val PROCESSED_OFFER_TTL_MS = 10 * 60 * 1000L
        // Generous window so delayed main-looper ticks during CPU sleep do not
        // mark a live foreground service as dead.
        private const val HEARTBEAT_TIMEOUT_MS = 90_000L

        private const val PREFS_NAME = "shyblack_detection_store"
        private const val KEY_MINIMUM_FARE = "minimum_fare"
        private const val KEY_MINIMUM_FARE_PAISE = "minimum_fare_paise"
        private const val KEY_MAX_PICKUP_DISTANCE_KM = "max_pickup_distance_km"
        private const val KEY_PLATFORMS = "enabled_platforms"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_OVERLAY = "overlay_enabled"
        private const val KEY_OVERLAY_VISIBLE = "overlay_visible"
        private const val KEY_PROTECTED_PACKAGES = "protected_packages"
        private const val KEY_PROTECTED_MODE = "protected_mode_enabled"
        private const val KEY_AUTOMATIC_ACCEPTANCE = "automatic_acceptance_enabled"
        private const val KEY_TEST_MODE = "auto_accept_test_mode"
        private const val KEY_TEST_DECISION = "auto_accept_decision_enabled"
        private const val KEY_REAL_PLATFORM_ACTIONS_ALLOWED =
            "real_platform_actions_allowed"
        private const val KEY_TEST_SCENARIO = "auto_accept_test_scenario"
        private const val KEY_TEST_RESULTS = "auto_accept_test_results"
        private const val KEY_SECURE_APP_ACTIVE = "secure_app_active"
        private const val KEY_SECURE_APP_PACKAGE = "secure_app_package"
        private const val KEY_MANUAL_UPI_PROTECTION = "manual_upi_protection"
        private const val KEY_STATUS = "monitoring_status"
        private const val KEY_SERVICE_HEARTBEAT = "service_heartbeat"
        private const val KEY_PENDING = "pending_detections"
        private const val KEY_RECENT_OFFERS = "recent_processed_offers"

        private const val KEY_DIAG_LAST_EVENT_AT = "diag_last_event_at"
        private const val KEY_DIAG_LAST_EVENT_PACKAGE = "diag_last_event_package"
        private const val KEY_DIAG_LAST_EVENT_TYPE = "diag_last_event_type"
        private const val KEY_DIAG_EVENT_COUNT = "diag_event_count"
        private const val KEY_DIAG_RIDE_EVENT_COUNT = "diag_ride_event_count"
        private const val KEY_DIAG_WINDOW_INSPECTION_COUNT = "diag_window_inspection_count"
        private const val KEY_DIAG_OCR_INVOCATION_COUNT = "diag_ocr_invocation_count"
        private const val KEY_DIAG_OCR_COMPLETION_COUNT = "diag_ocr_completion_count"
        private const val KEY_DIAG_OCR_SUCCESS_COUNT = "diag_ocr_success_count"
        private const val KEY_DIAG_OCR_FAILURE_COUNT = "diag_ocr_failure_count"
        private const val KEY_DIAG_OCR_REJECTION_COUNT = "diag_ocr_rejection_count"
        private const val KEY_DIAG_LAST_OCR_AT = "diag_last_ocr_at"
        private const val KEY_DIAG_LAST_OCR_SOURCE = "diag_last_ocr_source"
        private const val KEY_DIAG_LAST_OCR_CROP = "diag_last_ocr_crop"
        private const val KEY_DIAG_LAST_OCR_TEXT_LEN = "diag_last_ocr_text_len"
        private const val KEY_DIAG_LAST_OCR_REASON = "diag_last_ocr_reason"
        private const val KEY_DIAG_LAST_OCR_COMPLETION_AT = "diag_last_ocr_completion_at"
        private const val KEY_DIAG_LAST_OCR_REJECTION = "diag_last_ocr_rejection"
        private const val KEY_DIAG_LAST_OCR_REJECTION_AT = "diag_last_ocr_rejection_at"
        private const val KEY_DIAG_LAST_DETECTED_AT = "diag_last_detected_at"
        private const val KEY_DIAG_LAST_PLATFORM = "diag_last_platform"
        private const val KEY_DIAG_DETECTION_COUNT = "diag_detection_count"
        private const val KEY_DIAG_LAST_FARE_PAISE = "diag_last_fare_paise"
        private const val KEY_DIAG_HAS_FARE = "diag_has_fare"
        private const val KEY_DIAG_LAST_CONFIDENCE = "diag_last_confidence"
        private const val KEY_DIAG_LAST_FARE_REASON = "diag_last_fare_reason"
        private const val KEY_DIAG_LAST_EXTRACTED_AT = "diag_last_extracted_at"
        private const val KEY_DIAG_LAST_MINIMUM_PAISE = "diag_last_minimum_paise"
        private const val KEY_DIAG_LAST_DECISION = "diag_last_decision"
        private const val KEY_DIAG_LAST_DECISION_REASON = "diag_last_decision_reason"
        private const val KEY_DIAG_LAST_DECIDED_AT = "diag_last_decided_at"
        private const val KEY_DIAG_LAST_DURATION_MS = "diag_last_duration_ms"
        private const val KEY_DIAG_LAST_PERSISTED_AT = "diag_last_persisted_at"
        private const val KEY_DIAG_PERSISTED_COUNT = "diag_persisted_count"
        private const val KEY_DIAG_LAST_NOTIFIED_AT = "diag_last_notified_at"
        private const val KEY_DIAG_NOTIFICATION_COUNT = "diag_notification_count"
        private const val KEY_DIAG_ELIGIBLE_COUNT = "diag_eligible_count"
        private const val KEY_DIAG_IGNORED_COUNT = "diag_ignored_count"
        private const val KEY_DIAG_REJECTED_COUNT = "diag_rejected_count"
        private const val KEY_DIAG_ERROR_COUNT = "diag_error_count"
        private const val KEY_DIAG_LAST_ERROR = "diag_last_error"
        private const val KEY_DIAG_LAST_ERROR_AT = "diag_last_error_at"
        private const val KEY_HEALTH_ACCESSIBILITY_CONNECTED = "health_accessibility_connected"
        private const val KEY_HEALTH_ACCESSIBILITY_CHANGED_AT = "health_accessibility_changed_at"
        private const val KEY_HEALTH_UBER_EVENT_RECEPTION = "health_uber_event_reception"
        private const val KEY_HEALTH_LAST_UBER_EVENT_AT = "health_last_uber_event_at"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_ID = "health_last_uber_window_id"
        private const val KEY_HEALTH_LAST_UBER_EVENT_TYPE = "health_last_uber_event_type"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_BOUNDS = "health_last_uber_window_bounds"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_TYPE = "health_last_uber_window_type"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_PACKAGE = "health_last_uber_window_package"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_ROOT = "health_last_uber_window_root"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_TEXT_LEN =
            "health_last_uber_window_text_len"
        private const val KEY_HEALTH_LAST_UBER_WINDOW_AT = "health_last_uber_window_at"
        private const val KEY_RIDE_CONTEXT_PACKAGE = "ride_context_package"
        private const val KEY_RIDE_CONTEXT_AT = "ride_context_at"
        private const val KEY_HEALTH_WINDOW_INSPECTION = "health_window_inspection"
        private const val KEY_HEALTH_WINDOW_INSPECTION_DURATION_MS = "health_window_inspection_ms"
        private const val KEY_HEALTH_WINDOW_FAILURE = "health_window_failure"
        private const val KEY_HEALTH_DETECTION_ENGINE = "health_detection_engine"
        private const val KEY_HEALTH_DETECTION_FAILURE = "health_detection_failure"
        private const val KEY_HEALTH_LATENCY_HISTORY = "health_latency_history"
        private const val KEY_HEALTH_LAST_LATENCY_MS = "health_last_latency_ms"
        private const val KEY_HEALTH_P50_LATENCY_MS = "health_p50_latency_ms"
        private const val KEY_HEALTH_P95_LATENCY_MS = "health_p95_latency_ms"
        private const val KEY_HEALTH_P99_LATENCY_MS = "health_p99_latency_ms"
        private const val KEY_HEALTH_MAX_LATENCY_MS = "health_max_latency_ms"
        private const val KEY_HEALTH_LAST_ACCEPTANCE_ATTEMPT = "health_last_acceptance_attempt"
        private const val KEY_HEALTH_ACCEPTANCE_VERIFICATION = "health_acceptance_verification"
        private const val KEY_DIAG_AUTO_ACCEPT_DISPATCH = "diag_auto_accept_dispatch_count"
        private const val KEY_DIAG_AUTO_ACCEPT_BLOCKED = "diag_auto_accept_blocked_count"
        private const val KEY_DIAG_AUTO_ACCEPT_LAST_DISPATCH =
            "diag_auto_accept_last_dispatch"
        private const val KEY_DIAG_AUTO_ACCEPT_LAST_GATE = "diag_auto_accept_last_gate"
        private const val KEY_DIAG_SERVICE_START_COUNT = "diag_service_start_count"
        private const val KEY_DIAG_SERVICE_RESTART_COUNT = "diag_service_restart_count"
        private const val KEY_DIAG_DUPLICATE_COUNT = "diag_duplicate_count"
        private const val KEY_HEALTH_LAST_RESTORE_SOURCE = "health_last_restore_source"
        private const val KEY_HEALTH_LAST_RESTORE_SUCCESS = "health_last_restore_success"
        private const val KEY_HEALTH_LAST_RESTORE_AT = "health_last_restore_at"
    }
}

private fun rupeesToPaise(value: Double): Long = kotlin.math.round(value * 100.0).toLong()
