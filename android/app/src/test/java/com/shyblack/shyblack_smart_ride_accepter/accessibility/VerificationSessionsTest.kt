package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.VerificationSessions.Status
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Fix 2 (UNIT): result checks never attribute one offer's screen to another. */
class VerificationSessionsTest {
    private val rapido = RidePlatform.RAPIDO

    @Test
    fun singleCheckIsActiveUntilEnded() {
        val s = VerificationSessions()
        assertNull(s.begin(rapido, "A", 1_000))
        assertEquals(Status.ACTIVE, s.status(rapido, "A"))
        s.end(rapido, "A")
        assertEquals(Status.UNKNOWN, s.status(rapido, "A"))
        assertEquals(0, s.activeCount())
    }

    @Test
    fun newerTapSupersedesOlderCheckOnSamePlatform() {
        val s = VerificationSessions()
        s.begin(rapido, "A", 1_000)
        assertEquals("A", s.begin(rapido, "B", 3_000))
        assertEquals(Status.SUPERSEDED, s.status(rapido, "A"))
        assertEquals(Status.ACTIVE, s.status(rapido, "B"))
        // A's chain ends once; B is unaffected.
        s.end(rapido, "A")
        assertEquals(Status.UNKNOWN, s.status(rapido, "A"))
        assertEquals(Status.ACTIVE, s.status(rapido, "B"))
    }

    @Test
    fun olderTapStartingLateNeverTakesOver() {
        val s = VerificationSessions()
        s.begin(rapido, "B", 3_000)
        // A was tapped first but its first check runs after B's started.
        assertEquals("A", s.begin(rapido, "A", 1_000))
        assertEquals(Status.SUPERSEDED, s.status(rapido, "A"))
        assertEquals(Status.ACTIVE, s.status(rapido, "B"))
    }

    @Test
    fun platformsAreIndependent() {
        val s = VerificationSessions()
        s.begin(rapido, "A", 1_000)
        assertNull(s.begin(RidePlatform.UBER, "U", 2_000))
        assertEquals(Status.ACTIVE, s.status(rapido, "A"))
        assertEquals(Status.ACTIVE, s.status(RidePlatform.UBER, "U"))
    }

    @Test
    fun repeatedBeginForSameRecordIsIdempotent() {
        val s = VerificationSessions()
        s.begin(rapido, "A", 1_000)
        assertNull(s.begin(rapido, "A", 1_000))
        assertEquals(Status.ACTIVE, s.status(rapido, "A"))
    }

    @Test
    fun supersededMemoryIsBounded() {
        val s = VerificationSessions(maxSuperseded = 4)
        for (i in 0 until 50) s.begin(rapido, "r$i", i.toLong())
        assertEquals(4, s.supersededCount())
        assertEquals(1, s.activeCount())
        s.clear()
        assertEquals(0, s.supersededCount())
        assertEquals(0, s.activeCount())
    }
}
