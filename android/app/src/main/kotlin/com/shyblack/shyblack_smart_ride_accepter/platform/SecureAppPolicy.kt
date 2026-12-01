package com.shyblack.shyblack_smart_ride_accepter.platform

object SecureAppPolicy {
    val defaultPackages: Set<String> = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
    )

    private val transientPackages = setOf(
        "android",
        "com.android.systemui",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
    )

    private val transientPrefixes = listOf(
        "com.google.android.inputmethod.",
        "com.android.inputmethod.",
        "com.google.android.permissioncontroller.",
        "com.android.permissioncontroller.",
    )

    private val packagePattern = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    fun normalize(packageName: String?): String? {
        val value = packageName?.trim()?.lowercase().orEmpty()
        if (value.isEmpty() || !packagePattern.matches(value)) return null
        return value
    }

    fun sanitize(packageNames: Iterable<String>): Set<String> {
        return packageNames
            .mapNotNull { normalize(it) }
            .toSet()
    }

    fun isProtected(packageName: String?, protectedPackages: Set<String>): Boolean {
        val normalized = normalize(packageName) ?: return false
        if (normalized in protectedPackages) return true
        return protectedPackages.any { known ->
            normalized.startsWith("$known.")
        }
    }

    fun isTransient(packageName: String?): Boolean {
        val normalized = normalize(packageName) ?: return false
        if (normalized in transientPackages) return true
        return transientPrefixes.any { prefix -> normalized.startsWith(prefix) }
    }

    fun packagesForFilter(
        protectedPackages: Set<String>,
        protectionEnabled: Boolean,
    ): Set<String> {
        val packages = RidePlatform.allPackages.toMutableSet()
        if (protectionEnabled) {
            packages.addAll(protectedPackages)
        }
        return packages
    }
}
