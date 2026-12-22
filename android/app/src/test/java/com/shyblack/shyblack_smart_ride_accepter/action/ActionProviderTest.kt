package com.shyblack.shyblack_smart_ride_accepter.action

import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceConfirmationPolicy.Outcome
import com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptanceLifecycle
import com.shyblack.shyblack_smart_ride_accepter.platform.PlatformSupportRegistry
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Multi-platform engine (2026-12-19). UNIT, synthetic inputs only; nothing
 * here touches a device or a ride app.
 */
class ActionProviderTest {
    private val request = ActionRequest("k1", "rapido", 500, 1800, 1080, 2400, deadlineElapsedMs = 10_000L)

    private fun a11y(connected: Boolean = true, sdk: Int = 37, dispatch: ((ActionRequest) -> Boolean)? = { true }) =
        AccessibilityGestureExecutor({ connected }, gesturesDeclared = true, sdkInt = sdk, dispatcher = dispatch)

    private fun caps(vararg ex: RideActionExecutor) = ex.associate { it.provider to it.capability() }

    // ---- Method 1: accessibility gesture ----

    @Test fun accessibilitySupportedWhenConnected() {
        assertEquals(CapabilityStatus.SUPPORTED, a11y().capability().status)
    }

    @Test fun accessibilityNotAuthorizedWhenServiceOff() {
        val r = a11y(connected = false).execute(request, 0L)
        assertEquals(ExecutionStatus.NOT_AUTHORIZED, r.status)
        assertFalse(r.dispatched)
    }

    @Test fun accessibilityUnsupportedBelowAndroid7() {
        assertEquals(CapabilityStatus.UNSUPPORTED, a11y(sdk = 23).capability().status)
    }

    @Test fun gestureFailureIsFailedNotDispatched() {
        val r = a11y(dispatch = { false }).execute(request, 0L)
        assertEquals(ExecutionStatus.FAILED, r.status)
        assertFalse(r.dispatched)
    }

    @Test fun noDispatcherBoundIsUnsupported() {
        assertEquals(ExecutionStatus.UNSUPPORTED, a11y(dispatch = null).execute(request, 0L).status)
    }

    @Test fun expiredOfferIsNotDispatched() {
        var called = false
        val r = a11y(dispatch = { called = true; true }).execute(request, nowElapsedMs = 10_000L)
        assertEquals(ExecutionStatus.PRECONDITION_FAILED, r.status)
        assertEquals("offer_expired", r.reason)
        assertFalse(called)
    }

    @Test fun offScreenTargetIsNotDispatched() {
        val r = a11y().execute(request.copy(x = 1080), 0L)
        assertEquals("target_off_screen", r.reason)
        assertEquals(ExecutionStatus.PRECONDITION_FAILED, r.status)
    }

    @Test fun dispatchedCarriesTimestamp() {
        val r = a11y().execute(request, 1234L)
        assertTrue(r.dispatched)
        assertEquals(1234L, r.dispatchedAtElapsedMs)
    }

    // ---- Method 2: fast tap ----

    private fun fast(
        connected: Boolean = true,
        provider: ActionProvider = ActionProvider.BUILT_IN_HELPER,
        dispatch: ((ActionRequest) -> Boolean)? = { true },
    ) = FastTouchExecutor(provider, connected, dispatch)

    @Test fun fastTapIsUnavailableUntilConnected() {
        assertEquals(CapabilityStatus.NOT_AUTHORIZED, fast(connected = false).capability().status)
        assertEquals(ExecutionStatus.NOT_AUTHORIZED, fast(connected = false).execute(request, 0L).status)
    }

    @Test fun fastTapDispatchesOnlyFreshOnScreenRequests() {
        assertTrue(fast().execute(request, 0L).dispatched)
        assertEquals("offer_expired", fast().execute(request, 10_000L).reason)
        assertEquals("target_off_screen", fast().execute(request.copy(x = 1080), 0L).reason)
        assertEquals(ExecutionStatus.FAILED, fast(dispatch = { false }).execute(request, 0L).status)
    }

    /** Owner request 2026-12-23: all three work together, one method per offer. */
    @Test fun automaticUsesTheFirstConnectedMethodAndFallsBackToAccessibility() {
        fun pick(helper: Boolean, adb: Boolean, preference: ActionProviderPreference = ActionProviderPreference.AUTOMATIC) =
            ActionProviderSelector.select(
                preference,
                caps(a11y(), fast(helper), fast(adb, ActionProvider.WIRELESS_ADB)),
                true,
            ).provider
        assertEquals(ActionProvider.ACCESSIBILITY, pick(helper = false, adb = false))
        assertEquals(ActionProvider.BUILT_IN_HELPER, pick(helper = true, adb = false))
        assertEquals(ActionProvider.WIRELESS_ADB, pick(helper = false, adb = true))
        assertEquals(ActionProvider.BUILT_IN_HELPER, pick(helper = true, adb = true))
        assertEquals(ActionProvider.ACCESSIBILITY, pick(true, true, ActionProviderPreference.ACCESSIBILITY))
        assertNull(pick(true, true, ActionProviderPreference.MANUAL_ONLY))
    }

    // ---- Method 3: privileged input (probe only) ----

    @Test fun privilegedNotAuthorizedWithoutInjectEvents() {
        val ex = PrivilegedInputExecutor(injectEventsGranted = false)
        assertEquals(CapabilityStatus.NOT_AUTHORIZED, ex.capability().status)
        assertEquals(ExecutionStatus.NOT_AUTHORIZED, ex.execute(request, 0L).status)
    }

    @Test fun privilegedUnsupportedEvenIfGranted() {
        val ex = PrivilegedInputExecutor(injectEventsGranted = true)
        assertEquals(CapabilityStatus.UNSUPPORTED, ex.capability().status)
        assertFalse(ex.execute(request, 0L).dispatched)
    }

    // ---- Selection ----

    private val all = caps(a11y(), fast(connected = false), PrivilegedInputExecutor(false))

    @Test fun automaticSelectsAccessibility() {
        val s = ActionProviderSelector.select(ActionProviderPreference.AUTOMATIC, all, true)
        assertEquals(ActionProvider.ACCESSIBILITY, s.provider)
    }

    @Test fun manualOnlySelectsNothing() {
        assertNull(ActionProviderSelector.select(ActionProviderPreference.MANUAL_ONLY, all, true).provider)
    }

    @Test fun platformManualSelectsNothing() {
        assertNull(ActionProviderSelector.select(ActionProviderPreference.AUTOMATIC, all, false).provider)
    }

    @Test fun explicitPrivilegedNeverFallsBack() {
        val s = ActionProviderSelector.select(ActionProviderPreference.PRIVILEGED_INPUT, all, true)
        assertNull(s.provider)
    }

    @Test fun automaticWithAccessibilityOffSelectsNothing() {
        val c = caps(a11y(connected = false), fast(connected = false), PrivilegedInputExecutor(true))
        val s = ActionProviderSelector.select(ActionProviderPreference.AUTOMATIC, c, true)
        assertNull(s.provider)
        assertEquals("no_supported_provider", s.reason)
    }

    @Test fun automaticOrderEndsWithAccessibilityAndNeverHasPrivilegedInput() {
        assertEquals(ActionProvider.ACCESSIBILITY, ActionProviderSelector.AUTOMATIC_ORDER.last())
        assertFalse(ActionProvider.PRIVILEGED_INPUT in ActionProviderSelector.AUTOMATIC_ORDER)
    }

    @Test fun unknownPreferenceWireDefaultsToAutomatic() {
        assertEquals(ActionProviderPreference.AUTOMATIC, ActionProviderPreference.fromWire(null))
        assertEquals(ActionProviderPreference.AUTOMATIC, ActionProviderPreference.fromWire("bogus"))
        assertEquals(ActionProviderPreference.MANUAL_ONLY, ActionProviderPreference.fromWire("manualOnly"))
    }

    // ---- Verification ----

    private fun verify(outcome: Outcome, elapsed: Long, dispatched: Boolean = true, gone: Boolean = false) =
        RideAcceptanceVerifier.verify(
            RideAcceptanceVerifier.Observation(dispatched, outcome, elapsed, offerWindowGone = gone),
        )

    @Test fun confirmationNeedsDispatchedInput() {
        assertEquals(RideAcceptanceVerifier.Verdict.UNKNOWN, verify(Outcome.CONFIRMED, 500, dispatched = false).verdict)
    }

    @Test fun platformConfirmationConfirms() {
        val r = verify(Outcome.CONFIRMED, 500)
        assertEquals(RideAcceptanceVerifier.Verdict.CONFIRMED, r.verdict)
        assertEquals(AcceptanceLifecycle.ACCEPTED_CONFIRMED, r.verdict.lifecycle)
    }

    @Test fun platformIgnoredInputIsUnknownNotAccepted() {
        assertEquals(RideAcceptanceVerifier.Verdict.PENDING, verify(Outcome.STILL_OFFERING, 1000).verdict)
        val r = verify(Outcome.STILL_OFFERING, 4000)
        assertEquals(RideAcceptanceVerifier.Verdict.PLATFORM_IGNORED, r.verdict)
        assertEquals(RideOfferStatus.ACCEPTANCE_UNKNOWN, r.verdict.status)
    }

    @Test fun expiredPhraseIsExpired() {
        val r = verify(Outcome.FAILED, 300)
        assertEquals(RideOfferStatus.EXPIRED, r.verdict.status)
        assertEquals(AcceptanceLifecycle.ACCEPTANCE_FAILED, r.verdict.lifecycle)
    }

    @Test fun screenChangedWithoutEvidenceIsUnknown() {
        val r = verify(Outcome.UNVERIFIED, 5000, gone = true)
        assertEquals(RideAcceptanceVerifier.Verdict.UNKNOWN, r.verdict)
        assertEquals("screen_changed_no_confirmation", r.evidence)
    }

    @Test fun timeoutWithoutEvidenceIsUnknown() {
        assertEquals(RideAcceptanceVerifier.Verdict.UNKNOWN, verify(Outcome.UNVERIFIED, 4000).verdict)
        assertEquals(RideAcceptanceVerifier.Verdict.PENDING, verify(Outcome.UNVERIFIED, 100).verdict)
    }

    @Test fun onlyConfirmedVerdictMapsToAcceptedConfirmed() {
        RideAcceptanceVerifier.Verdict.entries.filter { it != RideAcceptanceVerifier.Verdict.CONFIRMED }.forEach {
            assertNotEquals(AcceptanceLifecycle.ACCEPTED_CONFIRMED, it.lifecycle)
            assertNotEquals(RideOfferStatus.ACCEPTED_CONFIRMED, it.status)
        }
    }

    @Test fun manualAndPrivilegedNeverPermitAutoDecision() {
        assertTrue(ActionProviderSelector.permitsAutomaticDecision(ActionProviderPreference.AUTOMATIC))
        assertTrue(ActionProviderSelector.permitsAutomaticDecision(ActionProviderPreference.ACCESSIBILITY))
        assertFalse(ActionProviderSelector.permitsAutomaticDecision(ActionProviderPreference.MANUAL_ONLY))
        assertFalse(ActionProviderSelector.permitsAutomaticDecision(ActionProviderPreference.PRIVILEGED_INPUT))
    }

    @Test fun confirmationOnlyFollowsDispatchedOrUnverified() {
        AcceptanceLifecycle.entries.forEach { from ->
            val allowed = AcceptanceLifecycle.canTransition(from, AcceptanceLifecycle.ACCEPTED_CONFIRMED)
            val expected = from == AcceptanceLifecycle.ACTION_EXECUTED ||
                from == AcceptanceLifecycle.ACCEPTANCE_UNVERIFIED
            assertEquals(from.name, expected, allowed)
        }
    }

    // ---- Live wiring (finalizeOnWorker → finalVerdict) ----

    @Test fun finalVerdictIsNeverPending() {
        Outcome.entries.forEach { outcome ->
            listOf(0L, 1_000L, 2_600L, 10_000L).forEach { ms ->
                listOf(0, 1, 3).forEach { windows ->
                    val v = RideAcceptanceVerifier.finalVerdict(outcome, ms, windows).verdict
                    assertNotEquals("$outcome $ms $windows", RideAcceptanceVerifier.Verdict.PENDING, v)
                }
            }
        }
    }

    @Test fun finalVerdictKeepsTheExistingLifecycleMapping() {
        Outcome.entries.forEach { outcome ->
            listOf(0L, 2_600L, 10_000L).forEach { ms ->
                listOf(0, 2).forEach { windows ->
                    assertEquals(
                        "$outcome $ms $windows",
                        com.shyblack.shyblack_smart_ride_accepter.accessibility.AcceptancePipeline
                            .verificationState(outcome),
                        RideAcceptanceVerifier.finalVerdict(outcome, ms, windows).verdict.lifecycle,
                    )
                }
            }
        }
    }

    @Test fun finalVerdictDistinguishesIgnoredExpiredAndUnknown() {
        assertEquals(
            RideAcceptanceVerifier.Verdict.PLATFORM_IGNORED,
            RideAcceptanceVerifier.finalVerdict(Outcome.STILL_OFFERING, 1_200L, 1).verdict,
        )
        assertEquals(RideOfferStatus.EXPIRED, RideAcceptanceVerifier.finalVerdict(Outcome.FAILED, 900L, 1).verdict.status)
        val gone = RideAcceptanceVerifier.finalVerdict(Outcome.UNVERIFIED, 2_600L, 0)
        assertEquals(RideAcceptanceVerifier.Verdict.UNKNOWN, gone.verdict)
        assertEquals("screen_changed_no_confirmation", gone.evidence)
        assertEquals(RideOfferStatus.ACCEPTANCE_UNKNOWN, gone.verdict.status)
    }

    @Test fun finalVerdictWithoutDispatchedInputNeverConfirms() {
        val r = RideAcceptanceVerifier.finalVerdict(Outcome.CONFIRMED, 500L, 1, inputDispatched = false)
        assertEquals(RideAcceptanceVerifier.Verdict.UNKNOWN, r.verdict)
        assertNotEquals(AcceptanceLifecycle.ACCEPTED_CONFIRMED, r.verdict.lifecycle)
    }

    @Test fun dispatchedStatusIsNotConfirmed() {
        assertEquals(RideOfferStatus.ACTION_DISPATCHED, RideOfferStatus.fromLifecycle(AcceptanceLifecycle.ACTION_EXECUTED))
        assertEquals(RideOfferStatus.REJECTED, RideOfferStatus.fromWire("rejected"))
        assertEquals(RideOfferStatus.ACCEPTANCE_UNKNOWN, RideOfferStatus.fromWire("garbage"))
    }

    // ---- Platform support registry ----

    @Test fun eightRequestedPlatformsAreListed() {
        val keys = PlatformSupportRegistry.entries.map { it.key }
        listOf("rapido", "uber", "ola", "porter", "nammayatri", "jugnoo", "redtaxi", "bharattaxi")
            .forEach { assertTrue(it, it in keys) }
    }

    @Test fun researchedPlatformsHaveConfirmedPackagesAndGuessedIdsNeverMatch() {
        // 2026-12-21: packages read from the public APKs (aapt badging).
        mapOf(
            "jugnoo" to "product.clicklabs.jugnoo.driver",
            "redtaxi" to "com.ind.redtaxi.driverapp",
            "bharattaxi" to "in.mobility.bharattaxidriver",
        ).forEach { (key, pkg) ->
            val e = PlatformSupportRegistry.entry(key)!!
            assertEquals(setOf(pkg), e.packages)
            assertTrue(e.note.contains("not_confirmed_live"))
        }
        // Guessed IDs from the reference APK must not be attributed to any platform.
        listOf(
            "com.jugnoo.driver", "product.clicklabs.jugnoodriver", "com.redtaxi.driver",
            "com.bharattaxi.driver", "com.porter.partner", "com.theporter.partner",
        ).forEach { assertNull(it, RidePlatform.fromPackage(it)) }
    }

    @Test fun prototypePlatformsAreReportedAsDetectionAndAction() {
        // 2026-12-20: no longer capture-only. 2026-12-21: the note says what is
        // researched or assumed; none is confirmed on a live offer.
        listOf("porter", "nammayatri", "indrive", "jugnoo", "redtaxi", "bharattaxi").forEach {
            assertEquals(PlatformSupportRegistry.SupportLevel.DETECTION_AND_ACTION, PlatformSupportRegistry.entry(it)!!.level)
            val note = PlatformSupportRegistry.entry(it)!!.note
            assertTrue(note, note.startsWith("researched_") || note.startsWith("prototype_assumed"))
        }
        assertEquals(
            PlatformSupportRegistry.SupportLevel.DETECTION_AND_ACTION,
            PlatformSupportRegistry.entry("rapido")!!.level,
        )
    }
}
