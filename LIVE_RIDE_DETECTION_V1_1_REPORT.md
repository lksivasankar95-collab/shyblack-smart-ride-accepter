# Live Ride Detection V1.1 Report

Date: 2026-11-30
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
Package: `com.shyblack.shyblack_smart_ride_accepter`
Device: `moto g57 power` (`ZN5224DQ2V`), Android `17` / API `37`
Build: debug APK, `versionCode=1`, `versionName=1.0.0`, `targetSdk=36`

## 1. Executive Summary

The V1.1 parser and live-detection implementation is present and builds successfully. Automated Dart and Kotlin tests pass, `flutter analyze` is clean, and on-device monitoring controls work: Start, Pause, Resume, Stop, floating overlay, and foreground-service survival through screen-off all passed.

Live offer detection is **not fully validated**. A real Rapido offer of `₹55` was visible before monitoring was started, but once monitoring was running Rapido displayed `Low Balance - Orders will be blocked` and produced no new offer. No Uber or Ola live offer was available. Therefore the end-to-end accessibility-to-notification path is marked `BLOCKED` / `NOT TESTED`, not `PASS`.

Automatic acceptance remains intentionally absent. ShyBlack only extracts and filters offer text on-device; the driver must open the ride app and accept manually.

## 2. Scope and Constraints

- Supported live platforms: Rapido, Uber, Ola.
- Live detection uses accessibility event text only.
- OCR remains limited to Detection Lab and does not poll or upload screenshots.
- No automatic Accept/Match behavior is implemented.
- No release signing changes were made.
- No fabricated test offers, results, screenshots, or logs were used.
- The app was designed to remain usable with accessibility-only capture and manual acceptance.

## 3. Changes Implemented

### 3.1 Parser fixes

- Tamil currency parsing now accepts an optional dot after `ரூ`:
  - Dart: `_currencyBefore`, `_currencyAfter`, `_currencyMarker`.
  - Kotlin: `currencyBefore`, `currencyAfter`, `currencyMarker`.
- `/km` negative-keyword handling now treats slash-containing keywords as raw `contains` matches instead of word-boundary regex matches:
  - Dart: `_containsNegative`.
  - Kotlin: `containsNegative`.
- Added phrase-regex caches to avoid recompiling offer phrase patterns:
  - Dart: `_phrasePatterns`, `_phrasePattern`.
  - Kotlin: `phrasePatterns` (`ConcurrentHashMap`), `phrasePattern`.

### 3.2 Latency validation

- Added a permanent sustained-throughput test to `FareLatencyTest.kt`:
  - `SUSTAINED_EXTRACTIONS = 20_000`
  - `SUSTAINED_DECISIONS = 1_000_000`
  - Asserts extraction average `< 5,000 us` and decision average `< 1,000,000 ns`.
- The per-call p95 extraction figure from the Gradle JVM is retained for diagnostics but is not treated as an app/device latency result because host scheduler/GC pauses dominate it.

## 4. Verification Results

### 4.1 Automated verification

| Check | Status | Evidence |
|---|---|---|
| Dart targeted parser/adapter/decision tests | PASS | Ran successfully |
| Full Dart test suite | PASS | 60 tests passed |
| Flutter analyze | PASS | `No issues found!` |
| Kotlin unit tests | PASS | 24 tests, 0 failures, 0 errors |
| `FareLatencyTest` per-call decision p95 | PASS | `2,400 us`, threshold `< 10,000 us` |
| `FareLatencyTest` sustained extraction | PASS | `126 us` average |
| `FareLatencyTest` sustained decision | PASS | `12 ns` average |
| Debug APK build | PASS | APK produced and installed |

Kotlin test breakdown:

- `OfferIntakeGuardTest`: 3 tests, 0 failures.
- `FareExtractorTest`: 19 tests, 0 failures.
- `FareLatencyTest`: 2 tests, 0 failures.

### 4.2 Device verification

| Check | Status | Evidence |
|---|---|---|
| Debug APK install | PASS | Installed on `ZN5224DQ2V` |
| App launch | PASS | Dashboard loaded |
| Accessibility enabled/bound | PASS | Service enabled; Settings shows `Accessibility ready`; service running |
| Notification permission | PASS | `POST_NOTIFICATIONS: granted=true` via ADB |
| Overlay permission | PASS | `SYSTEM_ALERT_WINDOW: allow` |
| Sideload restricted settings | PASS | `ACCESS_RESTRICTED_SETTINGS: allow` required and applied |
| Settings persistence | PASS | Min fare `50.0`; platforms `rapido,uber,ola`; notifications and overlay enabled |
| Start monitoring | PASS | Dashboard `RUNNING`; overlay `RUNNING`; FGS started |
| Pause | PASS | Overlay `PAUSED`; FGS remained foreground |
| Resume | PASS | Overlay returned to `RUNNING` |
| Stop | PASS | Overlay disappeared; FGS service removed; persisted status `stopped` |
| Floating overlay | PASS | Visible over Rapido, dashboard, and background |
| Foreground-service notification | PASS | `ShyBlack - Monitoring` notification present |
| Screen-off survival | PASS | FGS remained foreground after 6 seconds locked |
| Background offer processing | NOT TESTED | No offer arrived while monitoring |
| Notification Pause/Stop actions | NOT TESTED | Controls tested through overlay, not notification buttons |
| Battery-optimization exemption | NOT GRANTED | Device idle whitelist has no ShyBlack entry |

Important Android behavior observed: `am force-stop` clears the accessibility-service enablement. Do not force-stop the app during validation; use normal `am start` or the launcher after enabling accessibility.

### 4.3 Live-offer validation

A real Rapido offer was visible at approximately 09:49:

- Fare: `₹55`
- Pickup distance: `0.3 km`
- Minimum configured: `₹50`

This offer was observed **before** monitoring was started, so it is not counted as a detection pass. After monitoring was started, Rapido displayed:

- `Low Balance - Orders will be blocked`
- `Wallet balance is low`

No new offer appeared during the monitored interval. Uber and Ola were not tested live. No eligible-offer notification was observed.

| Live scenario | Status |
|---|---|
| Rapido live offer capture | BLOCKED by Rapido low wallet balance |
| Rapido fare extraction from live offer | NOT TESTED |
| Rapido eligible notification | NOT TESTED |
| Rapido below-minimum filtering | NOT TESTED |
| Uber live offer | NOT TESTED |
| Ola live offer | NOT TESTED |
| End-to-end device latency | NOT TESTED |
| Automatic acceptance | NOT IMPLEMENTED / BLOCKED by authorization |

## 5. Performance Results

Latest `FareLatencyTest` output:

```text
THROUGHPUT extraction avg_us=126 decision avg_ns=12
LATENCY_US extraction median=132500 p95=204900 max=2714100 decision median=1000 p95=2400 max=30800 combined median=133500 p95=206600 max=2720800
```

Interpretation:

- Sustained extraction throughput: approximately `126 us` per call.
- Sustained decision throughput: approximately `12 ns` per call.
- Per-call decision p95: `2.4 ms`, within the `<10 ms` assertion.
- Per-call extraction p95 is dominated by JVM/OS scheduling and GC pauses; it is not a device end-to-end measurement.
- Device end-to-end latency from accessibility event to user notification remains unmeasured because no live offer arrived while monitoring.

## 6. Safety and Authorization

- ShyBlack does not tap or automate Accept/Match.
- The eligible-offer notification, when produced, asks the driver to return to the ride app and accept manually.
- No official Rapido/Uber/Ola authorization for automatic acceptance was identified.
- The implementation remains accessibility-text based; it does not bypass platform controls or perform unattended acceptance.
- The driver remains responsible for inspecting and accepting offers.

## 7. Build Artifact

Path:

```text
E:\Shy Black\shyblack_smart_ride_accepter\build\app\outputs\flutter-apk\app-debug.apk
```

- Size: `233,880,826` bytes
- SHA-256: `CEF936CF53FCBC39378D085631994940A00106BF7C914986405C3AF4127EFA51`
- Installed successfully on `ZN5224DQ2V`
- App version remains `1.0.0`; no version bump was made.

## 8. Remaining Issues

1. Live detection is blocked by Rapido low wallet balance; recharge or account change is required to validate live Rapido offers.
2. Uber and Ola live behavior is untested.
3. End-to-end on-device detection latency is untested.
4. Sideloaded accessibility enablement on Android 17 required `ACCESS_RESTRICTED_SETTINGS allow`; a normal user may need to use App Info > Allow restricted settings.
5. Battery-optimization exemption is not granted.
6. Release APK remains debug-signed and still includes merged `INTERNET` and `ACCESS_NETWORK_STATE` permissions from `com.google.android.datatransport:transport-backend-cct:2.3.3`.
7. Official theme colors are not fully aligned.
8. Prior `V1_DEVICE_VALIDATION_REPORT.md` is still missing.
9. An unrelated package, `com.shyblack.finance` (`v1.2.0`), is installed on the device and must not be confused with this app.

## 9. Reproduction Commands

```powershell
cd "E:\Shy Black\shyblack_smart_ride_accepter"
flutter test
flutter analyze
cd android
.\gradlew :app:testDebugUnitTest --console=plain --no-daemon
cd ..
flutter build apk --debug
```

Device setup used during validation:

```powershell
adb shell pm grant com.shyblack.shyblack_smart_ride_accepter android.permission.POST_NOTIFICATIONS
adb shell appops set com.shyblack.shyblack_smart_ride_accepter SYSTEM_ALERT_WINDOW allow
adb shell appops set com.shyblack.shyblack_smart_ride_accepter ACCESS_RESTRICTED_SETTINGS allow
adb shell settings put secure enabled_accessibility_services com.shyblack.shyblack_smart_ride_accepter/com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb install -r build\app\outputs\flutter-apk\app-debug.apk
```

## 10. Verdict

V1.1 implementation, parser fixes, automated tests, build, overlay, foreground service, and Start/Pause/Resume/Stop lifecycle: **PASS**.

Live Rapido/Uber/Ola end-to-end detection: **BLOCKED / NOT TESTED** because Rapido blocked new orders for low wallet balance and no Uber/Ola live offer was available.

Automatic acceptance: **NOT IMPLEMENTED** by design and not authorized.
