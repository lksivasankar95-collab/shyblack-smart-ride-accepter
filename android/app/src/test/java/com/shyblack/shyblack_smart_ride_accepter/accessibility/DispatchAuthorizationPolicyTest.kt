package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatchAuthorizationPolicyTest {
    private fun authorized(
        monitoringActive: Boolean = true,
        secureAppActive: Boolean = false,
        upiProtectionActive: Boolean = false,
        testMode: Boolean = false,
        testRealActionsAllowed: Boolean = false,
        productionEnabled: Boolean = true,
        // The mode logic below is verified with a hypothetical authorized
        // build; the shipped value is covered by the compliance tests.
        complianceAuthorized: Boolean = true,
        entitlementValid: Boolean = true,
    ): Boolean = DispatchAuthorizationPolicy.isAuthorized(
        monitoringActive = monitoringActive,
        secureAppActive = secureAppActive,
        upiProtectionActive = upiProtectionActive,
        testMode = testMode,
        testRealActionsAllowed = testRealActionsAllowed,
        productionEnabled = productionEnabled,
        entitlementValid = entitlementValid,
        complianceAuthorized = complianceAuthorized,
    )

    @Test
    fun `shipped build authorizes dispatch only with the production flag`() {
        // Owner decisions: gate OFF 2026-12-12, back ON 2026-12-13.
        assertTrue(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        assertTrue(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true,
                secureAppActive = false,
                upiProtectionActive = false,
                testMode = false,
                testRealActionsAllowed = false,
                productionEnabled = true,
                entitlementValid = true,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true,
                secureAppActive = false,
                upiProtectionActive = false,
                testMode = false,
                testRealActionsAllowed = true,
                productionEnabled = false,
                entitlementValid = true,
            ),
        )
        assertFalse(authorized(complianceAuthorized = false))
    }

    @Test
    fun `production dispatch requires monitoring and the production flag`() {
        assertTrue(authorized())
        assertFalse(authorized(monitoringActive = false))
        assertFalse(authorized(productionEnabled = false))
    }

    @Test
    fun `secure app or upi protection always blocks dispatch`() {
        assertFalse(authorized(secureAppActive = true))
        assertFalse(authorized(upiProtectionActive = true))
    }

    @Test
    fun `test mode never inherits production authorization`() {
        assertFalse(
            authorized(
                testMode = true,
                testRealActionsAllowed = false,
                productionEnabled = true,
            ),
        )
        assertTrue(
            authorized(
                testMode = true,
                testRealActionsAllowed = true,
                productionEnabled = false,
            ),
        )
    }

    @Test
    fun `action node package must map to the detected platform`() {
        assertTrue(
            DispatchAuthorizationPolicy.nodeMatchesPlatform(
                "com.ubercab.driver",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.nodeMatchesPlatform(
                "com.ubercab",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.nodeMatchesPlatform(
                "com.rapido.rider",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.nodeMatchesPlatform(
                null,
                RidePlatform.UBER,
            ),
        )
    }

    @Test
    fun `another ride platform in the foreground is a conflict`() {
        assertTrue(
            DispatchAuthorizationPolicy.foregroundConflicts(
                "com.rapido.rider",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.foregroundConflicts(
                "com.ubercab.driver",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.foregroundConflicts(
                "com.motorola.launcher3",
                RidePlatform.UBER,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.foregroundConflicts(null, RidePlatform.UBER),
        )
    }

    @Test
    fun `gesture target must still be inside a visible platform window`() {
        val uberWindow = DispatchWindow(
            windowId = 7,
            packageName = "com.ubercab.driver",
            left = 0,
            top = 900,
            right = 1080,
            bottom = 2400,
        )
        assertTrue(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = listOf(uberWindow),
                platform = RidePlatform.UBER,
                targetWindowId = 7,
                x = 540,
                y = 2000,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = listOf(uberWindow),
                platform = RidePlatform.UBER,
                targetWindowId = 7,
                x = 540,
                y = 100,
            ),
        )
    }

    @Test
    fun `gesture target is rejected when only another platform is visible`() {
        val rapidoWindow = DispatchWindow(
            windowId = 9,
            packageName = "com.rapido.rider",
            left = 0,
            top = 900,
            right = 1080,
            bottom = 2400,
        )
        assertFalse(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = listOf(rapidoWindow),
                platform = RidePlatform.UBER,
                targetWindowId = 9,
                x = 540,
                y = 2000,
            ),
        )
        assertFalse(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = emptyList(),
                platform = RidePlatform.UBER,
                targetWindowId = 9,
                x = 540,
                y = 2000,
            ),
        )
    }

    @Test
    fun `topmost unrelated window covering the tap point blocks dispatch`() {
        val uberWindow = DispatchWindow(
            windowId = 7,
            packageName = "com.ubercab.driver",
            left = 0,
            top = 900,
            right = 1080,
            bottom = 2400,
            layer = 1,
        )
        val systemDialog = DispatchWindow(
            windowId = 8,
            packageName = "com.android.systemui",
            left = 0,
            top = 0,
            right = 1080,
            bottom = 2400,
            layer = 5,
        )
        assertFalse(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = listOf(uberWindow, systemDialog),
                platform = RidePlatform.UBER,
                targetWindowId = 7,
                x = 540,
                y = 2000,
            ),
        )
    }

    @Test
    fun `replaced window id still passes when the same platform covers the point`() {
        val uberWindow = DispatchWindow(
            windowId = 12,
            packageName = "com.ubercab.driver",
            left = 0,
            top = 900,
            right = 1080,
            bottom = 2400,
        )
        assertTrue(
            DispatchAuthorizationPolicy.gestureWindowStillPresent(
                windows = listOf(uberWindow),
                platform = RidePlatform.UBER,
                targetWindowId = 7,
                x = 540,
                y = 2000,
            ),
        )
    }
}
