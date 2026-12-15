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
