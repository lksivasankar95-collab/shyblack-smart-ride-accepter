package com.shyblack.shyblack_smart_ride_accepter.action

import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.platform.PlatformSupportRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Multi-platform engine, Android framework level (2026-12-19). Real
 * PackageManager, permission checks and SharedPreferences.
 *
 * EMULATOR ONLY. `connectedAndroidTest` installs a debug-signed build over the
 * app under test; never run it on the owner's live driving phone (QA-signed
 * release, real rider data). Nothing here dispatches a gesture or opens a
 * ride app.
 */
@RunWith(AndroidJUnit4::class)
class ActionCapabilityInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun caps(a11y: Boolean) = ActionCapabilityProbe.capabilities(context) { a11y }

    @Test fun injectEventsIsNeverGrantedToShyBlack() {
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission("android.permission.INJECT_EVENTS"),
        )
        assertEquals(CapabilityStatus.NOT_AUTHORIZED, caps(true).getValue(ActionProvider.PRIVILEGED_INPUT).status)
    }

    @Test fun shizukuIsNeverSupported() {
        val status = caps(true).getValue(ActionProvider.SHIZUKU).status
        assertNotEquals(CapabilityStatus.SUPPORTED, status)
        val installed = runCatching {
            context.packageManager.getPackageInfo(ShizukuInputExecutor.PACKAGE, 0)
        }.isSuccess
        assertEquals(if (installed) CapabilityStatus.UNSUPPORTED else CapabilityStatus.NOT_INSTALLED, status)
    }

    @Test fun accessibilityFollowsServiceStateOnThisApiLevel() {
        assertTrue(Build.VERSION.SDK_INT >= AccessibilityGestureExecutor.MIN_GESTURE_SDK)
        assertEquals(CapabilityStatus.SUPPORTED, caps(true).getValue(ActionProvider.ACCESSIBILITY).status)
        assertEquals(CapabilityStatus.NOT_AUTHORIZED, caps(false).getValue(ActionProvider.ACCESSIBILITY).status)
    }

    @Test fun automaticSelectionOnRealCapabilitiesIsAccessibilityOnly() {
        val selection = ActionProviderSelector.select(ActionProviderPreference.AUTOMATIC, caps(true), true)
        assertEquals(ActionProvider.ACCESSIBILITY, selection.provider)
        assertEquals(null, ActionProviderSelector.select(ActionProviderPreference.SHIZUKU, caps(true), true).provider)
        assertEquals(
            null,
            ActionProviderSelector.select(ActionProviderPreference.PRIVILEGED_INPUT, caps(true), true).provider,
        )
    }

    @Test fun preferencePersistsInTheRealStore() {
        val store = DetectionStore.get(context)
        val before = store.actionProviderPreference()
        try {
            store.setActionProviderPreference(ActionProviderPreference.MANUAL_ONLY)
            assertEquals(ActionProviderPreference.MANUAL_ONLY, store.actionProviderPreference())
            assertFalse(ActionProviderSelector.permitsAutomaticDecision(store.actionProviderPreference()))
        } finally {
            store.setActionProviderPreference(before)
        }
    }

    @Test fun notVerifiedPlatformsResolveToNoInstalledPackage() {
        PlatformSupportRegistry.entries
            .filter { it.level == PlatformSupportRegistry.SupportLevel.NOT_VERIFIED }
            .forEach { assertTrue(it.key, it.packages.isEmpty()) }
    }
}
