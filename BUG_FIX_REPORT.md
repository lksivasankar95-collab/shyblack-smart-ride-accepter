# Bug Fix Report

Date: 2026-12-01
Build: debug and release, app version `1.0.0`

## 1. Dynamic Minimum Fare Was Not Reactive

### Symptom

After changing the minimum fare, Decision Rules continued to display examples based on ₹50.

### Root cause

The fare settings screen contained a static list of examples. The saved value was not used to generate the displayed rules.

### Fix

- Added `lib/features/fare_settings/decision_rule_examples.dart`.
- Examples are generated from the active minimum:
  - `minimum - ₹45.00`
  - `minimum - ₹30.01`
  - `minimum - ₹0.01`
  - `minimum`
  - `minimum + ₹0.01`
  - `minimum + ₹40.00`
  - Unreadable / rejected
- `fare_settings_page.dart` now renders `buildDecisionRuleExamples(current)`.

### Verification

- ₹35 device state showed ₹4.99, ₹34.99, ₹35.00, ₹35.01, ₹75.00, Unreadable.
- ₹80 device state showed ₹35.00, ₹49.99, ₹79.99 and the expected boundaries.

## 2. Floating-Point Fare Comparison

### Symptom

Decimal boundaries such as ₹79.99 versus ₹80.00 could be affected by binary floating-point representation.

### Root cause

The decision path compared `double` rupee values.

### Fix

- Added `lib/core/money.dart` with `rupeesToPaise`, `paiseToRupees`, `formatRupees`, and `formatPaise`.
- `FareExtraction` and Kotlin `FareReading` now carry `farePaise`.
- Dart `FareDecisionEngine.evaluateFare` accepts `farePaise` and `minimumFarePaise`.
- Kotlin `FareExtractor.decide` has an integer-paise overload.
- Database stores `minimum_fare_paise` and `fare_paise`.

### Verification

The mandatory matrix passes for ₹30, ₹50, ₹80, and ₹100 at `-₹0.01`, exact, and `+₹0.01`.

## 3. Stale or Invalid Native Configuration

### Symptom

The Kotlin service could receive a rounded or invalid minimum, and an invalid sync could overwrite a valid saved value.

### Root cause

The native sync passed only a `double`; `saveSettings` fell back to the default when input was invalid.

### Fix

- MethodChannel now sends `minimumFarePaise`.
- Kotlin `DetectionStore.loadSettings` reads the paise key first and migrates from the old float key.
- `saveSettings` keeps the previously saved paise value when the incoming value is invalid.
- `MainActivity.syncSettings` passes both the rupee and paise values.

### Verification

The native preference file contained `minimum_fare_paise=8000` and `minimum_fare=80.0` after a device change.

## 4. Same-Fare Offers Were Deduplicated Incorrectly

### Symptom

Two different offers with the same fare could be treated as duplicates.

### Root cause

The deduplication path used a fare fallback even when a fingerprint existed.

### Fix

- `SqliteRideOfferRepository.existsRecent` checks the fingerprint first.
- Fare is used only when the fingerprint is empty.
- `DetectionStore.addPending` checks only the fingerprint within the 30-second window.

### Verification

`keeps same-fare offers with different fingerprints` passes.

## 5. Ride-App Deep Link Opened ShyBlack

### Symptom

The eligible-offer notification action could open ShyBlack instead of the ride app.

### Root cause

Android 11+ package visibility rules require `<queries>` entries. The manifest had none for ride packages.

### Fix

- Added `<queries>` entries for known Rapido, Uber, and Ola packages.
- `NotificationHelper.resolveRidePackage` tries known package aliases.

### Verification

Manifest inspection confirms the package entries. A live notification action was not exercised with a real offer in this pass.

## 6. Offer Detection Was Too Narrow

### Symptom

Simple offer screens containing a currency amount and an Accept/Match control were not always recognised.

### Root cause

The offer-screen check required a strong keyword or a higher indicator count.

### Fix

- Both Dart and Kotlin now accept `currency signal + control` as a fail-closed fallback.
- Negative keywords, ambiguous fares, low confidence, and expired signals still reject.

### Verification

Dart and Kotlin tests cover currency + Accept fallback and decimal fares.

## 7. Repeated Accessibility Events and Single Capture Attempt

### Symptom

The same screen could be processed repeatedly, and a single unavailable root node could lose the offer.

### Root cause

Fare-specific deduplication and no bounded capture retry.

### Fix

- Removed fare-only deduplication.
- Capture retries up to 3 times at 350 ms intervals.
- Event diagnostics are throttled to 1 second.
- Fingerprint deduplication remains the duplicate guard.

## 8. Acceptance State Was Ambiguous

### Symptom

The app could not clearly distinguish detected, extracted, eligible, pending, confirmed, failed, and driver-action-required states.

### Root cause

The data model had only a driver-confirmation flag and a small state enum.

### Fix

- Added canonical `AcceptanceState` values:
  `IDLE`, `OFFER_DETECTED`, `FARE_EXTRACTED`, `FARE_VALIDATED`, `ELIGIBLE`, `REJECTED`, `UNKNOWN`, `ACCEPTANCE_PENDING`, `ACCEPTED_CONFIRMED`, `ACCEPTANCE_FAILED`, `DRIVER_ACTION_REQUIRED`, `EXPIRED`, `DUPLICATE`.
- Persisted state, decision reason, active minimum, acceptance method, attempt time, confirmation time, and failure reason.
- Legacy state names are normalised on read and migration.
- Only driver-reported confirmation produces `ACCEPTED_CONFIRMED`.

## 9. No Structured Diagnostics

### Symptom

No reliable way to see whether an offer event reached detection, extraction, decision, persistence, and notification.

### Root cause

No diagnostic timestamps or counters were stored.

### Fix

- Added Kotlin diagnostic storage with event, detection, extraction, decision, persistence, and notification timestamps.
- Added a Dart `DiagnosticsSnapshot` model and a live Diagnostics screen.
- Added last error, totals, and total duration.

## 10. Database Schema Did Not Store the Full Decision Context

### Symptom

Offer history could not show the active minimum, decision reason, acceptance method, attempt time, confirmation time, or failure reason.

### Root cause

The schema stopped at a basic acceptance state.

### Fix

- Database version 3 adds:
  `fare_paise`, `minimum_fare_paise`, `decision_reason`, `acceptance_method`, `acceptance_attempted_at`, `confirmation_at`, `failure_reason`.
- Migration is additive and normalises old state values.
- A version 1 migration test passes.

## 11. Release Signing

### Status

The release APK is signed with the Android Debug certificate. This was not changed because a production keystore was not provided and replacing the signing configuration would be destructive. The release APK is not Play Store-ready.

## 12. Not Fixed / Blocked

- Live Rapido/Uber/Ola offer detection could not be validated with a real offer in this pass.
- Automatic acceptance cannot be implemented without a documented and permitted platform interface.
- The Google Pay safety warning was not bypassed and is not claimed fixed.
- The source of the "Suspicious App Detected" warning remains unproven.
