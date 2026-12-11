# Device Permission and Service Report (REAL DEVICE, ZN5224DQ2V)

All values below come from `dumpsys` / `settings` / `appops` output (`logs/permissions.txt`), not from the app UI.

## Before (fresh install, 2026-12-11 05:56)
| Item | State |
|---|---|
| `enabled_accessibility_services` | empty |
| POST_NOTIFICATIONS | `granted=false` |
| SYSTEM_ALERT_WINDOW (appops) | default (not allowed) |
| Battery-optimization whitelist | not listed |
| FOREGROUND_SERVICE / _SPECIAL_USE | granted (install-time) |

## Actions taken over ADB (ShyBlack's own permissions only; 05:56:13)
```
pm grant <pkg> android.permission.POST_NOTIFICATIONS            rc=0
appops set <pkg> SYSTEM_ALERT_WINDOW allow                     rc=0
dumpsys deviceidle whitelist +<pkg>                             Added
settings put secure enabled_accessibility_services <pkg>/<pkg>.accessibility.ShyBlackAccessibilityService
settings put secure accessibility_enabled 1
```
(The accessibility list was empty beforehand, so no other service was displaced.)

## After (verified)
| Item | Evidence | Result |
|---|---|---|
| AccessibilityService enabled **and bound** | `dumpsys accessibility` → `Bound services:{Service[label=ShyBlack Smart Ride Accepter … capabilities=129 …]}` | PASS |
| Capabilities | 129 = retrieve window content (1) + take screenshot (128); **no gesture capability (32)** | as designed |
| Notifications | `POST_NOTIFICATIONS: granted=true` | PASS |
| Overlay | `SYSTEM_ALERT_WINDOW: allow`; floating panel visible over Uber/Ola/WhatsApp (screenshots `03_fg_*.png`) | PASS |
| Battery exemption | `deviceidle whitelist` → `user,com.shyblack.shyblack_smart_ride_accepter,10499` | PASS |
| Screenshot/OCR | No runtime permission; granted through the accessibility `canTakeScreenshot` capability (bound above). Not exercised: no offer screen appeared (see LIVE_OFFER_DETECTION_REPORT). | capability PASS / runtime NOT VERIFIED |
| Foreground service | After tapping **Start monitoring** (05:56:50): `ShyBlackService: service-created status=starting`; `MonitoringForegroundService isForeground=true foregroundId=1001 types=0x40000000` (specialUse) | PASS |
| App UI | Dashboard shows RUNNING; Settings shows "Accessibility ready" | consistent with dumpsys |

## Background survival
### Foreground app changes (`logs/foreground_switch.txt`)
```
[05:57:32] after com.ubercab.driver:    pid=25255 fg=1 a11y_bound=1 top=u0 com.ubercab.driver
[05:57:41] after com.rapido.rider:      pid=25255 fg=1 a11y_bound=1 top=u0 com.rapido.rider
[05:57:49] after com.olacabs.oladriver: pid=25255 fg=1 a11y_bound=1 top=u0 com.olacabs.oladriver
[05:57:58] after com.whatsapp:          pid=25255 fg=1 a11y_bound=1 top=u0 com.whatsapp
[05:58:07] after com.android.chrome:    pid=25255 fg=1 a11y_bound=1 top=u0 com.android.chrome
[05:58:13] after HOME:                  pid=25255 fg=1 a11y_bound=1 top=u0 com.motorola.launcher3
```
Result: **PASS**. Apps were launched only; nothing was tapped inside ride apps.

### Screen off / lock (`logs/screen_off.txt`, `logs/screen_off_2.txt`)
- Attempt 1: `screen_toggled 0` at 05:58:30.237, then `screen_toggled 1` at 05:58:31.145. The developer option
  "Stay awake while charging" (`stay_on_while_plugged_in=2`, USB) re-woke the display.
- Attempt 2: temporarily set `stay_on_while_plugged_in=0`, then restored it to `2` (verified). The display was woken at
  06:00:23 by something other than my command, went off at 06:02:11, and was woken again at 06:02:19, before my own
  wake key at ~06:02:25. The genuine screen-off interval was therefore about **8 s**.
- Across both attempts the service stayed alive: same PID 25255, FGS present, accessibility bound. Keyguard was not showing.
- Result: **PARTIAL**: survival confirmed only for a short screen-off. A long screen-off/Doze run needs the phone off USB
  power or with the ride apps' wake behavior understood. Not claimed as PASS.
