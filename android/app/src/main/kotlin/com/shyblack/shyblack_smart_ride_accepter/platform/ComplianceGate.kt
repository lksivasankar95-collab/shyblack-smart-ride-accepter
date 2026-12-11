package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Hard compliance gate for real ride-platform actions.
 *
 * Build-level switch for real Accept/Match/Confirm taps inside Uber, Rapido
 * or Ola. Every authorization path (AutoAcceptPolicy,
 * DispatchAuthorizationPolicy, DetectionStore) ANDs with it.
 *
 * 2026-12-11: enabled at the explicit request of the driver/owner, who
 * authorized automatic acceptance of genuine eligible offers on their own
 * accounts (reports/AUTO_ACCEPT_MISSION/). The owner accepted the ride-platform
 * terms risk. Enabling this switch alone does NOT tap anything: production
 * auto accept still defaults to OFF, is enabled only through the confirmed
 * Settings dialog, is forced OFF after reboot/update, and every dispatch is
 * re-validated by DispatchAuthorizationPolicy. Set to false to hard-disable.
 */
object ComplianceGate {
    const val PLATFORM_ACCEPTANCE_AUTHORIZED: Boolean = true

    const val BLOCKED_REASON: String = "blocked_by_compliance_gate"

    const val STATUS_LABEL: String =
        "Automatic acceptance is available; it runs only when enabled in Settings."

    /** A real platform action is allowed only when compliance AND the caller's own gate allow it. */
    fun permits(requested: Boolean, authorized: Boolean = PLATFORM_ACCEPTANCE_AUTHORIZED): Boolean =
        authorized && requested
}
