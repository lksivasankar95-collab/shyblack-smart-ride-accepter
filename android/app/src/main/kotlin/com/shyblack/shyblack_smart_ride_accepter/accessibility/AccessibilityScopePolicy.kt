package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Owner request 2026-12-24: ShyBlack's accessibility service listens only to
 * the ride-platform driver apps it supports, never to any other app (payment,
 * banking, chat, launcher...). The same list is declared statically in
 * res/xml/accessibility_service_config.xml (android:packageNames) and applied
 * again at runtime in applyServiceInfo(); AccessibilityScopePolicyTest keeps
 * the two in step.
 *
 * Android filters the delivered *events* by this list. Payment-app protection
 * therefore no longer relies on events from the payment app: the periodic
 * tick checks the foreground window instead (see secureTick in the service).
 */
object AccessibilityScopePolicy {
    /** Every supported driver-app package, sorted (stable order for the config). */
    fun packageNames(): List<String> = RidePlatform.allPackages.sorted()

    /** True when [packageName] is inside the service's scope. */
    fun inScope(packageName: String?): Boolean =
        packageName != null && packageName in RidePlatform.allPackages
}
