# Uber Auto Accept Result

Prepared: 2026-12-08
Objective: Determine whether Production Auto Accept actually accepts a live
Uber offer end-to-end.

## Result: BLOCKED — NOT EXECUTED

No live Uber acceptance test was run. The prerequisite for the authorized test
is not available, and the code path cannot reach dispatch even if a qualifying
offer were processed.

## Why the test was not executed

1. **Target device not attached.** `adb devices -l` returns no devices
   (`List of devices attached` with an empty list). The previously used device
   `ZN5224DQ2V` is not present. The persisted Production Auto Accept flag lives
   only in the app's on-device `SharedPreferences`; with no device it cannot be
   verified before the test, after a restart, or during offer processing.
   Per the task's flag rule (step 2), this alone requires **BLOCKED**.
2. **No deliberately selected authorized offer.** Uber offers arrive ad hoc
   from the platform; the production path has no "select this offer" hook — it
   auto-dispatches any offer that passes the filters. A live production run
   would therefore risk accepting an arbitrary offer, which the task
   explicitly forbids ("Do not accept arbitrary incoming offers").
3. **Even with device + offer, dispatch is unreachable** (see next section).

## Exact condition that blocks actual acceptance

The hard blocker is the mandatory pickup-distance gate inside
`AutoAcceptPolicy.evaluate` (`android/.../accessibility/AutoAcceptPolicy.kt:55-66`):

```kotlin
val pickupDistanceAvailable = pickupDistanceKm != null &&
    pickupDistanceKm.isFinite() &&
    pickupDistanceKm > 0.0
val pickupWithinLimit = pickupDistanceAvailable &&
    !PickupDistancePolicy.exceedsLimit(pickupDistanceKm, maxPickupDistanceKm)
val decision = eligible &&
    validFare &&
    platformSupported &&
    pickupWithinLimit &&   // <-- requires a known pickup distance
    !offerExpired &&
    decisionEnabled &&
    !duplicate
```

- `decisionEnabled` is the persisted Production flag (`ShyBlackAccessibilityService.kt:1130-1134`).
- But `pickupDistanceKm` is `null` in live detection (`DISTANCE_NOT_VISIBLE`):
  the Uber OCR crop is the bottom sheet only, the route/pickup region is above
  the crop, and the only `km` token present (`₹13.01/km`) is `earningPerKm`,
  not pickup.
- Therefore `pickupDistanceAvailable=false` ⇒ `pickupWithinLimit=false` ⇒
  `autoAcceptDecision=false` ⇒ `dispatchResult="not_reached"`
  (`AutoAcceptPolicy.kt:89-97`) and the service calls `abandon()` without any
  tap (`ShyBlackAccessibilityService.kt:1295-1297`).
- The distance is mandatory: there is no code path that treats a missing
  distance as "pass". It is never invented or bypassed.

## Secondary observations (not the first blocker)

- Uber action-target resolution does work today (`actionTarget=true`,
  `action=MATCH`) via OCR, and the app would use an accessibility
  `ACTION_CLICK` on the node (`ShyBlackAccessibilityService.kt:1753-1809`) or
  `dispatchGesture` on the OCR bounds (`:1811-1875`). This is Android
  accessibility automation, not a platform-sanctioned acceptance API; the
  platforms do not publish/authorize such a mechanism, so platform
  authorization for automated acceptance is **unclear** (a stop condition).
- Acceptance confirmation is heuristic text matching
  (`AcceptanceConfirmationPolicy` / `verifyAcceptAction`,
  `ShyBlackAccessibilityService.kt:1885-1920`), useful as evidence but not
  proof by itself.

## Outcome

| Field | Value |
| --- | --- |
| Platform | Uber |
| Production flag verified TRUE | **NOT VERIFIED** (no device) |
| Offer deliberately selected | **NO** |
| Decision | **NOT REACHED** (would be `false` via mandatory pickup gate) |
| Dispatch | **NOT REACHED** |
| Platform response | none (no action) |
| Accepted state | **NO** |
| Outcome category | **BLOCKED** (prerequisite); pipeline-level would be decision-false by the mandatory pickup filter |

## Uber answer

Uber did **not** accept a test offer. No test was executed because the device
is unavailable and the persisted flag cannot be verified; and the acceptance
decision is structurally forced to `false` whenever pickup distance is
unavailable.
