package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.service.AutoAcceptStatusText
import com.shyblack.shyblack_smart_ride_accepter.service.AutoAcceptStatusText.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OLA-5 (2026-12-15). UNIT: Ola alert channel/text and the privacy-safe button probe. */
class OlaAlertAndProbeTest {

    @Test
    fun olaAlertIsQuietOnlyWhileShyBlackIsTappingOrAboutToTap() {
        assertTrue(OlaOfferFramePolicy.quietAlert(RidePlatform.OLA, tapRequested = true, awaitingButton = false))
        assertTrue(OlaOfferFramePolicy.quietAlert(RidePlatform.OLA, tapRequested = false, awaitingButton = true))
        // The driver must act: keep the heads-up alert.
        assertFalse(OlaOfferFramePolicy.quietAlert(RidePlatform.OLA, tapRequested = false, awaitingButton = false))
        // Rapido and Uber alerts are unchanged.
        for (p in listOf(RidePlatform.RAPIDO, RidePlatform.UBER)) {
            assertFalse(OlaOfferFramePolicy.quietAlert(p, tapRequested = true, awaitingButton = true))
        }
    }

    @Test
    fun awaitingButtonLineReplacesNoAutomaticTap() {
        val line = AutoAcceptStatusText.eligibleOfferLine(
            State.ACTIVE, tapRequested = false, platformName = "Ola", awaitingButton = true,
        )
        assertTrue(line.startsWith("ShyBlack will tap Accept as soon as Ola shows the button."))
        assertFalse(line.contains("No automatic tap"))
    }

    @Test
    fun otherAlertLinesUnchanged() {
        assertEquals(
            "No automatic tap for this offer. Accept it yourself in Rapido.",
            AutoAcceptStatusText.eligibleOfferLine(State.ACTIVE, tapRequested = false, platformName = "Rapido"),
        )
        assertEquals(
            "ShyBlack is trying to tap Confirm. If Ola still shows the offer, accept it yourself.",
            AutoAcceptStatusText.eligibleOfferLine(State.ACTIVE, tapRequested = true, platformName = "Ola", awaitingButton = true),
        )
        // Switch off: the driver is told, whatever the Ola state.
        assertTrue(
            AutoAcceptStatusText.eligibleOfferLine(State.SWITCH_OFF, tapRequested = false, platformName = "Ola", awaitingButton = true)
                .startsWith("Automatic acceptance is OFF"),
        )
    }

    @Test
    fun withdrawnDuringCountdownMatchesTheLiveSequence() {
        // OLA-8, REAL DEVICE 08:05 (1.0.21): countdown reads at 07.4/08.3/09.3 s,
        // card gone at 10.0 s, button never enabled; expiry at 19.6 s.
        assertEquals(
            OlaOfferFramePolicy.WITHDRAWN_REASON,
            OlaOfferFramePolicy.expiryReason("no_action_target", countdownLastSeenAt = 9_308L, enabledSeen = false, cardGoneAt = 10_025L),
        )
    }

    @Test
    fun otherExpiriesKeepTheOriginalReason() {
        val original = "no_action_target"
        // Button was seen enabled: not a withdrawal.
        assertEquals(original, OlaOfferFramePolicy.expiryReason(original, 9_000L, enabledSeen = true, cardGoneAt = 9_500L))
        // Card never seen counting down, or never seen leaving.
        assertEquals(original, OlaOfferFramePolicy.expiryReason(original, null, false, 9_500L))
        assertEquals(original, OlaOfferFramePolicy.expiryReason(original, 9_000L, false, null))
        // Card left long after the last countdown read: cause unknown.
        assertEquals(original, OlaOfferFramePolicy.expiryReason(original, 1_000L, false, 1_000L + OlaOfferFramePolicy.WITHDRAWN_GAP_MS + 1))
        // Inverted clock (gone before the last read) is never trusted.
        assertEquals(original, OlaOfferFramePolicy.expiryReason(original, 9_000L, false, 8_000L))
        // Boundary: exactly the gap still counts as withdrawn.
        assertEquals(
            OlaOfferFramePolicy.WITHDRAWN_REASON,
            OlaOfferFramePolicy.expiryReason(original, 1_000L, false, 1_000L + OlaOfferFramePolicy.WITHDRAWN_GAP_MS),
        )
    }

    @Test
    fun countdownLabelIsRecognisedSoOcrNeverTapsIt() {
        // OLA-6, REAL DEVICE 07:53:46: OCR tapped "ACCEPT IN n" 0.7 s before Ola enabled it.
        for (raw in listOf("ACCEPT IN 1", "ACCEPT IN 6", "Accept in 10", "ACCEPT IN 6s", " accept in 3 sec ")) {
            assertTrue(raw, ActionLabelPolicy.isCountdownLabel(raw))
        }
        // The enabled button and other allowlisted labels stay tappable.
        for (raw in listOf("ACCEPT", "Accept", "Confirm", "Accept ride", "Match")) {
            assertFalse(raw, ActionLabelPolicy.isCountdownLabel(raw))
        }
        // The node path keeps its label (it re-checks isEnabled before any tap).
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("ACCEPT IN 6"))
    }

    @Test
    fun probeLogsOnlyShortButtonLikeText() {
        assertEquals("\"ACCEPT IN 6\"", OlaOfferFramePolicy.safeButtonText("ACCEPT IN 6"))
        assertEquals("\"Accept\"", OlaOfferFramePolicy.safeButtonText("  Accept "))
        assertEquals("\"ACCEPT IN 10s\"", OlaOfferFramePolicy.safeButtonText("ACCEPT IN 10s"))
        assertEquals("-", OlaOfferFramePolicy.safeButtonText(""))
        // Anything address-like, long, or with punctuation is reduced to its length.
        assertEquals("len37", OlaOfferFramePolicy.safeButtonText("12 Example Street, accept point, Area"))
        val tamil = OlaOfferFramePolicy.safeButtonText("அண்ணா நகர் accept")
        assertTrue(tamil, tamil.matches(Regex("len[0-9]+")))
        assertEquals("len27", OlaOfferFramePolicy.safeButtonText("Accept ride from 9876543210"))
    }
}
