package com.shyblack.shyblack_smart_ride_accepter.shizuku

/**
 * Shizuku connection state (2026-12-19, owner request to re-add Shizuku
 * connection, authorization, capability detection and lifecycle using the
 * official API `dev.rikka.shizuku:api`).
 *
 * Scope: connection and authorization ONLY. ShyBlack never runs a remote
 * process, never binds a Shizuku user service, never wraps a system binder
 * (ShizukuBinderWrapper) and never injects input. The only Shizuku routes to
 * a tap are the hidden `IInputManager.injectInputEvent` or shell-uid
 * `input tap`, both prohibited (CLAUDE.md, task requirement 7), so the
 * Shizuku action provider stays UNSUPPORTED even when this state is
 * [State.CONNECTED]. ShizukuSafetyTest enforces it by scanning the source.
 */
object ShizukuStatusPolicy {
    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    const val PERMISSION_REQUEST_CODE = 0x5B17

    /** Highest API level the official RikkaApps Shizuku release documents (13.6.0: "Android 16 QPR1"). */
    const val OFFICIAL_DOCUMENTED_MAX_SDK = 36

    /** Shell uid (ADB-started server); 0 = root-started server. */
    const val SHELL_UID = 2000
    const val ROOT_UID = 0

    enum class State(val wire: String) {
        NOT_INSTALLED("NOT_INSTALLED"),
        NOT_RUNNING("NOT_RUNNING"),
        UNSUPPORTED_PRE_V11("UNSUPPORTED_PRE_V11"),
        PERMISSION_REQUIRED("PERMISSION_REQUIRED"),
        PERMISSION_DENIED("PERMISSION_DENIED"),
        CONNECTED("CONNECTED"),
        ERROR("ERROR"),
    }

    enum class Compatibility(val wire: String) {
        /** API level within what the official release documents. */
        DOCUMENTED("DOCUMENTED"),
        /** Above it (Android 17 = API 37): official build reported broken; only forks claim fixes. */
        NOT_VERIFIED("NOT_VERIFIED"),
    }

    data class Facts(
        val sdkInt: Int,
        val managerInstalled: Boolean,
        val binderAlive: Boolean,
        val preV11: Boolean = false,
        val serverVersion: Int? = null,
        val serverUid: Int? = null,
        val permissionGranted: Boolean = false,
        /** Shizuku.shouldShowRequestPermissionRationale(): the user chose "Deny" permanently. */
        val permanentlyDenied: Boolean = false,
        /** Fixed class name of a failure while querying the server, never a message. */
        val error: String? = null,
    )

    data class Status(
        val state: State,
        val compatibility: Compatibility,
        val facts: Facts,
    ) {
        /** May ShyBlack show a "Request permission" button? */
        val canRequestPermission: Boolean get() = state == State.PERMISSION_REQUIRED

        fun toWire(): Map<String, Any?> = mapOf(
            "state" to state.wire,
            "compatibility" to compatibility.wire,
            "sdkInt" to facts.sdkInt,
            "managerInstalled" to facts.managerInstalled,
            "binderAlive" to facts.binderAlive,
            "preV11" to facts.preV11,
            "serverVersion" to facts.serverVersion,
            "serverUid" to facts.serverUid,
            "serverMode" to serverMode(facts.serverUid),
            "permissionGranted" to facts.permissionGranted,
            "permanentlyDenied" to facts.permanentlyDenied,
            "canRequestPermission" to canRequestPermission,
            "error" to facts.error,
            // Fixed statement, always false: ShyBlack uses Shizuku for no action.
            "inputSupported" to false,
            "inputReason" to INPUT_PROHIBITED_REASON,
        )
    }

    const val INPUT_PROHIBITED_REASON = "input_requires_hidden_api_or_shell_injection_prohibited"

    fun compatibility(sdkInt: Int): Compatibility =
        if (sdkInt <= OFFICIAL_DOCUMENTED_MAX_SDK) Compatibility.DOCUMENTED else Compatibility.NOT_VERIFIED

    fun evaluate(facts: Facts): Status {
        val state = when {
            !facts.managerInstalled && !facts.binderAlive -> State.NOT_INSTALLED
            !facts.binderAlive -> State.NOT_RUNNING
            facts.error != null -> State.ERROR
            facts.preV11 -> State.UNSUPPORTED_PRE_V11
            facts.permissionGranted -> State.CONNECTED
            facts.permanentlyDenied -> State.PERMISSION_DENIED
            else -> State.PERMISSION_REQUIRED
        }
        return Status(state, compatibility(facts.sdkInt), facts)
    }

    fun serverMode(uid: Int?): String = when (uid) {
        null -> "unknown"
        ROOT_UID -> "root"
        SHELL_UID -> "adb"
        else -> "other"
    }

    /** Result of Shizuku's permission dialog (OnRequestPermissionResultListener). */
    fun afterPermissionResult(previous: Facts, requestCode: Int, granted: Boolean): Facts =
        if (requestCode != PERMISSION_REQUEST_CODE) previous else previous.copy(permissionGranted = granted)
}
