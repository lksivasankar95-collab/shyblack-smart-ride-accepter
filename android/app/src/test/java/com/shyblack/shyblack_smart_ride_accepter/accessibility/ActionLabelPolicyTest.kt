package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionLabelPolicyTest {
    @Test
    fun `recognises latin labels`() {
        assertEquals("MATCH", ActionLabelPolicy.labelFor("Match"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Confirm"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Accept ride"))
    }

    @Test
    fun `recognises the tamil accept label`() {
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor(ActionLabelPolicy.TAMIL_ACCEPT))
        assertEquals("CONFIRM", ActionLabelPolicy.labelInText(ActionLabelPolicy.TAMIL_ACCEPT))
        assertTrue(ActionLabelPolicy.hasAction("ஏற்றுக்கொள்"))
    }

    @Test
    fun `tamil accept token must match whole token`() {
        assertNull(ActionLabelPolicy.labelFor("ஏற்றுக்கொள்ள"))
        assertFalse(ActionLabelPolicy.hasAction("ஏற்றுக்கொள்ள"))
    }

    @Test
    fun `rejects non-action labels`() {
        assertNull(ActionLabelPolicy.labelFor("Decline"))
        assertNull(ActionLabelPolicy.labelFor("Skip"))
        assertNull(ActionLabelPolicy.labelFor(""))
        assertFalse(ActionLabelPolicy.hasAction("Ride request"))
    }

    @Test
    fun `rejects long sentences that merely contain an action word`() {
        assertNull(
            ActionLabelPolicy.labelFor(
                "Please confirm your pickup details before continuing now",
            ),
        )
    }

    // ---- U4 (engineering recovery 2026-12-12) ----

    @Test
    fun nodeRepeatingItsLabelInTextAndDescriptionIsRecognised() {
        // Before: "accept accept" was rejected by the strict allowlist.
        assertEquals(null, ActionLabelPolicy.labelFor("Accept Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("Accept", "Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("CONFIRM", "Confirm ride"))
        assertEquals("MATCH", ActionLabelPolicy.labelForNode("Match", "match"))
    }

    @Test
    fun nodeLabelStaysStrict() {
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("CONFIRM", null))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("", "Accept"))
        assertEquals(null, ActionLabelPolicy.labelForNode("Accept", "Decline"))
        assertEquals(null, ActionLabelPolicy.labelForNode("Accept", "button"))
        assertEquals(null, ActionLabelPolicy.labelForNode("Accept", "Match"))
        assertEquals(null, ActionLabelPolicy.labelForNode("Confirm cancel", "Confirm"))
        assertEquals(null, ActionLabelPolicy.labelForNode(null, null))
        assertEquals(null, ActionLabelPolicy.labelForNode("  ", ""))
    }
}
