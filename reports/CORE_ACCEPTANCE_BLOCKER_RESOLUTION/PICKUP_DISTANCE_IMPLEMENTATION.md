# Pickup Distance Implementation

Prepared: 2026-12-08
Scope: status-aware pickup extraction across the shared Kotlin/Dart pipeline.

## Contract

Every extraction attempt now yields one of four explicit statuses:

| Status | Meaning | `distanceKm` |
| --- | --- | --- |
| `KNOWN_DISTANCE` | A positive, finite pickup distance was read | value |
| `DISTANCE_NOT_VISIBLE` | No pickup label/distance in the inspected text | `null` |
| `EXTRACTION_FAILED` | A pickup section/field existed but no usable value could be formed | `null` |
| `INVALID_DISTANCE` | A distance token was visible but non-positive / malformed | `null` |

`PickupDistanceResult` also carries `source` = `extracted` | `text` | `none`.

Hard guarantees:

- A missing reading is never coerced to `0`.
- The drop/trip distance is never used as the pickup distance.
- A per-kilometre earning rate (`₹13.01/km`, `13.01 km / km`) is never used as
  the pickup distance.
- `KNOWN_DISTANCE` is only returned for a finite value `> 0`.

## Kotlin changes

`android/.../accessibility/PickupDistancePolicy.kt`

- Added `PickupDistanceStatus` and `PickupDistanceResult`.
- Added `resolveResult(text, extractedPickupDistance)`; `resolve()` and
  `fromText()` remain as backward-compatible wrappers returning the value.
- Unit support: `km`, `kms`, `kilometre(s)`, `kilometer(s)`, Tamil `கி.மீ`
  and `கிலோமீட்டர்`.
- Per-km guard: candidate matches whose trailing context starts with `/` or
  `per` are skipped in both `parseKm` and the labelled-pickup scan.
- Label anchor preserved (`pickup|pick up|pick-up`), so bare `Drop 6 km` is
  still rejected.

`android/.../accessibility/ShyBlackAccessibilityService.kt`

- `evaluateAndRecord` now uses `PickupDistancePolicy.resolveResult(...)`.
- Diagnostics line now includes `pickupStatus=<STATUS>` and
  `pickupSource=<source>` next to `pickupKm` (which is unchanged and still
  `null` when unknown).
- Pickup eligibility/auto-accept logic continues to use the numeric value, so
  an unknown distance still blocks auto-accept rather than defaulting to 0 km.

## Dart parity

`lib/features/fare_detection/pickup_distance.dart`

- Added `PickupDistanceStatus` and `PickupDistanceResult`.
- Added `resolveResult`, `resolve`, Tamil units, per-km guard; `parseKm` and
  `fromText` keep their signatures.

## Expected live behaviour with current evidence

For the captured Uber crop the route/pickup line is absent, so the new
diagnostic will read:

```
pickupKm=null pickupStatus=DISTANCE_NOT_VISIBLE pickupSource=none
```

This is correct and safe. Reaching `KNOWN_DISTANCE` in production requires
capturing the pickup/route region; that is a separate crop change and was not
enabled here.

## Tests added

Kotlin (`PickupDistancePolicyTest`, 15 tests total):

- known text distance; extracted wins over text
- `DISTANCE_NOT_VISIBLE` when no pickup label is present
- per-km rate is never treated as pickup
- drop distance ignored
- Tamil `கி.மீ` parsed
- `INVALID_DISTANCE` for `0 km`
- `EXTRACTION_FAILED` for a malformed extracted field
- `INVALID_DISTANCE` for a malformed extracted token

Dart (`test/pickup_distance_test.dart`, new `PickupDistance status` group):
same matrix, 9 new cases.

## Files touched

- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/PickupDistancePolicy.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/PickupDistancePolicyTest.kt`
- `lib/features/fare_detection/pickup_distance.dart`
- `test/pickup_distance_test.dart`
