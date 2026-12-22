package com.shyblack.shyblack_smart_ride_accepter.action

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.shyblack.shyblack_smart_ride_accepter.fasttap.FastTap

/**
 * Reads the device facts the providers need: service state, the fast tap
 * connection state, permission grants and signatures. It never requests a
 * permission or sends a touch.
 */
object ActionCapabilityProbe {
    private const val INJECT_EVENTS = "android.permission.INJECT_EVENTS"

    fun executors(
        context: Context,
        accessibilityConnected: () -> Boolean,
    ): List<RideActionExecutor> = listOf(
        AccessibilityGestureExecutor(
            serviceConnected = accessibilityConnected,
            // res/xml/accessibility_service_config.xml declares canPerformGestures="true".
            gesturesDeclared = true,
            sdkInt = Build.VERSION.SDK_INT,
        ),
        FastTouchExecutor(ActionProvider.BUILT_IN_HELPER, FastTap.isReady(ActionProvider.BUILT_IN_HELPER)),
        FastTouchExecutor(ActionProvider.WIRELESS_ADB, FastTap.isReady(ActionProvider.WIRELESS_ADB)),
        PrivilegedInputExecutor(
            injectEventsGranted = context.checkSelfPermission(INJECT_EVENTS) == PackageManager.PERMISSION_GRANTED,
            platformSigned = isPlatformSigned(context),
        ),
    )

    fun capabilities(
        context: Context,
        accessibilityConnected: () -> Boolean,
    ): Map<ActionProvider, ProviderCapability> =
        executors(context, accessibilityConnected).associate { it.provider to it.capability() }

    /** Signatures do not change while the process runs: computed once. */
    @Volatile private var platformSignedCache: Boolean? = null

    private fun isPlatformSigned(context: Context): Boolean = platformSignedCache ?: try {
        context.packageManager.checkSignatures("android", context.packageName) == PackageManager.SIGNATURE_MATCH
    } catch (_: Exception) {
        false
    }.also { platformSignedCache = it }
}
