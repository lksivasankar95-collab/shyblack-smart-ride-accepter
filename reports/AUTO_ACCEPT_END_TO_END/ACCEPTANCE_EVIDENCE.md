# Acceptance Evidence

Prepared: 2026-12-08
Scope: evidence collected for the Production Auto Accept end-to-end
verification. No commit, no push, no code changes.

## Actions performed

- Read-only source inspection of the acceptance pipeline.
- Read-only `adb devices -l` / `adb start-server` device checks.
- No taps, gestures, dispatches, settings writes, installs, or commits were
  performed.

## Device prerequisite evidence

```
$ adb devices -l
List of devices attached
                       <empty>

$ adb start-server ; adb devices -l
List of devices attached
                       <empty>
```

Result: no Android device/transport is available. The production flag cannot be
read from the device, and no live offer can be processed.

## Persisted-flag evidence (source of truth)

- Stored in app `SharedPreferences` under `KEY_AUTOMATIC_ACCEPTANCE`, default
  `false`: `android/.../database/DetectionStore.kt:367-368`.
- Read into `Settings.automaticAcceptanceEnabled` at
  `DetectionStore.kt:367-368`, written only via `saveSettings`
  (`DetectionStore.kt:430`).
- Consumed as the production authorization:
  `decisionEnabled = productionEnabled` (`AutoAcceptPolicy.kt:28-32`) and
  `realActionsAuthorized = productionEnabled` (`AutoAcceptPolicy.kt:34-38`),
  wired at `ShyBlackAccessibilityService.kt:1129-1134,1159-1163`.
- Exposed to UI/diagnostics as `productionAutoAcceptEnabled`
  (`MainActivity.kt:318,344,405`).
- Independent verification would require reading device prefs (app is not
  debuggable; no root) or the on-device UI. **Not possible with no device.**

## Pipeline evidence (code)

| Stage | Location | Behavior |
| --- | --- | --- |
| Setting → decision enable | `AutoAcceptPolicy.kt:28-32` | production flag is the only production authorization |
| Eligibility | `ShyBlackAccessibilityService.kt:1070-1120` | fare/expiry/pickup-limit |
| **Decision gate** | `AutoAcceptPolicy.kt:51-81` | `decision` requires `pickupWithinLimit` → requires a known positive pickup distance |
| Dispatch result | `AutoAcceptPolicy.kt:89-97` | `not_reached` when decision false; `no_action_target` when no target |
| Real action | `ShyBlackAccessibilityService.kt:1265-1297` | `ACTION_CLICK` node or `dispatchGesture`, else `abandon()` |
| Confirmation | `ShyBlackAccessibilityService.kt:1885-1920` | heuristic text match → `acceptedConfirmed` |

## Live evidence from prior windows (not this run)

Referenced from committed evidence, not re-captured here:

- `evidence/dual_platform_20261208_081958/live_logcat.txt`: 48/48 detections
  `pickupKm=null`, `pickupStatus=DISTANCE_NOT_VISIBLE`; Uber `actionTarget=true`
  17/17; Rapido `actionTarget=false` 25/25; all `decision=false`.
- `evidence/dual_platform_20261208_081958/rapido_foreground2.xml`: Rapido
  clickable nodes empty/NAF.
- `evidence/dual_platform_20261208_081958/uber_foreground.xml`: OCR-based Uber
  offer (MATCH label), no pickup line in crop.

These are consistent with the code-level gate but are **not** acceptance proof.

## Acceptance proof check

| Required proof item | Available? |
| --- | --- |
| Offer ID / anonymized id | No (no live offer) |
| Detection timestamp (this test) | No |
| Parsed details (this test) | No |
| Production flag verified TRUE | No (no device) |
| Eligibility decision | No |
| Authorization result | No |
| Target resolution result | No |
| Dispatch timestamp/result | No |
| Platform response | No |
| Actual accepted-state evidence | **No** |
| Outcome | **BLOCKED / NOT TESTED** |

## Conclusion

There is **zero** evidence of platform acceptance. The only defensible outcome
is that the end-to-end test could not run, and the code path is additionally
gated so it cannot reach dispatch while pickup distance is unavailable.
