# Auto-Accept Implementation Report

Labels: code changes are **SOURCE**; tests are **UNIT**.

## Why earlier live tests never attempted acceptance (root causes, from code)
1. `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` is ANDed into AutoAcceptPolicy, DispatchAuthorizationPolicy, AcceptanceLifecycle and DetectionStore, so every decision was simulated.
2. `canPerformGestures` had been removed from the a11y config, so the OCR gesture path could never dispatch.
3. Settings showed an info tile instead of a switch, and the Dart repository forced `automaticAcceptanceEnabled=false` on save and load.
4. Rapido's Accept control is an unlabeled Compose view (no a11y action target in 25/25 earlier detections), and pickup distance is not in the a11y tree. The fail-closed rules therefore blocked every Rapido offer.
5. The action target was captured only when the label node itself was clickable. Uber/Rapido put the label in a non-clickable child of a clickable container.
6. Accessibility events were batched with `notificationTimeout=250 ms`.
7. Synchronous SharedPreferences commits (addPending, recordRecentOffer) ran **before** the tap.

## Changes (exact files)
| File | Change |
|---|---|
| `android/.../platform/ComplianceGate.kt` | Gate set to true; KDoc and status label updated |
| `android/app/src/main/res/xml/accessibility_service_config.xml` | `canPerformGestures="true"`, `notificationTimeout="0"` |
| `android/app/src/main/res/values/strings.xml`, `AndroidManifest.xml` | a11y description and FGS subtype now disclose opt-in auto-acceptance |
| `android/.../service/NotificationHelper.kt` | Notification text no longer says acceptance is always manual |
| `android/.../accessibility/OfferEvaluator.kt` | Lab field reports `controlled_by_production_setting` when the gate is on |
| `android/.../accessibility/OcrAssistPolicy.kt` (**new**) | Pure policy: run OCR assist only for an ELIGIBLE, unexpired offer with auto-accept on, not test mode, OCR supported, and (no action target **or** missing pickup) |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | **Early dispatch** (tap before durable bookkeeping); `postAtFrontOfQueue` dispatch; clickable-ancestor target capture (≤3 levels, must contain the label bounds, visible and enabled); OCR assist for Rapido-style screens with fallback to the a11y record so alerts are not lost; OCR once-only settle and watchdog; `AcceptTiming` T1–T7 instrumentation; `accept-dispatch` / `accept-gesture-completed` / `accept-verify` Log.i lines (visible in release); verification retry loop (200 ms, then every 300 ms, max 10); event-delivery latency measurement; persisted-timestamp fix |
| `android/.../database/DetectionStore.kt` | `isPendingDuplicate()` read-only dedupe, sharing `pendingConflict()` with `addPending` |
| `lib/core/compliance.dart` | `kPlatformAcceptanceAuthorized = true`; disclosures rewritten truthfully |
| `lib/features/settings/settings_page.dart` | Automatic acceptance switch with a confirmation dialog (on needs ENABLE; off is immediate) |
| `lib/features/monitoring/monitoring_controller.dart` | `_reconcileAutoAccept`: when native forced OFF (reboot/update), Dart mirrors OFF. It never turns ON |
| `pubspec.yaml` | 1.0.1+3 → 1.0.2+4 |
| Tests | See below |

Every safety check that existed before still runs at dispatch time: ComplianceGate, `isDispatchAuthorized`, foreground conflict, node refresh, platform/window ownership, visible/enabled/clickable, and accept-label re-check. None was removed or weakened.

## Tests
| Suite | Result | Evidence |
|---|---|---|
| `flutter analyze` | No issues found | `logs/analyze.txt` |
| `flutter test` | **134 passed, 0 failed** | `logs/flutter_test.txt` |
| Kotlin `:app:testDebugUnitTest` | **263 tests, 30 suites, 0 failures, 0 errors, 0 skipped** | `logs/kotlin_test.txt` (counted from JUnit XML) |

New `AutoAcceptMissionTest.kt` (15 tests): enabled eligible → real dispatch; disabled → none; below minimum; over pickup limit; missing pickup; duplicate; missing target is a dispatch failure, not a tap; platform rejection → FAILED; platform confirmation → CONFIRMED; tap alone → never CONFIRMED; OCR-assist policy (5 cases).

Intentional behavior changes to existing tests (gate now on): `AcceptancePipelineTest`, `AutoAcceptPolicyTest`, `DispatchAuthorizationPolicyTest` and `OfferEvaluatorTest` now assert the shipped-gate behavior. The gate-off behavior is **kept** as explicit `complianceAuthorized=false` cases. Dart: `acceptance_lifecycle_test` (gate is true), and `persistence_test` (opt-in and opt-out persist; a stored opt-in follows the gate).

Not covered by automated tests (device-only): background monitoring and service reconnection. These are covered by the REAL DEVICE checks in MOBILE_INSTALLATION_REPORT and LIVE_OFFER_EVENT_LOG.

## Changes made during the live test (after the first real-device findings)
| File | Change |
|---|---|
| `android/.../accessibility/PickupDistancePolicy.kt` | Zero-km pickup accepted only with a same-row ETA ≤ 3 min (`ZERO_KM_MAX_ETA_MIN`). An extracted bare "0 km" falls back to the text paths |
| `android/.../accessibility/AutoAcceptPolicy.kt`, `OcrAssistPolicy.kt` | Pickup available when ≥ 0.0 (0.0 can only come from the rule above) |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | `detect` decision line `Log.d` → `Log.i` (no screen text) |
| `android/.../accessibility/AutoAcceptEnablePolicy.kt` (**new**) | Native authority for OFF→ON (M6) |
| `android/.../database/DetectionStore.kt` | `armAutomaticAcceptanceEnable`, `resolveAutomaticAcceptanceRequest`; the arm is cleared on forced off |
| `android/.../MainActivity.kt` | `syncSettings` resolves the request; new `armAutomaticAcceptance` method |
| `lib/core/services/native_bridge.dart`, `lib/features/settings/settings_page.dart` | The dialog's ENABLE arms native before saving |
| `pubspec.yaml` | → 1.0.4+6 |
| Tests | `AutoAcceptMissionTest` +6 (zero-km cases; one assist test updated for the intentional change), new `AutoAcceptEnablePolicyTest` (5) |

Final results: `flutter analyze` no issues (`logs/analyze_r3.txt`); Flutter **134 passed** (`logs/flutter_test_r3.txt`); Kotlin **274 tests, 31 suites, 0 failures/errors/skipped** (`logs/kotlin_test_r3.txt`).
