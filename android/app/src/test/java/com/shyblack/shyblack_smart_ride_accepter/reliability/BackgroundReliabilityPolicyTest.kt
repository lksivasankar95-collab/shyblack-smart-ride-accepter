package com.shyblack.shyblack_smart_ride_accepter.reliability

import com.shyblack.shyblack_smart_ride_accepter.reliability.BackgroundReliabilityPolicy.ExitRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT: background reliability diagnostics (standard Android APIs only). */
class BackgroundReliabilityPolicyTest {
    private val foregroundService = 125
    private val cached = BackgroundReliabilityPolicy.IMPORTANCE_CACHED

    private fun exit(reason: Int, importance: Int = foregroundService, main: Boolean = true) =
        ExitRecord(reason, importance, main, 1L)

    @Test
    fun `exit reasons and standby buckets map to names`() {
        assertEquals("low_memory", BackgroundReliabilityPolicy.exitReasonName(3))
        assertEquals("anr", BackgroundReliabilityPolicy.exitReasonName(6))
        assertEquals("package_updated", BackgroundReliabilityPolicy.exitReasonName(16))
        assertEquals("reason_99", BackgroundReliabilityPolicy.exitReasonName(99))
        assertEquals("restricted", BackgroundReliabilityPolicy.standbyBucketName(45))
        assertEquals("active", BackgroundReliabilityPolicy.standbyBucketName(10))
    }

    @Test
    fun `REAL DEVICE 2026-12-16 exit history no longer over-counts kills`() {
        // dumpsys activity exit-info, newest first:
        val exits = listOf(
            exit(13, importance = cached, main = false), // WebView sandbox, ISOLATED NOT NEEDED
            exit(16), // PACKAGE UPDATED (the 07:18 install)
            exit(10, importance = cached), // USER REQUESTED, REMOVE TASK
            exit(13, importance = cached), // TOO MANY EMPTY PROCS (idle cached cleanup)
            exit(10, importance = cached),
        )
        assertEquals(0, exits.count(BackgroundReliabilityPolicy::isDisruptiveKill))
        val warnings = BackgroundReliabilityPolicy.warnings(false, false, 10, exits)
        assertEquals(listOf("Battery optimization is on for ShyBlack; Android may delay background detection."), warnings)
    }

    @Test
    fun `system kill of a working main process is reported`() {
        assertTrue(BackgroundReliabilityPolicy.isDisruptiveKill(exit(3)))
        assertTrue(BackgroundReliabilityPolicy.isDisruptiveKill(exit(13)))
        assertFalse(BackgroundReliabilityPolicy.isDisruptiveKill(exit(13, importance = cached)))
        assertFalse(BackgroundReliabilityPolicy.isDisruptiveKill(exit(13, main = false)))
        assertFalse(BackgroundReliabilityPolicy.isDisruptiveKill(exit(10)))
    }

    @Test
    fun `crashes and anrs of the main process are reported`() {
        assertTrue(BackgroundReliabilityPolicy.isCrash(exit(4, importance = cached)))
        assertTrue(BackgroundReliabilityPolicy.isCrash(exit(6)))
        assertFalse(BackgroundReliabilityPolicy.isCrash(exit(4, main = false)))
    }

    @Test
    fun `warnings cover every background risk`() {
        assertEquals(emptyList<String>(), BackgroundReliabilityPolicy.warnings(true, false, 10, listOf(exit(10))))
        val warnings = BackgroundReliabilityPolicy.warnings(false, true, 45, listOf(exit(3), exit(4), exit(13)))
        assertEquals(5, warnings.size)
        assertTrue(warnings[0].contains("Battery optimization"))
        assertTrue(warnings[1].contains("restricted for ShyBlack"))
        assertTrue(warnings[2].contains("restricted standby bucket"))
        assertTrue(warnings[3].contains("2 time"))
        assertTrue(warnings[4].contains("1 time"))
    }

    @Test
    fun `report map carries the contract keys`() {
        val map = BackgroundReliabilityPolicy.toMap(true, false, null, listOf(exit(16)), listOf("x"))
        assertEquals(
            setOf("batteryOptimizationIgnored", "backgroundRestricted", "standbyBucket", "recentExits", "warnings", "errors"),
            map.keys,
        )
        @Suppress("UNCHECKED_CAST")
        val first = (map["recentExits"] as List<Map<String, Any?>>).single()
        assertEquals("package_updated", first["reason"])
        assertEquals(false, first["disruptive"])
        assertEquals(null, map["standbyBucket"])
    }
}
