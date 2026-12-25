package com.shyblack.shyblack_smart_ride_accepter.database

import com.shyblack.shyblack_smart_ride_accepter.database.EventJournal.Tier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Fix 3 (UNIT): bounded, privacy-safe, never-throwing offer journal. */
class EventJournalTest {
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("journal").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun journal(maxBytes: Long = 2_048) =
        EventJournal(dir, maxFileBytes = maxBytes, clock = { 1_765_700_000_000L }, synchronous = true)

    @Test
    fun storageStaysWithinLimits() {
        val j = journal(maxBytes = 1_024)
        repeat(2_000) { j.recordLogLine("detect offerId=r$it platform=rapido farePaise=8300 eligibility=ignored duplicate=false") }
        assertTrue(j.tierBytes(Tier.ROUTINE) <= 2 * 1_024)
        assertTrue(File(dir, "routine.jsonl").length() <= 1_024)
        assertEquals(setOf("routine.jsonl", "routine.jsonl.1"), dir.list()!!.toSet())
    }

    @Test
    fun rotationKeepsTheNewestRecords() {
        val j = journal(maxBytes = 1_024)
        repeat(500) { j.recordLogLine("accept-dispatch offerId=r$it platform=rapido") }
        val tail = j.tail(Tier.CRITICAL, 3)
        assertEquals(3, tail.size)
        assertTrue(tail.last().contains("\"id\":\"r499\""))
        assertFalse(j.tail(Tier.CRITICAL, 10_000).any { it.contains("\"id\":\"r0\"") })
    }

    @Test
    fun criticalEventsSurviveRoutineFlood() {
        val j = journal(maxBytes = 1_024)
        j.recordLogLine("accept-verify offerId=crit1 outcome=FAILED final=true attempt=1 reason=verify_failed")
        j.recordLogLine("accept-dispatch-blocked offerId=crit2 reason=failed_stale_action_node")
        repeat(5_000) { j.recordLogLine("slow-inspection-summary count=12 p50=55 p95=170 max=448") }
        val critical = j.tail(Tier.CRITICAL, 100)
        assertEquals(2, critical.size)
        assertTrue(critical[0].contains("\"id\":\"crit1\"") && critical[0].contains("\"reason\":\"verify_failed\""))
        assertTrue(critical[1].contains("failed_stale_action_node"))
    }

    @Test
    fun tiersAreAssignedByEvent() {
        assertEquals(Tier.CRITICAL, EventJournal.tierFor("accept-dispatch", emptyMap()))
        for (e in listOf("accept-entitlement", "fasttap-link", "fasttap-port", "fasttap-touch-failed")) {
            assertEquals(Tier.CRITICAL, EventJournal.tierFor(e, emptyMap()))
        }
        assertEquals(Tier.CRITICAL, EventJournal.tierFor("accept-verify", mapOf("final" to "true")))
        assertEquals(Tier.ROUTINE, EventJournal.tierFor("accept-verify", mapOf("final" to "false")))
        assertEquals(
            Tier.CRITICAL,
            EventJournal.tierFor("detect", mapOf("eligibility" to "eligible", "duplicate" to "false")),
        )
        assertEquals(
            Tier.ROUTINE,
            EventJournal.tierFor("detect", mapOf("eligibility" to "eligible", "duplicate" to "true")),
        )
        assertEquals(Tier.ROUTINE, EventJournal.tierFor("rapido-event-late-summary", emptyMap()))
    }

    @Test
    fun noScreenTextOrPersonalDataIsWritten() {
        val j = journal()
        j.recordLogLine(
            "accept-verify-failure-phrase offerId=r1 phrase=\"sorry, this order was accepted\" " +
                "rider=Kumar,98400 address=12/A source=a11y",
        )
        val line = j.tail(Tier.CRITICAL, 1).single()
        assertFalse(line.contains("sorry"))
        assertFalse(line.contains("Kumar"))
        assertFalse(line.contains("98400"))
        assertFalse(line.contains("12/A"))
        assertTrue(line.contains("\"source\":\"a11y\""))
        assertNull(EventJournal.sanitize("two words"))
        assertNull(EventJournal.sanitize("\"quoted\""))
        assertNull(EventJournal.sanitize("x".repeat(65)))
    }

    @Test
    fun nonEventLinesAreIgnored() {
        val j = journal()
        j.recordLogLine("Periodic inspection failed")
        j.recordLogLine("")
        assertEquals(0L, j.tierBytes(Tier.CRITICAL) + j.tierBytes(Tier.ROUTINE))
    }

    @Test
    fun writeFailureNeverThrows() {
        // The journal directory is a file: every write fails, nothing throws.
        val blocker = File(dir, "blocked").apply { writeText("x") }
        val j = EventJournal(blocker, synchronous = true)
        repeat(10) { j.recordLogLine("accept-dispatch offerId=r$it") }
        assertTrue(j.stats().getValue("writeFailures") >= 10)
        assertTrue(j.tail(Tier.CRITICAL, 5).isEmpty())
    }

    @Test
    fun fullQueueDropsAreCountedAndNeverBlockTheCaller() {
        val j = EventJournal(dir, maxFileBytes = 64 * 1024, queueCapacity = 1)
        val start = System.nanoTime()
        repeat(5_000) { j.recordLogLine("detect offerId=r$it platform=rapido eligibility=ignored") }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        j.close(waitMs = 2_000)
        // 5,000 enqueues never wait for disk.
        assertTrue("elapsedMs=$elapsedMs", elapsedMs < 2_000)
        val written = j.tail(Tier.ROUTINE, 10_000).size
        assertTrue(written in 1 until 5_000)
    }

    @Test
    fun droppedCountsAreReportedInTheNextRecord() {
        val j = journal()
        val field = EventJournal::class.java.getDeclaredField("droppedRoutine").apply { isAccessible = true }
        (field.get(j) as java.util.concurrent.atomic.AtomicLong).set(7)
        j.recordLogLine("accept-dispatch offerId=r1")
        assertTrue(j.tail(Tier.CRITICAL, 1).single().contains("\"droppedRoutine\":7"))
    }
}
