package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OLA-4 (2026-12-15). UNIT replay of the REAL DEVICE 06:55:04–06:55:10 read
 * sequence of ONE Ola popup (numbers only, from the detect lines; no screen
 * text). Before the fix it produced five History rows:
 *   04bccb93 node fare=12800 pickup=0.0 target=false → actionBlocked
 *   3158be48 / c7227149 / eb665fe6 OCR fare=null pickup=null → rejected ×3
 *   456dc765 node fare=12800 pickup=0.0 target=true → chain, acceptanceFailed
 * After the fix the same sequence gives one row, and the read that finds the
 * button dispatches under that row.
 */
class OlaDedupeLiveSequenceTest {
    private val ola = RidePlatform.OLA.wireName
    private val t0 = 1_765_760_104_576L // 06:55:04.576 (wall clock, as stored)

    private fun decision(target: Boolean, duplicate: Boolean = false, testMode: Boolean = false) =
        AutoAcceptPolicy.evaluate(
            eligibility = Eligibility.ELIGIBLE,
            platform = RidePlatform.OLA,
            farePaise = 12_800L,
            pickupDistanceKm = 0.0,
            maxPickupDistanceKm = 2.8,
            decisionEnabled = !testMode,
            duplicate = duplicate,
            offerExpired = false,
            realPlatformActionsAllowed = true,
            hasActionTarget = target,
        )

    /** Mirrors the service: one stored recent-offer entry per persisted row. */
    private class Recent {
        val entries = mutableListOf<OfferDedupePolicy.Entry>()
        val reevaluable = mutableMapOf<Int, Boolean>()
        val claimed = mutableSetOf<Int>()
    }

    @Test
    fun livePopupSequenceGivesOneHistoryRowAndDispatchesOnTheOriginal() {
        val recent = Recent()
        var rows = 0

        // 1) 06:55:04.576 node read: fare, pickup 0.0, NO accept button yet.
        val key1 = OfferIdentity.forDetection(ola, 12_800L, null, resolvedActionLabel = null)
        assertTrue("Ola identity must not be blank without a button", key1.isNotBlank())
        assertNull(
            OfferDedupePolicy.findMatch(ola, "fp1", key1, t0, recent.entries.asSequence(), pickupKm = 0.0),
        )
        val d1 = decision(target = false)
        assertTrue(d1.autoAcceptDecision)
        val awaiting = OlaOfferFramePolicy.awaitingActionTarget(
            RidePlatform.OLA, false, Eligibility.ELIGIBLE, d1, hasActionTarget = false, offerExpired = false,
        )
        assertTrue(awaiting)
        rows++
        recent.entries += OfferDedupePolicy.Entry(ola, "fp1", t0, key1, pickupKm = 0.0)
        recent.reevaluable[0] = awaiting

        // 2–4) 06:55:06 / :08 / :10 OCR reads: no fare, no pickup → dropped.
        for (at in listOf(t0 + 1_764, t0 + 3_760, t0 + 5_584)) {
            assertTrue(
                OlaOfferFramePolicy.isRepeatFarelessFrame(
                    RidePlatform.OLA, farePaise = null, pickupKm = null, nowMs = at, recent = recent.entries.asSequence(),
                ),
            )
        }

        // 5) 06:55:10.194 node read: same fare/pickup, button found ("ACCEPT IN n").
        val now5 = t0 + 5_618
        val key5 = OfferIdentity.forDetection(ola, 12_800L, null, resolvedActionLabel = "CONFIRM")
        assertEquals(key1, key5)
        val match = OfferDedupePolicy.findMatch(
            ola, "fp5-differs", key5, now5, recent.entries.asSequence(),
            ttlMs = OfferDedupePolicy.REAPPEAR_GAP_MS, pickupKm = 0.0,
        )
        assertNotNull("the read with the button is the same card", match)
        // A duplicate does not make a new row; it may claim the original once.
        val fresh = decision(target = true, duplicate = false)
        assertEquals(true, AcceptancePipeline.dispatchOutcome(fresh, hasActionTarget = true)?.realDispatch)
        assertTrue(
            OfferReevaluationPolicy.canClaim(
                reevaluable = recent.reevaluable[0] == true,
                claimed = 0 in recent.claimed,
                firstDetectedAt = t0,
                now = now5,
            ),
        )
        recent.claimed += 0
        // One-shot: a further read of the card can never dispatch again.
        assertFalse(OfferReevaluationPolicy.canClaim(true, claimed = 0 in recent.claimed, firstDetectedAt = t0, now = now5 + 500))

        assertEquals(1, rows)
    }

    // ---- identity ------------------------------------------------------------

    @Test
    fun olaIdentityIgnoresTheButtonButKeepsFare() {
        val none = OfferIdentity.forDetection("ola", 12_800L, null, null)
        val confirm = OfferIdentity.forDetection("ola", 12_800L, null, "CONFIRM")
        val match = OfferIdentity.forDetection("OLA", 12_800L, null, "MATCH")
        assertEquals(none, confirm)
        assertEquals(none, match)
        assertNotEquals(none, OfferIdentity.forDetection("ola", 14_900L, null, null))
        assertEquals("", OfferIdentity.forDetection("ola", null, null, "CONFIRM"))
    }

    @Test
    fun differentPickupWithTheSameFareIsADifferentOlaOffer() {
        val key = OfferIdentity.forDetection("ola", 12_800L, null, null)
        val existing = sequenceOf(OfferDedupePolicy.Entry(ola, "fp", t0, key, pickupKm = 0.0))
        assertNull(OfferDedupePolicy.findMatch(ola, "fp2", key, t0 + 2_000, existing, pickupKm = 2.5))
    }

    @Test
    fun rapidoAndUberIdentityUnchanged() {
        // Rapido still uses its resolved label; no label → no identity, as before.
        assertEquals("", OfferIdentity.forDetection("rapido", 5_000L, null, null))
        assertNotEquals(
            OfferIdentity.forDetection("rapido", 5_000L, null, "CONFIRM"),
            OfferIdentity.forDetection("rapido", 5_000L, null, "MATCH"),
        )
        assertEquals(
            OfferIdentity.digest(OfferIdentity.create("rapido", 5_000L, actionLabel = "CONFIRM")),
            OfferIdentity.forDetection("rapido", 5_000L, null, "CONFIRM"),
        )
        assertEquals(
            OfferIdentity.digest(OfferIdentity.create("uber", 16_217L, actionLabel = "MATCH")),
            OfferIdentity.forDetection("uber", 16_217L, null, "MATCH"),
        )
    }

    // ---- fare-less repeat reads -------------------------------------------------

    private fun faredOla(at: Long, pickup: Double? = 0.0) =
        OfferDedupePolicy.Entry(ola, "fp", at, OfferIdentity.forDetection("ola", 12_800L, null, null), pickupKm = pickup)

    @Test
    fun farelessOlaReadIsKeptWhenNoRecentFaredOlaOfferExplainsIt() {
        // No recent Ola offer at all.
        assertFalse(OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.OLA, null, null, t0, emptySequence()))
        // The fared read is older than the window.
        assertFalse(
            OlaOfferFramePolicy.isRepeatFarelessFrame(
                RidePlatform.OLA, null, null, t0 + OlaOfferFramePolicy.REPEAT_WINDOW_MS + 1, sequenceOf(faredOla(t0)),
            ),
        )
        // The recent entry has no fare (blank key): it explains nothing.
        assertFalse(
            OlaOfferFramePolicy.isRepeatFarelessFrame(
                RidePlatform.OLA, null, null, t0 + 1_000, sequenceOf(OfferDedupePolicy.Entry(ola, "fp", t0, "", pickupKm = null)),
            ),
        )
        // Both pickups known and incompatible: a different card.
        assertFalse(
            OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.OLA, null, 2.5, t0 + 1_000, sequenceOf(faredOla(t0, 0.0))),
        )
    }

    @Test
    fun farelessRuleNeverTouchesFaredReadsOrOtherPlatforms() {
        val recent = sequenceOf(faredOla(t0))
        assertFalse(OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.OLA, 12_800L, 0.0, t0 + 1_000, recent))
        assertFalse(OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.RAPIDO, null, null, t0 + 1_000, recent))
        assertFalse(OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.UBER, null, null, t0 + 1_000, recent))
        // A fared Rapido entry never explains a fare-less Ola read.
        val rapido = sequenceOf(
            OfferDedupePolicy.Entry("rapido", "fp", t0, OfferIdentity.forDetection("rapido", 5_000L, null, "CONFIRM")),
        )
        assertFalse(OlaOfferFramePolicy.isRepeatFarelessFrame(RidePlatform.OLA, null, null, t0 + 1_000, rapido))
    }

    // ---- awaiting the button ----------------------------------------------------

    @Test
    fun awaitingTargetOnlyForApprovedButtonlessOlaReads() {
        val f = OlaOfferFramePolicy::awaitingActionTarget
        assertTrue(f(RidePlatform.OLA, false, Eligibility.ELIGIBLE, decision(false), false, false))
        // Button already found: dispatch now, nothing to wait for.
        assertFalse(f(RidePlatform.OLA, false, Eligibility.ELIGIBLE, decision(true), true, false))
        // Other platforms keep their old terminal actionBlocked row.
        assertFalse(f(RidePlatform.RAPIDO, false, Eligibility.ELIGIBLE, decision(false), false, false))
        assertFalse(f(RidePlatform.UBER, false, Eligibility.ELIGIBLE, decision(false), false, false))
        // Not approved / test mode / expired / duplicate never wait.
        assertFalse(f(RidePlatform.OLA, false, Eligibility.REJECTED, decision(false), false, false))
        assertFalse(f(RidePlatform.OLA, true, Eligibility.ELIGIBLE, decision(false, testMode = true), false, false))
        assertFalse(f(RidePlatform.OLA, false, Eligibility.ELIGIBLE, decision(false), false, true))
        assertFalse(f(RidePlatform.OLA, false, Eligibility.ELIGIBLE, decision(false, duplicate = true), false, false))
        // Safety gate refused real actions: never wait to dispatch.
        val gated = AutoAcceptPolicy.evaluate(
            Eligibility.ELIGIBLE, RidePlatform.OLA, 12_800L, 0.0, 2.8,
            decisionEnabled = true, duplicate = false, offerExpired = false,
            realPlatformActionsAllowed = false, hasActionTarget = false,
        )
        assertFalse(f(RidePlatform.OLA, false, Eligibility.ELIGIBLE, gated, false, false))
    }

    @Test
    fun fallbackWaitIsShorterThanTheReevaluationWindow() {
        assertTrue(OlaOfferFramePolicy.TARGET_WAIT_MS < OfferReevaluationPolicy.WINDOW_MS)
        assertTrue(OlaOfferFramePolicy.REPEAT_WINDOW_MS <= OfferDedupePolicy.REAPPEAR_GAP_MS)
    }
}
