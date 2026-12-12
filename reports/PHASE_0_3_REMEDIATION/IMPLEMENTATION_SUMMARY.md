# Phases 0–3 remediation: implementation summary

Date: 2026-12-12. Branch: `platform-aware-fixes-1.0.14` (uncommitted). Evidence level for everything below: **UNIT** unless stated. No device was attached, so no app run, no real taps and no platform actions.

| Phase | Result |
|---|---|
| 0 Second-device evidence | **BLOCKED**: device unavailable; procedure in DEVICE_EVIDENCE_TEMPLATE.md |
| 1 Truthful outcome UI | **PASS (UNIT)**: not yet seen on a device |
| 2 Reason propagation | **PASS (UNIT)** |
| 3 Privacy-safe diagnostics export | **PASS (UNIT)**: native report not yet run on a device |

## Restrictions check

| Restriction | Held? | How |
|---|---|---|
| No new auto-accept behaviour; no change to tap frequency or coordinates | Yes | svc diff adds only arguments to `updatePendingAcceptanceState` and fields to `DetectionRecord` (reviewed line by line). No `if`, dispatch or gesture code changed |
| No change to eligibility, thresholds, gates, duplicate prevention or permissions | Yes | `DecisionReason.code` reads the existing decision; no policy file edited; manifest untouched |
| Never claim success from a dispatched tap | Yes | `tapSent` outcomes are never ACCEPTED_CONFIRMED (tested at all clock times) |
| Uber not auto-supported; Ola not claimed | Yes | `PlatformReadiness`: uber = manual_only, ola = unverified_no_device_evidence (tested) |
| Safeguards kept | Yes | All 339 previous Kotlin and 134 previous Flutter tests still pass, unchanged |
| Migration documented | Yes | Schema v6 is additive nullable columns only; see DATA_FLOW_AUDIT.md §4 |

## Files changed, and why

### Kotlin (production)

| File | Why |
|---|---|
| `android/.../accessibility/OutcomeReporting.kt` (new) | Reporting vocabulary: `OutcomeStage`, `ActionMethod`, `StateEventDetail` (with `sanitize`), `DecisionReason.code` (names the existing decision), `PlatformReadiness` (static evidence labels for the export). Decides nothing |
| `android/.../database/DetectionStore.kt` | `DetectionRecord` gains 8 nullable evidence fields (JSON round trip; old JSON reads as null). `updatePendingAcceptanceState` takes an optional `StateEventDetail` stored with the event. `peekStateEvents` returns the detail keys. `accessibilityBinding()` getter for the device report |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | Fills the new record fields from values already computed in `evaluateAndRecord`, and passes a detail at each of the 11 lifecycle writes. Exception messages are deliberately **not** passed (only `failed_exception`) |
| `android/.../MainActivity.kt` | `getDeviceReport` (OEM, Android, display, permission and restriction state, installed ride-app versions; no serial, ANDROID_ID or account). `shareText` (user-initiated `ACTION_SEND` chooser) |

### Dart (production)

| File | Why |
|---|---|
| `lib/domain/entities/outcome_evidence.dart` (new) | Nullable evidence value object with column mapping |
| `lib/domain/entities/offer_outcome.dart` (new) | Canonical `OfferOutcome` (11 mission + 6 documented extra states), `OfferOutcomeX.of`, `OutcomeReasonText` |
| `lib/domain/entities/ride_offer.dart` | Carries `evidence`. `DriverConfirmation.pending` label is "No report from you" instead of "Awaiting driver" (U1) |
| `lib/domain/entities/detection_event.dart` | Parses the evidence keys from native |
| `lib/core/services/native_bridge.dart` | `NativeStateEvent` detail fields; `getDeviceReport`, `shareText` |
| `lib/core/database/app_database.dart` | Schema v6: additive nullable evidence columns |
| `lib/domain/repositories/ride_offer_repository.dart` | `applyNativeState(detail:)` |
| `lib/data/repositories/sqlite_ride_offer_repository.dart` | Persists event detail (non-null fields only). **S1 fix**: a driver report no longer overwrites a native-owned state |
| `lib/features/ride_history/offers_controller.dart` | Maps event detail into `applyNativeState` |
| `lib/domain/entities/dashboard_stats.dart` | Counts from `OfferOutcome` (`tapSent`, `byOutcome`); Accepted = platform-verified only |
| `lib/features/dashboard/dashboard_page.dart` | Cards: Detected / Eligible ("Passed fare checks — not acceptance") / Tap sent / Accepted ("Confirmed by the ride app"). "Verified by Uber" removed (L7) |
| `lib/features/ride_history/ride_history_page.dart` | Row shows the outcome; detail sheet shows outcome, what happened, decision, pickup, tap method, verification, native state and your report separately; "I accepted in app" hidden after a verified acceptance |
| `lib/features/monitoring/monitoring_page.dart` | Recent list shows the outcome instead of "Awaiting driver" |
| `lib/features/diagnostics/diagnostics_export.dart` (new) | Allow-list export builder, redactor, leak detector |
| `lib/features/diagnostics/diagnostics_page.dart` | "Device compatibility" section and "Export redacted diagnostics" (leak-gated preview, then Copy or Share) |

### Tests and fixtures (new)

| File | Covers (mission test #) |
|---|---|
| `test/fixtures/lifecycle_transitions.json` | Shared transition table (Kotlin and Dart) |
| `test/fixtures/native_bridge_contract.json` | Shared bridge key list and samples |
| `android/.../test/.../ContractFixtureTest.kt` (4) | #1, #2 (100 pairs), #5, #6 on the Kotlin side |
| `android/.../test/.../OutcomeReportingTest.kt` (8) | #7, decision codes through the real policy, sanitization, readiness |
| `test/lifecycle_contract_test.dart` (103) | #1, #2 on the Dart side |
| `test/bridge_contract_test.dart` (9) | #5, #6 |
| `test/offer_outcome_test.dart` (13) | #4, #7, #8, #9, U1, L5, L7, L8 regressions |
| `test/outcome_persistence_test.dart` (9) | #3 (S1), #4 on stored rows, #7, invalid-transition detail, v6 migration |
| `test/diagnostics_export_test.dart` (6) | #10 |

### Reports and notes

- `reports/PHASE_0_3_REMEDIATION/*`: this package, with logs in `logs/`.
- `.claude/skills/project-audit/references/known-issues.md`: statuses updated for U1, U2/L5, U3/L8, L1–L4, L7 and S1.
