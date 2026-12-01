package com.shyblack.shyblack_smart_ride_accepter.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureAppPolicyTest {
    @Test
    fun `known payment apps are protected by default`() {
        assertTrue(
            SecureAppPolicy.isProtected(
                "com.google.android.apps.nbu.paisa.user",
                SecureAppPolicy.defaultPackages,
            ),
        )
        assertTrue(
            SecureAppPolicy.isProtected(
                "com.phonepe.app",
                SecureAppPolicy.defaultPackages,
            ),
        )
        assertTrue(
            SecureAppPolicy.isProtected(
                "net.one97.paytm",
                SecureAppPolicy.defaultPackages,
            ),
        )
    }

    @Test
    fun `custom bank packages cover sub packages`() {
        val packages = SecureAppPolicy.sanitize(
            listOf(
                "com.hdfcbank.android.now",
                "com.sbi.lotusintouch",
                "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge",
            ),
        )

        assertTrue(
            SecureAppPolicy.isProtected(
                "com.hdfcbank.android.now",
                packages,
            ),
        )
        assertTrue(
            SecureAppPolicy.isProtected(
                "com.hdfcbank.android.now.biometric",
                packages,
            ),
        )
        assertFalse(
            SecureAppPolicy.isProtected("com.example.ride", packages),
        )
    }

    @Test
    fun `invalid package names are discarded`() {
        assertNull(SecureAppPolicy.normalize("not a package"))
        assertNull(SecureAppPolicy.normalize(""))
        assertNull(SecureAppPolicy.normalize("com..broken"))
        assertEquals(
            setOf("com.example.bank", "net.one97.paytm"),
            SecureAppPolicy.sanitize(
                listOf(
                    "com.example.bank",
                    " net.one97.paytm ",
                    "invalid value",
                ),
            ),
        )
    }

    @Test
    fun `system overlays are transient`() {
        assertTrue(SecureAppPolicy.isTransient("com.android.systemui"))
        assertTrue(
            SecureAppPolicy.isTransient("com.google.android.inputmethod.latin"),
        )
        assertTrue(
            SecureAppPolicy.isTransient("com.android.permissioncontroller"),
        )
        assertFalse(SecureAppPolicy.isTransient("com.google.android.apps.nbu.paisa.user"))
        assertFalse(SecureAppPolicy.isTransient("com.rapido.passenger"))
    }

    @Test
    fun `filter includes ride apps and protected apps only when enabled`() {
        val protectedPackages = setOf("com.example.bank")

        val enabled = SecureAppPolicy.packagesForFilter(
            protectedPackages = protectedPackages,
            protectionEnabled = true,
        )
        assertTrue(enabled.containsAll(RidePlatform.allPackages))
        assertTrue(enabled.contains("com.example.bank"))

        val disabled = SecureAppPolicy.packagesForFilter(
            protectedPackages = protectedPackages,
            protectionEnabled = false,
        )
        assertTrue(disabled.containsAll(RidePlatform.allPackages))
        assertFalse(disabled.contains("com.example.bank"))
    }
}
