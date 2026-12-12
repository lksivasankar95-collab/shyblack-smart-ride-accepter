# Minimum Fare Mismatch: Root Cause and Fix (2026-12-12)

- **Dashboard ₹42**: Flutter `AppSettings.minimumFare` ← SQLite `settings.minimum_fare_paise` (the user's saved value). It is synced to Android as `minimumFarePaise` → `DetectionStore` pref `minimum_fare_paise` = 4200 (REAL DEVICE prefs).
- **Notification ₹50**: `RapidoConfig.DEFAULT_MINIMUM_FARE_PAISE = 5_000L`, a hidden Rapido-only default introduced in commit `9db2d1c`. `PlatformLimits.forPlatform` replaced the configured minimum with it for Rapido in `ShyBlackAccessibilityService.evaluateAndRecord`, and the notification received `limits.minimumFarePaise`. REAL DEVICE logs from the same window: Rapido `minimumPaise=5000` (13 lines), Uber `minimumPaise=4200`.
- The same override forced Rapido's pickup limit to a hidden **2.0 km** while 3.0 km was saved.
- Not a stale database value, not a sync or restart problem.

## Fix
- Removed `platform/RapidoConfig.kt` (`RapidoConfig`, `PlatformLimits`), `DetectionStore.loadRapidoConfig/setRapidoLimits`, the `rapido_minimum_fare_paise` / `rapido_max_pickup_km` keys and the debug intent.
- The service again uses only `settings.minimumFarePaise` / `settings.maxPickupDistanceKm` for every platform: evaluation, the OCR pre-check, decision, logs and the notification. These lines are identical to the pre-9db2d1c code. The Rapido exit-frame fix and target diagnostics are kept.
- `NotificationHelper.eligibleOfferFacts` was extracted (identical text) so the sentence can be unit-tested.

## Tests (UNIT)
- flutter analyze clean; Flutter 302/302; Kotlin 434/434 (`logs/`).
- New `MinimumFareConsistencyTest.kt` (7):
  - ₹41.99/₹42/₹74 and ₹49.99/₹50/₹74 boundaries for Rapido, Uber and Ola;
  - the exact notification text for ₹42 and ₹50;
  - ₹42→₹50→₹42;
  - Rapido pickup follows the saved limit;
  - a source guard: no platform-specific minimum source exists.
- New `test/minimum_fare_consistency_test.dart` (5): persistence across restart, the value sent to Android, paise precision, missing and invalid values, and the v7 reopen.
- 3 tests of the removed Rapido config were dropped.

## Not done (usage limit)
REAL DEVICE validation: NOT VERIFIED. Remaining loading placeholders: the dashboard shows `?? 50` only while settings load; native defaults of ₹50 apply only when nothing was ever saved.
