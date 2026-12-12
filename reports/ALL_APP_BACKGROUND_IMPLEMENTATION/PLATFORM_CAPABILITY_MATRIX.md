# Platform and Device Capability Matrix (Phase 7)

**Detection and action have separate verdicts. Action is DISABLED for this whole project (test mode on, `real_platform_actions_allowed=false`).**

## Device record (REAL DEVICE, read-only snapshot `logs/device_snapshot_before.txt`, 2026-12-12 03:42Z)

| Field | Value |
|---|---|
| Manufacturer / model | motorola / moto g57 power |
| Android / API | 17 / 37 (A171WAAH.31-9-17) |
| App version | 1.0.14 (16), **DEBUG** (installed 08:36 IST). The build from this project was not installed |
| Accessibility | enabled, bound |
| Foreground service | running, specialUse, ongoing notification |
| Notifications / overlay | granted / allowed |
| Battery | 53 %, USB powered; idle-whitelisted, `RUN_ANY_IN_BACKGROUND allow`, bucket 5 |
| Screen | awake, keyguard not showing |
| `stay_on_while_plugged_in` | **0** (was 2 in earlier sessions; not changed by me) |
| Foreground app | an ordinary app (name not recorded) |
| Safety lock | `auto_accept_test_mode=true`, `real_platform_actions_allowed=false` |

## Scenario results on this device

| Scenario | Detection verdict | Action verdict | Evidence |
|---|---|---|---|
| Rapido, ride app foreground | **PASS** | DISABLED (blocked_by_safety_gate) | 09:00–09:02 test-mode offers, `reports/DUPLICATE_TAP_INCIDENT/logs/after_kill_switch.txt` |
| Rapido, home launcher foreground | **PASS** (1 offer, earlier release build) | not attempted | `FINAL_RELEASE_LIVE_TEST/LIVE_OFFER_DETECTION_REPORT.md` |
| Chrome / WhatsApp / YouTube / Instagram / Dialer foreground | **NOT VERIFIED** | DISABLED | — |
| ShyBlack in background, app switching | **PASS** (service survived switching) | — | `FINAL_RELEASE_LIVE_TEST` |
| Screen locked | **NOT VERIFIED** | DISABLED | — |
| Screen off | **PARTIAL: service survival only (~8 s)**; offer reading NOT VERIFIED | DISABLED | `FINAL_RELEASE_LIVE_TEST/DEVICE_PERMISSION_REPORT.md` |
| Reboot recovery | earlier evidence only | — | earlier reports |
| Uber | detection seen in earlier sessions; manual-only | never automatic | — |
| Ola | NOT VERIFIED (account inactive) | — | — |

**No other device has been tested. No result here applies to other manufacturers or Android versions.**
