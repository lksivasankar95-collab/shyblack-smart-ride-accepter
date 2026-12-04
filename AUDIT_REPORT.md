# Production Code Audit

Audit date: 2026-12-04

## Scope and architecture

The project is a single Flutter application with 56 Dart source/test files and 35 Kotlin source/test files. Flutter uses Riverpod 3.x, `sqflite`, ML Kit text recognition, local SQLite (`shyblack_smart_ride.db`), and a dark/neon theme. Android uses an exported launcher activity, a non-exported special-use foreground service, an Android-bound accessibility service, `SharedPreferences`, an overlay panel, ML Kit OCR, and Method/Event channels.

There is no backend, remote API, authentication server, or remote database in this repository. The two persistence domains are Flutter SQLite (`settings`, `offers`, plus a migration backup on upgraded installs) and native private `SharedPreferences` for live service state, pending detections, diagnostics, and automation safety flags.

The audit covered all files under `lib`, `test`, `android/app/src/main`, and `android/app/src/test`, plus manifests, Gradle files, ProGuard rules, assets configuration, dependency manifests, and prior reports. Prior reports were not treated as current test evidence.

## Execution flow

1. Flutter persists user settings in SQLite and synchronizes them over `com.shyblack.ride/control`.
2. `MonitoringForegroundService` owns the persistent user-visible service lifecycle and overlay.
3. `ShyBlackAccessibilityService` receives relevant accessibility events, enumerates windows, attributes content only through supported driver package names, traverses accessible text, and uses screenshot OCR only for verified ride-app windows.
4. Platform parsers extract fare/details; the decision engine compares integer paise values with the configured floor.
5. Native detections are queued in private preferences and polled into Flutter SQLite. Duplicate guards exist at intake, signature, native queue, and repository layers.
6. Automatic decision enablement and real-action authorization remain separate. `realPlatformActionsAllowed` still defaults to and is forced to `false` by test-mode controls.

## Systematic checklist result

- Accessibility lifecycle, event filtering, package attribution, traversal limits, OCR fallback, stale-event TTL, deduplication, secure-app pause, and cleanup: audited.
- Rapido/Uber/Ola package and parser policies: audited against source and synthetic tests present in the repository.
- Flutter screens, controllers, providers, navigation, input validation, lifecycle cleanup, and callbacks: audited.
- MethodChannel method names and primary argument/response shapes: matched between Dart and Kotlin.
- SQLite schema v4, migrations, indexes, transactions, null mapping, history deletion, and restart persistence: audited.
- Android 13+ notifications, Android 14+ special-use foreground service declaration, overlay permission, exported components, and immutable pending intents: audited.
- Secrets/network scan: no credentials, API keys, cleartext endpoints, or remote data transport found.
- Build/release: inspected; executable verification is blocked as described in `TEST_REPORT.md`.

## Confirmed findings

| ID | Severity | Finding | Resolution |
|---|---|---|---|
| SB-001 | P1 | A local driver confirmation was explicitly stored as `acceptedConfirmed`, falsely treating a user report as platform verification. | Controller and repository now force confirmed driver reports to `acceptanceUnverified`; regression test added. |
| SB-002 | P1 | Accessibility action nodes were retained from a tree that was recycled before worker evaluation; multiple candidate nodes also leaked. | The selected action node is now independently obtained, replaced candidates are released, and every traversal-owned child is recycled. |
| SB-003 | P1 | Clear-history deleted `offers` but retained `offers_backup_v3`, contradicting permanent deletion and retaining legacy ride data. | Clear/retention operations now transactionally include the backup table when present; regression test added. |
| SB-004 | P2 | Exported launcher intents accepted test/start/stop control extras in release builds. | Operator intent controls are restricted to debuggable builds through a tested pure policy. |
| SB-005 | P2 | An exception during monitoring start left the UI control permanently busy. | Start now reports the error and always clears busy state in `finally`. |
| SB-006 | P3 | UI copy implied that the decision toggle enabled real Confirm/Match actions despite the independent blocked safety gate. | User-facing copy now accurately distinguishes decisions from real actions. |
| SB-007 | P3 | Package visibility included passenger apps and an unused process-text intent. | Queries were reduced to the four driver packages actually resolved by notification navigation. |

All seven confirmed findings were fixed. No confirmed P0 issue was found. No known confirmed P0/P1 code defect remains open, but release readiness is blocked by unexecuted builds/tests and signing/device validation.

## Platform limitations

Accessibility APIs expose only windows/nodes Android and the target app make available. Background, secure, null-root, OEM-restricted, or non-accessible UI cannot be guaranteed. Screenshot OCR also depends on Android capability, visible verified windows, ML Kit availability, and app security policy. The implementation fails closed when attribution or fare extraction is ambiguous. No claim is made that detection works while every ride app is fully backgrounded or on every OEM.

See `SECURITY_AUDIT.md`, `PERFORMANCE_REPORT.md`, and `PRODUCTION_READINESS.md` for remaining risks.

## PHASE 2 VALIDATION

- Reviewed the complete 35-file Phase 1 working set before further edits. Functional changes, three regression tests, six reports, and 17 formatter-only files remain preserved. Neither `pubspec.yaml` nor `pubspec.lock` changed.
- Formatter-only files are `lib/core/dependencies.dart`, `lib/core/services/native_bridge.dart`, `lib/core/services/ocr_service.dart`, `lib/core/theme/app_theme.dart`, `lib/core/widgets/shy_widgets.dart`, `lib/domain/entities/fare_decision.dart`, `lib/domain/usecases/monitoring_session.dart`, `lib/features/dashboard/home_shell.dart`, `lib/features/detection_lab/detection_lab_page.dart`, `lib/features/fare_settings/decision_rule_examples.dart`, `lib/features/fare_settings/fare_settings_page.dart`, `lib/features/permissions/permissions_controller.dart`, `lib/features/permissions/permissions_page.dart`, `lib/features/platform_selection/platform_selection_page.dart`, `lib/features/splash/splash_page.dart`, `lib/features/upi_safety/upi_safety_page.dart`, and `test/decision_rule_examples_test.dart`.
- HTTPS API reachability to pub.dev was confirmed, but Dart/Gradle network sockets and package archive downloads are denied by the runner.
- A writable project-local Pub cache was assembled from exact lockfile versions available in the host cache: 50 hosted artifacts were recovered and 21 exact artifacts remain unavailable. Nearby versions were not substituted.
- Flutter 3.44.6 is installed, but its shared `C:\src\flutter\bin\cache` is read-only. `flutter pub get` stops while attempting to write `libimobiledevice.stamp`.
- Actual Gradle configuration was attempted with isolated writable caches and the host read-only dependency cache. It stopped before compilation because Kotlin Android plugin 2.3.20 is unavailable offline.
- One physical Android device is connected but ADB authorization has not been granted. No installation or device test was performed.
- Production signing was changed from debug signing to an environment-only release signing configuration. Missing release credentials now prevent signed release packaging rather than silently using a debug key.

## PHASE 3 VALIDATION

The requested migration did not occur: this workspace is still the restricted runner. Environment discovery found Flutter 3.44.6/Dart 3.12.2, Java 17.0.19, Gradle 9.1.0, Android platforms 31/33/34/35/36/36.1, and build-tools 30.0.3/34.0.0/36.0.0/36.1.0/37.0.0. Project writes succeed; shared Flutter SDK writes and disk-free queries are denied.

Direct network checks to pub.dev archives and the Gradle Plugin Portal failed. Independent official metadata confirms Kotlin Android plugin 2.3.20 is a valid published coordinate, so its declaration was preserved. No dependency or lockfile changed.

ADB authorization is now granted for an Android 17/API 37 Motorola test device. The ShyBlack Smart Ride Accepter package is not installed, and no validated APK is available, so installation and application/device behavior were not tested. No ride application was opened and no action was performed.
