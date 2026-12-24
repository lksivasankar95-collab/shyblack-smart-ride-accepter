package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner request 2026-12-24: accessibility only for the supported ride apps (UNIT). */
class AccessibilityScopePolicyTest {
    private fun configXml(): String {
        val candidates = listOf(
            File("src/main/res/xml/accessibility_service_config.xml"),
            File("app/src/main/res/xml/accessibility_service_config.xml"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test fun `static config lists exactly the supported ride packages`() {
        val match = Regex("android:packageNames=\"([^\"]*)\"").find(configXml())
        val declared = match!!.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(AccessibilityScopePolicy.packageNames(), declared.sorted())
    }

    @Test fun `payment and other apps are outside the scope`() {
        listOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "com.whatsapp",
            "com.shyblack.shyblack_smart_ride_accepter",
            null,
        ).forEach { assertFalse(it.toString(), AccessibilityScopePolicy.inScope(it)) }
    }

    @Test fun `the main ride apps are inside the scope`() {
        listOf("com.ubercab.driver", "com.rapido.rider", "com.rapido.captain", "com.olacabs.oladriver")
            .forEach { assertTrue(it, AccessibilityScopePolicy.inScope(it)) }
    }
}
