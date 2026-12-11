package com.shyblack.shyblack_smart_ride_accepter.service

import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringStatusPolicy.StartAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M1 and M8 regression tests (UNIT). */
class MonitoringStatusPolicyTest {
    private val p = MonitoringStatusPolicy

    @Test
    fun `starting without a service becomes error after the timeout`() {
        assertEquals(p.STARTING, p.effective(p.STARTING, serviceAlive = false, statusAgeMs = 5_000L))
        assertEquals(p.ERROR, p.effective(p.STARTING, serviceAlive = false, statusAgeMs = 25_000L))
        assertEquals(p.STARTING, p.effective(p.STARTING, serviceAlive = true, statusAgeMs = 25_000L))
    }

    @Test
    fun `running without heartbeat reports stopped and running with heartbeat stays`() {
        assertEquals(p.STOPPED, p.effective(p.RUNNING, serviceAlive = false, statusAgeMs = 0L))
        assertEquals(p.RUNNING, p.effective(p.RUNNING, serviceAlive = true, statusAgeMs = 0L))
        assertEquals(p.PAUSED, p.effective(p.PAUSED, serviceAlive = true, statusAgeMs = 0L))
        assertEquals(p.STOPPED, p.effective(p.STOPPED, serviceAlive = true, statusAgeMs = 0L))
        assertEquals(p.ERROR, p.effective(p.ERROR, serviceAlive = false, statusAgeMs = 0L))
        assertEquals(p.STOPPED, p.effective("garbage", serviceAlive = true, statusAgeMs = 0L))
    }

    @Test
    fun `stale starting or running status restarts the service`() {
        assertEquals(StartAction.START_SERVICE, p.startAction(p.STARTING, serviceAlive = false))
        assertEquals(StartAction.START_SERVICE, p.startAction(p.RUNNING, serviceAlive = false))
        assertEquals(StartAction.START_SERVICE, p.startAction(p.STOPPED, serviceAlive = false))
        assertEquals(StartAction.START_SERVICE, p.startAction(p.ERROR, serviceAlive = true))
        assertEquals(StartAction.REFRESH_SERVICE, p.startAction(p.STARTING, serviceAlive = true))
        assertEquals(StartAction.ALREADY_ACTIVE, p.startAction(p.RUNNING, serviceAlive = true))
    }

    @Test
    fun `a live service confirms starting as running`() {
        assertEquals(p.RUNNING, p.onServiceConfirmed(p.STARTING))
        assertEquals(p.PAUSED, p.onServiceConfirmed(p.PAUSED))
        assertEquals(p.STOPPED, p.onServiceConfirmed(p.STOPPED))
    }

    @Test
    fun `payment protection follows monitoring intent not heartbeat`() {
        assertTrue(p.protectionRequired(p.RUNNING))
        assertTrue(p.protectionRequired(p.PAUSED))
        assertTrue(p.protectionRequired(p.STARTING))
        assertFalse(p.protectionRequired(p.STOPPED))
        assertFalse(p.protectionRequired(p.ERROR))
    }
}
