package com.shyblack.shyblack_smart_ride_accepter.service

import com.shyblack.shyblack_smart_ride_accepter.database.DetectionRecord
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT. Eligible-offer notification rules (root cause: test mode suppressed all alerts). */
class OfferNotificationPolicyTest {
    private fun candidate(
        eligible: Boolean = true,
        farePaise: Long? = 9_006L,
        monitoring: Boolean = true,
        unique: Boolean = true,
    ) = OfferNotificationPolicy.isCandidate(eligible, farePaise, monitoring, unique)

    @Test
    fun uniqueEligibleOfferIsACandidateWhateverTheTestMode() {
        // There is deliberately no test-mode input any more.
        assertTrue(candidate())
    }

    @Test
    fun duplicateAccessibilityEventsNeverNotify() {
        assertFalse(candidate(unique = false))
    }

    @Test
    fun ineligibleUnreadableOrUnmonitoredOffersNeverNotify() {
        assertFalse(candidate(eligible = false))
        assertFalse(candidate(farePaise = null))
        assertFalse(candidate(farePaise = 0L))
        assertFalse(candidate(monitoring = false))
    }

    @Test
    fun preflightNamesTheFirstBlockingReason() {
        val p = OfferNotificationPolicy::preflight
        assertNull(p(true, true, true))
        assertEquals(OfferNotificationPolicy.Status.DISABLED_IN_SETTINGS, p(false, false, false))
        assertEquals(OfferNotificationPolicy.Status.PERMISSION_DENIED, p(true, false, false))
        assertEquals(OfferNotificationPolicy.Status.CHANNEL_BLOCKED, p(true, true, false))
    }

    @Test
    fun notificationIdIsStablePerOfferAndNeverTheForegroundId() {
        val a = OfferNotificationPolicy.notificationId("k1:abc", "rec-1")
        assertEquals(a, OfferNotificationPolicy.notificationId("k1:abc", "rec-2"))
        assertNotEquals(a, OfferNotificationPolicy.notificationId("k1:def", "rec-1"))
        assertEquals(
            OfferNotificationPolicy.notificationId("", "rec-9"),
            OfferNotificationPolicy.notificationId("", "rec-9"),
        )
        for (key in listOf("", "k1:abc", "x".repeat(200), "\u0000")) {
            val id = OfferNotificationPolicy.notificationId(key, "rec")
            assertTrue(id >= OfferNotificationPolicy.ID_BASE)
            assertNotEquals(NotificationHelper.MONITORING_NOTIFICATION_ID, id)
        }
    }

    @Test
    fun statusTravelsOnTheDetectionMap() {
        val record = DetectionRecord(
            id = "rec-1",
            platform = RidePlatform.UBER,
            fare = 90.06,
            farePaise = 9_006L,
            detectedAt = 1L,
            eligibility = "eligible",
            confidence = 0.9,
            fingerprint = "fp",
            notificationStatus = OfferNotificationPolicy.Status.POSTED.wire,
        )
        assertEquals("posted", record.toMap()["notificationStatus"])
        assertNull(record.copy(notificationStatus = null).toMap()["notificationStatus"])
    }

    @Test
    fun unavailableWordingIsExact() {
        assertEquals(
            "Automatic acceptance unavailable \u2014 platform authorization required.",
            NotificationHelper.AUTO_ACCEPT_UNAVAILABLE,
        )
    }
}
