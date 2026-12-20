package com.shyblack.shyblack_smart_ride_accepter.action

/**
 * Modular action execution (multi-platform engine, 2026-12-19).
 *
 * Three providers sit behind one [RideActionExecutor] interface. Only a
 * provider whose capability is [CapabilityStatus.SUPPORTED] may ever be
 * selected, and [ActionProviderSelector] never switches silently to another
 * provider: when the driver's chosen provider is unavailable, the result is
 * "no provider" (manual), not a fallback.
 *
 * Why Shizuku and privileged input are never SUPPORTED:
 * the reference APK studied for this work ("auto ride acceter v7.1",
 * package com.devtools.screenguard, see reports/MULTI_PLATFORM_ENGINE)
 * gets its "Shizuku" and "privileged" taps by reflecting the hidden
 * `android.hardware.input.IInputManager$Stub.injectInputEvent` through a
 * Shizuku binder, by shell `input tap`, and by an `app_process` daemon
 * running as the shell uid on TCP port 55778. Those are hidden-API / shell
 * input injection paths whose effect is to make a tap look like a real
 * finger to apps (Uber, Ola) that ignore accessibility input. ShyBlack does
 * not use them (CLAUDE.md safety invariants; owner removed Shizuku
 * 2026-12-16). The probes below report what is installed and why the method
 * is unavailable; they never inject anything.
 */
enum class ActionProvider(val wireName: String) {
    ACCESSIBILITY("accessibility"),
    SHIZUKU("shizuku"),
    PRIVILEGED_INPUT("privilegedInput"),
    ;

    companion object {
        fun fromWire(value: String?): ActionProvider? = entries.firstOrNull { it.wireName == value }
    }
}

/** The driver's choice. [AUTOMATIC] picks the first SUPPORTED provider in a fixed safe order. */
enum class ActionProviderPreference(val wireName: String) {
    AUTOMATIC("automatic"),
    ACCESSIBILITY("accessibility"),
    SHIZUKU("shizuku"),
    PRIVILEGED_INPUT("privilegedInput"),
    MANUAL_ONLY("manualOnly"),
    ;

    companion object {
        val DEFAULT = AUTOMATIC

        /** Unknown or missing values fall back to [DEFAULT] (current behaviour). */
        fun fromWire(value: String?): ActionProviderPreference =
            entries.firstOrNull { it.wireName == value } ?: DEFAULT
    }
}

enum class CapabilityStatus(val wireName: String) {
    SUPPORTED("SUPPORTED"),
    UNSUPPORTED("UNSUPPORTED"),
    NOT_AUTHORIZED("NOT_AUTHORIZED"),
    NOT_INSTALLED("NOT_INSTALLED"),
    NOT_VERIFIED("NOT_VERIFIED"),
}

data class ProviderCapability(
    val provider: ActionProvider,
    val status: CapabilityStatus,
    /** Fixed machine-readable reason; never screen text. */
    val reason: String,
    val details: Map<String, String> = emptyMap(),
) {
    val usable: Boolean get() = status == CapabilityStatus.SUPPORTED

    fun toWire(): Map<String, Any?> = mapOf(
        "provider" to provider.wireName,
        "status" to status.wireName,
        "reason" to reason,
        "details" to details,
    )
}

/** One request to act on one offer's accept control. Coordinates are screen pixels. */
data class ActionRequest(
    val offerKey: String,
    val platformWireName: String,
    val x: Int,
    val y: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    /** Elapsed-realtime deadline after which the offer is treated as expired. */
    val deadlineElapsedMs: Long,
)

enum class ExecutionStatus(val wireName: String) {
    /** Input was handed to the system. NOT proof of acceptance. */
    DISPATCHED("dispatched"),
    UNSUPPORTED("unsupported"),
    NOT_AUTHORIZED("notAuthorized"),
    PRECONDITION_FAILED("preconditionFailed"),
    FAILED("failed"),
    TIMEOUT("timeout"),
}

data class ExecutionResult(
    val provider: ActionProvider,
    val status: ExecutionStatus,
    val reason: String,
    val dispatchedAtElapsedMs: Long? = null,
) {
    /** Only [ExecutionStatus.DISPATCHED] may lead to verification; nothing here means "accepted". */
    val dispatched: Boolean get() = status == ExecutionStatus.DISPATCHED
}

interface RideActionExecutor {
    val provider: ActionProvider

    fun capability(): ProviderCapability

    fun execute(request: ActionRequest, nowElapsedMs: Long): ExecutionResult
}

/** Pure coordinate and deadline checks shared by every provider (fail closed). */
object ActionRequestValidator {
    fun precondition(request: ActionRequest, nowElapsedMs: Long): String? = when {
        request.offerKey.isBlank() -> "missing_offer_key"
        request.screenWidth <= 0 || request.screenHeight <= 0 -> "unknown_screen_size"
        request.x < 0 || request.y < 0 ||
            request.x >= request.screenWidth || request.y >= request.screenHeight -> "target_off_screen"
        nowElapsedMs >= request.deadlineElapsedMs -> "offer_expired"
        else -> null
    }
}

/**
 * Method 1. Capability only: the real gesture is dispatched by
 * ShyBlackAccessibilityService's existing, re-authorized path
 * (DispatchAuthorizationPolicy, ActionSingleFlightGuard, settle re-check).
 * [dispatcher] lets that path (or a test) plug in; it returns true when
 * `dispatchGesture` accepted the gesture.
 */
class AccessibilityGestureExecutor(
    private val serviceConnected: () -> Boolean,
    private val gesturesDeclared: Boolean,
    private val sdkInt: Int,
    private val dispatcher: ((ActionRequest) -> Boolean)? = null,
) : RideActionExecutor {
    override val provider = ActionProvider.ACCESSIBILITY

    override fun capability(): ProviderCapability = when {
        sdkInt < MIN_GESTURE_SDK -> ProviderCapability(provider, CapabilityStatus.UNSUPPORTED, "android_below_7")
        !gesturesDeclared -> ProviderCapability(provider, CapabilityStatus.UNSUPPORTED, "can_perform_gestures_not_declared")
        !serviceConnected() -> ProviderCapability(provider, CapabilityStatus.NOT_AUTHORIZED, "accessibility_service_not_enabled")
        else -> ProviderCapability(provider, CapabilityStatus.SUPPORTED, "accessibility_gesture_available")
    }

    override fun execute(request: ActionRequest, nowElapsedMs: Long): ExecutionResult {
        val cap = capability()
        if (!cap.usable) {
            val status = if (cap.status == CapabilityStatus.NOT_AUTHORIZED) {
                ExecutionStatus.NOT_AUTHORIZED
            } else {
                ExecutionStatus.UNSUPPORTED
            }
            return ExecutionResult(provider, status, cap.reason)
        }
        ActionRequestValidator.precondition(request, nowElapsedMs)?.let {
            return ExecutionResult(provider, ExecutionStatus.PRECONDITION_FAILED, it)
        }
        val dispatch = dispatcher
            ?: return ExecutionResult(provider, ExecutionStatus.UNSUPPORTED, "no_dispatcher_bound")
        return if (dispatch(request)) {
            ExecutionResult(provider, ExecutionStatus.DISPATCHED, "gesture_dispatched", nowElapsedMs)
        } else {
            ExecutionResult(provider, ExecutionStatus.FAILED, "dispatch_gesture_rejected")
        }
    }

    companion object {
        const val MIN_GESTURE_SDK = 24
    }
}

/**
 * Method 2. Connection, authorization and lifecycle are real (official
 * Shizuku API, ShizukuConnectionManager, 2026-12-19), and reported in
 * [details]. Input execution is always UNSUPPORTED: the only Shizuku tap
 * routes are hidden-API `IInputManager.injectInputEvent` or shell-uid
 * `input tap`, both prohibited. A connected Shizuku therefore never makes
 * this provider usable, and the selector never falls back to it.
 */
class ShizukuInputExecutor(
    private val connection: com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.Status?,
) : RideActionExecutor {
    /** Probe-only constructor kept for callers that know only installation. */
    constructor(shizukuInstalled: Boolean) : this(
        com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.evaluate(
            com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.Facts(
                sdkInt = 0,
                managerInstalled = shizukuInstalled,
                binderAlive = false,
            ),
        ).let { if (shizukuInstalled) it else null },
    )

    override val provider = ActionProvider.SHIZUKU

    override fun capability(): ProviderCapability {
        val status = connection
            ?: return ProviderCapability(provider, CapabilityStatus.NOT_INSTALLED, "shizuku_manager_not_installed")
        if (status.state == com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.State.NOT_INSTALLED) {
            return ProviderCapability(provider, CapabilityStatus.NOT_INSTALLED, "shizuku_manager_not_installed")
        }
        return ProviderCapability(
            provider,
            CapabilityStatus.UNSUPPORTED,
            REASON_PROHIBITED,
            mapOf(
                "installed" to status.facts.managerInstalled.toString(),
                "connection" to status.state.wire,
                "compatibility" to status.compatibility.wire,
                "serverVersion" to (status.facts.serverVersion?.toString() ?: "-"),
                "serverMode" to com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy
                    .serverMode(status.facts.serverUid),
                "permissionGranted" to status.facts.permissionGranted.toString(),
            ),
        )
    }

    override fun execute(request: ActionRequest, nowElapsedMs: Long): ExecutionResult =
        ExecutionResult(provider, ExecutionStatus.UNSUPPORTED, capability().reason)

    companion object {
        const val PACKAGE = "moe.shizuku.privileged.api"
        const val REASON_PROHIBITED = "input_requires_hidden_api_or_shell_injection_prohibited"
    }
}

/**
 * Method 3. Probe only. A third-party app can hold INJECT_EVENTS only when it
 * is signed with the platform key (system/OEM image). ShyBlack does not
 * declare it and never asks for it; without it the provider is NOT_AUTHORIZED.
 * Even if a platform-signed build existed, this provider stays UNSUPPORTED
 * until an authorized, documented input path is implemented and reviewed.
 */
class PrivilegedInputExecutor(
    private val injectEventsGranted: Boolean,
    /** Signed with the device's platform key (PackageManager.checkSignatures("android", self)). */
    private val platformSigned: Boolean = false,
) : RideActionExecutor {
    override val provider = ActionProvider.PRIVILEGED_INPUT

    override fun capability(): ProviderCapability {
        val details = mapOf(
            "injectEventsGranted" to injectEventsGranted.toString(),
            "platformSigned" to platformSigned.toString(),
            "declaredInManifest" to "false",
        )
        return if (!injectEventsGranted) {
            ProviderCapability(
                provider,
                CapabilityStatus.NOT_AUTHORIZED,
                "inject_events_not_granted_platform_signature_required",
                details,
            )
        } else {
            ProviderCapability(provider, CapabilityStatus.UNSUPPORTED, "no_reviewed_privileged_input_implementation", details)
        }
    }

    override fun execute(request: ActionRequest, nowElapsedMs: Long): ExecutionResult {
        val cap = capability()
        val status = if (cap.status == CapabilityStatus.NOT_AUTHORIZED) {
            ExecutionStatus.NOT_AUTHORIZED
        } else {
            ExecutionStatus.UNSUPPORTED
        }
        return ExecutionResult(provider, status, cap.reason)
    }
}

/**
 * Picks the provider for one offer. Rules:
 *  1. MANUAL_ONLY, or a platform that may not be automated → no provider.
 *  2. An explicit choice is used only when SUPPORTED; otherwise no provider
 *     (never a silent switch to another method).
 *  3. AUTOMATIC takes the first SUPPORTED provider in [AUTOMATIC_ORDER].
 */
object ActionProviderSelector {
    /** Only providers that may ever be auto-selected, safest first. */
    val AUTOMATIC_ORDER = listOf(ActionProvider.ACCESSIBILITY)

    /**
     * Decision-time gate: may an offer be decided AUTO at all? Only AUTOMATIC
     * and ACCESSIBILITY can ever yield a provider; MANUAL_ONLY, SHIZUKU and
     * PRIVILEGED_INPUT never do, so those offers are decided MANUAL up front
     * (ELIGIBLE_MANUAL + driver highlight) instead of failing at dispatch.
     */
    fun permitsAutomaticDecision(preference: ActionProviderPreference): Boolean =
        preference == ActionProviderPreference.AUTOMATIC ||
            preference == ActionProviderPreference.ACCESSIBILITY

    data class Selection(val provider: ActionProvider?, val reason: String) {
        val usable: Boolean get() = provider != null
    }

    fun select(
        preference: ActionProviderPreference,
        capabilities: Map<ActionProvider, ProviderCapability>,
        platformAutomationAllowed: Boolean,
    ): Selection {
        if (preference == ActionProviderPreference.MANUAL_ONLY) return Selection(null, "manual_only")
        if (!platformAutomationAllowed) return Selection(null, "platform_manual")
        val explicit = when (preference) {
            ActionProviderPreference.ACCESSIBILITY -> ActionProvider.ACCESSIBILITY
            ActionProviderPreference.SHIZUKU -> ActionProvider.SHIZUKU
            ActionProviderPreference.PRIVILEGED_INPUT -> ActionProvider.PRIVILEGED_INPUT
            else -> null
        }
        if (explicit != null) {
            val cap = capabilities[explicit]
            return if (cap != null && cap.usable) {
                Selection(explicit, "explicit_${explicit.wireName}")
            } else {
                Selection(null, "explicit_${explicit.wireName}_${cap?.status?.wireName?.lowercase() ?: "unknown"}")
            }
        }
        val chosen = AUTOMATIC_ORDER.firstOrNull { capabilities[it]?.usable == true }
            ?: return Selection(null, "no_supported_provider")
        return Selection(chosen, "automatic_${chosen.wireName}")
    }
}
