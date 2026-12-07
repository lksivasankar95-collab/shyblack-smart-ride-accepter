# Final Validation Report — User Configurable Pickup Distance

- Repository: `E:\Shy Black\shyblack_smart_ride_accepter`
- Branch: `main`
- Base commit: `929e736`
- Date: 2026-12-08
- Validation type: focused post-implementation validation
- Source changes made during validation: none
- Working tree additions during validation: this report only (a temporary test harness was created, executed, and deleted)

## Result Summary

| Area | Result |
| --- | --- |
| Implementation report accuracy | Consistent with code, with one clarified limitation: persistence was verified by database reopen, not by restarting an installed app process. |
| Git diff scope | Pickup-distance changes only; no unintended changes found. |
| Default 2 km | Verified by automated test and static inspection. |
| 5 km save/persistence | Verified by automated repository save/load and database close/reopen. UI tap-through not exercised. |
| Engine uses configured value | Verified by automated tests (3 km accepted at 5 km, rejected at 2 km). |
| Background detection latest value | Verified statically only (listener sync + per-event settings load). Not exercised on a device. |
| Boundaries 1.99 / 2.00 / 2.01 | Verified by automated test; native comparator verified statically. |
| Fare and safety gates unchanged | Verified by full regression suite and diff review. |
| Release APK | Not produced. Exact signing blocker identified. |
| Real-device verification | Not performed (no authorization to install/run; no device changes made). |
| Live platform verification | Not performed. |
| Production readiness | Not claimed. |

## Verification Classification Used in This Report

- **Automated test verification** — commands actually executed in this environment with observed results.
- **Static code verification** — direct source, diff, and build-configuration inspection.
- **Real-device verification** — app installed and exercised on a physical phone. **Not performed.**
- **Live platform verification** — real Uber/Rapido/Ola offer flows. **Not performed.**

A physical device (`ZN5224DQ2V`, moto g57 power, Android 17 / API 37) is connected via `adb`, but no APK was installed, no app was launched, and no device settings were changed because authorization was not explicitly granted.

## 1. Report Inspection

Reviewed `reports/PICKUP_DISTANCE_CONFIG_UPDATE_REPORT.md`.

- Implementation summary, changed-file list, detection semantics, and scope claims match the working tree.
- The report correctly states that the release APK is blocked by missing signing credentials.
- The report's "retained across restarts" wording is supported by the database-reopen test, but an actual installed-app process restart was not performed. This final report distinguishes those two cases explicitly.

## 2. Git Diff Review

Tracked modified files:

- `android/.../MainActivity.kt`
- `android/.../accessibility/ShyBlackAccessibilityService.kt`
- `android/.../database/DetectionStore.kt`
- `lib/core/services/native_bridge.dart`
- `lib/data/repositories/sqlite_settings_repository.dart`
- `lib/domain/entities/app_settings.dart`
- `lib/features/detection_lab/detection_lab_page.dart`
- `lib/features/fare_detection/fare_decision_engine.dart`
- `lib/features/fare_settings/settings_controller.dart`
- `lib/features/monitoring/monitoring_controller.dart`
- `lib/features/settings/settings_page.dart`
- `test/persistence_test.dart`

Untracked additions:

- `android/.../accessibility/PickupDistancePolicy.kt`
- `android/.../accessibility/PickupDistancePolicyTest.kt`
- `lib/features/fare_detection/pickup_distance.dart`
- `lib/features/pickup_distance/pickup_distance_settings_page.dart`
- `test/pickup_distance_test.dart`
- `reports/` (implementation report and this validation report)

Findings:

- Every tracked change is related to persistence, UI, native sync, detection gating, or pickup-specific tests.
- No changes to fare parsing, minimum-fare calculation, acceptance state machine, auto-accept policy, OCR/ML Kit, permissions, manifest, database schema, ride history, UPI protection, or unrelated screens.
- No changes to `productionAutoAcceptEnabled` or `realPlatformActionsAllowed`.
- No accidental debug code, credentials, or unrelated edits found.
- The temporary validation harness `test/zz_pickup_final_validation_test.dart` was deleted after execution and is not part of the working tree.

**Conclusion: no unintended changes found.**

## 3. Requirement-by-Requirement Validation

| # | Check | Result | Verification type |
| --- | --- | --- | --- |
| 1 | Inspect implementation report | Done; matches code and scope | Static |
| 2 | Review complete diff | Only pickup-scoped changes | Static |
| 3 | Default pickup distance = 2 km | Passed | Automated + static |
| 4 | Change to 5 km and persist | Passed via repository save/load | Automated + static; UI tap not exercised |
| 5 | Restart and retain 5 km | Passed via database close/reopen | Automated (DB reopen); real app restart not performed |
| 6 | Detection uses configured 5 km, not hardcoded 2 km | Passed | Automated + static |
| 7 | Background detection uses latest saved value | Path verified | Static only; no device runtime |
| 8 | Boundaries 1.99 / 2.00 / 2.01 with 2 km setting | 1.99 eligible, 2.00 eligible, 2.01 rejected | Automated + static |
| 9 | Fare filtering and safety gates unchanged | Passed regression suite; diff shows no changes | Automated + static |
| 10 | Build release APK with valid signing | Blocked | Static environment check + build attempt |
| 11 | Report exact signing blocker if unavailable | Reported below | Static + automated build attempt |
| 12 | No install / device setting changes | Confirmed | Environment check |

## 4. Automated Test Verification

### 4.1 Static analysis

- Command: `flutter analyze`
- Result: `No issues found! (ran in 156.5s)`
- Log: `E:\Shy Black\pickup-final-analyze.log`

### 4.2 Full Dart test suite

- Command: `flutter test`
- Result: `+111: All tests passed!`
- Log: `E:\Shy Black\pickup-final-full-suite.log`
- Confirms existing fare, persistence, acceptance, deduplication, monitoring-session, and pickup tests still pass.

### 4.3 Focused validation harness

A temporary test file was created, executed, and deleted. It was not committed and is not part of the working tree.

- Command: `flutter test test\zz_pickup_final_validation_test.dart`
- Result: `+17: All tests passed!`
- Log: `E:\Shy Black\pickup-final-validation-test.log`

Covered cases:

1. Default value is 2 km.
2. Saving 5 km is immediately readable.
3. 5 km survives database close and reopen.
4. Invalid persisted value (`0`) falls back to 2 km.
5. 3 km is allowed when 5 km is configured (proves the engine is not hardcoded to 2 km).
6. 3 km is rejected when 2 km is configured.
7. 5 km setting allows 5.00 km and rejects 5.01 km.
8. Uber, Rapido, and Ola all honor a 5 km configured limit.
9. 1.99 km is eligible with a 2 km setting.
10. 2.00 km is eligible at the boundary.
11. 2.01 km is rejected above the boundary.
12. Missing pickup distance keeps fare-based behavior.
13. Fare below minimum remains ignored.
14. Fare equal to and above minimum remains eligible.
15. Low confidence remains rejected.
16. Ambiguous fare remains rejected.
17. Invalid minimum-fare configuration remains rejected.

### 4.4 Android unit tests

- Command: `.\gradlew.bat :app:testDebugUnitTest --console=plain` (from `android/`; test outputs were cleared to force execution)
- Result: `BUILD SUCCESSFUL in 36s`; `:app:testDebugUnitTest` executed.
- Log: `E:\Shy Black\pickup-final-kotlin-tests-rerun.log`
- Test-result summary from XML: **135 tests, 0 failures, 0 errors, 0 skipped**.
- `PickupDistancePolicyTest`: **6 tests, 0 failures**.

## 5. Static Code Verification

### 5.1 Default 2 km

- Dart: `AppSettings.defaultMaxPickupDistanceKm = 2` (`lib/domain/entities/app_settings.dart`)
- Kotlin: `DetectionStore.DEFAULT_MAX_PICKUP_DISTANCE_KM = 2.0` (`DetectionStore.kt`)
- Missing/invalid persisted values fall back to 2 km in both layers.

### 5.2 Persistence path

- SQLite key: `max_pickup_distance_km` (`SqliteSettingsRepository`).
- Native key: `max_pickup_distance_km` in `shyblack_detection_store` (`DetectionStore`).
- UI save path: `_apply()` → `SettingsController.applyPickupDistance()` → repository `save()`.
- Value is re-read from SQLite on app settings load and from SharedPreferences in native detection.

### 5.3 Detection uses configured value

- Dart: `FareDecisionEngine.evaluateFare` compares `pickupDistanceKm` against the passed `maxPickupDistanceKm`; the value is supplied from `settings.maxPickupDistanceKm` by Detection Lab and the monitoring path.
- Kotlin: `ShyBlackAccessibilityService.evaluateAndRecord` loads settings per detection and calls `PickupDistancePolicy.exceedsLimit(pickupDistanceKm, settings.maxPickupDistanceKm)`.
- No hardcoded `2.0` gate exists in the service; the only `2.0` is the default used when no value is stored.

### 5.4 Latest value in background detection

- Flutter listens to settings changes (`ref.listen(settingsProvider, ...)`) and pushes them to Android via `_pushSettings` / `syncSettings`.
- `MainActivity` saves the received value through `DetectionStore.saveSettings`.
- The accessibility service calls `store.loadSettings()` for each detected offer, so a newly saved value is used for subsequent detections without restarting monitoring.
- This path is statically verified; it was not exercised on a running device.

### 5.5 Boundary semantics

- Both Dart and Kotlin use strict greater-than comparison: `distance > limit`.
- Therefore 2.00 km is allowed at a 2 km setting, and 2.01 km is rejected.
- Dart behavior is also covered by the automated tests above.

### 5.6 Fare and safety gates

- Diff review shows the fare decision branches and safety conditions were not modified except for inserting the pickup gate after existing confidence/ambiguity checks and before the minimum-fare check.
- Full regression suite passes, including below-minimum, low-confidence, ambiguous-fare, invalid-minimum, and acceptance-state tests.
- Auto-accept and operator-control tests remain passing in the Android suite.

## 6. Real-Device Verification

**Not performed.**

- `adb devices` shows one connected device: `ZN5224DQ2V` (moto g57 power, Android 17 / API 37).
- No APK was installed.
- No app was launched.
- No accessibility service, monitoring, overlay, or device settings were changed.
- No real UI interaction (opening Settings, entering 5 km, tapping Apply, force-stopping/restarting the app) was performed.

Consequently, the following are **not** proven by real-device evidence:

- The Settings screen renders and accepts 5 km on a real phone.
- The saved value is displayed after a real app process restart.
- The accessibility service actually rejects a live offer using the new value.
- Behavior under real Android lifecycle/battery restrictions.

## 7. Live Platform Verification

**Not performed.**

No real Uber, Rapido, or Ola offer screens were processed. Live-platform behavior, OCR reliability on real screens, and end-to-end rejection reasons remain unverified on device.

## 8. Release Build and Signing Blocker

### 8.1 Attempt

- Command: `.\gradlew.bat :app:assembleRelease --console=plain` (from `android/`)
- Result: `BUILD FAILED in 5m 53s`.

The current code compiled and passed release processing up to packaging:

- `:app:compileReleaseKotlin` executed.
- `:app:minifyReleaseWithR8` executed.
- `:app:lintVitalRelease` executed.
- `:app:packageRelease` failed.

### 8.2 Exact failure

```text
Execution failed for task ':app:packageRelease'.
> Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, SHYBLACK_KEY_ALIAS, SHYBLACK_KEYSTORE_PASSWORD, and SHYBLACK_KEY_PASSWORD in the authorized build environment.
```

### 8.3 Exact blocker configuration

- `SHYBLACK_KEYSTORE_PATH` — unset
- `SHYBLACK_KEY_ALIAS` — unset
- `SHYBLACK_KEYSTORE_PASSWORD` — unset
- `SHYBLACK_KEY_PASSWORD` — unset
- `android/key.properties` — absent
- No `.jks` or `.keystore` file found under `android/`

`android/app/build.gradle.kts` requires all four environment variables and fails `packageRelease`/`bundleRelease` when they are missing. No signing secrets were invented, printed, or exposed.

### 8.4 Artifact status

- Release APK was **not** produced.
- The existing `build/app/outputs/flutter-apk/app-release.apk` is dated 2026-12-05 and predates this feature. It must not be treated as the updated release build.

## 9. Defects Found

No confirmed functional defect was found in the pickup-distance implementation. No application source code was modified during this validation.

## 10. Production Readiness Statement

Production readiness is **not established** by this validation. Automated tests, static analysis, Kotlin unit tests, and compilation pass, but there is no real-device or live-platform evidence, and no signed release APK could be produced because signing credentials are unavailable.

## 11. Evidence Artifacts

- `E:\Shy Black\pickup-final-analyze.log`
- `E:\Shy Black\pickup-final-full-suite.log`
- `E:\Shy Black\pickup-final-validation-test.log`
- `E:\Shy Black\pickup-final-kotlin-tests-rerun.log`
- `E:\Shy Black\pickup-final-release-build.log`
- `build/app/test-results/testDebugUnitTest/*.xml`
