package com.shyblack.shyblack_smart_ride_accepter.reliability

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * Collects background-reliability diagnostics for ShyBlack itself through
 * standard Android APIs. Read-only, independent of detection; every probe is
 * guarded so a failure becomes an entry in "errors", never a crash.
 */
class BackgroundReliabilityReporter(context: Context) {
    private val appContext = context.applicationContext

    fun report(): Map<String, Any?> {
        val errors = mutableListOf<String>()
        val power = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val activity = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val ignored = guard(errors, "battery", false) {
            power?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        }
        val restricted = guard(errors, "background restriction", false) {
            activity?.isBackgroundRestricted == true
        }
        val bucket = guard<Int?>(errors, "standby bucket", null) {
            (appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager)?.appStandbyBucket
        }
        val exits = guard(errors, "exit reasons", emptyList()) { exitRecords(activity) }
        return BackgroundReliabilityPolicy.toMap(ignored, restricted, bucket, exits, errors)
    }

    fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getBackgroundReliability" -> result.success(report())
            else -> result.notImplemented()
        }
    }

    /** Own package only (API 30+); never other apps. */
    private fun exitRecords(activity: ActivityManager?): List<BackgroundReliabilityPolicy.ExitRecord> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || activity == null) return emptyList()
        val packageName = appContext.packageName
        return activity.getHistoricalProcessExitReasons(
            packageName,
            0,
            BackgroundReliabilityPolicy.MAX_EXIT_RECORDS,
        ).map { info ->
            BackgroundReliabilityPolicy.ExitRecord(
                reason = info.reason,
                importance = info.importance,
                mainProcess = info.processName == packageName,
                timestampMs = info.timestamp,
            )
        }
    }

    private inline fun <T> guard(errors: MutableList<String>, name: String, fallback: T, block: () -> T): T =
        try {
            block()
        } catch (error: Throwable) {
            errors += "$name: ${error.javaClass.simpleName}"
            fallback
        }

    companion object {
        const val CHANNEL_NAME = "com.shyblack.ride/reliability"
    }
}
