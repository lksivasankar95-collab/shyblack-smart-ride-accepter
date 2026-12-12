package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Duplicate-tap incident 2026-12-12 (UNIT). Offer texts are synthetic.
 *
 * Part 1 documents the defect mechanism. `OfferIdentity.create` with only
 * Uber fields still returns "" for Rapido (that is how the old call site
 * behaved); the call site now uses [OfferIdentity.forDetection] (Part 3).
 * Part 2 specifies [ActionSingleFlightGuard], wired into dispatchRealAccept
 * by the 2026-12-12 engineering recovery.
 * Part 3 are the regression tests for the fixes.
 */
class DuplicateTapIncidentTest {
    // Two frames of ONE Rapido card: same fare, pickup and button; the second
    // frame has a line the first did not (late render / changed status).
    private val frame1 = "Bike 1.7 km away ₹94 Drop 4.2 km CONFIRM"
    private val frame2 = "Bike 1.7 km away ₹94 Drop 4.2 km Cash CONFIRM"

    // ---- Part 1: reproduction of the root cause (current production code) ----

    @Test
    fun defect_nativeRapidoIdentityIsEmpty() {
        // evaluateAndRecord passes only uberDetails fields; for Rapido all are
        // null, so the native identity key is "" for EVERY Rapido offer.
        assertEquals("", OfferIdentity.create(platform = "rapido", farePaise = 9_400L))
        assertEquals("", OfferIdentity.digest(OfferIdentity.create("rapido", 9_400L)))
    }

    @Test
    fun defect_emptyKeyFallsBackToTextFingerprintSoTwoFramesAreTwoOffers() {
        val fp1 = TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, frame1)
        val fp2 = TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, frame2)
        assertNotEquals(fp1, fp2)
        val first = OfferDedupePolicy.Entry("rapido", fp1, detectedAt = 1_000L, dedupeKey = "")
        // 1.26 s later, as on the device (08:50:32.616 → 08:50:33.876).
        val isDuplicate = OfferDedupePolicy.isDuplicate(
            platform = "rapido",
            fingerprint = fp2,
            dedupeKey = "",
            detectedAt = 2_260L,
            existing = sequenceOf(first),
            ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS,
        )
        assertFalse("second frame is NOT recognised: second dispatch possible", isDuplicate)
    }

    @Test
    fun defect_flutterIdentityDiffersFromNativeSoHistoryHidesTheSecondRecord() {
        // Dart's OfferIdentity is fed the record's actionLabel ("CONFIRM"),
        // which gives it a discriminator; native is fed uberDetails?.actionLabel
        // (null). Same algorithm, different inputs → Flutter dedupes what
        // native treated as two offers, hiding the second physical action.
        val dartSideKey = OfferIdentity.create("rapido", 9_400L, actionLabel = "CONFIRM")
        val nativeSideKey = OfferIdentity.create("rapido", 9_400L, actionLabel = null)
        assertTrue(dartSideKey.isNotEmpty())
        assertEquals("", nativeSideKey)
    }

    // ---- Part 2: proposed single-flight guard ----

    private class MemoryStore : ActionSingleFlightGuard.ClaimStore {
        @Volatile var saved: Map<String, ActionSingleFlightGuard.Claim> = emptyMap()
        override fun load() = saved
        override fun save(claims: Map<String, ActionSingleFlightGuard.Claim>) {
            saved = HashMap(claims)
        }
    }

    private val key94 = OfferActionKey.of(RidePlatform.RAPIDO, 9_400L)

    @Test
    fun t1_repeatedAccessibilityEventsYieldOneAction() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val results = (0 until 50).map { guard.tryClaim(key94, 1_000L + it * 100L) }
        assertEquals(1, results.count { it is ActionSingleFlightGuard.Result.Granted })
        assertTrue(results.first() is ActionSingleFlightGuard.Result.Granted)
    }

    @Test
    fun t2_simultaneousCallbacksYieldExactlyOneGrant() {
        repeat(20) {
            val guard = ActionSingleFlightGuard(MemoryStore())
            val pool = Executors.newFixedThreadPool(8)
            val start = CountDownLatch(1)
            val granted = AtomicInteger()
            repeat(64) {
                pool.execute {
                    start.await()
                    if (guard.tryClaim(key94, 5_000L) is ActionSingleFlightGuard.Result.Granted) {
                        granted.incrementAndGet()
                    }
                }
            }
            start.countDown()
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
            assertEquals(1, granted.get())
        }
    }

    @Test
    fun t3_ocrAndAccessibilityReadingsOfOneOfferShareTheActionKey() {
        // Different text (and so different fingerprints) but the same parsed
        // fare, pickup and label → same action key → one action.
        assertNotEquals(
            TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, frame1),
            TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, "ocr: " + frame2.uppercase()),
        )
        val fromA11y = OfferActionKey.of(RidePlatform.RAPIDO, 9_400L)
        val fromOcr = OfferActionKey.of(RidePlatform.RAPIDO, 9_400L)
        assertEquals(fromA11y, fromOcr)
        val guard = ActionSingleFlightGuard(MemoryStore())
        assertTrue(guard.tryClaim(fromA11y, 1_000L) is ActionSingleFlightGuard.Result.Granted)
        assertTrue(guard.tryClaim(fromOcr, 1_400L) is ActionSingleFlightGuard.Result.Refused)
    }

    @Test
    fun t6_timeoutDoesNotRetryAndCompletedOrFailedClaimsStillBlock() {
        val guard = ActionSingleFlightGuard(MemoryStore(), holdMs = 60_000L)
        val grant = guard.tryClaim(key94, 0L) as ActionSingleFlightGuard.Result.Granted
        // Dispatch never reported (timeout): still blocked while the card is seen.
        assertTrue(guard.tryClaim(key94, 30_000L) is ActionSingleFlightGuard.Result.Refused)
        guard.markDispatched(key94, grant.actionEventId, success = false)
        val refusedAfterFailure = guard.tryClaim(key94, 50_000L)
        assertTrue(refusedAfterFailure is ActionSingleFlightGuard.Result.Refused)
        assertEquals(
            ActionSingleFlightGuard.Status.DISPATCH_FAILED,
            (refusedAfterFailure as ActionSingleFlightGuard.Result.Refused).heldStatus,
        )
        // Each sighting extends the hold: 50 s + 60 s.
        assertTrue(guard.tryClaim(key94, 109_000L) is ActionSingleFlightGuard.Result.Refused)
        // Only after the card has been unseen for the whole hold window.
        assertTrue(guard.tryClaim(key94, 200_000L) is ActionSingleFlightGuard.Result.Granted)
    }

    @Test
    fun t7_claimsSurviveProcessRecreation() {
        val prefs = MemoryStore()
        val before = ActionSingleFlightGuard(prefs)
        val grant = before.tryClaim(key94, 1_000L) as ActionSingleFlightGuard.Result.Granted
        before.markDispatched(key94, grant.actionEventId, success = true)
        val afterRestart = ActionSingleFlightGuard(prefs) // new process, same store
        val again = afterRestart.tryClaim(key94, 3_000L)
        assertTrue(again is ActionSingleFlightGuard.Result.Refused)
        assertEquals(grant.actionEventId, (again as ActionSingleFlightGuard.Result.Refused).heldBy)
    }

    @Test
    fun t8_everyAttemptHasAUniqueActionEventId() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val ids = (0 until 10).map { guard.tryClaim(key94, 1_000L + it).actionEventId }
        assertEquals(ids.size, ids.toSet().size)
        val refusals = (1 until 10).map {
            guard.tryClaim(key94, 2_000L) as ActionSingleFlightGuard.Result.Refused
        }
        assertTrue(refusals.all { it.heldBy == ids.first() })
    }

    @Test
    fun t9_grantsReconcileWithDistinctOffers() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val offers = listOf(
            OfferActionKey.of(RidePlatform.RAPIDO, 9_400L),
            OfferActionKey.of(RidePlatform.RAPIDO, 12_600L),
            OfferActionKey.of(RidePlatform.RAPIDO, 8_700L),
        )
        val events = ConcurrentHashMap<String, String>()
        var t = 0L
        repeat(5) {
            offers.forEach { key ->
                val result = guard.tryClaim(key, t)
                events[result.actionEventId] =
                    if (result is ActionSingleFlightGuard.Result.Granted) "granted" else "refused"
                t += 300L
            }
        }
        assertEquals(offers.size, events.values.count { it == "granted" })
        assertEquals(offers.size * 4, events.values.count { it == "refused" })
        assertEquals(offers.size, guard.claims().size)
    }

    // ---- Part 3: regression tests for the 2026-12-12 fixes ----

    @Test
    fun fixed_nativeRapidoIdentityIsNonEmptyAndMatchesDartInputs() {
        val native = OfferIdentity.forDetection("rapido", 9_400L, uber = null, resolvedActionLabel = "CONFIRM")
        assertTrue(native.isNotEmpty())
        // Dart recomputes with the record's actionLabel only when native sends "";
        // the inputs are now identical, so both sides agree.
        assertEquals(OfferIdentity.digest(OfferIdentity.create("rapido", 9_400L, actionLabel = "CONFIRM")), native)
    }

    @Test
    fun fixed_twoFramesOfOneCardAreOneOfferDespiteDifferentText() {
        val key = OfferIdentity.forDetection("rapido", 9_400L, null, "CONFIRM")
        val fp1 = TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, frame1)
        val fp2 = TextNormalizer.fingerprint(RidePlatform.RAPIDO, 9_400L, frame2)
        val first = OfferDedupePolicy.Entry("rapido", fp1, detectedAt = 1_000L, dedupeKey = key, pickupKm = 1.7)
        assertTrue(
            OfferDedupePolicy.isDuplicate(
                platform = "rapido", fingerprint = fp2, dedupeKey = key, detectedAt = 2_260L,
                existing = sequenceOf(first), ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS, pickupKm = 1.7,
            ),
        )
    }

    @Test
    fun fixed_sameFareDifferentPickupStaysSeparate_deviceEvidence0946() {
        // REAL DEVICE log 09:46:39/41/52: Rapido ₹33 at 0.5, 0.5 and 1.1 km.
        val key = OfferIdentity.forDetection("rapido", 3_300L, null, "CONFIRM")
        val a = OfferDedupePolicy.Entry("rapido", "fpA", detectedAt = 0L, dedupeKey = key, pickupKm = 0.5)
        fun dup(pickup: Double?, at: Long) = OfferDedupePolicy.isDuplicate(
            "rapido", "fpX", key, at, sequenceOf(a), OfferDedupePolicy.REAPPEAR_GAP_MS, pickup,
        )
        assertTrue(dup(0.5, 1_700L))
        assertFalse(dup(1.1, 13_000L))
        // Jitter within tolerance is the same card; unknown pickup never splits.
        assertTrue(dup(0.7, 2_000L))
        assertTrue(dup(null, 2_000L))
    }

    @Test
    fun fixed_uberIdentityUnchanged() {
        val uber = UberOrderDetectionEngine.extract(
            "UberGo ₹120.50 Cash 4.9 2 mins (0.6 km) away 12 mins (4.1 km) trip Match",
            confirmAvailable = true,
            actionLabel = "Match",
            allowMisreadRecovery = false,
        )
        val before = OfferIdentity.digest(OfferIdentity.create(
            platform = "uber", farePaise = uber.farePaise, category = uber.category,
            paymentType = uber.paymentType, pickupAddress = uber.pickupAddress,
            dropAddress = uber.dropAddress, earningPerKm = uber.earningPerKm,
            actionLabel = uber.actionLabel, premiumAmount = uber.premiumAmount,
        ))
        // A different node label must not change the Uber key.
        assertEquals(before, OfferIdentity.forDetection("uber", uber.farePaise, uber, "Accept"))
    }

    @Test
    fun fixed_actionKeyIgnoresPickupAndLabelReadDifferences() {
        // Fail closed: any re-read of one card maps to one claim.
        assertEquals(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), OfferActionKey.of(RidePlatform.RAPIDO, 9_400L))
        assertNotEquals(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), OfferActionKey.of(RidePlatform.OLA, 9_400L))
        val guard = ActionSingleFlightGuard(MemoryStore())
        // Record A (frame 1) and record B (frame 2, new record id) 1.37 s apart.
        assertTrue(guard.tryClaim(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), 0L) is ActionSingleFlightGuard.Result.Granted)
        assertTrue(guard.tryClaim(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), 1_370L) is ActionSingleFlightGuard.Result.Refused)
    }

    @Test
    fun fixed_claimCodecRoundTripsAndSkipsCorruptLines() {
        val claims = mapOf(
            "rapido|9400" to ActionSingleFlightGuard.Claim("rapido|9400", "id-1", 10L, 20L, ActionSingleFlightGuard.Status.CLAIMED),
            "ola|12000" to ActionSingleFlightGuard.Claim("ola|12000", "id-2", 30L, 40L, ActionSingleFlightGuard.Status.DISPATCH_FAILED),
        )
        val raw = ActionClaimCodec.encode(claims)
        assertEquals(claims, ActionClaimCodec.decode(raw))
        assertEquals(claims, ActionClaimCodec.decode(raw + "\ngarbage\nrapido|1\tx\tNaN\t1\tCLAIMED"))
        assertTrue(ActionClaimCodec.decode(null).isEmpty())
        assertTrue(ActionClaimCodec.decode("").isEmpty())
    }

    @Test
    fun fixed_claimsPersistThroughCodecAcrossRecreation() {
        var disk: String? = null
        val prefsLike = object : ActionSingleFlightGuard.ClaimStore {
            override fun load() = ActionClaimCodec.decode(disk)
            override fun save(claims: Map<String, ActionSingleFlightGuard.Claim>) {
                disk = ActionClaimCodec.encode(claims)
            }
        }
        val key = OfferActionKey.of(RidePlatform.RAPIDO, 9_400L)
        assertTrue(ActionSingleFlightGuard(prefsLike).tryClaim(key, 1_000L) is ActionSingleFlightGuard.Result.Granted)
        assertTrue(ActionSingleFlightGuard(prefsLike).tryClaim(key, 2_000L) is ActionSingleFlightGuard.Result.Refused)
    }
}
