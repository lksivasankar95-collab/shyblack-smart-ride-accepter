package com.shyblack.shyblack_smart_ride_accepter.shizuku

import com.shyblack.shyblack_smart_ride_accepter.action.ActionProvider
import com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference
import com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderSelector
import com.shyblack.shyblack_smart_ride_accepter.action.ActionRequest
import com.shyblack.shyblack_smart_ride_accepter.action.CapabilityStatus
import com.shyblack.shyblack_smart_ride_accepter.action.ShizukuInputExecutor
import com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.Compatibility
import com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.Facts
import com.shyblack.shyblack_smart_ride_accepter.shizuku.ShizukuStatusPolicy.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** UNIT: Shizuku connection states, Android 17 compatibility label, and the "never input" rule. */
class ShizukuStatusPolicyTest {
    private fun eval(f: Facts) = ShizukuStatusPolicy.evaluate(f)

    @Test fun notInstalledWhenNoManagerAndNoBinder() {
        assertEquals(State.NOT_INSTALLED, eval(Facts(37, managerInstalled = false, binderAlive = false)).state)
    }

    @Test fun binderWithoutManagerPackageStillCountsAsRunning() {
        // A fork with another package id can still deliver the binder.
        val s = eval(Facts(37, managerInstalled = false, binderAlive = true, serverVersion = 13))
        assertEquals(State.PERMISSION_REQUIRED, s.state)
    }

    @Test fun installedButServerStoppedIsNotRunning() {
        assertEquals(State.NOT_RUNNING, eval(Facts(36, managerInstalled = true, binderAlive = false)).state)
    }

    @Test fun preV11ServerUnsupported() {
        assertEquals(State.UNSUPPORTED_PRE_V11, eval(Facts(30, true, true, preV11 = true)).state)
    }

    @Test fun permissionRequiredOffersTheButton() {
        val s = eval(Facts(34, true, true, serverVersion = 13, serverUid = 2000))
        assertEquals(State.PERMISSION_REQUIRED, s.state)
        assertTrue(s.canRequestPermission)
    }

    @Test fun permanentlyDeniedHidesTheButton() {
        val s = eval(Facts(34, true, true, permanentlyDenied = true))
        assertEquals(State.PERMISSION_DENIED, s.state)
        assertFalse(s.canRequestPermission)
    }

    @Test fun grantedIsConnected() {
        val s = eval(Facts(34, true, true, serverVersion = 13, serverUid = 2000, permissionGranted = true))
        assertEquals(State.CONNECTED, s.state)
        assertFalse(s.canRequestPermission)
        assertEquals("adb", s.toWire()["serverMode"])
    }

    @Test fun queryErrorIsReportedNotHidden() {
        val s = eval(Facts(37, true, true, error = "SecurityException"))
        assertEquals(State.ERROR, s.state)
        assertEquals("SecurityException", s.toWire()["error"])
    }

    @Test fun android17IsNotVerifiedAndAndroid16Documented() {
        assertEquals(Compatibility.NOT_VERIFIED, ShizukuStatusPolicy.compatibility(37))
        assertEquals(Compatibility.DOCUMENTED, ShizukuStatusPolicy.compatibility(36))
    }

    @Test fun permissionResultOnlyForOwnRequestCode() {
        val base = Facts(34, true, true)
        assertTrue(ShizukuStatusPolicy.afterPermissionResult(base, ShizukuStatusPolicy.PERMISSION_REQUEST_CODE, true).permissionGranted)
        assertFalse(ShizukuStatusPolicy.afterPermissionResult(base, 1, true).permissionGranted)
    }

    @Test fun wireAlwaysSaysInputUnsupported() {
        val wire = eval(Facts(34, true, true, permissionGranted = true)).toWire()
        assertEquals(false, wire["inputSupported"])
        assertEquals(ShizukuStatusPolicy.INPUT_PROHIBITED_REASON, wire["inputReason"])
    }

    // ---- provider: a connected Shizuku is never an action provider ----

    private val request = ActionRequest("k", "uber", 10, 10, 100, 100, Long.MAX_VALUE)

    @Test fun connectedShizukuProviderStaysUnsupportedAndNeverSelected() {
        val connected = eval(Facts(34, true, true, serverVersion = 13, serverUid = 0, permissionGranted = true))
        val ex = ShizukuInputExecutor(connected)
        val cap = ex.capability()
        assertEquals(CapabilityStatus.UNSUPPORTED, cap.status)
        assertEquals("CONNECTED", cap.details["connection"])
        assertEquals("root", cap.details["serverMode"])
        assertFalse(ex.execute(request, 0L).dispatched)
        val sel = ActionProviderSelector.select(
            ActionProviderPreference.SHIZUKU,
            mapOf(ActionProvider.SHIZUKU to cap),
            platformAutomationAllowed = true,
        )
        assertNull(sel.provider)
        val auto = ActionProviderSelector.select(
            ActionProviderPreference.AUTOMATIC,
            mapOf(ActionProvider.SHIZUKU to cap),
            platformAutomationAllowed = true,
        )
        assertNull(auto.provider)
    }

    @Test fun notInstalledProviderReportsNotInstalled() {
        assertEquals(CapabilityStatus.NOT_INSTALLED, ShizukuInputExecutor(null).capability().status)
    }
}

/** UNIT (source scan): the Shizuku package must never gain an input or shell route. */
class ShizukuSafetyTest {
    private fun sources(): List<File> {
        val roots = listOf(
            File("src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/shizuku"),
            File("app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/shizuku"),
        )
        val dir = roots.firstOrNull { it.isDirectory } ?: error("shizuku source dir not found")
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private val forbidden = listOf(
        "newProcess",
        "ShizukuBinderWrapper",
        "SystemServiceHelper",
        "bindUserService",
        "UserServiceArgs",
        "IInputManager",
        "injectInputEvent",
        "\"input ",
        "Runtime.getRuntime",
        "ProcessBuilder",
        "app_process",
        "putSecureSetting",
        "Settings.Secure.put",
        "Settings.Global.put",
        "grantRuntimePermission",
    )

    @Test fun noForbiddenApiInShizukuPackage() {
        val files = sources()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            // Comments may name the forbidden APIs to say they are not used.
            val code = file.readLines().filterNot {
                val t = it.trim()
                t.startsWith("*") || t.startsWith("//") || t.startsWith("/*")
            }.joinToString("\n")
            for (word in forbidden) {
                assertFalse("${file.name} uses $word", code.contains(word))
            }
        }
    }

    @Test fun actionPackageHasNoInjectionEither() {
        val dir = listOf(
            File("src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/action"),
            File("app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/action"),
        ).first { it.isDirectory }
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val code = file.readLines().filterNot {
                val t = it.trim()
                t.startsWith("*") || t.startsWith("//") || t.startsWith("/*")
            }.joinToString("\n")
            listOf("injectInputEvent", "IInputManager", "\"input ", "Runtime.getRuntime", "ProcessBuilder")
                .forEach { assertFalse("${file.name} uses $it", code.contains(it)) }
        }
    }
}
