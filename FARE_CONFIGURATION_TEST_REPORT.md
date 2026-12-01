# Fare Configuration Test Report

Date: 2026-12-01
Device: `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37
App: `com.shyblack.shyblack_smart_ride_accepter` `1.0.0`

## 1. Canonical Rule

Eligibility is evaluated in integer paise:

```text
eligible = detectedFarePaise >= configuredMinimumFarePaise
```

Below minimum → `IGNORED` / rejected internally.
Exactly equal → `ELIGIBLE`.
Above minimum → `ELIGIBLE`.
Missing, unreadable, ambiguous, low-confidence, or invalid configuration → rejected.

## 2. Mandatory Fare Matrix

The following was executed in Dart `fare_decision_engine_test.dart` and Kotlin `FareExtractorTest.kt`.

| Minimum | Detected | Expected | Dart | Kotlin |
|---|---|---|---|---|
| ₹30.00 | ₹29.99 | REJECT | PASS | PASS |
| ₹30.00 | ₹30.00 | ELIGIBLE | PASS | PASS |
| ₹30.00 | ₹30.01 | ELIGIBLE | PASS | PASS |
| ₹50.00 | ₹49.99 | REJECT | PASS | PASS |
| ₹50.00 | ₹50.00 | ELIGIBLE | PASS | PASS |
| ₹50.00 | ₹50.01 | ELIGIBLE | PASS | PASS |
| ₹80.00 | ₹79.99 | REJECT | PASS | PASS |
| ₹80.00 | ₹80.00 | ELIGIBLE | PASS | PASS |
| ₹80.00 | ₹80.01 | ELIGIBLE | PASS | PASS |
| ₹100.00 | ₹99.99 | REJECT | PASS | PASS |
| ₹100.00 | ₹100.00 | ELIGIBLE | PASS | PASS |
| ₹100.00 | ₹100.01 | ELIGIBLE | PASS | PASS |

The Dart test is named `mandatory paise matrix for configured minimums`.
The Kotlin test is named `mandatory paise matrix for configured minimums`.

## 3. Dynamic Decision Rules

Decision examples are generated, not hardcoded.

Generator output for ₹80:

| Example | Result |
|---|---|
| ₹35.00 | Below minimum / IGNORED |
| ₹49.99 | Below minimum / IGNORED |
| ₹79.99 | Below minimum / IGNORED |
| ₹80.00 | Equal to minimum / ELIGIBLE |
| ₹80.01 | Above minimum / ELIGIBLE |
| ₹120.00 | Above minimum / ELIGIBLE |
| Unreadable | REJECTED |

Device verification:

- The app started with the previously saved minimum ₹35.
- The Fare settings screen showed `₹4.99`, `₹34.99`, `₹35`, `₹35.01`, `₹75`, and `Unreadable`.
- The minimum was changed on the device from ₹35 to ₹80 through the Fare settings form.
- The snackbar confirmed `Minimum fare saved: ₹80. New detections use it immediately.`
- The active minimum card and floating overlay updated to ₹80.
- Decision Rules changed to `₹35`, `₹49.99`, `₹79.99` and the new boundaries.

## 4. Persistence

| Check | Result | Evidence |
|---|---|---|
| SQLite `minimum_fare_paise` saved | PASS | `8000` |
| SQLite `minimum_fare` saved | PASS | `80.00` |
| Database schema version | PASS | `3` |
| Native preference paise | PASS | `minimum_fare_paise=8000` |
| Native preference rupee | PASS | `minimum_fare=80.0` |
| Restart persistence | PASS | Dashboard showed ₹80 after force-stop and relaunch |
| Old float-to-paise migration | PASS | Loader reads paise first, falls back to float |
| Version 1 database migration | PASS | Dart persistence test passed |
| Invalid minimum rejected by UI | PASS | Form validation rejects empty, non-numeric, non-positive, and over-limit values |
| Invalid native sync does not overwrite valid value | PASS by code inspection | `saveSettings` falls back to previously saved paise |

## 5. Synchronisation

Path verified in code:

User input → validation → SQLite → repository → Riverpod → Dart engine → `syncSettings` → Kotlin `DetectionStore` → live monitoring.

The MethodChannel now sends both `minimumFare` and `minimumFarePaise`.
Kotlin stores both and the service reads the paise value first.
A detection already in progress uses the settings snapshot that was loaded for that event.

## 6. Invalid and Unreadable Inputs

| Input | Result |
|---|---|
| Missing fare | Rejected |
| Empty screen text | Rejected |
| NaN / Infinity | Rejected |
| Zero or negative fare | Rejected |
| Low confidence | Rejected |
| Ambiguous primary fares | Rejected |
| Expired offer signal | Rejected |
| Non-offer screen | Manual review / no eligible decision |
| Invalid minimum | Rejected as invalid configuration |
| Per-kilometre rate | Rejected |
| Promotional amount | Not selected as fare |
| Wallet / cashback amount | Rejected by negative keywords |

## 7. Test Execution

```text
flutter test --reporter compact
00:27 +82: All tests passed!
```

Relevant Dart files:

- `test/fare_decision_engine_test.dart`
- `test/fare_parser_test.dart`
- `test/decision_rule_examples_test.dart`
- `test/persistence_test.dart`

Relevant Kotlin tests:

- `android/app/src/test/.../platform/FareExtractorTest.kt`

Result: 32 Kotlin tests, 0 failures, 0 errors.

## 8. Limitations

The live decision path was not exercised with a real ride offer because no offer arrived while monitoring was running. The fare configuration, decision engine, persistence, and native sync were verified through automated tests and device UI checks.
