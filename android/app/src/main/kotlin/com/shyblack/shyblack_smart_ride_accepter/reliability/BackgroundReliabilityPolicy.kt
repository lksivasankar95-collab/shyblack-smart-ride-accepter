package com.shyblack.shyblack_smart_ride_accepter.reliability

/**
 * Background reliability diagnostics: pure part (JVM unit-tested).
 *
 * Standard Android APIs about ShyBlack ITSELF only: battery optimization,
 * background restriction, standby bucket and the app's own process exit
 * history. No other app's data is read. Read-only: nothing here changes a
 * setting or affects detection.
 */
object BackgroundReliabilityPolicy {
    const val MAX_EXIT_RECORDS = 5

    /** ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED: idle cached process. */
    const val IMPORTANCE_CACHED = 400

    private const val REASON_LOW_MEMORY = 3
    private const val REASON_CRASH = 4
    private const val REASON_CRASH_NATIVE = 5
    private const val REASON_ANR = 6
    private const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
    private const val REASON_OTHER = 13
    private const val REASON_FREEZER = 14

    /** One ApplicationExitInfo of ShyBlack (API 30+). */
    data class ExitRecord(
        val reason: Int,
        /** Process importance when it died (RunningAppProcessInfo.IMPORTANCE_*). */
        val importance: Int,
        /** True for the main app process (not WebView sandbox / isolated helpers). */
        val mainProcess: Boolean,
        val timestampMs: Long,
    )

    /** android.app.ApplicationExitInfo.REASON_*. */
    fun exitReasonName(reason: Int): String = when (reason) {
        0 -> "unknown"
        1 -> "exit_self"
        2 -> "signaled"
        3 -> "low_memory"
        4 -> "crash"
        5 -> "crash_native"
        6 -> "anr"
        7 -> "initialization_failure"
        8 -> "permission_change"
        9 -> "excessive_resource_usage"
        10 -> "user_requested"
        11 -> "user_stopped"
        12 -> "dependency_died"
        13 -> "other"
        14 -> "freezer"
        15 -> "package_state_change"
        16 -> "package_updated"
        else -> "reason_$reason"
    }

    /** android.app.usage.UsageStatsManager.STANDBY_BUCKET_* (API 28+). */
    fun standbyBucketName(bucket: Int): String = when (bucket) {
        5 -> "exempted"
        10 -> "active"
        20 -> "working_set"
        30 -> "frequent"
        40 -> "rare"
        45 -> "restricted"
        50 -> "never"
        else -> "bucket_$bucket"
    }

    /**
     * A system kill that could have interrupted monitoring: main process only,
     * and only while it was doing work (not an idle cached process being
     * cleaned up). Device finding 2026-12-16: an isolated WebView sandbox exit
     * ("ISOLATED NOT NEEDED") and an idle cleanup ("TOO MANY EMPTY PROCS") were
     * wrongly counted as monitoring kills by the earlier implementation.
     */
    fun isDisruptiveKill(record: ExitRecord): Boolean =
        record.mainProcess &&
            record.importance < IMPORTANCE_CACHED &&
            record.reason in setOf(REASON_LOW_MEMORY, REASON_EXCESSIVE_RESOURCE_USAGE, REASON_OTHER, REASON_FREEZER)

    /** Crashes / ANRs of the main process (crash reporting). */
    fun isCrash(record: ExitRecord): Boolean =
        record.mainProcess && record.reason in setOf(REASON_CRASH, REASON_CRASH_NATIVE, REASON_ANR)

    fun warnings(
        batteryOptimizationIgnored: Boolean,
        backgroundRestricted: Boolean,
        standbyBucket: Int?,
        exits: List<ExitRecord>,
    ): List<String> = buildList {
        if (!batteryOptimizationIgnored) {
            add("Battery optimization is on for ShyBlack; Android may delay background detection.")
        }
        if (backgroundRestricted) {
            add("Background use is restricted for ShyBlack in Android settings.")
        }
        if (standbyBucket != null && standbyBucket >= 40) {
            add("Android placed ShyBlack in the ${standbyBucketName(standbyBucket)} standby bucket.")
        }
        val kills = exits.count(::isDisruptiveKill)
        if (kills > 0) add("Android stopped ShyBlack while it was running $kills time(s) recently.")
        val crashes = exits.count(::isCrash)
        if (crashes > 0) add("ShyBlack crashed or froze $crashes time(s) recently.")
    }

    fun toMap(
        batteryOptimizationIgnored: Boolean,
        backgroundRestricted: Boolean,
        standbyBucket: Int?,
        exits: List<ExitRecord>,
        errors: List<String>,
    ): Map<String, Any?> = mapOf(
        "batteryOptimizationIgnored" to batteryOptimizationIgnored,
        "backgroundRestricted" to backgroundRestricted,
        "standbyBucket" to standbyBucket?.let(::standbyBucketName),
        "recentExits" to exits.map { record ->
            mapOf(
                "reason" to exitReasonName(record.reason),
                "at" to record.timestampMs,
                "mainProcess" to record.mainProcess,
                "disruptive" to isDisruptiveKill(record),
                "crash" to isCrash(record),
            )
        },
        "warnings" to warnings(batteryOptimizationIgnored, backgroundRestricted, standbyBucket, exits),
        "errors" to errors,
    )
}
