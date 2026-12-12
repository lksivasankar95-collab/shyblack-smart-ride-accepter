package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Hard compliance gate for real ride-platform actions.
 *
 * Build-level switch for real Accept/Match/Confirm taps inside Uber, Rapido
 * or Ola. Every authorization path (AutoAcceptPolicy, PlatformInteractionPolicy,
 * DispatchAuthorizationPolicy, AcceptancePipeline, DetectionStore and the two
 * execute* methods of the accessibility service) ANDs with it.
 *
 * History: enabled 2026-12-11 at the owner's request; DISABLED 2026-12-12 by
 * owner decision (engineering recovery): no ride platform has provided
 * verified authorization for automated acceptance. With this switch false no
 * setting, test mode, intent or stored preference can produce a real tap.
 * Rapido, Uber and Ola are manual-only (detect, filter, highlight; the driver
 * taps). Re-enable only with documented platform authorization. The Dart
 * mirror is `kPlatformAcceptanceAuthorized` in lib/core/compliance.dart.
 */
object ComplianceGate {
    const val PLATFORM_ACCEPTANCE_AUTHORIZED: Boolean = false

    const val BLOCKED_REASON: String = "blocked_by_compliance_gate"

    const val STATUS_LABEL: String =
        "Automatic acceptance is disabled in this build: no ride platform has authorized it. " +
            "Eligible offers are highlighted; you accept them yourself."

    /** A real platform action is allowed only when compliance AND the caller's own gate allow it. */
    fun permits(requested: Boolean, authorized: Boolean = PLATFORM_ACCEPTANCE_AUTHORIZED): Boolean =
        authorized && requested
}
