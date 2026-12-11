# Implementation Roadmap

Nothing here is implemented yet. Each step needs approval, then unit tests, a release build, an in-place install, and live verification on genuine offers.

| # | Change | Why | Legitimate? | Verification |
|---|---|---|---|---|
| 1 | **Call-state gate.** Block dispatch while `TelephonyManager`/`TelecomManager` reports ringing or off-hook. Log `accept-dispatch-blocked reason=phone_call_active`. Needs `READ_PHONE_STATE`, or `TelecomManager.isInCall` with fallback to `AudioManager.mode`. | G1 | yes (safety) | UNIT policy test; REAL DEVICE: an offer during a call shows `phone_call_active` |
| 2 | **Dispatch-time re-confirmation.** Re-read the target (window list plus a pixel or node check) immediately before `dispatchGesture`, and abort if it is older than about 100 ms or missing. | G2 | yes (safety) | UNIT; REAL DEVICE: no `input_interaction` with an empty app target after dispatch |
| 3 | **Per-platform interaction mode.** Uber is fixed to MANUAL; Rapido and Ola default to MANUAL. The Settings UI and the `AutoAcceptPolicy` input change to match. | G3/G7 | yes | UNIT; REAL DEVICE: an Uber offer shows `dispatch=manual_only` and no gesture |
| 4 | **Manual workflow polish.** Show the green highlight in MANUAL mode for every platform; the heads-up "Open {platform}"; a "ride passed your filters" sound. Record `DRIVER_MANUAL` when the card disappears after a highlight. That outcome stays "unverified acceptance" unless confirmation signals are seen. | G5 | yes | REAL DEVICE screenshots (ride app only) |
| 5 | **PlatformAdapter refactor.** Move the Uber engine behind the interface; add Rapido and Ola adapters with layouts captured from genuine offers. | G4/G8 | yes | UNIT fixtures from real captures (rider addresses redacted) |
| 6 | **Rapido live proof.** One genuine offer with AUTO opted in (driver authorization required) through `ACTION_CLICK` on the exposed node. PASS only on an independently confirmed accepted ride. | classification | yes, if Rapido accepts standard a11y input | REAL DEVICE logs plus confirmation screen |
| 7 | **Ola live capture** once the account is active. Same steps as 5–6. | classification | yes | REAL DEVICE |
| 8 | **Optional controlled experiment.** On a ShyBlack-owned debug view with `setAccessibilityDataSensitive(YES)`, confirm that API 37 drops non-tool gestures. | confirms the mechanism | yes (own app only) | debug build only |

**Will not be implemented:**
- `isAccessibilityTool`;
- fake touches, root, `input`/`sendevent`/uinput injection;
- 1 ms or other touch-validation evasion strokes;
- retries or rapid tapping;
- notification-action acceptance;
- reverse-engineering platform apps.
