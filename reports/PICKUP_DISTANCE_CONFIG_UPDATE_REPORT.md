# Pickup Distance Configuration Update Report

- Repository: `E:\Shy Black\shyblack_smart_ride_accepter`
- Branch: `main`
- Base commit: `929e736` — Add deterministic offer identity dedupe and restart resilience
- Date: 2026-12-07
- Scope: user-configurable maximum pickup distance (default 2 km), persistence, UI, and detection filtering.

## 1. Summary

The app now lets the driver configure a maximum pickup distance in kilometres. The value is validated, stored locally, retained across restarts, shown in the Settings screen, and applied to offer detection on the Dart side and in the Android accessibility service. Offers whose pickup distance is reliably parsed and exceeds the configured limit are rejected. If no reliable pickup distance can be read, the existing fare-based behavior is preserved rather than inventing a rejection.

No fare-filtering, auto-accept, accessibility-service architecture, OCR/ML Kit, background cadence, database schema, ride-history, permission, or unrelated UI behavior was changed. `productionAutoAcceptEnabled` and `realPlatformActionsAllowed` were not modified.

## 2. Behavior Implemented

| Requirement | Implementation |
| --- | --- |
| Configurable pickup distance | New "Pickup distance" Settings screen with free numeric input, presets (1/2/3/5/10 km), current-value card, and Apply & save. |
| Default 2 km | `AppSettings.defaultMaxPickupDistanceKm = 2`; native `DetectionStore.DEFAULT_MAX_PICKUP_DISTANCE_KM = 2.0`. |
| Persistence | SQLite `settings` key `max_pickup_distance_km`; native `SharedPreferences` key `max_pickup_distance_km`. |
| Validation | Rejects empty, malformed, zero, negative, non-finite, and values above 50 km with clear messages. Maximum is `50 km`, decimals up to 2 places. |
| Detection filtering | Dart `FareDecisionEngine` and Kotlin `ShyBlackAccessibilityService` reject offers when parsed pickup distance > configured limit. |
| All platforms | The same configured limit is applied for Uber, Rapido, and Ola. Uber's existing extracted pickup string is preferred; text parsing is the fallback. |
| Missing distance | Gate stays open and existing fare/eligibility behavior applies (no crash, no new rejection). |
| Immediate updates | Changing the setting persists it and syncs it to the native service through the existing method channel, so subsequent offers use the new value. |
| Background detection | The native service reads the latest persisted value from `DetectionStore`; the Flutter layer pushes settings on change and on monitoring start. |
| Decision visibility | Rejection reason and diagnostic log include the pickup distance and configured limit. |

## 3. Files Changed / Added

### Dart

- `lib/domain/entities/app_settings.dart`
  - Added `maxPickupDistanceKm`, `defaultMaxPickupDistanceKm = 2`, `maxPickupDistanceLimitKm = 50`, `isValidPickupDistance`, `copyWith` support, and `maxPickupDistanceLabel`.
- `lib/data/repositories/sqlite_settings_repository.dart`
  - Loads/saves `max_pickup_distance_km`; invalid or missing values fall back to 2 km.
- `lib/features/fare_settings/settings_controller.dart`
  - Added `applyPickupDistance(double km)` with validation and persistence.
- `lib/features/pickup_distance/pickup_distance_settings_page.dart` (new)
  - Settings UI with validation messages, presets, active-range card, and save confirmation.
- `lib/features/settings/settings_page.dart`
  - Added the "Pickup distance" navigation entry with the current value as subtitle.
- `lib/core/services/native_bridge.dart`
  - `syncSettings` now sends `maxPickupDistanceKm`.
- `lib/features/monitoring/monitoring_controller.dart`
  - Passes the configured value to the native bridge.
- `lib/features/fare_detection/pickup_distance.dart` (new)
  - Shared Dart parser and limit comparison.
- `lib/features/fare_detection/fare_decision_engine.dart`
  - Optional `maxPickupDistanceKm` gate; rejects with a pickup-specific reason.
- `lib/features/detection_lab/detection_lab_page.dart`
  - Detection Lab uses the configured pickup distance.

### Kotlin

- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/PickupDistancePolicy.kt` (new)
  - Shared parser, extracted-distance preference, text fallback, and limit comparison.
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`
  - Resolves pickup distance, overrides eligibility to `REJECTED` when over the limit, adds a pickup-specific decision reason, and logs `pickupKm` / `maxPickupKm`.
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/database/DetectionStore.kt`
  - Added `MonitoringSettings.maxPickupDistanceKm`, default `2.0`, maximum `50.0`, load/save validation, and persistence key.
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/MainActivity.kt`
  - Parses `maxPickupDistanceKm` from the method channel, saves it, and includes it in the monitoring snapshot.

### Tests

- `test/persistence_test.dart`
  - Default 2 km, save/reload changes, retention across database reopen, invalid stored value fallback.
- `test/pickup_distance_test.dart` (new)
  - Parser behavior, validation boundaries, engine rejection/acceptance, missing-distance behavior, and all supported platforms.
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/PickupDistancePolicyTest.kt` (new)
  - Kotlin parser, platform text extraction, limit enforcement, missing-distance behavior, and extracted-vs-text preference.

## 4. Detection Semantics

- Pickup distance is read from the extracted Uber value first, then from offer text using a pickup-labelled `km` / `kilometre` pattern.
- A distance is accepted only when it is finite and greater than zero.
- Rejection occurs only when `parsedDistance > configuredLimit`.
- Equal-to-limit is allowed (for example, 2 km is allowed when the limit is 2 km).
- If parsing fails or the distance is absent, the pickup gate does not reject; existing fare and confidence rules decide the result.
- When rejected by the pickup gate, eligibility is `REJECTED`, so the offer is not eligible for acceptance.

## 5. Verification Evidence

All commands were run in this environment. Results below are from the actual command output.

### Static analysis

- Command: `flutter analyze`
- Result: `No issues found! (ran in 94.7s)`
- Log: `E:\Shy Black\analyze-final.log`

### Full Dart test suite

- Command: `flutter test`
- Result: `+111: All tests passed!`
- Log: `E:\Shy Black\flutter-test-final.log`
- Includes the new pickup-distance tests and the existing persistence/decision/acceptance suites.

### Android unit tests

- Command: `.\gradlew.bat :app:testDebugUnitTest --console=plain` (from `android/`)
- Result: `BUILD SUCCESSFUL in 1m 14s` (106 tasks, 9 executed)
- Log: `gradle-all-tests-final.log`
- This run recompiled the modified app Kotlin (`:app:compileDebugKotlin` executed) and passed `PickupDistancePolicyTest`.

### Debug APK

- Command: `.\gradlew.bat :app:assembleDebug --console=plain` (from `android/`)
- Result: `BUILD SUCCESSFUL in 33s`
- Artifact: `build/app/outputs/flutter-apk/app-debug.apk`
- Size: `234,264,286` bytes
- Timestamp: 2026-12-07 23:25:59
- SHA-256: `D7C7EEC60FF6260958D250A209B5A4DC48F682803832054B3CD81918CFB918D7`
- Log: `gradle-assemble-debug-final.log`

### Release APK

- Command: `.\gradlew.bat :app:assembleRelease --console=plain` (from `android/`)
- Result: **blocked at packaging**.
  - Flutter release compilation, Kotlin compilation, R8 minification, and release lint completed.
  - `:app:packageRelease` failed with:
    `Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, SHYBLACK_KEY_ALIAS, SHYBLACK_KEYSTORE_PASSWORD, and SHYBLACK_KEY_PASSWORD in the authorized build environment.`
- Signing environment variables were confirmed unset in this shell.
- Log: `gradle-assemble-release.log`
- Note: `build/app/outputs/flutter-apk/app-release.apk` currently present is an older artifact dated 2026-12-05 and does **not** contain this change. Do not distribute it as the updated release.

## 6. Scope Confirmation

Unchanged by this task:

- Fare parsing and minimum-fare filtering logic.
- Auto-accept decision flow and acceptance state machine.
- AccessibilityService structure and event-filter lifecycle.
- OCR / ML Kit integration and background detection cadence.
- SQLite schema, ride-history tables, deduplication, and migrations.
- Permissions and manifest declarations.
- UPI protection and unrelated settings screens.
- `productionAutoAcceptEnabled` and `realPlatformActionsAllowed`.

## 7. Notes and Limitations

- Pickup distance is only enforced when it can be read reliably. If a platform hides the distance or OCR drops it, the offer follows the existing fare rules. This avoids rejecting offers based on guessed data.
- Values are stored as a native `Float`; UI input supports up to two decimal places.
- A release APK could not be produced because release signing credentials are not available in this environment. Provide the four `SHYBLACK_*` variables in the authorized build environment, then rerun `flutter build apk --release` or `gradlew :app:assembleRelease`.
- On-device behavior with live Uber/Rapido/Ola offers was not exercised here; verification is limited to unit tests, analysis, compilation, and APK assembly.
