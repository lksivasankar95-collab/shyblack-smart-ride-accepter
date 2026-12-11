# Auto-Accept Execution Report

**Result: BLOCKED (by design).** No real acceptance was attempted, dispatched or verified. This is correct behavior for this build.

## Why real acceptance cannot execute in this build (code + device evidence)
1. **Compile-time compliance gate.** `platform/ComplianceGate.kt`: `PLATFORM_ACCEPTANCE_AUTHORIZED = false`.
   `AutoAcceptPolicy`, `DispatchAuthorizationPolicy`, `AcceptanceLifecycle` and `DetectionStore` all AND with it.
   Both dispatch paths in `ShyBlackAccessibilityService` (`executeAcceptAction`, `executeAcceptGesture`) return
   `blocked_by_compliance_gate` when it is false. Mirrored in Dart (`lib/core/compliance.dart`, `kPlatformAcceptanceAuthorized = false`).
2. **No gesture capability.** `res/xml/accessibility_service_config.xml` declares `canRetrieveWindowContent` and
   `canTakeScreenshot` only. On the device, `dumpsys accessibility` reports `capabilities=129` (no `CAPABILITY_CAN_PERFORM_GESTURES`=32),
   so the OCR-gesture tap path cannot fire.
3. **Production auto-accept OFF.** On-device Diagnostics: Test mode OFF · Production auto accept OFF · Real platform
   actions **BLOCKED** · Last dispatch result `not_reached` · Safety gate result `not_reached` · Auto Accept outcome
   `PRODUCTION_OFF` (`08_diagnostics_1.png`). Settings: "Automatic acceptance — Disabled in this build. ShyBlack never taps
   Accept, Match or Confirm." (`05_settings_autoaccept.png`).

## Decision record
The user was asked whether to re-enable the compliance gate and gesture capability for one authorized live acceptance.
The user's answer (2026-12-11): **"Keep the gate on."** No safety gate was changed or bypassed.

## Pipeline trace for the one genuine offer (Rapido ₹152, 06:08:29)
| Stage | Result | Evidence |
|---|---|---|
| OFFER DETECTED | ✅ accessibility event from `com.rapido.rider` while home screen foreground | Diagnostics, watcher |
| DATA EXTRACTION | ✅ ₹152, "Single currency amount found", 70% | Diagnostics |
| FARE VALIDATION | ✅ meets ₹50 minimum | Diagnostics |
| PICKUP DISTANCE VALIDATION | ⚠ not observable in release evidence (value not displayed). By code, a missing pickup still yields an alert but blocks auto-accept (`AutoAcceptPolicy`: `pickupDistanceAvailable && pickupWithinLimit`). | code |
| ELIGIBILITY | ✅ ELIGIBLE | History |
| AUTO-ACCEPT DECISION | ⛔ PRODUCTION_OFF | Diagnostics |
| DISPATCH | ⛔ not_reached | Diagnostics |
| PLATFORM RESPONSE | — not applicable | — |
| ACCEPTANCE CONFIRMATION | — `not_attempted`; History "Acceptance result: Not attempted" | History detail |
| Alert to driver | ✅ "₹152 offer • Rapido … accept manually" | dumpsys notification |

## Counts (REAL DEVICE)
| Metric | Value |
|---|---|
| Dispatch attempts | 0 |
| Accessibility clicks on ride apps | 0 |
| Failed dispatches | 0 |
| Confirmed platform acceptances | 0 |
| Accepted offers persisted | 0 |

## What a future authorized test would need (not done)
Documented ride-platform authorization per `reports/PRODUCTION_REMEDIATION/COMPLIANCE_AND_SAFETY_REPORT.md`, a code change
to `ComplianceGate`, restoration of `canPerformGestures` if the OCR path is required, a new release, and per-booking driver authorization.
