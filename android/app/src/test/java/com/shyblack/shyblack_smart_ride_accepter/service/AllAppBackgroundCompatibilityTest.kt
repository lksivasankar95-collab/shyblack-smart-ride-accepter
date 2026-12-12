package com.shyblack.shyblack_smart_ride_accepter.service

import com.shyblack.shyblack_smart_ride_accepter.accessibility.ScreenContextTracker
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ScreenContextTracker.Screen
import com.shyblack.shyblack_smart_ride_accepter.accessibility.ScreenContextTracker.Signal
import com.shyblack.shyblack_smart_ride_accepter.accessibility.WindowPackageRegistry
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import com.shyblack.shyblack_smart_ride_accepter.platform.SecureAppPolicy
import com.shyblack.shyblack_smart_ride_accepter.service.MonitoringCapabilityPolicy.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** All-app / background / screen-off project (UNIT). No real-device claim. */
class AllAppBackgroundCompatibilityTest {
    private val healthy = MonitoringCapabilityPolicy.Inputs(
        intentStatus = "running",
        effectiveStatus = "running",
        accessibilityEnabledInSettings = true,
        accessibilityBound = true,
        foregroundServiceAlive = true,
        paymentProtectionActive = false,
        notificationsEnabled = true,
        screenInteractive = true,
        keyguardLocked = false,
        batteryOptimizationIgnored = true,
        backgroundRestricted = false,
        ocrSupported = true,
        enabledPlatformCount = 3,
    )

    private fun state(input: MonitoringCapabilityPolicy.Inputs) =
        MonitoringCapabilityPolicy.resolve(input).state

    // ---- monitoring states ----

    @Test
    fun activeOnlyWhenEveryComponentRuns() {
        val result = MonitoringCapabilityPolicy.resolve(healthy)
        assertEquals(State.MONITORING_ACTIVE, result.state)
        assertTrue(result.active)
        assertTrue(result.issues.isEmpty())
    }

    @Test
    fun enabledInSettingsButUnboundIsNeverActive() {
        // Previous UI showed "running" from the FGS heartbeat alone.
        assertEquals(State.PROCESS_RESTARTING, state(healthy.copy(accessibilityBound = false)))
    }

    @Test
    fun serviceReconnectionReturnsToActive() {
        val disconnected = healthy.copy(accessibilityBound = false)
        assertEquals(State.PROCESS_RESTARTING, state(disconnected))
        assertEquals(State.MONITORING_ACTIVE, state(disconnected.copy(accessibilityBound = true)))
    }

    @Test
    fun processDeathOfForegroundServiceIsServiceStopped() {
        val result = MonitoringCapabilityPolicy.resolve(
            healthy.copy(foregroundServiceAlive = false, effectiveStatus = "stopped"),
        )
        assertEquals(State.SERVICE_STOPPED, result.state)
        assertEquals("foreground_service_not_running", result.reason)
    }

    @Test
    fun userIntentWinsOverTransientConditions() {
        val stopped = healthy.copy(intentStatus = "stopped", effectiveStatus = "stopped", screenInteractive = false)
        assertEquals("monitoring_stopped_by_user", MonitoringCapabilityPolicy.resolve(stopped).reason)
        assertEquals(State.MONITORING_PAUSED, state(healthy.copy(intentStatus = "paused", effectiveStatus = "paused")))
        assertEquals(State.MONITORING_PAUSED, state(healthy.copy(paymentProtectionActive = true)))
        assertEquals(State.MONITORING_ERROR, state(healthy.copy(intentStatus = "starting", effectiveStatus = "error")))
        assertEquals(State.PROCESS_RESTARTING, state(healthy.copy(intentStatus = "starting", effectiveStatus = "starting")))
    }

    @Test
    fun screenOffAndLockAreExplicitStates() {
        assertEquals(State.SCREEN_OFF, state(healthy.copy(screenInteractive = false)))
        assertEquals(State.SCREEN_OFF, state(healthy.copy(screenInteractive = false, keyguardLocked = true)))
        assertEquals(State.SCREEN_LOCKED, state(healthy.copy(keyguardLocked = true)))
        // A stale heartbeat during sleep is reported as SCREEN_OFF, not ACTIVE.
        assertEquals(
            State.SCREEN_OFF,
            state(healthy.copy(screenInteractive = false, foregroundServiceAlive = false)),
        )
    }

    @Test
    fun permissionRevocation() {
        assertEquals(State.ACCESSIBILITY_DISABLED, state(healthy.copy(accessibilityEnabledInSettings = false)))
        assertEquals(
            State.ACCESSIBILITY_DISABLED,
            state(healthy.copy(accessibilityEnabledInSettings = false, accessibilityBound = false)),
        )
        assertEquals(State.PERMISSION_MISSING, state(healthy.copy(notificationsEnabled = false)))
    }

    @Test
    fun batteryRestrictionsAndOcrUnavailableAreCapabilityRestricted() {
        assertEquals(State.CAPABILITY_RESTRICTED, state(healthy.copy(backgroundRestricted = true)))
        assertEquals(State.CAPABILITY_RESTRICTED, state(healthy.copy(batteryOptimizationIgnored = false)))
        assertEquals(State.CAPABILITY_RESTRICTED, state(healthy.copy(ocrSupported = false)))
        assertEquals(State.CAPABILITY_RESTRICTED, state(healthy.copy(enabledPlatformCount = 0)))
        val many = MonitoringCapabilityPolicy.resolve(
            healthy.copy(backgroundRestricted = true, ocrSupported = false, notificationsEnabled = false),
        )
        assertEquals(State.PERMISSION_MISSING, many.state)
        assertEquals(
            listOf("notifications_disabled", "background_restricted", "ocr_unavailable_api_below_30"),
            many.issues,
        )
    }

    @Test
    fun everyStateIsReachable() {
        val reached = listOf(
            healthy,
            healthy.copy(intentStatus = "paused"),
            healthy.copy(accessibilityEnabledInSettings = false),
            healthy.copy(notificationsEnabled = false),
            healthy.copy(intentStatus = "stopped"),
            healthy.copy(accessibilityBound = false),
            healthy.copy(keyguardLocked = true),
            healthy.copy(screenInteractive = false),
            healthy.copy(ocrSupported = false),
            healthy.copy(effectiveStatus = "error"),
        ).map(::state).toSet()
        assertEquals(State.entries.toSet(), reached)
    }

    // ---- all-app foreground transitions / package identification ----

    private val ordinaryApps = listOf(
        "com.motorola.launcher3", "com.google.android.apps.nexuslauncher", "com.sec.android.app.launcher",
        "com.android.chrome", "com.whatsapp", "com.google.android.youtube", "com.instagram.android",
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
        "com.rapidoo.fake", "com.ubercab", "com.ubercab.eats", "com.olacabs.customer",
    )

    @Test
    fun ordinaryForegroundAppsAreNeverRidePlatforms() {
        ordinaryApps.forEach { assertNull(it, RidePlatform.fromPackage(it)) }
    }

    @Test
    fun crossPlatformPackageIdentification() {
        assertEquals(RidePlatform.RAPIDO, RidePlatform.fromPackage("com.rapido.rider"))
        assertEquals(RidePlatform.RAPIDO, RidePlatform.fromPackage(" COM.RAPIDO.CAPTAIN "))
        assertEquals(RidePlatform.UBER, RidePlatform.fromPackage("com.ubercab.driver"))
        assertEquals(RidePlatform.UBER, RidePlatform.fromPackage("com.ubercab.driver.overlay"))
        assertEquals(RidePlatform.OLA, RidePlatform.fromPackage("com.olacabs.oladriver"))
        assertNull(RidePlatform.fromPackage(null))
        assertNull(RidePlatform.fromPackage(""))
    }

    @Test
    fun foregroundTransitionsNeverAttributeOrdinaryAppWindows() {
        // Rapido card over WhatsApp, then the user switches through other apps.
        val registry = WindowPackageRegistry()
        registry.record(7, "com.rapido.rider", now = 1_000L)
        ordinaryApps.forEachIndexed { index, pkg -> registry.record(100 + index, pkg, now = 1_000L) }
        assertEquals("com.rapido.rider", registry.packageFor(7, now = 2_000L))
        ordinaryApps.indices.forEach { assertNull(registry.packageFor(100 + it, now = 2_000L)) }
        // The same window id reused by an ordinary app is forgotten immediately.
        registry.record(7, "com.whatsapp", now = 3_000L)
        assertNull(registry.packageFor(7, now = 3_001L))
    }

    @Test
    fun inaccessibleWindowFallsBackOnlyToVerifiedRidePackage() {
        // Root-less overlay: package comes from the event registry, never from a title.
        assertEquals("com.rapido.rider", WindowPackageRegistry.resolve(null, "com.rapido.rider"))
        assertNull(WindowPackageRegistry.resolve(null, null))
        assertEquals("com.whatsapp", WindowPackageRegistry.resolve(" com.WhatsApp ", "com.rapido.rider"))
        val registry = WindowPackageRegistry(ttlMs = 5_000L)
        registry.record(9, "com.rapido.rider", now = 0L)
        assertNull("stale registry entries expire", registry.packageFor(9, now = 6_000L))
    }

    @Test
    fun systemUiAndKeyboardsAreTransientNotOffers() {
        assertTrue(SecureAppPolicy.isTransient("com.android.systemui"))
        assertTrue(SecureAppPolicy.isTransient("com.google.android.inputmethod.latin"))
        assertFalse(SecureAppPolicy.isTransient("com.rapido.rider"))
    }

    // ---- screen context instrumentation ----

    @Test
    fun screenStatesAreClassifiedAndCountedSeparately() {
        val tracker = ScreenContextTracker()
        assertTrue(tracker.onScreen(interactive = true, locked = false, at = 1L))
        tracker.count(Signal.RIDE_EVENT)
        assertTrue(tracker.onScreen(interactive = false, locked = true, at = 2L))
        tracker.count(Signal.RIDE_EVENT)
        tracker.count(Signal.OCR_CAPTURE_FAILED)
        assertTrue(tracker.onScreen(interactive = true, locked = true, at = 3L))
        tracker.count(Signal.DETECTION_NODE)
        assertFalse("same state is not a transition", tracker.onScreen(true, true, 4L))
        assertEquals(1L, tracker.countOf(Screen.ON, Signal.RIDE_EVENT))
        assertEquals(1L, tracker.countOf(Screen.OFF, Signal.RIDE_EVENT))
        assertEquals(1L, tracker.countOf(Screen.OFF, Signal.OCR_CAPTURE_FAILED))
        assertEquals(1L, tracker.countOf(Screen.LOCKED, Signal.DETECTION_NODE))
        assertEquals(0L, tracker.countOf(Screen.OFF, Signal.DETECTION_OCR))
        assertEquals(listOf(Screen.ON, Screen.OFF, Screen.LOCKED), tracker.snapshot().transitions.map { it.screen })
    }

    @Test
    fun screenContextSurvivesProcessRecreationAndIsBounded() {
        val before = ScreenContextTracker(maxTransitions = 3)
        repeat(5) { before.onScreen(interactive = it % 2 == 0, locked = false, at = it.toLong()) }
        before.count(Signal.DETECTION_OCR)
        val saved = before.snapshot()
        assertEquals(3, saved.transitions.size)
        val after = ScreenContextTracker(maxTransitions = 3)
        after.restore(saved)
        assertEquals(Screen.ON, after.screen())
        assertFalse(after.onScreen(interactive = true, locked = false, at = 9L))
        assertTrue(after.onScreen(interactive = false, locked = false, at = 10L))
        after.count(Signal.DETECTION_OCR)
        assertEquals(3, after.snapshot().transitions.size)
        assertEquals(10L, after.snapshot().transitions.last().at)
        assertEquals(1L, after.countOf(Screen.ON, Signal.DETECTION_OCR))
        assertEquals(1L, after.countOf(Screen.OFF, Signal.DETECTION_OCR))
    }

    @Test
    fun screenContextHoldsNoTextOrPackages() {
        val tracker = ScreenContextTracker()
        tracker.onScreen(true, false, 1L)
        Signal.entries.forEach { tracker.count(it) }
        tracker.snapshot().counts.keys.forEach { key ->
            assertTrue(key, Regex("^(on|locked|off)\\.[a-z_]+$").matches(key))
        }
    }

    @Test
    fun concurrentCountsAreNotLost() {
        val tracker = ScreenContextTracker()
        tracker.onScreen(true, false, 1L)
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        repeat(8) {
            pool.execute {
                start.await()
                repeat(1_000) { tracker.count(Signal.RIDE_EVENT) }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
        assertEquals(8_000L, tracker.countOf(Screen.ON, Signal.RIDE_EVENT))
    }
}
