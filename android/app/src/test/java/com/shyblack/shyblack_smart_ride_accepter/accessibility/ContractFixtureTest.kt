package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.DetectionRecord
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase 1/2 (UNIT): Kotlin is checked against the same fixture files the Dart
 * tests read (`test/fixtures/` at the repository root), so the lifecycle and
 * the bridge contract cannot drift between the two languages.
 */
class ContractFixtureTest {
    private fun fixture(name: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "test/fixtures/$name")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        error("fixture $name not found above ${File("").absolutePath}")
    }

    private fun stringArray(json: String, key: String): List<String> {
        val body = Regex("\"$key\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL)
            .find(json)?.groupValues?.get(1) ?: error("no $key")
        return Regex("\"([A-Za-z]+)\"").findAll(body).map { it.groupValues[1] }.toList()
    }

    @Test
    fun everyLifecycleTransitionMatchesTheSharedTable() {
        val json = fixture("lifecycle_transitions.json")
        val states = stringArray(json, "states")
        val allowed = Regex("\\[\\s*\"(\\w+)\"\\s*,\\s*\"(\\w+)\"\\s*]")
            .findAll(json.substringAfter("\"allowed\""))
            .map { it.groupValues[1] to it.groupValues[2] }
            .toSet()
        assertEquals(AcceptanceLifecycle.entries.map { it.wireName }.toSet(), states.toSet())
        var checked = 0
        for (from in states) {
            for (to in states) {
                val expected = (from to to) in allowed
                val actual = AcceptanceLifecycle.canTransition(
                    AcceptanceLifecycle.fromWire(from),
                    AcceptanceLifecycle.fromWire(to)!!,
                )
                assertEquals("$from -> $to", expected, actual)
                checked++
            }
        }
        // 11 states since 2026-12-19 (driverAcceptedConfirmed).
        assertEquals(121, checked)
        // Spot checks of the invariants the table encodes.
        assertTrue(("actionExecuted" to "acceptedConfirmed") in allowed)
        assertTrue(("acceptanceAuthorized" to "acceptedConfirmed") !in allowed)
        assertTrue(("acceptedConfirmed" to "acceptanceFailed") !in allowed)
        assertTrue(("acceptedConfirmed" to "driverAcceptedConfirmed") !in allowed)
        assertTrue(("driverActionRequired" to "acceptedConfirmed") !in allowed)
    }

    @Test
    fun detectionMapCarriesEveryContractKey() {
        val keys = stringArray(fixture("native_bridge_contract.json"), "detectionKeys")
        val map = DetectionRecord(
            id = "rec-1",
            platform = RidePlatform.RAPIDO,
            fare = 50.0,
            farePaise = 5_000L,
            detectedAt = 1L,
            eligibility = "eligible",
            confidence = 0.82,
            fingerprint = "fp",
        ).toMap()
        assertEquals(keys.toSet(), map.keys)
        // Missing evidence is sent as null, never as an invented value.
        DetectionRecord.BRIDGE_KEYS.forEach { key ->
            assertTrue(key in map)
            assertEquals("$key defaults to null", null, map[key])
        }
    }

    @Test
    fun stateEventDetailKeysMatchTheContract() {
        val keys = stringArray(fixture("native_bridge_contract.json"), "stateEventKeys")
        val base = listOf("eventId", "recordId", "state", "at")
        assertEquals(keys, base + StateEventDetail.KEYS)
        assertEquals(StateEventDetail.KEYS.toSet(), StateEventDetail().toMap().keys)
        assertTrue(StateEventDetail().toMap().values.all { it == null })
    }

    @Test
    fun populatedRecordRoundTripsNewFieldsThroughTheMap() {
        val map = DetectionRecord(
            id = "rec-2",
            platform = RidePlatform.RAPIDO,
            fare = 211.0,
            farePaise = 21_100L,
            detectedAt = 1L,
            eligibility = "eligible",
            confidence = 0.93,
            fingerprint = "fp",
            pickupDistanceKm = 1.3,
            pickupStatus = "KNOWN_DISTANCE",
            pickupSource = "pair_order",
            decisionCode = DecisionReason.APPROVED,
            autoDecision = true,
            safetyResult = "allowed",
            dispatchResult = "real_action_dispatched",
            interactionMode = "auto",
        ).toMap()
        assertEquals(1.3, map["pickupDistanceKm"])
        assertEquals("pair_order", map["pickupSource"])
        assertEquals(true, map["autoDecision"])
        assertEquals("real_action_dispatched", map["dispatchResult"])
    }
}
