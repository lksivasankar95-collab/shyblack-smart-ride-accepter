package com.shyblack.shyblack_smart_ride_accepter.entitlement

import com.shyblack.shyblack_smart_ride_accepter.accessibility.DispatchAuthorizationPolicy
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementPolicy.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UNIT. Fixtures were produced by the backend's own signer
 * (functions/src/core/token.ts) with a throwaway TEST-ONLY key pair, which
 * proves the Node signer and this Kotlin verifier agree on the format.
 */
class EntitlementPolicyTest {
    private companion object {
        const val TEST_PUBLIC_KEY =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEn3PWob7mHPCnPHQqkw6sOXssFP4ExImfZQBxpzBjnSzU++yCIs9V5yexHqS3k4rgHdJcpSqoJUHqUAGv8CsrXg=="

        /** uid=uidA sid=sessA, lifetime 60 s, subscription expires 24 h later. */
        const val VALID =
            "eyJ2IjoxLCJ1aWQiOiJ1aWRBIiwic2lkIjoic2Vzc0EiLCJpYXQiOjE3NjU2MjAwMDAwMDAsImV4cCI6MTc2NTYyMDA2MDAwMCwic3ViRXhwIjoxNzY1NzA2NDAwMDAwfQ.MEUCIDdVxG1IBGg9QAcEsXSKpplGgd5cxjhisokukea6p5PPAiEAr-05JbmMedDax8gIF1Z5PB4F1JndPkm12b-zuSGv5s8"

        /** Same claims, signed with a different key. */
        const val OTHER_KEY =
            "eyJ2IjoxLCJ1aWQiOiJ1aWRBIiwic2lkIjoic2Vzc0EiLCJpYXQiOjE3NjU2MjAwMDAwMDAsImV4cCI6MTc2NTYyMDA2MDAwMCwic3ViRXhwIjoxNzY1NzA2NDAwMDAwfQ.MEUCIGSq1ooap3Q6WmBUiovv-GZSMmrcVyL3FLWOWBjZs8vsAiEAjFEpAigZa6Q4ftvECTcRAyiVsPnNTb_I7NZFGKmGHd8"

        /** Correctly signed, but the token claims to outlive the subscription. */
        const val EXP_AFTER_SUB =
            "eyJ2IjoxLCJ1aWQiOiJ1aWRBIiwic2lkIjoic2Vzc0EiLCJpYXQiOjE3NjU2MjAwMDAwMDAsImV4cCI6MTc2NTcwNjQwMDAwMSwic3ViRXhwIjoxNzY1NzA2NDAwMDAwfQ.MEUCIQC07wqW1q4zRqfw4IOfc_9HB01c044YPtnRNuvdieoJKgIgCEJA7PSLi2wiApLVK3JpdcfVg7ko2t2BaGbNtvA-vkA"

        const val RECEIVED = 5_000_000L
        const val BOOT = 7
    }

    private val key = EntitlementTokenVerifier.parsePublicKey(TEST_PUBLIC_KEY)

    private fun eval(
        token: String? = VALID,
        uid: String? = "uidA",
        sid: String? = "sessA",
        now: Long = RECEIVED + 1_000L,
        boot: Int = BOOT,
        storedBoot: Int = BOOT,
        publicKey: java.security.PublicKey? = key,
    ): Result = EntitlementPolicy.evaluate(
        stored = token?.let { StoredEntitlement(it, RECEIVED, storedBoot) },
        currentUid = uid,
        currentSessionId = sid,
        nowElapsedMs = now,
        currentBootCount = boot,
        publicKey = publicKey,
    )

    @Test
    fun `backend-signed token verifies with its claims`() {
        val claims = EntitlementTokenVerifier.verify(VALID, key)
        assertNotNull(claims)
        assertEquals("uidA", claims!!.uid)
        assertEquals("sessA", claims.sessionId)
        assertEquals(60_000L, claims.lifetimeMs)
        assertEquals(Result.VALID, eval())
    }

    @Test
    fun `no token (unpaid, pending, failed, backend unavailable) is never valid`() {
        assertEquals(Result.NO_TOKEN, eval(token = null))
    }

    @Test
    fun `logged out is never valid`() {
        assertEquals(Result.NOT_SIGNED_IN, eval(uid = null))
    }

    @Test
    fun `missing or revoked device session is never valid`() {
        assertEquals(Result.NO_SESSION, eval(sid = null))
        assertEquals(Result.WRONG_SESSION, eval(sid = "sessB-new-device"))
    }

    @Test
    fun `token for another account is rejected`() {
        assertEquals(Result.WRONG_USER, eval(uid = "uidB"))
    }

    @Test
    fun `forged, tampered and wrong-key tokens are rejected`() {
        assertEquals(Result.BAD_SIGNATURE, eval(token = OTHER_KEY))
        val parts = VALID.split('.')
        val forgedBody = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"v":1,"uid":"uidA","sid":"sessA","iat":0,"exp":999999999999999,"subExp":999999999999999}"""
                .toByteArray(),
        )
        assertEquals(Result.BAD_SIGNATURE, eval(token = "$forgedBody.${parts[1]}"))
        assertEquals(Result.BAD_SIGNATURE, eval(token = "garbage"))
        assertEquals(Result.BAD_SIGNATURE, eval(token = EXP_AFTER_SUB))
    }

    @Test
    fun `unconfigured public key fails closed`() {
        assertNull(EntitlementTokenVerifier.parsePublicKey(""))
        assertNull(EntitlementTokenVerifier.parsePublicKey("not-base64!"))
        assertEquals(Result.BAD_SIGNATURE, eval(publicKey = null))
    }

    @Test
    fun `stale token expires exactly at its server lifetime on the monotonic clock`() {
        assertEquals(Result.VALID, eval(now = RECEIVED + 59_999L))
        assertEquals(Result.EXPIRED, eval(now = RECEIVED + 60_000L))
        assertEquals(Result.EXPIRED, eval(now = RECEIVED + 3_600_000L))
    }

    @Test
    fun `clock going backwards or a reboot invalidates the token`() {
        assertEquals(Result.EXPIRED, eval(now = RECEIVED - 1L))
        assertEquals(Result.REBOOTED, eval(boot = BOOT + 1))
    }

    @Test
    fun `dispatch is refused without a valid entitlement even when everything else allows it`() {
        fun dispatch(entitlementValid: Boolean) = DispatchAuthorizationPolicy.isAuthorized(
            monitoringActive = true,
            secureAppActive = false,
            upiProtectionActive = false,
            testMode = false,
            testRealActionsAllowed = false,
            productionEnabled = true,
            entitlementValid = entitlementValid,
            complianceAuthorized = true,
        )
        assertTrue(dispatch(entitlementValid = true))
        assertFalse(dispatch(entitlementValid = false))
        // Expired token at dispatch time: rejected.
        assertFalse(
            dispatch(
                entitlementValid = EntitlementPolicy.isValid(
                    StoredEntitlement(VALID, RECEIVED, BOOT),
                    "uidA",
                    "sessA",
                    RECEIVED + 60_000L,
                    BOOT,
                    key,
                ),
            ),
        )
    }

    @Test
    fun `platform authorization is still required with a paid subscription`() {
        assertFalse(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true,
                secureAppActive = false,
                upiProtectionActive = false,
                testMode = false,
                testRealActionsAllowed = false,
                productionEnabled = true,
                entitlementValid = true,
                complianceAuthorized = false,
            ),
        )
    }

    @Test
    fun `fail-closed matrix at dispatch time`() {
        fun gate(token: String?, now: Long = RECEIVED + 1_000L, k: java.security.PublicKey? = key) =
            EntitlementPolicy.isValid(
                token?.let { StoredEntitlement(it, RECEIVED, BOOT) }, "uidA", "sessA", now, BOOT, k,
            )
        fun dispatch(entitled: Boolean, switchOn: Boolean = true, platform: Boolean = true) =
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true,
                secureAppActive = false,
                upiProtectionActive = false,
                testMode = false,
                testRealActionsAllowed = false,
                productionEnabled = switchOn,
                entitlementValid = entitled,
                complianceAuthorized = platform,
            )
        // Reference: everything valid is the only authorized case.
        assertTrue(dispatch(gate(VALID)))
        // Backend unavailable: no token was ever delivered.
        assertFalse(dispatch(gate(null)))
        // Build without the entitlement public key (current QA build).
        assertFalse(dispatch(gate(VALID, k = null)))
        // Invalid (forged / wrong key) token.
        assertFalse(dispatch(gate(OTHER_KEY)))
        assertFalse(dispatch(gate("garbage")))
        // Expired token.
        assertFalse(dispatch(gate(VALID, now = RECEIVED + 60_000L)))
        // Platform authorization missing, even with a valid subscription.
        assertFalse(dispatch(gate(VALID), platform = false))
        // Driver switched automatic acceptance OFF, even with a valid subscription.
        assertFalse(dispatch(gate(VALID), switchOn = false))
    }
}
