# Rapido Auto Accept Result

Prepared: 2026-12-08
Objective: Determine whether Production Auto Accept actually accepts a live
Rapido Captain offer end-to-end.

## Result: BLOCKED — NOT EXECUTED

No live Rapido acceptance test was run. The prerequisite is unavailable, and
two independent pipeline gates prevent acceptance.

## Why the test was not executed

1. **Target device not attached.** `adb devices -l` returns an empty device
   list; `ZN5224DQ2V` is absent. The persisted Production Auto Accept flag is
   on-device only and cannot be verified before/after restart/during
   processing. Per step 2 this requires **BLOCKED**.
2. **No deliberately selected authorized offer.** Rapido offers arrive ad hoc;
   there is no per-offer selection hook, so a live production run risks
   accepting an arbitrary offer (forbidden).
3. **Platform authorization is unclear** for an automated accept gesture
   (accessibility automation, not a Rapido-sanctioned API).

## Exact conditions that block actual acceptance

### Primary: mandatory pickup-distance gate (same as Uber)

`AutoAcceptPolicy.evaluate` (`android/.../accessibility/AutoAcceptPolicy.kt:55-66`)
requires `pickupWithinLimit`, which requires a known positive pickup distance.
Rapido exposes no pickup distance in its accessibility tree (Compose nodes with
empty text/desc), so `pickupDistanceKm=null` ⇒ `pickupWithinLimit=false` ⇒
`autoAcceptDecision=false` ⇒ `dispatchResult="not_reached"` and `abandon()`
(`ShyBlackAccessibilityService.kt:1295-1297`).

### Secondary: no resolvable Rapido accept target

Even if the decision were `true`, dispatch requires `hasActionTarget`
(`ShyBlackAccessibilityService.kt:1148`) and would otherwise end as
`dispatchResult="no_action_target"` (`AutoAcceptPolicy.kt:94-95`).
Rapido evidence: `actionTarget=false` for 25/25 live detections; a read-only
`uiautomator dump` of `.../.preorder.multi.presentation.activity.OrderAcceptanceActivity`
showed 37 nodes, 0 content-descriptions, only framework/app root resource-ids,
and clickable nodes as empty NAF `android.view.View` inside a `ComposeView`.
There is no stable, current, unambiguous target. Guessing coordinates is
forbidden.

## Interaction mechanism

Had a target existed, the app would use accessibility `ACTION_CLICK`
(`ShyBlackAccessibilityService.kt:1753-1809`) or `dispatchGesture`
(`:1811-1875`), followed by heuristic confirmation
(`:1885-1920`). This is not an officially permitted Rapido acceptance
mechanism, so the platform-authorization stop condition applies.

## Outcome

| Field | Value |
| --- | --- |
| Platform | Rapido Captain |
| Production flag verified TRUE | **NOT VERIFIED** (no device) |
| Offer deliberately selected | **NO** |
| Decision | **NOT REACHED** (would be `false` via mandatory pickup gate) |
| Dispatch | **NOT REACHED** (secondary: `TARGET_NOT_FOUND`) |
| Platform response | none (no action) |
| Accepted state | **NO** |
| Outcome category | **BLOCKED** (prerequisite); pipeline gates: decision-false (pickup) and, independently, `TARGET_NOT_FOUND` |

## Rapido answer

Rapido did **not** accept a test offer. No test was executed: no device, no
verifiable flag, no deliberately selected offer, no stable accept target, and
the decision gate is forced `false` by the mandatory pickup filter.
