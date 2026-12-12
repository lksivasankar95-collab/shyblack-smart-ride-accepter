package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowInspectionPolicyTest {
    private val display = WindowRect(0, 0, 1080, 2400)
    private val enabled = setOf(RidePlatform.UBER, RidePlatform.RAPIDO, RidePlatform.OLA)

    private fun inspect(
        packageName: String? = "com.ubercab.driver",
        platform: RidePlatform? = RidePlatform.UBER,
        activePackage: String? = "com.motorola.launcher3",
        eventPackage: String? = "com.motorola.launcher3",
        trigger: String = "periodic",
        enabledPlatforms: Set<RidePlatform> = enabled,
        bounds: WindowRect? = WindowRect(0, 700, 1080, 1500),
        displayBounds: WindowRect? = display,
    ): Boolean = WindowInspectionPolicy.shouldInspect(
        packageName = packageName,
        platform = platform,
        activePackage = activePackage,
        eventPackage = eventPackage,
        trigger = trigger,
        enabledPlatforms = enabledPlatforms,
        bounds = bounds,
        display = displayBounds,
    )

    private fun candidate(
        id: Int,
        packageName: String = "com.ubercab.driver",
        platform: RidePlatform? = RidePlatform.UBER,
        bounds: WindowRect? = WindowRect(0, 700, 1080, 1500),
        root: Boolean = true,
        self: Boolean = false,
    ): WindowCandidate = WindowCandidate(
        windowId = id,
        windowType = 1,
        packageName = packageName,
        platform = platform,
        bounds = bounds,
        rootAvailable = root,
        textLength = 0,
        isSelf = self,
    )

    @Test
    fun uberForegroundRootIsEligible() {
        assertTrue(
            inspect(
                activePackage = "com.ubercab.driver",
                eventPackage = "com.ubercab.driver",
                trigger = "event",
                bounds = null,
            ),
        )
    }

    @Test
    fun launcherForegroundWithVisibleUberWindowIsEligible() {
        assertTrue(inspect())
    }

    @Test
    fun launcherForegroundWithNullActiveRootIsStillEligible() {
        assertTrue(inspect(activePackage = null, eventPackage = null))
    }

    @Test
    fun eventWithoutPackageOrUsableRootIsRejected() {
        assertFalse(inspect(packageName = null, platform = null, bounds = null))
    }

    @Test
    fun uberOfferThroughNonActiveWindowIsEligible() {
        assertTrue(
            inspect(
                activePackage = "com.whatsapp",
                eventPackage = "com.whatsapp",
                trigger = "event",
            ),
        )
    }

    @Test
    fun temporaryWindowDisappearanceIsRejected() {
        assertFalse(inspect(bounds = null))
    }

    @Test
    fun launcherPackageIsNeverTreatedAsUber() {
        assertFalse(inspect(packageName = "com.motorola.launcher3", platform = null))
        assertNull(RidePlatform.fromPackage("com.motorola.launcher3"))
    }

    @Test
    fun systemUiPackageIsNeverTreatedAsUber() {
        assertFalse(inspect(packageName = "com.android.systemui", platform = null))
        assertNull(RidePlatform.fromPackage("com.android.systemui"))
    }

    @Test
    fun uberDriverPackageRemainsAttributedToUber() {
        assertTrue(inspect())
        assertEquals(RidePlatform.UBER, RidePlatform.fromPackage("com.ubercab.driver"))
    }

    @Test
    fun uberRiderPackageIsRejected() {
        assertFalse(inspect(packageName = "com.ubercab", platform = null))
        assertNull(RidePlatform.fromPackage("com.ubercab"))
    }

    @Test
    fun unknownPackageIsRejected() {
        assertFalse(inspect(packageName = "com.example.chat", platform = null))
        assertNull(RidePlatform.fromPackage("com.example.chat"))
    }

    @Test
    fun tinyBubbleWindowIsRejected() {
        assertFalse(inspect(bounds = WindowRect(0, 115, 131, 246)))
    }

    @Test
    fun offScreenWindowIsRejected() {
        assertFalse(inspect(bounds = WindowRect(0, -2000, 1080, -500)))
    }

    @Test
    fun disabledPlatformIsRejected() {
        assertFalse(inspect(enabledPlatforms = setOf(RidePlatform.RAPIDO)))
    }

    @Test
    fun rapidAppSwitchingKeepsUberEligible() {
        val foregroundApps = listOf(
            "com.motorola.launcher3",
            "com.whatsapp",
            "com.android.chrome",
            "com.google.android.youtube",
            "com.google.android.dialer",
            "com.example.unknown",
            "com.android.systemui",
        )
        for (foreground in foregroundApps) {
            assertTrue(
                "Uber window must stay eligible over $foreground",
                inspect(
                    activePackage = foreground,
                    eventPackage = foreground,
                    trigger = "event",
                ),
            )
        }
    }

    @Test
    fun ocrCandidatesKeepOnlyEnabledRideWindows() {
        val filtered = WindowInspectionPolicy.ocrCandidates(
            listOf(
                candidate(1),
                candidate(2, packageName = "com.motorola.launcher3", platform = null),
                candidate(3, packageName = "com.android.systemui", platform = null),
                candidate(
                    4,
                    packageName = "com.shyblack.shyblack_smart_ride_accepter",
                    platform = null,
                    self = true,
                ),
                candidate(5, packageName = "com.rapido.captain", platform = RidePlatform.RAPIDO),
            ),
            enabled,
        )

        assertEquals(listOf(1, 5), filtered.map { it.windowId })
    }

    @Test
    fun ocrCandidatesRejectRiderPackageEvenIfMislabeled() {
        val filtered = WindowInspectionPolicy.ocrCandidates(
            listOf(candidate(1, packageName = "com.ubercab", platform = RidePlatform.UBER)),
            enabled,
        )

        assertTrue(filtered.isEmpty())
    }

    @Test
    fun ocrCandidatesRejectDisabledPlatform() {
        val filtered = WindowInspectionPolicy.ocrCandidates(
            listOf(candidate(1)),
            setOf(RidePlatform.RAPIDO),
        )

        assertTrue(filtered.isEmpty())
    }

    @Test
    fun ocrCandidatesIncludeNullRootOverlay() {
        val filtered = WindowInspectionPolicy.ocrCandidates(
            listOf(candidate(1, root = false)),
            enabled,
        )

        assertEquals(1, filtered.size)
        assertFalse(filtered.single().rootAvailable)
    }

    @Test
    fun selectorPicksBackgroundUberOverlay() {
        val plan = OcrTargetSelector.select(
            WindowInspectionPolicy.ocrCandidates(
                listOf(
                    candidate(1, root = false, bounds = WindowRect(0, 700, 1080, 1500)),
                    candidate(
                        2,
                        packageName = "com.motorola.launcher3",
                        platform = null,
                        bounds = WindowRect(0, 0, 1080, 2400),
                    ),
                ),
                enabled,
            ),
            display,
        )

        assertNotNull(plan)
        assertEquals(1, plan?.candidateWindowId)
        assertEquals("com.ubercab.driver", plan?.packageName)
        assertEquals(RidePlatform.UBER, plan?.platform)
    }

    @Test
    fun nullBoundsNonActiveWindowIsRejected() {
        assertFalse(
            inspect(
                activePackage = "com.whatsapp",
                eventPackage = "com.whatsapp",
                trigger = "periodic",
                bounds = null,
            ),
        )
    }

    // ---- Engineering recovery 2026-12-12: precise skip reasons ----

    private fun verdict(
        packageName: String? = "com.rapido.rider",
        platform: RidePlatform? = RidePlatform.RAPIDO,
        bounds: WindowRect? = WindowRect(0, 700, 1080, 1500),
        trigger: String = "periodic",
        activePackage: String? = "com.android.chrome",
        enabledPlatforms: Set<RidePlatform> = enabled,
    ) = WindowInspectionPolicy.decide(
        packageName = packageName,
        platform = platform,
        activePackage = activePackage,
        eventPackage = "com.android.chrome",
        trigger = trigger,
        enabledPlatforms = enabledPlatforms,
        bounds = bounds,
        display = display,
    )

    @Test
    fun floatingBubblesFromDeviceLogsAreSmallRideWindowsNotVisibilityFailures() {
        // REAL DEVICE geometry, 3,600+ log lines per session previously labelled
        // "not-visible-ride-window": Uber 131x131, Rapido 210x210, no text.
        assertEquals(
            WindowInspectionPolicy.Verdict.TOO_SMALL,
            verdict("com.ubercab.driver", RidePlatform.UBER, WindowRect(949, 365, 1080, 496)),
        )
        assertEquals(WindowInspectionPolicy.Verdict.TOO_SMALL, verdict(bounds = WindowRect(833, 115, 1043, 325)))
        assertEquals("small-ride-window", WindowInspectionPolicy.Verdict.TOO_SMALL.wire)
    }

    @Test
    fun everyRejectionHasItsOwnReason() {
        assertEquals(WindowInspectionPolicy.Verdict.NO_PACKAGE, verdict(packageName = null))
        assertEquals(WindowInspectionPolicy.Verdict.NOT_RIDE_PLATFORM, verdict("com.android.chrome", null))
        assertEquals(
            WindowInspectionPolicy.Verdict.PLATFORM_DISABLED,
            verdict(enabledPlatforms = setOf(RidePlatform.UBER)),
        )
        assertEquals(
            WindowInspectionPolicy.Verdict.PACKAGE_MISMATCH,
            verdict("com.android.chrome", RidePlatform.RAPIDO),
        )
        assertEquals(WindowInspectionPolicy.Verdict.NO_BOUNDS, verdict(bounds = null))
        assertEquals(WindowInspectionPolicy.Verdict.OFF_SCREEN, verdict(bounds = WindowRect(0, 2500, 1080, 3300)))
        val reasons = WindowInspectionPolicy.Verdict.values().filter { !it.inspect }.map { it.wire }
        assertEquals(reasons.size, reasons.toSet().size)
        assertFalse(reasons.contains("not-visible-ride-window"))
    }

    @Test
    fun acceptedWindowsSayWhy() {
        assertEquals(WindowInspectionPolicy.Verdict.VISIBLE_OVERLAY, verdict())
        assertEquals(
            WindowInspectionPolicy.Verdict.ACTIVE_WINDOW,
            verdict(bounds = null, activePackage = "com.rapido.rider"),
        )
    }

    @Test
    fun rootBoundsFixLetsAFullScreenActiveRaceWindowThrough() {
        // Before: active root missing from getWindows() had bounds=null and was
        // dropped on a periodic tick (device: Rapido, 512 chars). After: the
        // root's own bounds (full screen) are used.
        assertEquals(WindowInspectionPolicy.Verdict.NO_BOUNDS, verdict(bounds = null))
        assertEquals(
            WindowInspectionPolicy.Verdict.VISIBLE_OVERLAY,
            verdict(bounds = WindowRect(0, 0, 1080, 2400)),
        )
    }

    @Test
    fun shouldInspectAgreesWithDecide() {
        for (bounds in listOf(null, WindowRect(0, 0, 131, 131), WindowRect(0, 700, 1080, 1500))) {
            for (pkg in listOf(null, "com.rapido.rider", "com.android.chrome")) {
                assertEquals(
                    verdict(packageName = pkg, bounds = bounds).inspect,
                    inspect(
                        packageName = pkg,
                        platform = RidePlatform.RAPIDO,
                        activePackage = "com.android.chrome",
                        eventPackage = "com.android.chrome",
                        bounds = bounds,
                    ),
                )
            }
        }
    }
}
