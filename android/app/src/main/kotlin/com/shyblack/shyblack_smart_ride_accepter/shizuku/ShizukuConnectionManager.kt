package com.shyblack.shyblack_smart_ride_accepter.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import rikka.shizuku.Shizuku

/**
 * Shizuku connection lifecycle through the official client API
 * (`dev.rikka.shizuku:api`, `rikka.shizuku.ShizukuProvider` in the manifest).
 *
 * What it does:
 *  - registers the binder-received (sticky), binder-dead and
 *    permission-result listeners once per process;
 *  - reads pingBinder / isPreV11 / getVersion / getUid / checkSelfPermission;
 *  - requests the Shizuku permission only when the driver presses the button.
 *
 * What it never does (ShizukuSafetyTest scans this package): newProcess,
 * user services, ShizukuBinderWrapper/system-service binders, input
 * injection, shell commands, settings writes, permission grants.
 * Every Shizuku call is guarded; a failure becomes a fixed error class name.
 */
object ShizukuConnectionManager {
    private const val TAG = "ShyBlackProvider"
    private const val MAX_EVENTS = 12

    @Volatile private var started = false
    @Volatile private var appContext: Context? = null
    private val events = ArrayDeque<String>()

    private val binderReceived = Shizuku.OnBinderReceivedListener { record("binder_received") }
    private val binderDead = Shizuku.OnBinderDeadListener { record("binder_dead") }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuStatusPolicy.PERMISSION_REQUEST_CODE) {
            record(
                if (grantResult == PackageManager.PERMISSION_GRANTED) "permission_granted" else "permission_denied",
            )
        }
    }

    /** Idempotent; safe on every Android version (listeners only, no IPC). */
    @Synchronized
    fun start(context: Context) {
        appContext = context.applicationContext
        if (started) return
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permissionResult)
            started = true
            record("listeners_registered")
        } catch (error: Throwable) {
            record("listener_error:${error.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun stop() {
        if (!started) return
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceived)
            Shizuku.removeBinderDeadListener(binderDead)
            Shizuku.removeRequestPermissionResultListener(permissionResult)
        }
        started = false
        record("listeners_removed")
    }

    fun status(context: Context): ShizukuStatusPolicy.Status {
        start(context)
        return ShizukuStatusPolicy.evaluate(readFacts(context)).also { lastStatus = it }
    }

    /**
     * Last status read by [status] (Settings screen), or null. No IPC: the
     * dispatch path uses this so no Shizuku binder call ever sits before a tap.
     */
    @Volatile var lastStatus: ShizukuStatusPolicy.Status? = null
        private set

    /**
     * Shows Shizuku's own permission dialog (driver-initiated only). Returns
     * the state after the call; the final answer arrives through the
     * permission listener and the next [status] read.
     */
    fun requestPermission(context: Context): ShizukuStatusPolicy.Status {
        val before = status(context)
        if (!before.canRequestPermission) {
            record("request_skipped:${before.state.wire}")
            return before
        }
        try {
            Shizuku.requestPermission(ShizukuStatusPolicy.PERMISSION_REQUEST_CODE)
            record("permission_requested")
        } catch (error: Throwable) {
            record("request_error:${error.javaClass.simpleName}")
        }
        return status(context)
    }

    @Synchronized
    fun recentEvents(): List<String> = events.toList()

    private fun readFacts(context: Context): ShizukuStatusPolicy.Facts {
        val installed = isManagerInstalled(context)
        val alive = guard { Shizuku.pingBinder() } ?: false
        if (!alive) {
            return ShizukuStatusPolicy.Facts(Build.VERSION.SDK_INT, installed, binderAlive = false)
        }
        var error: String? = null
        fun <T> query(block: () -> T): T? = try {
            block()
        } catch (t: Throwable) {
            if (error == null) error = t.javaClass.simpleName
            null
        }
        val preV11 = query { Shizuku.isPreV11() } ?: false
        if (preV11) {
            return ShizukuStatusPolicy.Facts(Build.VERSION.SDK_INT, installed, true, preV11 = true, error = error)
        }
        val version = query { Shizuku.getVersion() }
        val uid = query { Shizuku.getUid() }
        val granted = query { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } ?: false
        val denied = if (granted) false else query { Shizuku.shouldShowRequestPermissionRationale() } ?: false
        return ShizukuStatusPolicy.Facts(
            sdkInt = Build.VERSION.SDK_INT,
            managerInstalled = installed,
            binderAlive = true,
            preV11 = false,
            serverVersion = version,
            serverUid = uid,
            permissionGranted = granted,
            permanentlyDenied = denied,
            error = error,
        )
    }

    private fun isManagerInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(ShizukuStatusPolicy.MANAGER_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    private inline fun <T> guard(block: () -> T): T? = try {
        block()
    } catch (_: Throwable) {
        null
    }

    @Synchronized
    private fun record(event: String) {
        val line = "${SystemClock.elapsedRealtime()}:$event"
        events.addLast(line)
        while (events.size > MAX_EVENTS) events.removeFirst()
        Log.i(TAG, "shizuku-lifecycle event=$event")
    }
}
