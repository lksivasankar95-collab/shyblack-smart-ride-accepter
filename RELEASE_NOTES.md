# Release Notes

Product: ShyBlack Smart Ride Accepter
Version: `1.0.0` (`versionCode=1`)
Release date: 2026-12-01
Package: `com.shyblack.shyblack_smart_ride_accepter`

## What Is New

### Dynamic minimum fare

- Any positive rupee amount, including decimals, can be configured.
- Fare comparisons use integer paise.
- Decision Rules are generated from the active minimum.
- The active minimum is persisted in SQLite and synchronised to the Android service.
- Invalid values are rejected and cannot overwrite a valid saved setting.

### Detection improvements

- Exact decimal fare extraction.
- Currency plus Accept/Match fallback for simple offer screens.
- Rejection of expired, ambiguous, unreadable, promotional, wallet, cashback, and per-kilometre amounts.
- Fingerprint-first deduplication.
- Bounded capture retries.
- Package visibility entries for Rapido, Uber, and Ola.
- Notification action label `Match in <platform>`.

### Acceptance state machine

New states:

- `IDLE`
- `OFFER_DETECTED`
- `FARE_EXTRACTED`
- `FARE_VALIDATED`
- `ELIGIBLE`
- `REJECTED`
- `UNKNOWN`
- `ACCEPTANCE_PENDING`
- `ACCEPTED_CONFIRMED`
- `ACCEPTANCE_FAILED`
- `DRIVER_ACTION_REQUIRED`
- `EXPIRED`
- `DUPLICATE`

Only a driver-reported confirmation can produce `ACCEPTED_CONFIRMED`.

### Diagnostics

- Live Diagnostics screen.
- Last accessibility event.
- Last detected platform.
- Last extracted fare and confidence.
- Last decision and reason.
- Active minimum fare.
- Persistence and notification timestamps.
- Last detection error.
- Event, detection, and decision counters.

### Database

- Database version 3.
- Additive migration only.
- New offer fields for fare paise, minimum paise, decision reason, acceptance method, attempt time, confirmation time, and failure reason.
- Existing settings and offers are preserved.

### UPI and banking safety

- Manual UPI protection pause and resume.
- Protected app list remains configurable.
- No payment-screen capture.
- No OTP, PIN, QR, balance, or account data access.
- No security-warning suppression.

## Fixes

- Decision Rules no longer show stale ₹50 examples.
- Same-fare, different-route offers are no longer dropped.
- Notification deep links no longer default to ShyBlack because of missing package visibility.
- Invalid native configuration no longer overwrites a valid saved value.
- Acceptance state is now explicit and persisted.
- Offer history now shows the active minimum, decision reason, and acceptance method.

## Automatic Acceptance

Not implemented.

No documented, permitted third-party driver acceptance API was found for Rapido, Uber, or Ola. The app uses an eligible-offer notification and manual driver confirmation. The Settings screen states that automatic acceptance is unavailable because platform policies do not authorise it.

## Build Artifacts

| Artifact | Size | SHA-256 |
|---|---|---|
| Debug APK | 196.02 MB | `5D4A7418A1FE558E2732D50046DE45DD10987CD5885C3FC0338D79F9C0D0BADB` |
| Release APK | 81.70 MB | `EA70A5E410038AE2A91E6248D8F0E90C930AA4B0D549E5DFF5BC94D8DC3B0424` |

Release signing: Android Debug certificate. The release APK is not Play Store-ready.

## Verification

- `flutter analyze`: no issues.
- Dart tests: 82 passed.
- Kotlin tests: 32 passed, 0 failures, 0 errors.
- Debug APK built and installed on `moto g57 power`, Android 17 / API 37.
- Device verification passed for launch, accessibility binding, monitoring, foreground service, overlay, minimum fare change, Decision Rules update, persistence, diagnostics, and manual UPI pause/resume.

## Known Limitations

- Live ride-offer capture was not validated with a real Rapido/Uber/Ola offer in this pass.
- Background offer processing with a live offer was not validated.
- Automatic acceptance is unavailable.
- The Google Pay safety warning observed in an earlier pass is not resolved.
- The source of the "Suspicious App Detected" warning remains unproven.
- Release APK is debug-signed.

## Upgrade Notes

- The database upgrades from version 1 or 2 to version 3 automatically.
- Existing settings, offers, and driver confirmations are preserved.
- Legacy acceptance-state values are normalised on read and during migration.
- Re-enable accessibility if Android clears it after a force-stop.
