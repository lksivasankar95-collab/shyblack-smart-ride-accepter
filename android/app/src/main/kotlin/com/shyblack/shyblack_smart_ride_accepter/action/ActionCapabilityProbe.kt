package com.shyblack.shyblack_smart_ride_accepter.action

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Reads the device facts the three providers need. Read-only: it checks
 * package presence and permission grants; it never binds, starts or calls
 * Shizuku or any privileged service.
 */
object ActionCapabilityProbe {
    private const val INJECT_EVENTS = "android.permission.INJECT_EVENTS"

    fun executors(context: Context, accessibilityConnected: () -> Boolean): List<RideActionExecutor> = listOf(
        AccessibilityGestureExecutor(
            serviceConnected = accessibilityConnected,
            // res/xml/accessibility_service_config.xml declares canPerformGestures="true".
            gesturesDeclared = true,
            sdkInt = Build.VERSION.SDK_INT,
        ),
        ShizukuInputExecutor(shizukuInstalled = isInstalled(context, ShizukuInputExecutor.PACKAGE)),
        PrivilegedInputExecutor(
            injectEventsGranted = context.checkSelfPermission(INJECT_EVENTS) == PackageManager.PERMISSION_GRANTED,
        ),
    )

    fun capabilities(context: Context, accessibilityConnected: () -> Boolean): Map<ActionProvider, ProviderCapability> =
        executors(context, accessibilityConnected).associate { it.provider to it.capability() }

    private fun isInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}
