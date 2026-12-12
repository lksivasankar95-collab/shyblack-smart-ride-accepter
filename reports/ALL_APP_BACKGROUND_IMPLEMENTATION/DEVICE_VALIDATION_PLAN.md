# Device Validation Plan

**Preconditions:**
- Install the project build (`adb install -r`, keeps data). Needs your approval.
- Confirm `auto_accept_test_mode=true` and `real_platform_actions_allowed=false` before every step.
- **No taps are sent by the operator or the app.** Use only offers that arrive naturally.
- Unplug USB or keep `stay_on_while_plugged_in=0` for screen-off steps. Use logcat `ShyBlackDiag` and `getDeviceReport` (`screenContext`, `monitoringState`).
- Never use `uiautomator dump`: it unbinds the a11y service on this phone.

| # | Step | Pass criterion (REAL DEVICE evidence required) |
|---|---|---|
| V1 | Open ShyBlack after install | `monitoringState=MONITORING_ACTIVE`; pill "MONITORING" |
| V2 | Disable a11y in Settings, return | ACCESSIBILITY_DISABLED; pill not "MONITORING"; re-enable → ACTIVE |
| V3 | Revoke notifications | PERMISSION_MISSING; restore |
| V4 | With Chrome, WhatsApp, YouTube, Instagram and the Dialer each in front, wait for a natural ride offer | `detect offerId=… screen=on` per app; offer visible in test results. Record the foreground app category only |
| V5 | Lock the phone (screen on, keyguard) and wait for an offer | `screen=locked` detection, or a documented failure reason |
| V6 | Screen off ≥ 10 min, on battery, wait for an offer | `off.ride_event` / `off.detection_*` counts > 0 **with screen off at that time**; if the ride app woke the screen, record as `screen=on` |
| V7 | 30 min in ordinary apps, no ride activity | event count and battery delta; decide on narrowing `packageNames` |
| V8 | Swipe ShyBlack from recents; then force-stop | after swipe: still ACTIVE; after force-stop: ACCESSIBILITY/PROCESS state reported, no false ACTIVE |
| V9 | Reboot | service restored; state ACTIVE after unlock |
| V10 | Repeat V1–V9 on each additional device | separate matrix row per device |

Each step is recorded with: manufacturer/model, API, app version, permissions, a11y, FGS, battery, foreground-app category, screen state, detection outcome and failure reason.
