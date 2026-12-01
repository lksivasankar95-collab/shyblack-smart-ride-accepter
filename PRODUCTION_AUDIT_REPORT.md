# Production Audit Report

Date: 2026-12-01
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
Package: `com.shyblack.shyblack_smart_ride_accepter`
App version: `1.0.0` (`versionCode=1`)
Device: `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37
Build under test: debug APK, installed on device
Toolchain: Flutter, Dart, Riverpod, SQLite, Kotlin, Android Accessibility Service

## 1. Executive Summary

The application was inspected, fixed, tested, built, and installed on a physical device.

The two primary V1.1 defects are resolved in code and covered by automated tests:

1. Minimum fare is now a single authoritative integer-paise value. It is saved in SQLite, exposed through Riverpod, synchronised to Kotlin, and used by both the Dart and Kotlin decision engines. Decision Rules are generated from the active value instead of hardcoded ₹50 examples.
2. Live detection now uses exact paise extraction, a broader but fail-closed offer-screen check, fingerprint-first deduplication, bounded capture retries, explicit acceptance states, structured diagnostics, safe database migration, and package visibility for ride-app deep links.

Automatic acceptance is not implemented. Rapido, Uber, and Ola do not provide a documented, permitted third-party driver acceptance API that this app can legally and technically invoke. The app therefore presents an eligible-offer notification and requires the driver to open the ride app and confirm acceptance. This is recorded as `DRIVER_ACTION_REQUIRED` / `ACCEPTANCE_PENDING`, never as confirmed acceptance.

Live Rapido/Uber/Ola offer capture could not be validated end to end during this pass because no real offer arrived while monitoring was running. This is a blocking test-environment limitation, not a code claim of success.

## 2. Scope and Constraints

- Preserve the existing Flutter/Kotlin architecture, database, branding, and user settings.
- Do not bypass Android security controls, application authentication, anti-automation protections, or payment-app protections.
- Do not inject clicks or gestures into ride apps or payment apps.
- Do not hide or dismiss Android or banking-app security warnings.
- Do not store or inspect OTP, PIN, password, QR, bank, account, or wallet data.
- Use integer paise for fare comparisons.
- Do not claim physical-device success from unit tests alone.
- Do not fabricate offers, screenshots, logs, or acceptance confirmations.

## 3. Existing Architecture

- Flutter UI with Riverpod state management.
- SQLite database `shyblack_smart_ride.db`, tables `settings` and `offers`.
- Kotlin `ShyBlackAccessibilityService` reads accessibility text only.
- Kotlin `MonitoringForegroundService` maintains permitted background monitoring.
- MethodChannel `com.shyblack.ride/control` links Dart and Kotlin.
- `FareParser` and `FareExtractor` extract fare text.
- `FareDecisionEngine` and Kotlin `FareExtractor.decide` apply the minimum-fare rule.
- Notification and floating overlay provide driver controls.

## 4. Findings and Root Causes

| Finding | Root cause | Resolution |
|---|---|---|
| Decision Rules kept showing ₹50 after a minimum change | Examples were hardcoded in the fare settings page | Examples are generated from the active minimum by `buildDecisionRuleExamples` |
| Fare comparison could be affected by floating-point rounding | Double rupees were compared directly | Added `lib/core/money.dart`; decision inputs are integer paise |
| Kotlin could hold stale minimum fare | Sync path passed a double only and invalid values could overwrite valid settings | Sync now sends `minimumFarePaise`; invalid sync values fall back to the previously saved paise value |
| Same-fare, different-route offers were dropped | Deduplication used fare as a duplicate key | Deduplication is fingerprint-first; fare is used only when the fingerprint is empty |
| Notification deep link could open ShyBlack instead of the ride app | Manifest lacked Android 11+ `<queries>` entries | Added all known Rapido/Uber/Ola package entries |
| Offer-screen detection missed simple screens such as fare + Accept | Offer check required stronger keywords | Added fail-closed currency + Accept fallback in both Dart and Kotlin |
| Same screen produced repeated work | Accessibility events were not consistently throttled and capture had no bounded retry | Added event throttling, 3 bounded capture attempts, and fingerprint deduplication |
| Acceptance state was too coarse | Only a driver-confirmation flag and a few states existed | Added the canonical acceptance state enum and persisted fields |
| No end-to-end timing evidence | No structured diagnostics store | Added throttled diagnostic timestamps, counts, last error, and a Diagnostics screen |
| Database migration could lose offer state | Schema lacked acceptance and decision fields | Database upgraded to version 3 with additive columns and safe state normalisation |
| Release APK was not release-signed | Release build uses the debug signing config | Documented; not changed to avoid destroying the existing signing setup |

## 5. Configuration Path

Current flow:

User input → validation → SQLite (`minimum_fare_paise`, `minimum_fare`) → repository → Riverpod → Dart decision engine → MethodChannel `syncSettings` → Kotlin `DetectionStore` → live monitoring.

- The saved minimum is the only authoritative value.
- The UI updates only after a successful save.
- New detections use the new value immediately.
- A detection already being processed keeps the settings snapshot it started with.
- Invalid input is rejected in the UI and invalid native sync values do not overwrite a valid saved value.
- Decision Rules are regenerated from the active value.

## 6. Verification Summary

| Check | Result |
|---|---|
| `flutter analyze` | PASS, no issues |
| Dart tests | PASS, 82 tests |
| Kotlin unit tests | PASS, 32 tests, 0 failures, 0 errors |
| Debug APK build | PASS |
| Release APK build | PASS |
| Debug APK install on device | PASS |
| App launch | PASS |
| Accessibility service binding | PASS |
| Monitoring start and foreground service | PASS |
| Floating control panel | PASS |
| Minimum fare change ₹35 → ₹80 on device | PASS |
| Decision Rules update on device | PASS |
| Minimum fare persistence after process restart | PASS |
| Diagnostics screen | PASS |
| Manual UPI protection pause and resume | PASS |
| Live Rapido/Uber/Ola offer capture | NOT TESTED, no live offer available |
| Automatic acceptance | NOT AVAILABLE, no permitted platform integration |

## 7. Platform Acceptance Availability

| Platform | Documented third-party driver acceptance API | Result |
|---|---|---|
| Rapido | None found in the audited project or public integration surface | Notification + manual driver action |
| Uber | None found for third-party automatic offer acceptance | Notification + manual driver action |
| Ola | None found for third-party automatic offer acceptance | Notification + manual driver action |

The app deliberately does not use hidden APIs, accessibility click injection, gesture injection, or authentication bypass. The Settings screen states `Automatic acceptance — Unavailable — platform policies do not authorise it`.

## 8. Known Limitations and Blockers

- Live offer detection was not exercised with a real Rapido/Uber/Ola offer in this pass.
- Automatic acceptance is unavailable without a documented and permitted platform interface.
- The Google Pay "Payments blocked for safety" message was previously observed. It was not suppressed or bypassed. It is not claimed fixed.
- The exact source of the user-reported "Suspicious App Detected" warning remains unproven.
- Release APK is debug-signed and is not Play Store-ready.
- Android background execution and battery restrictions remain device/OEM dependent.

## 9. Files Changed in This Pass

- `lib/core/money.dart`
- `lib/features/fare_settings/decision_rule_examples.dart`
- `lib/features/fare_settings/fare_settings_page.dart`
- `lib/features/fare_settings/settings_controller.dart`
- `lib/domain/entities/app_settings.dart`
- `lib/domain/entities/ride_offer.dart`
- `lib/domain/entities/detection_event.dart`
- `lib/domain/entities/diagnostics_snapshot.dart`
- `lib/core/database/app_database.dart`
- `lib/data/repositories/sqlite_settings_repository.dart`
- `lib/data/repositories/sqlite_ride_offer_repository.dart`
- `lib/features/fare_detection/fare_parser.dart`
- `lib/features/fare_detection/fare_decision_engine.dart`
- `lib/features/ride_history/offers_controller.dart`
- `lib/features/ride_history/ride_history_page.dart`
- `lib/features/monitoring/monitoring_controls.dart`
- `lib/features/diagnostics/diagnostics_page.dart`
- `lib/core/services/native_bridge.dart`
- `android/app/src/main/AndroidManifest.xml`
- `android/app/src/main/kotlin/.../database/DetectionStore.kt`
- `android/app/src/main/kotlin/.../platform/FareExtractor.kt`
- `android/app/src/main/kotlin/.../accessibility/ShyBlackAccessibilityService.kt`
- `android/app/src/main/kotlin/.../service/NotificationHelper.kt`
- `android/app/src/main/kotlin/.../MainActivity.kt`
- Dart and Kotlin test files listed in `TEST_RESULTS.md`
