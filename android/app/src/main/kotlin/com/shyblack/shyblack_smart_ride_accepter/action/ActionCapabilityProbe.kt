package com.shyblack.shyblack_smart_ride_accepter.action

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Reads the device facts the three providers need. It checks package
 * presence, permission grants and signatures, and reads the Shizuku
 * connection state through the official API (ShizukuConnectionManager:
 * ping / version / uid / permission check only). It never requests a
 * permission, runs a process or injects anything.
 */
object ActionCapabilityProbe {
    private const val INJECT_EVENTS = "android.permission.INJECT_EVENTS"

    /**
     * [liveShizuku] = false (dispatch path): use the cached Shizuku status, no
     * binder IPC. Shizuku can never be selected, so nothing is lost.
     */
    fun executors(
        context: Context,
        accessibilityConnected: () -> Boolean,
        liveShizuku: Boolean = true,
    ): List<RideActionExecutor> = listOf(
        AccessibilityGestureExecutor(
            serviceConnected = accessibilityConnected,
            // res/xml/accessibility_service_config.xml declares canPerformGestures="true".
            gesturesDeclared = true,
            sdkInt = Build.VERSION.SDK_INT,
        ),
        ShizukuInputExecutor(
            connection = runCatching {
                if (liveShizuku) {
                    com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager.status(context)
                } else {
                    com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuConnectionManager.lastStatus
                }
            }.getOrNull()?.takeIf {
                it.state != com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.State.NOT_INSTALLED
            },
        ),
        PrivilegedInputExecutor(
            injectEventsGranted = context.checkSelfPermission(INJECT_EVENTS) == PackageManager.PERMISSION_GRANTED,
            platformSigned = isPlatformSigned(context),
        ),
    )

    fun capabilities(
        context: Context,
        accessibilityConnected: () -> Boolean,
        liveShizuku: Boolean = true,
    ): Map<ActionProvider, ProviderCapability> =
        executors(context, accessibilityConnected, liveShizuku).associate { it.provider to it.capability() }

    /** Signatures do not change while the process runs: computed once. */
    @Volatile private var platformSignedCache: Boolean? = null

    private fun isPlatformSigned(context: Context): Boolean = platformSignedCache ?: try {
        context.packageManager.checkSignatures("android", context.packageName) == PackageManager.SIGNATURE_MATCH
    } catch (_: Exception) {
        false
    }.also { platformSignedCache = it }
}
