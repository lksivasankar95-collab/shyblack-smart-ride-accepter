package com.shyblack.shyblack_smart_ride_accepter.database

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AutoAcceptEnablePolicy
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferReevaluationPolicy
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ScreenContextTracker
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceLifecycle
import com.shyblack.shyblack_smart_ride_accepter.accessibility.StateEventDetail
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.accessibility.RapidoExitFramePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringStatusPolicy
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
    /** Owner request 2026-12-17: own minimum fare / pickup km per platform (unset = global). */
    val platformRules: Map<RidePlatform, PlatformRule> = emptyMap(),
) {
    val minimumFare: Double
        get() = minimumFarePaise / 100.0

    /** The platform's own minimum fare when set and valid, else the global one. */
    fun minimumFarePaiseFor(platform: RidePlatform): Long =
        platformRules[platform]?.minimumFarePaise?.takeIf { it > 0L } ?: minimumFarePaise

    /** The platform's own pickup limit when set and valid, else the global one. */
    fun maxPickupKmFor(platform: RidePlatform): Double =
        platformRules[platform]?.maxPickupDistanceKm
            ?.takeIf { it.isFinite() && it >= 0.0 && it <= DetectionStore.MAX_PICKUP_DISTANCE_KM }
            ?: maxPickupDistanceKm

    /** These settings with [platform]'s own fare and pickup limits applied. */
    fun forPlatform(platform: RidePlatform): MonitoringSettings = copy(
        minimumFarePaise = minimumFarePaiseFor(platform),
        maxPickupDistanceKm = maxPickupKmFor(platform),
    )
}

/** One platform's own limits; a null field uses the global setting. */
data class PlatformRule(
    val minimumFarePaise: Long? = null,
    val maxPickupDistanceKm: Double? = null,
)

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
    /** D1: same identity as history records (digest; no addresses). */
    val dedupeKey: String = "",
    val pickupDistanceKm: Double? = null,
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
            .put("dedupeKey", dedupeKey)
            .put("pickupKm", pickupDistanceKm ?: JSONObject.NULL)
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
    // Phase 2 reason propagation (all nullable; absent evidence stays absent).
    val pickupDistanceKm: Double? = null,
    /** Second leg distance (pickup → drop) as shown on the card; display only. */
    val dropDistanceKm: Double? = null,
    val pickupStatus: String? = null,
    val pickupSource: String? = null,
    val decisionCode: String? = null,
    val autoDecision: Boolean? = null,
    val safetyResult: String? = null,
    val dispatchResult: String? = null,
    val interactionMode: String? = null,
    // Eligible-offer notification outcome (OfferNotificationPolicy.Status wire
    // name), patched in after posting; null = no attempt / not reported.
    val notificationStatus: String? = null,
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
            .put("pickupDistanceKm", pickupDistanceKm ?: JSONObject.NULL)
            .put("dropDistanceKm", dropDistanceKm ?: JSONObject.NULL)
            .put("pickupStatus", pickupStatus ?: JSONObject.NULL)
            .put("pickupSource", pickupSource ?: JSONObject.NULL)
            .put("decisionCode", decisionCode ?: JSONObject.NULL)
            .put("autoDecision", autoDecision ?: JSONObject.NULL)
            .put("safetyResult", safetyResult ?: JSONObject.NULL)
            .put("dispatchResult", dispatchResult ?: JSONObject.NULL)
            .put("interactionMode", interactionMode ?: JSONObject.NULL)
            .put("notificationStatus", notificationStatus ?: JSONObject.NULL)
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
            "pickupDistanceKm" to pickupDistanceKm,
            "dropDistanceKm" to dropDistanceKm,
            "pickupStatus" to pickupStatus,
            "pickupSource" to pickupSource,
            "decisionCode" to decisionCode,
            "autoDecision" to autoDecision,
            "safetyResult" to safetyResult,
            "dispatchResult" to dispatchResult,
            "interactionMode" to interactionMode,
            "notificationStatus" to notificationStatus,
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
                // isNull() is also true for keys written by older builds.
                pickupDistanceKm = if (json.isNull("pickupDistanceKm")) {
                    null
                } else {
                    json.optDouble("pickupDistanceKm")
                },
                dropDistanceKm = if (json.isNull("dropDistanceKm")) {
                    null
                } else {
                    json.optDouble("dropDistanceKm")
                },
                pickupStatus = json.nullableString("pickupStatus"),
                pickupSource = json.nullableString("pickupSource"),
                decisionCode = json.nullableString("decisionCode"),
                autoDecision = if (json.isNull("autoDecision")) {
                    null
                } else {
                    json.optBoolean("autoDecision")
                },
                safetyResult = json.nullableString("safetyResult"),
                dispatchResult = json.nullableString("dispatchResult"),
                interactionMode = json.nullableString("interactionMode"),
                notificationStatus = if (json.has("notificationStatus")) {
                    json.nullableString("notificationStatus")
                } else {
                    null
                },
            )
        }

        private fun JSONObject.nullableString(key: String): String? =
            if (isNull(key)) null else optString(key)

        /** Keys sent to Flutter by [toMap]; the bridge contract test pins them. */
        val BRIDGE_KEYS: List<String> = listOf(
            "pickupDistanceKm", "pickupStatus", "pickupSource", "decisionCode",
            "autoDecision", "safetyResult", "dispatchResult", "interactionMode",
            "notificationStatus", "dropDistanceKm",
        )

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

/**
 * Native persistent state. H5: exactly one instance exists per process
 * ([get]), so `@Synchronized` methods form a single process-wide lock for the
 * accessibility service, foreground service, MainActivity and receivers.
 */
class DetectionStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // H6: settings are read on every accessibility event; cache them and
    // invalidate on every write path in this (single) instance.
    @Volatile
    private var cachedSettings: MonitoringSettings? = null
    private val diagnosticsBatcher = DiagnosticsBatcher()
    private val healthThrottle = WriteThrottle(HEALTH_WRITE_INTERVAL_MS)
    private var windowInspectionCount = 0L

    @Synchronized
    fun loadSettings(): MonitoringSettings {
        cachedSettings?.let { return it }
        return readSettings().also { cachedSettings = it }
    }

    private fun invalidateSettings() {
        cachedSettings = null
    }

    /** R1: is this fare-less Rapido frame the exit frame of an offer seen moments ago? */
    @Synchronized
    fun isRapidoExitFrame(farePaise: Long?, pickupKm: Double?, now: Long): Boolean =
        RapidoExitFramePolicy.isExitFrame(
            platform = RidePlatform.RAPIDO,
            farePaise = farePaise,
            pickupKm = pickupKm,
            nowMs = now,
            recent = recentAndTestEntries(),
        )

    /** OLA-4: a fare-less Ola read of a card whose fare-bearing read was just recorded. */
    @Synchronized
    fun isOlaRepeatFarelessFrame(farePaise: Long?, pickupKm: Double?, now: Long): Boolean =
        com.shyblack.shyblack_smart_ride_accepter.accessibility.OlaOfferFramePolicy.isRepeatFarelessFrame(
            platform = RidePlatform.OLA,
            farePaise = farePaise,
            pickupKm = pickupKm,
            nowMs = now,
            recent = recentAndTestEntries(),
        )

    /** F2: was this held fare-less Rapido frame followed by its card's fare-bearing frame? */
    @Synchronized
    fun isRapidoEntryFrame(farePaise: Long?, pickupKm: Double?, frameAt: Long, now: Long): Boolean =
        RapidoExitFramePolicy.isEntryFrame(
            platform = RidePlatform.RAPIDO,
            farePaise = farePaise,
            pickupKm = pickupKm,
            frameAtMs = frameAt,
            nowMs = now,
            recent = recentAndTestEntries(),
        )

    private fun recentAndTestEntries(): Sequence<OfferDedupePolicy.Entry> {
        val recent = readRecentOffersJson()
        val tests = readTestResultsJson()
        return sequence {
            for (index in 0 until recent.length()) {
                recent.optJSONObject(index)?.let { yield(entryOf(it)) }
            }
            for (index in 0 until tests.length()) {
                tests.optJSONObject(index)?.let { yield(entryOf(it)) }
            }
        }
    }

    private fun readSettings(): MonitoringSettings {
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
            // Default: Rapido, Uber and Ola only (same as the Flutter default).
            // Platforms researched without a live offer (Porter, Namma Yatri,
            // inDrive, Jugnoo, RedTaxi, Bharat Taxi) stay off until the
            // driver enables them (owner rule 2026-12-21).
            DEFAULT_ENABLED_PLATFORMS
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
            .takeIf { it.isFinite() && it >= 0.0 && it <= MAX_PICKUP_DISTANCE_KM }
            ?: DEFAULT_MAX_PICKUP_DISTANCE_KM

        return MonitoringSettings(
            minimumFarePaise = minimumFarePaise,
            maxPickupDistanceKm = maxPickupDistanceKm,
            platforms = platforms,
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            overlayEnabled = prefs.getBoolean(KEY_OVERLAY, true),
            protectedPackages = protectedPackages,
            protectedModeEnabled = prefs.getBoolean(KEY_PROTECTED_MODE, true),
            // Compliance gate: never true while platform authorization is absent,
            // whatever an older build or a restored preference file contains.
            automaticAcceptanceEnabled = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED &&
                prefs.getBoolean(KEY_AUTOMATIC_ACCEPTANCE, false),
            autoAcceptTestMode = prefs.getBoolean(KEY_TEST_MODE, false),
            autoAcceptDecisionEnabled = prefs.getBoolean(KEY_TEST_DECISION, false),
            // Never allow real taps unless the isolated test configuration has
            // explicitly opted in. Defaults to false and is forced false by
            // enableAutoAcceptTestMode().
            realPlatformActionsAllowed = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED &&
                prefs.getBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false),
            autoAcceptTestScenario = prefs.getString(KEY_TEST_SCENARIO, "unset") ?: "unset",
            platformRules = readPlatformRules(),
        )
    }

    private fun readPlatformRules(): Map<RidePlatform, PlatformRule> =
        com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters.actionable
            .associateWith { platform ->
                PlatformRule(
                    minimumFarePaise = prefs.getLong(ruleFareKey(platform), 0L).takeIf { it > 0L },
                    // 1.0.51: 0 km is a real limit (owner: range 0–10 km), so an
                    // unset rule is told apart by the key being absent.
                    maxPickupDistanceKm = ruleKmKey(platform).takeIf { prefs.contains(it) }
                        ?.let { prefs.getFloat(it, 0f).toDouble() }
                        ?.takeIf { it.isFinite() && it >= 0.0 && it <= MAX_PICKUP_DISTANCE_KM },
                )
            }
            .filterValues { it.minimumFarePaise != null || it.maxPickupDistanceKm != null }

    /**
     * Saves [platform]'s own limits; null (or an invalid value) clears that
     * field so the global setting applies. Capture-only platforms are refused.
     * Returns false when nothing was saved.
     */
    @Synchronized
    fun setPlatformRule(platform: RidePlatform, minimumFarePaise: Long?, maxPickupDistanceKm: Double?): Boolean {
        if (platform !in com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters.actionable) {
            return false
        }
        val edit = prefs.edit()
        val fare = minimumFarePaise?.takeIf { it > 0L }
        if (fare == null) edit.remove(ruleFareKey(platform)) else edit.putLong(ruleFareKey(platform), fare)
        val km = maxPickupDistanceKm?.takeIf { it.isFinite() && it >= 0.0 && it <= MAX_PICKUP_DISTANCE_KM }
        if (km == null) edit.remove(ruleKmKey(platform)) else edit.putFloat(ruleKmKey(platform), km.toFloat())
        edit.commit()
        invalidateSettings()
        return true
    }

    private fun ruleFareKey(platform: RidePlatform) = "rule_${platform.wireName}_min_paise"
    private fun ruleKmKey(platform: RidePlatform) = "rule_${platform.wireName}_max_km"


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
            .takeIf { it.isFinite() && it >= 0.0 && it <= MAX_PICKUP_DISTANCE_KM }
            ?: DEFAULT_MAX_PICKUP_DISTANCE_KM
        val safePickupKm = if (
            maxPickupDistanceKm != null &&
            maxPickupDistanceKm.isFinite() &&
            maxPickupDistanceKm >= 0.0 &&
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
            .putBoolean(
                KEY_AUTOMATIC_ACCEPTANCE,
                ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED && automaticAcceptanceEnabled,
            )
            .commit()
        invalidateSettings()
    }

    /** User-chosen wait before an automatic accept tap, 0–1000 ms (AcceptDelayPolicy). */
    fun acceptDelayMs(): Long =
        com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptDelayPolicy.sanitize(
            prefs.getLong(KEY_ACCEPT_DELAY_MS, 0L),
        )

    /** Saves the wait (clamped to 0–1000 ms) and returns the stored value. */
    @Synchronized
    fun setAcceptDelayMs(ms: Long): Long {
        val safe = com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptDelayPolicy.sanitize(ms)
        prefs.edit().putLong(KEY_ACCEPT_DELAY_MS, safe).commit()
        return safe
    }

    /** Driver's action-provider choice (multi-platform engine); unset = AUTOMATIC (unchanged behaviour). */
    fun actionProviderPreference(): com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference =
        com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference.fromWire(
            prefs.getString(KEY_ACTION_PROVIDER_PREFERENCE, null),
        )

    @Synchronized
    fun setActionProviderPreference(
        value: com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference,
    ) {
        prefs.edit().putString(KEY_ACTION_PROVIDER_PREFERENCE, value.wireName).commit()
    }

    @Volatile private var lastProviderKey: String? = null

    /**
     * Last provider selection made at dispatch time (diagnostics only, no
     * screen text). Written only when it changes, so the dispatch path does
     * not queue a SharedPreferences write on every re-check.
     */
    fun recordActionProviderSelection(provider: String?, reason: String, atEpochMs: Long) {
        val key = "${provider ?: "none"}|$reason"
        if (key == lastProviderKey) return
        lastProviderKey = key
        prefs.edit()
            .putString(KEY_LAST_PROVIDER, provider ?: "none")
            .putString(KEY_LAST_PROVIDER_REASON, reason)
            .putLong(KEY_LAST_PROVIDER_AT, atEpochMs)
            .apply()
    }

    fun lastActionProviderSelection(): Map<String, Any?> = mapOf(
        "provider" to prefs.getString(KEY_LAST_PROVIDER, null),
        "reason" to prefs.getString(KEY_LAST_PROVIDER_REASON, null),
        "at" to prefs.getLong(KEY_LAST_PROVIDER_AT, 0L).takeIf { it > 0L },
    )

    /** Forces production auto-accept off (boot/update restore, compliance). */
    @Synchronized
    fun forceAutomaticAcceptanceOff() {
        prefs.edit()
            .putBoolean(KEY_AUTOMATIC_ACCEPTANCE, false)
            .putBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false)
            .remove(KEY_AUTO_ACCEPT_ENABLE_ARMED_AT)
            .commit()
        invalidateSettings()
    }

    /**
     * Called only by the Settings confirmation dialog (ENABLE). A settings
     * sync may turn production auto accept from OFF to ON only within
     * [AUTO_ACCEPT_ARM_WINDOW_MS] of this call, so a stale Flutter value can
     * never re-enable it after a reboot or update (M6).
     */
    @Synchronized
    fun armAutomaticAcceptanceEnable(nowMs: Long = android.os.SystemClock.elapsedRealtime()) {
        prefs.edit().putLong(KEY_AUTO_ACCEPT_ENABLE_ARMED_AT, nowMs)
            // UC1: re-confirming auto accept gives Uber a fresh trial.
            .remove(KEY_UBER_REJECTED_STREAK)
            .remove(KEY_UBER_STREAK_VERSION)
            .apply {
                for (method in com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTap.ORDER) {
                    remove(uberKey(KEY_UBER_REJECTED_STREAK, method.wireName))
                    remove(uberKey(KEY_UBER_STREAK_VERSION, method.wireName))
                }
            }
            .commit()
    }

    /** Resolves the auto-accept value a settings sync may store. */
    @Synchronized
    fun resolveAutomaticAcceptanceRequest(
        requested: Boolean,
        nowMs: Long = android.os.SystemClock.elapsedRealtime(),
    ): Boolean {
        val current = prefs.getBoolean(KEY_AUTOMATIC_ACCEPTANCE, false)
        val armedAt = prefs.getLong(KEY_AUTO_ACCEPT_ENABLE_ARMED_AT, -1L)
        val decision = AutoAcceptEnablePolicy.resolve(requested, current, armedAt, nowMs)
        if (requested && !current && armedAt >= 0L) {
            prefs.edit().remove(KEY_AUTO_ACCEPT_ENABLE_ARMED_AT).commit()
        }
        return decision
    }

    @Synchronized
    fun autoAcceptTestConfig(): AutoAcceptTestConfig = AutoAcceptTestConfig(
        testMode = prefs.getBoolean(KEY_TEST_MODE, false),
        decisionEnabled = prefs.getBoolean(KEY_TEST_DECISION, false),
        realPlatformActionsAllowed = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED &&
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
        invalidateSettings()
    }

    @Synchronized
    fun setAutoAcceptTestScenario(scenario: String?) {
        prefs.edit()
            .putString(KEY_TEST_SCENARIO, scenario?.takeIf { it.isNotBlank() } ?: "unset")
            .apply()
        invalidateSettings()
    }

    @Synchronized
    fun disableAutoAcceptTestMode() {
        prefs.edit()
            .putBoolean(KEY_TEST_MODE, false)
            .putBoolean(KEY_TEST_DECISION, false)
            .putBoolean(KEY_REAL_PLATFORM_ACTIONS_ALLOWED, false)
            .apply()
        invalidateSettings()
    }

    @Synchronized
    fun isDuplicateTestOffer(
        platform: String,
        fingerprint: String,
        detectedAt: Long,
        dedupeKey: String = "",
        pickupKm: Double? = null,
    ): Boolean {
        val existing = readTestResultsJson()
        val entries = sequence {
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                yield(entryOf(item))
            }
        }
        // D1: test mode uses the same identity as production (it used the
        // text fingerprint only, so re-rendered frames became new results).
        return OfferDedupePolicy.isDuplicate(
            platform = platform,
            fingerprint = fingerprint,
            dedupeKey = dedupeKey,
            detectedAt = detectedAt,
            existing = entries,
            pickupKm = pickupKm,
        )
    }

    @Synchronized
    fun isDuplicateRecentOffer(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
        pickupKm: Double? = null,
    ): Boolean {
        val existing = readRecentOffersJson()
        // M7: an offer is a duplicate only while it keeps being seen. Each
        // duplicate sighting refreshes lastSeenAt; an identical card that was
        // gone for longer than the reappearance gap is a new dispatch.
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            val match = OfferDedupePolicy.findMatch(
                platform = platform,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = detectedAt,
                existing = sequenceOf(entryOf(item)),
                ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS,
                pickupKm = pickupKm,
            ) ?: continue
            item.put("lastSeenAt", maxOf(detectedAt, match.lastSeenAt))
            prefs.edit().putString(KEY_RECENT_OFFERS, existing.toString()).apply()
            return true
        }
        return false
    }

    /**
     * One-shot claim of a re-evaluable offer (see [OfferReevaluationPolicy]).
     * Returns the original record id when this call claimed it, otherwise null.
     * Synchronized with the duplicate check so two frames cannot both claim.
     */
    @Synchronized
    fun claimReevaluation(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        now: Long,
        pickupKm: Double? = null,
    ): String? {
        val existing = readRecentOffersJson()
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            OfferDedupePolicy.findMatch(
                platform = platform,
                fingerprint = fingerprint,
                dedupeKey = dedupeKey,
                detectedAt = now,
                existing = sequenceOf(entryOf(item)),
                ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS,
                pickupKm = pickupKm,
            ) ?: continue
            val recordId = item.optString("recordId").takeIf { it.isNotBlank() } ?: return null
            if (!OfferReevaluationPolicy.canClaim(
                    reevaluable = item.optBoolean("reevaluable", false),
                    claimed = item.optBoolean("reevaluationClaimed", false),
                    firstDetectedAt = item.optLong("detectedAt", 0L),
                    now = now,
                )
            ) {
                return null
            }
            item.put("reevaluationClaimed", true)
            prefs.edit().putString(KEY_RECENT_OFFERS, existing.toString()).commit()
            return recordId
        }
        return null
    }

    private fun entryOf(item: JSONObject): OfferDedupePolicy.Entry {
        val detected = item.optLong("detectedAt", 0L)
        return OfferDedupePolicy.Entry(
            platform = item.optString("platform"),
            fingerprint = item.optString("fingerprint"),
            dedupeKey = item.optString("dedupeKey"),
            detectedAt = detected,
            lastSeenAt = item.optLong("lastSeenAt", detected),
            // Recent-offer/test entries store "pickupKm"; pending records
            // carry the record's "pickupDistanceKm".
            pickupKm = optKm(item, "pickupKm") ?: optKm(item, "pickupDistanceKm"),
        )
    }

    private fun optKm(item: JSONObject, key: String): Double? {
        if (!item.has(key) || item.isNull(key)) return null
        return item.optDouble(key).takeIf { !it.isNaN() }
    }

    @Synchronized
    fun recordRecentOffer(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
        recordId: String? = null,
        reevaluable: Boolean = false,
        pickupKm: Double? = null,
    ) {
        if (fingerprint.isBlank() && dedupeKey.isBlank()) return
        val existing = readRecentOffersJson()
        val entry = JSONObject()
            .put("platform", platform)
            .put("fingerprint", fingerprint)
            .put("dedupeKey", dedupeKey)
            .put("detectedAt", detectedAt)
            .put("pickupKm", pickupKm ?: JSONObject.NULL)
        if (reevaluable && recordId != null) {
            entry.put("recordId", recordId).put("reevaluable", true)
        }
        existing.put(entry)
        while (existing.length() > MAX_RECENT_OFFERS) {
            existing.remove(0)
        }
        prefs.edit().putString(KEY_RECENT_OFFERS, existing.toString()).apply()
    }

    /**
     * D1: durable store for [com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionSingleFlightGuard].
     * Written with commit() so a claim is on disk before the caller may tap,
     * and survives process recreation. Keys hold platform and fare only.
     */
    val actionClaimStore: com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionSingleFlightGuard.ClaimStore =
        object : com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionSingleFlightGuard.ClaimStore {
            override fun load() =
                com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionClaimCodec.decode(
                    prefs.getString(KEY_ACTION_CLAIMS, null),
                )

            override fun save(
                claims: Map<String, com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionSingleFlightGuard.Claim>,
            ) {
                prefs.edit()
                    .putString(
                        KEY_ACTION_CLAIMS,
                        com.shyblack.shyblack_smart_ride_accepter.accessibility.ActionClaimCodec.encode(claims),
                    )
                    .commit()
            }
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
        prefs.edit()
            .putString(KEY_STATUS, status)
            .putLong(KEY_STATUS_CHANGED_AT, System.currentTimeMillis())
            .commit()
    }

    @Synchronized
    fun statusAgeMs(now: Long = System.currentTimeMillis()): Long =
        now - prefs.getLong(KEY_STATUS_CHANGED_AT, 0L)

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
    fun effectiveStatus(): String = MonitoringStatusPolicy.effective(
        status = status(),
        serviceAlive = isServiceAlive(),
        statusAgeMs = statusAgeMs(),
    )

    /** M1: payment-app protection follows the monitoring intent, not the heartbeat. */
    @Synchronized
    fun isProtectionRequired(): Boolean = MonitoringStatusPolicy.protectionRequired(status())

    @Synchronized
    fun setOverlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY, enabled).apply()
        invalidateSettings()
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
        // H6: events are counted in memory and persisted in batches. Only
        // ride-platform/protected-app events become the "last event" so other
        // apps' package names are not written to disk.
        val isRideEvent = RidePlatform.fromPackage(packageName) != null
        val relevant = isRideEvent ||
            (packageName != null && SecureAppPolicy.isProtected(packageName, loadSettings().protectedPackages))
        diagnosticsBatcher.onEvent(packageName, eventType, at, relevant, isRideEvent)
        flushDiagnostics(force = false)
    }

    /** Persists batched event diagnostics; forced before diagnostics are read. */
    @Synchronized
    fun flushDiagnostics(force: Boolean = true) {
        val batch = diagnosticsBatcher.drainIfDue(SystemClock.elapsedRealtime(), force)
        if (batch == null && windowInspectionCount == 0L) return
        if (batch == null && !force) return
        val editor = prefs.edit()
        if (batch != null) {
            editor.putLong(KEY_DIAG_EVENT_COUNT, prefs.getLong(KEY_DIAG_EVENT_COUNT, 0L) + batch.eventCount)
                .putLong(
                    KEY_DIAG_RIDE_EVENT_COUNT,
                    prefs.getLong(KEY_DIAG_RIDE_EVENT_COUNT, 0L) + batch.rideEventCount,
                )
            if (batch.lastRelevantPackage != null) {
                editor.putLong(KEY_DIAG_LAST_EVENT_AT, batch.lastRelevantAt)
                    .putString(KEY_DIAG_LAST_EVENT_PACKAGE, batch.lastRelevantPackage)
                    .putInt(KEY_DIAG_LAST_EVENT_TYPE, batch.lastRelevantType)
            }
        }
        if (windowInspectionCount > 0L) {
            editor.putLong(
                KEY_DIAG_WINDOW_INSPECTION_COUNT,
                prefs.getLong(KEY_DIAG_WINDOW_INSPECTION_COUNT, 0L) + windowInspectionCount,
            )
            windowInspectionCount = 0L
        }
        editor.apply()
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

    /** Last service bind state reported by the service and when it changed (0 = never). */
    @Synchronized
    fun accessibilityBinding(): Pair<Boolean, Long> = Pair(
        prefs.getBoolean(KEY_HEALTH_ACCESSIBILITY_CONNECTED, false),
        prefs.getLong(KEY_HEALTH_ACCESSIBILITY_CHANGED_AT, 0L),
    )

    /** Screen-off/lock instrumentation: counts and transitions only (no text, no packages). */
    @Synchronized
    fun saveScreenContext(snapshot: ScreenContextTracker.Snapshot) {
        val transitions = JSONArray()
        snapshot.transitions.forEach {
            transitions.put(JSONObject().put("at", it.at).put("screen", it.screen.wire))
        }
        val json = JSONObject()
            .put("screen", snapshot.screen.wire)
            .put("counts", JSONObject(snapshot.counts))
            .put("transitions", transitions)
        prefs.edit().putString(KEY_SCREEN_CONTEXT, json.toString()).apply()
    }

    @Synchronized
    fun loadScreenContext(): ScreenContextTracker.Snapshot? {
        val raw = prefs.getString(KEY_SCREEN_CONTEXT, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val counts = mutableMapOf<String, Long>()
            obj.optJSONObject("counts")?.let { saved ->
                saved.keys().forEach { counts[it] = saved.optLong(it, 0L) }
            }
            val list = obj.optJSONArray("transitions") ?: JSONArray()
            val transitions = (0 until list.length()).mapNotNull { index ->
                val item = list.optJSONObject(index) ?: return@mapNotNull null
                val screen = ScreenContextTracker.Screen.entries
                    .firstOrNull { it.wire == item.optString("screen") } ?: return@mapNotNull null
                ScreenContextTracker.Transition(item.optLong("at"), screen)
            }
            val screen = ScreenContextTracker.Screen.entries
                .firstOrNull { it.wire == obj.optString("screen") } ?: ScreenContextTracker.Screen.ON
            ScreenContextTracker.Snapshot(screen, counts, transitions)
        }.getOrNull()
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
        if (!healthThrottle.shouldWrite("uberEvent", windowId, SystemClock.elapsedRealtime())) return
        prefs.edit()
            .putLong(KEY_HEALTH_LAST_UBER_EVENT_AT, System.currentTimeMillis())
            .putInt(KEY_HEALTH_LAST_UBER_WINDOW_ID, windowId)
            .putInt(KEY_HEALTH_LAST_UBER_EVENT_TYPE, eventType)
            .putString(KEY_HEALTH_UBER_EVENT_RECEPTION, "ACTIVE")
            .apply()
    }

    @Synchronized
    fun recordWindowInspection(healthy: Boolean, durationMs: Long, reason: String?) {
        windowInspectionCount++
        // H6: health is rewritten only when it changes or every few seconds.
        if (!healthThrottle.shouldWrite(
                "windowInspection",
                "$healthy|$reason",
                SystemClock.elapsedRealtime(),
            )
        ) {
            return
        }
        prefs.edit()
            .putString(
                KEY_HEALTH_WINDOW_INSPECTION,
                if (healthy) "HEALTHY" else "FAILED",
            )
            .putLong(KEY_HEALTH_WINDOW_INSPECTION_DURATION_MS, durationMs)
            .putString(KEY_HEALTH_WINDOW_FAILURE, reason)
            .apply()
    }

    @Synchronized
    fun recordRideContext(packageName: String?, at: Long = System.currentTimeMillis()) {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        if (normalized.isBlank() || RidePlatform.fromPackage(normalized) == null) return
        if (!healthThrottle.shouldWrite("rideContext", normalized, SystemClock.elapsedRealtime())) return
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

    /**
     * Records the eligible-offer notification outcome on the still-queued
     * detection so Flutter history can show it. Returns false when Flutter
     * already drained the record (the status is then only in diagnostics).
     */
    @Synchronized
    fun updatePendingNotificationStatus(id: String, status: String): Boolean {
        val existing = readPendingJson()
        var changed = false
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            if (item.optString("id") != id) continue
            item.put("notificationStatus", status)
            changed = true
        }
        if (changed) prefs.edit().putString(KEY_PENDING, existing.toString()).commit()
        return changed
    }

    @Synchronized
    fun recordNotificationFailed(status: String) {
        prefs.edit()
            .putString(KEY_DIAG_LAST_NOTIFICATION_FAILURE, status)
            .putLong(
                KEY_DIAG_NOTIFICATION_FAILED_COUNT,
                prefs.getLong(KEY_DIAG_NOTIFICATION_FAILED_COUNT, 0L) + 1L,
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

    /**
     * UC1: Uber tap-rejection streak (see UberInteractionCapabilityPolicy), kept
     * per tap method; accessibility keeps the original keys.
     */
    @Synchronized
    fun uberCapabilityState(method: String = "accessibility"): com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy.State =
        com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy.State(
            rejectedStreak = prefs.getInt(uberKey(KEY_UBER_REJECTED_STREAK, method), 0),
            appVersionCode = prefs.getLong(uberKey(KEY_UBER_STREAK_VERSION, method), -1L),
        )

    @Synchronized
    fun saveUberCapabilityState(
        state: com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy.State,
        method: String = "accessibility",
    ) {
        prefs.edit()
            .putInt(uberKey(KEY_UBER_REJECTED_STREAK, method), state.rejectedStreak)
            .putLong(uberKey(KEY_UBER_STREAK_VERSION, method), state.appVersionCode)
            .commit()
    }

    private fun uberKey(base: String, method: String): String =
        if (method == "accessibility") base else "${base}_$method"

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
        flushDiagnostics(force = true)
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
            "notificationFailedCount" to prefs.getLong(KEY_DIAG_NOTIFICATION_FAILED_COUNT, 0L),
            "lastNotificationFailure" to prefs.getString(KEY_DIAG_LAST_NOTIFICATION_FAILURE, null),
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
            "productionAutoAcceptEnabled" to loadSettings().automaticAcceptanceEnabled,
            "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            "complianceStatus" to ComplianceGate.STATUS_LABEL,
            "pendingStateEventCount" to readStateEventsJson().length(),
            "autoAcceptTestMode" to prefs.getBoolean(KEY_TEST_MODE, false),
            "autoAcceptTestDecisionEnabled" to prefs.getBoolean(KEY_TEST_DECISION, false),
            "realPlatformActionsAllowed" to if (prefs.getBoolean(KEY_TEST_MODE, false)) {
                loadSettings().realPlatformActionsAllowed
            } else {
                loadSettings().automaticAcceptanceEnabled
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

    /**
     * Read-only version of the [addPending] dedupe, used before an early
     * (pre-persistence) accept dispatch so the tap is never sent for an offer
     * that [addPending] would reject as a duplicate.
     */
    @Synchronized
    fun isPendingDuplicate(record: DetectionRecord): Boolean =
        pendingConflict(readPendingJson(), record)

    private fun pendingConflict(existing: JSONArray, record: DetectionRecord): Boolean {
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            // H4: idempotent by id.
            if (item.optString("id") == record.id) return true
        }
        val entries = sequence {
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                yield(entryOf(item))
            }
        }
        return OfferDedupePolicy.isDuplicate(
            platform = record.platform.wireName,
            fingerprint = record.fingerprint,
            dedupeKey = record.dedupeKey,
            detectedAt = record.detectedAt,
            existing = entries,
            ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS,
            pickupKm = record.pickupDistanceKm,
        )
    }

    @Synchronized
    fun addPending(record: DetectionRecord): Boolean {
        val existing = readPendingJson()
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            // H4: idempotent by id.
            if (item.optString("id") == record.id) return false
        }
        if (pendingConflict(existing, record)) {
            recordDuplicatePrevented()
            return false
        }

        existing.put(record.toJson())
        while (existing.length() > MAX_PENDING) {
            existing.remove(0)
        }
        // H4: the offer must be durable before any action processing or
        // notification, so this write is synchronous.
        return prefs.edit().putString(KEY_PENDING, existing.toString()).commit()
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
    fun removePending(ids: Collection<String>): Int {
        if (ids.isEmpty()) return 0
        val idSet = ids.toSet()
        val existing = readPendingJson()
        val remaining = JSONArray()
        var removed = 0
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            if (item.optString("id") in idSet) {
                removed++
                continue
            }
            remaining.put(item)
        }
        prefs.edit().putString(KEY_PENDING, remaining.toString()).commit()
        return removed
    }

    @Synchronized
    fun updatePendingAcceptanceState(
        id: String,
        state: String,
        detail: StateEventDetail? = null,
    ): Boolean {
        val existing = readPendingJson()
        var changed = false
        for (index in 0 until existing.length()) {
            val item = existing.optJSONObject(index) ?: continue
            if (item.optString("id") != id) continue
            val current = AcceptanceLifecycle.fromWire(item.optString("acceptanceState"))
            val next = AcceptanceLifecycle.fromWire(state)
            if (next != null && !AcceptanceLifecycle.canTransition(current, next)) continue
            item.put("acceptanceState", state)
            changed = true
        }
        val editor = prefs.edit()
        if (changed) editor.putString(KEY_PENDING, existing.toString())
        // H4: a state change must reach Flutter even when the detection was
        // already acknowledged and removed from the pending queue. Each change
        // is a durable event with a unique id, removed only after Flutter
        // acknowledges that it committed it.
        val events = readStateEventsJson()
        val event = JSONObject()
            .put("eventId", UUID.randomUUID().toString())
            .put("recordId", id)
            .put("state", state)
            .put("at", System.currentTimeMillis())
        // Phase 2: the reason, stage, action method and verification evidence
        // travel with the state instead of being dropped at the bridge.
        detail?.toMap()?.forEach { (key, value) ->
            if (value != null) event.put(key, value)
        }
        events.put(event)
        while (events.length() > MAX_STATE_EVENTS) events.remove(0)
        editor.putString(KEY_PENDING_STATE_EVENTS, events.toString())
        editor.commit()
        return changed
    }

    @Synchronized
    fun peekStateEvents(limit: Int = MAX_STATE_EVENTS): List<Map<String, Any?>> {
        val events = readStateEventsJson()
        val result = mutableListOf<Map<String, Any?>>()
        for (index in 0 until minOf(events.length(), limit)) {
            val item = events.optJSONObject(index) ?: continue
            val map = linkedMapOf<String, Any?>(
                "eventId" to item.optString("eventId"),
                "recordId" to item.optString("recordId"),
                "state" to item.optString("state"),
                "at" to item.optLong("at"),
            )
            // Events written by older builds have no detail: sent as null.
            StateEventDetail.KEYS.forEach { key ->
                map[key] = if (item.isNull(key)) null else item.optString(key)
            }
            result.add(map)
        }
        return result
    }

    @Synchronized
    fun acknowledgeStateEvents(eventIds: Collection<String>): Int {
        if (eventIds.isEmpty()) return 0
        val ids = eventIds.toSet()
        val events = readStateEventsJson()
        val remaining = JSONArray()
        var removed = 0
        for (index in 0 until events.length()) {
            val item = events.optJSONObject(index) ?: continue
            if (item.optString("eventId") in ids) {
                removed++
                continue
            }
            remaining.put(item)
        }
        prefs.edit().putString(KEY_PENDING_STATE_EVENTS, remaining.toString()).commit()
        return removed
    }

    private fun readStateEventsJson(): JSONArray {
        val raw = prefs.getString(KEY_PENDING_STATE_EVENTS, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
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
        /** Platforms on by default; every other platform is opt-in. */
        val DEFAULT_ENABLED_PLATFORMS: Set<RidePlatform> = setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA)
        @Volatile
        private var shared: DetectionStore? = null

        fun get(context: Context): DetectionStore =
            shared ?: synchronized(this) {
                shared ?: DetectionStore(context.applicationContext).also { shared = it }
            }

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
        private const val MAX_STATE_EVENTS = 200
        private const val HEALTH_WRITE_INTERVAL_MS = 5_000L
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
        private const val KEY_ACCEPT_DELAY_MS = "accept_delay_ms"
        private const val KEY_ACTION_PROVIDER_PREFERENCE = "action_provider_preference"
        private const val KEY_LAST_PROVIDER = "diag_last_action_provider"
        private const val KEY_LAST_PROVIDER_REASON = "diag_last_action_provider_reason"
        private const val KEY_LAST_PROVIDER_AT = "diag_last_action_provider_at"
        private const val KEY_AUTO_ACCEPT_ENABLE_ARMED_AT = "auto_accept_enable_armed_at"
        private const val KEY_UBER_REJECTED_STREAK = "uber_tap_rejected_streak"
        private const val KEY_UBER_STREAK_VERSION = "uber_tap_streak_version_code"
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
        private const val KEY_PENDING_STATE_EVENTS = "pending_state_events"
        private const val KEY_STATUS_CHANGED_AT = "monitoring_status_changed_at"
        private const val KEY_RECENT_OFFERS = "recent_processed_offers"
        private const val KEY_ACTION_CLAIMS = "action_single_flight_claims"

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
        private const val KEY_DIAG_NOTIFICATION_FAILED_COUNT = "diag_notification_failed_count"
        private const val KEY_DIAG_LAST_NOTIFICATION_FAILURE = "diag_last_notification_failure"
        private const val KEY_DIAG_ELIGIBLE_COUNT = "diag_eligible_count"
        private const val KEY_DIAG_IGNORED_COUNT = "diag_ignored_count"
        private const val KEY_DIAG_REJECTED_COUNT = "diag_rejected_count"
        private const val KEY_DIAG_ERROR_COUNT = "diag_error_count"
        private const val KEY_DIAG_LAST_ERROR = "diag_last_error"
        private const val KEY_DIAG_LAST_ERROR_AT = "diag_last_error_at"
        private const val KEY_HEALTH_ACCESSIBILITY_CONNECTED = "health_accessibility_connected"
        private const val KEY_HEALTH_ACCESSIBILITY_CHANGED_AT = "health_accessibility_changed_at"
        private const val KEY_SCREEN_CONTEXT = "diag_screen_context"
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
