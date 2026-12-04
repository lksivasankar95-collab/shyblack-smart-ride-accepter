package com.shyblack.shyblack_smart_ride_accepter.platform

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorControlPolicyTest {
    @Test
    fun `release builds reject exported activity control extras`() {
        assertFalse(OperatorControlPolicy.allowsIntentControls(debuggable = false))
    }

    @Test
    fun `debug builds retain isolated operator test controls`() {
        assertTrue(OperatorControlPolicy.allowsIntentControls(debuggable = true))
    }
}
