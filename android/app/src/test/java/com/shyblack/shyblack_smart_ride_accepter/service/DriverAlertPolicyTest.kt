package com.shyblack.shyblack_smart_ride_accepter.service

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptancePipeline
import com.shyblack.shyblack_smart_ride_accepter.accessibility.AutoAcceptPolicy
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementRefresher
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.service.DriverAlertPolicy.Alert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverAlertPolicyTest {
    private val policy = DriverAlertPolicy()
    private fun due(
        at: Long,
        monitoring: Boolean = true,
        auto: Boolean = true,
        ended: Boolean = false,
        expected: Boolean = true,
        ready: Boolean = true,
    ) = policy.due(DriverAlertPolicy.Input(monitoring, auto, ended, expected, ready, at))

    @Test
    fun passEndedIsAnnouncedOnceAndAgainAfterTheNextPassEnds() {
        assertEquals(emptySet<Alert>(), due(0))
        assertEquals(setOf(Alert.PASS_ENDED), due(5_000, ended = true))
        assertEquals(emptySet<Alert>(), due(10_000, ended = true))
        assertEquals(emptySet<Alert>(), due(15_000)) // renewed
        assertEquals(setOf(Alert.PASS_ENDED), due(20_000, ended = true))
    }

    @Test
    fun nothingIsAnnouncedWhileMonitoringOrAutoAcceptIsOff() {
        assertEquals(emptySet<Alert>(), due(0, monitoring = false, ended = true, ready = false))
        assertEquals(emptySet<Alert>(), due(90_000, auto = false, ended = true, ready = false))
        // The one minute starts only when a tap could have been sent.
        assertEquals(emptySet<Alert>(), due(95_000, ready = false))
    }

    @Test
    fun fastTapIsAnnouncedAfterOneMinuteAndNotForDriversWhoNeverSetItUp() {
        assertEquals(emptySet<Alert>(), due(0, ready = false))
        assertEquals(emptySet<Alert>(), due(59_000, ready = false))
        assertEquals(setOf(Alert.FAST_TAP_OFF), due(60_000, ready = false))
        assertEquals(emptySet<Alert>(), due(200_000, ready = false))
        assertEquals(emptySet<Alert>(), due(205_000)) // connected again
        assertEquals(emptySet<Alert>(), due(300_000, ready = false, expected = false))
        assertEquals(emptySet<Alert>(), due(400_000, ready = false, expected = false))
    }

    @Test
    fun aTapWithheldForThePassSaysSo() {
        fun outcome(gate: String) = AutoAcceptPolicy.evaluate(
            eligibility = Eligibility.ELIGIBLE, platform = RidePlatform.RAPIDO, farePaise = 28_900,
            pickupDistanceKm = 0.8, maxPickupDistanceKm = 2.0, decisionEnabled = true, duplicate = false,
            offerExpired = false, realPlatformActionsAllowed = false, hasActionTarget = true,
        ).let { AcceptancePipeline.dispatchOutcome(it, true, complianceAuthorized = true, gateReason = gate)!! }
        assertEquals("blocked_pass_ended", outcome("blocked_pass_ended").reason)
        assertFalse(outcome("blocked_pass_ended").realDispatch)
    }

    @Test
    fun onlyAServerAnswerMeansThePassEnded() {
        assertTrue("expired" in EntitlementRefresher.PASS_ENDED_REASONS)
        assertFalse("" in EntitlementRefresher.PASS_ENDED_REASONS)
        assertFalse("session_revoked" in EntitlementRefresher.PASS_ENDED_REASONS)
        val state = AutoAcceptStatusText.state(true, testMode = false, switchOn = true, entitled = false, passEnded = true)
        assertEquals(AutoAcceptStatusText.State.PASS_ENDED, state)
        // A valid pass always wins over a stale "ended" mark.
        assertEquals(
            AutoAcceptStatusText.State.ACTIVE,
            AutoAcceptStatusText.state(true, testMode = false, switchOn = true, entitled = true, passEnded = true),
        )
    }
}
