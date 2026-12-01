package com.shyblack.shyblack_smart_ride_accepter.accessibility

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferIntakeGuardTest {
    @Test
    fun `processing requires running monitoring and matching package`() {
        val guard = OfferIntakeGuard()

        assertTrue(guard.canProcess(true, true, true))
        assertFalse(guard.canProcess(false, true, true))
        assertFalse(guard.canProcess(true, false, true))
        assertFalse(guard.canProcess(true, true, false))
    }

    @Test
    fun `stale accessibility events are expired`() {
        val guard = OfferIntakeGuard(offerTtlMs = 2_500L)

        assertFalse(guard.isExpired(eventAt = 1_000L, now = 3_400L))
        assertTrue(guard.isExpired(eventAt = 1_000L, now = 3_600L))
        assertTrue(guard.isExpired(eventAt = 2_000L, now = 1_000L))
        assertTrue(guard.isExpired(eventAt = 0L, now = 1_000L))
    }

    @Test
    fun `concurrent duplicate events allow one processor`() {
        val guard = OfferIntakeGuard()
        val workers = 64
        val ready = CountDownLatch(workers)
        val start = CountDownLatch(1)
        val accepted = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(workers)

        repeat(workers) {
            executor.execute {
                ready.countDown()
                start.await()
                if (guard.tryBegin("rapido|58.00|same-screen")) {
                    accepted.incrementAndGet()
                }
            }
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS))
        start.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(1, accepted.get())

        guard.finish("rapido|58.00|same-screen")
        assertTrue(guard.tryBegin("rapido|58.00|same-screen"))
        guard.finish("rapido|58.00|same-screen")
    }
}
