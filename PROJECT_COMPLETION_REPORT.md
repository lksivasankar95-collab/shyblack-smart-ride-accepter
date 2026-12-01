# ShyBlack Smart Ride Accepter — Project Completion Report

Project root: `E:\Shy Black\shyblack_smart_ride_accepter`
Package: `com.shyblack.shyblack_smart_ride_accepter`
Report date: 2026-11-30

> Update 2026-12-01: This report is superseded by the V1.3 engineering pass. See
> `PRODUCTION_AUDIT_REPORT.md`, `BUG_FIX_REPORT.md`, `FARE_CONFIGURATION_TEST_REPORT.md`,
> `LIVE_DETECTION_TEST_REPORT.md`, `FOREGROUND_BACKGROUND_TEST_REPORT.md`,
> `ACCEPTANCE_INTEGRATION_REPORT.md`, `UPI_PROTECTION_TEST_REPORT.md`,
> `DEVICE_VALIDATION_REPORT.md`, `TEST_RESULTS.md`, and `RELEASE_NOTES.md`.
> Physical-device validation was performed on `moto g57 power` (`ZN5224DQ2V`),
> Android 17 / API 37. The earlier statement that no physical device was available
> is no longer current. Live Rapido/Uber/Ola offer capture remains NOT TESTED, and
> automatic acceptance remains unavailable.

## 1. Completed Features

- Flutter Android application with dark/neon-green UI.
- Branded ShyBlack launcher icon using legacy mipmaps plus an Android 8+ adaptive icon.
- Riverpod 3.5.0 state management.
- Minimum fare configuration, default ₹50.
- Rapido, Uber and Ola platform selection.
- Fare parser and fail-closed decision engine.
- Platform-specific adapters.
- Google ML Kit OCR service and Detection Lab with five bundled synthetic screens.
- Ride history, dashboard statistics and driver confirmation records.
- SQLite persistence for settings and offers.
- Kotlin accessibility service for visible ride-app text.
- Kotlin foreground monitoring service with persistent notification.
- Kotlin floating control panel (start/pause/resume/stop) using overlay permission.
- Native SharedPreferences detection queue polled by Flutter every four seconds.
- Complete MethodChannel bridge between Flutter and Kotlin.
- Local notifications for eligible offers.
- Driver-reported confirmation only; no automatic ride acceptance.

## 2. Architecture

- **Flutter**: UI, Riverpod controllers, fare parsing/decision logic, SQLite persistence, OCR lab.
- **Kotlin**: accessibility capture, foreground service, overlay panel, notifications, permission checks, native detection queue.
- **Channel**: `com.shyblack.ride/control`.
- **Native queue**: `shyblack_detection_store` SharedPreferences.
- **SQLite**: `shyblack_smart_ride.db`, tables `settings` and `offers`.
- **Polling**: Flutter calls `getMonitoringSnapshot` and `getPendingDetections` every 4 seconds while monitoring is active.
- **Acknowledgement**: native pending records are removed only after the Flutter persistence path completes successfully.
- **Deduplication**: fingerprint plus same-platform/same-fare checks with a 30-second window; native queue applies its own 30-second check.
- **Fail-closed policy**: missing, invalid, ambiguous or low-confidence (<0.6) fares are rejected.

## 3. Android Permissions

Declared in `android/app/src/main/AndroidManifest.xml`:

- `android.permission.FOREGROUND_SERVICE`
- `android.permission.FOREGROUND_SERVICE_SPECIAL_USE`
- `android.permission.POST_NOTIFICATIONS`
- `android.permission.SYSTEM_ALERT_WINDOW`

Services:

- `MonitoringForegroundService` — `foregroundServiceType="specialUse"`, exported `false`, with `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`.
- `ShyBlackAccessibilityService` — exported `true`, protected by `BIND_ACCESSIBILITY_SERVICE`, with `res/xml/accessibility_service_config.xml`.

SDK levels:

- `minSdkVersion="28"` (Android 9).
- `targetSdkVersion="36"`.

Release manifest does **not** request `INTERNET`. The Flutter debug/profile manifests retain `INTERNET` for development tooling only.

## 4. MethodChannel Integration

Implemented in `MainActivity.kt` with the existing Dart contract in `lib/core/services/native_bridge.dart`:

- `getPermissions` → map of accessibility, overlay, notification and battery-optimization booleans.
- `openAccessibilitySettings`
- `openOverlaySettings`
- `openNotificationSettings`
- `requestNotificationPermission`
- `openBatteryOptimizationSettings`
- `syncSettings` → `minimumFare`, `platforms`, `notificationsEnabled`, `overlayEnabled`.
- `startMonitoring` → returns `bool`; validates enabled platforms and accessibility service.
- `pauseMonitoring`
- `resumeMonitoring`
- `stopMonitoring`
- `getMonitoringSnapshot` → status, minimum fare, enabled platforms, overlay visibility.
- `getPendingDetections` → list of native detection maps.
- `acknowledgeDetections` → list of IDs.
- `setOverlayEnabled` → `enabled` boolean.

Additional integration behavior:

- Duplicate service starts are avoided when already starting/running/paused.
- Accessibility enablement is checked through `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` and `AccessibilityManager`.
- Missing services and invalid arguments return structured channel errors or safe defaults.
- Monitoring controller startup polls native state until it becomes running, paused or error.
- STOP cancels Flutter polling immediately and uses a generation guard so an in-flight sync cannot restore the running state.
- Overlay primary button now correctly starts, pauses and resumes based on current status.

## 5. OCR Validation Results

- Five synthetic PNG screens are bundled under `assets/test_screens/`:
  - `rapido_58.png`
  - `uber_75.png`
  - `ola_42.png`
  - `rapido_35.png`
  - `unreadable.png`
- Images were generated and visually inspected for readable fare/offer text.
- Detection Lab runs bundled images through on-device ML Kit OCR, then the shared platform adapter and decision engine.
- **On-device OCR execution was not performed in this environment because no Android device or emulator is connected.** The lab is ready for physical-device validation.
- No screenshots of live platform screens are captured or stored by the app.

## 6. Fare Decision Engine Results

Verified by automated Dart and Kotlin tests with minimum fare ₹50:

| Input | Expected | Result |
|---|---|---|
| ₹35 | Ignore | Pass |
| ₹49 | Ignore | Pass |
| ₹49.99 | Ignore | Pass |
| ₹50 | Eligible | Pass |
| ₹50.50 | Eligible | Pass |
| ₹75 | Eligible | Pass |
| ₹120 | Eligible | Pass |
| Missing fare | Reject | Pass |
| Invalid fare (0, negative, NaN) | Reject | Pass |
| Ambiguous fare | Reject | Pass |
| Confidence below 0.6 | Reject | Pass |
| Promotional amount (₹50 off) | Not selected; actual fare used | Pass |
| Cashback/wallet amount | Rejected as fare | Pass |
| Non-offer screen | Manual review | Pass |

Parser formats verified: `₹`, `Rs.`, `Rs`, `INR`, grouped thousands, decimal amounts.

## 7. Flutter Analysis Results

Command:

```text
flutter analyze
```

Result:

```text
No issues found!
```

## 8. Flutter Test Results

Command:

```text
flutter test
```

Result:

```text
+44: All tests passed!
```

Coverage includes fare parser, decision boundaries, missing/invalid/ambiguous fares, confidence threshold, negative keywords, Rapido/Uber/Ola adapters, platform registry, duplicate detection, 30-second deduplication, emergency stop, monitoring lifecycle, SQLite settings persistence and SQLite offer history persistence.

## 9. Kotlin Test Results

Command (from `android/`):

```text
.\gradlew.bat testDebugUnitTest --console=plain --no-daemon
```

Result:

```text
BUILD SUCCESSFUL
FareExtractorTest: 13 tests, 0 failures, 0 errors, 0 skipped
```

Coverage includes rupee/Rs/INR extraction, grouped and decimal amounts, below/equal/above minimum decisions, invalid values, missing fare, ambiguous readings, low confidence, promotional filtering, offer-screen detection and platform package mapping.

`DetectionStore` queue operations were compile-verified and exercised indirectly through the app build; direct unit testing was not added because it requires an Android `Context`/SharedPreferences runtime (for example Robolectric), which is not part of this project's current dependencies.

## 10. Debug APK

- Path: `build\app\outputs\flutter-apk\app-debug.apk`
- Size: **205,479,685 bytes** (195.96 MiB)
- SHA-256: `6F444C5A8359A9E35E0E64B30535C890E45A78386E6307F322932D1F4A97C8D8`
- Build command: `flutter build apk --debug`
- Successful build duration: **31.3 s**
- Built: 2026-11-30 09:26 local time

## 11. Release APK

- Path: `build\app\outputs\flutter-apk\app-release.apk`
- Size: **85,368,517 bytes** (81.41 MiB; Flutter reports 81.4 MB)
- SHA-256: `878B3E92C8E61AB67F4AE00EF17B7B4DB2D23B7CA9B4DC9B2D31CA331C8B28A3`
- Build command: `flutter build apk --release`
- Successful build duration: **60.6 s**
- Built: 2026-11-30 09:27 local time

Release notes:

- Release is signed with the local debug signing key so an installable APK can be produced. Replace with a private release keystore before store distribution.
- The launcher icon includes legacy mipmaps for Android 9 and an adaptive icon for Android 8+.
- R8 minification and resource shrinking are enabled.
- The first release attempt failed because R8 found optional ML Kit script-recognizer classes that are referenced by the Flutter plugin but not bundled. This was resolved with `android/app/proguard-rules.pro` entries for the Chinese, Devanagari, Japanese and Korean optional recognizers.
- Kotlin incremental compilation was disabled in `android/gradle.properties` because the pub cache (`C:`) and project (`E:`) are on different Windows drives and Kotlin could not relativize incremental-cache paths.

## 12. Security and Privacy Audit

Verified:

- No automatic ride acceptance.
- No accessibility click/gesture actions.
- No `performAction` or `dispatchGesture` calls.
- No screenshot or MediaProjection capture.
- No network upload of screen content.
- No HTTP client or upload code in the Flutter source.
- Release manifest has no `INTERNET` permission.
- Accessibility service reads visible node text only and discards screen text after local evaluation.
- Fares below minimum are ignored, never eligible.
- Missing, invalid, ambiguous and low-confidence fares are rejected.
- Duplicate offers cannot trigger duplicate notifications because native and Flutter deduplication both apply.
- STOP cancels Flutter polling immediately and stops the native foreground service.
- Eligible offers produce a local notification plus a driver-reported confirmation record only.

## 13. Known Limitations (V1.3)

- Live Rapido, Uber, and Ola offer capture was not validated with a real offer during this pass.
- Automatic acceptance is unavailable: no documented, permitted third-party driver acceptance API was found.
- The Google Pay safety warning observed in an earlier pass was not resolved or bypassed.
- The source of the "Suspicious App Detected" warning remains unproven.
- Ride-app package names and UI text can change; adapters may require updates.
- Accessibility depends on text exposed by the ride app; canvas-rendered, obscured or inaccessible text may not be captured.
- Overlay permission is optional; without it monitoring still runs but the floating panel is unavailable.
- Android 13+ requires notification permission for visible alerts; foreground-service behavior also depends on the OS.
- The `specialUse` foreground-service type may require justification for Play Store distribution.
- The release APK is debug-signed and is not Play Store-ready.
- Android and OEM battery policies can stop or delay background work.
- No telemetry, analytics, cloud sync or multi-device sync is implemented.

## 14. Device Testing Status (V1.3)

Validated on `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37:

1. Debug APK install, launch, accessibility binding, overlay, and monitoring start.
2. Foreground service and persistent notification.
3. Minimum fare change from ₹35 to ₹80 through the UI, including Decision Rules update.
4. SQLite and native preference persistence after force-stop and relaunch.
5. Diagnostics page and accessibility event reception.
6. Manual UPI protection pause/resume with foreground service retention.
7. `flutter analyze`, 82 Dart tests, and 32 Kotlin tests.

Still required before claiming production readiness:

1. Capture a real eligible and a real below-minimum offer from each supported ride app.
2. Verify foreground and background offer processing, notification action, and driver confirmation with those offers.
3. Re-run screen-lock and longer background survival tests.
4. Re-check UPI and banking app compatibility, including the unresolved Google Pay warning.
5. Build and install a production-signed release APK; the current release APK is debug-signed.
