# Device Validation Run: moto g57 power (REAL DEVICE, DEBUG BUILD — NOT RELEASE)

Plan: `DEVICE_VALIDATION_PLAN.md`. Approved by the user 2026-12-12 ("install it and start V1 to V9").
Safety lock verified before and after install: `auto_accept_test_mode=true`, `real_platform_actions_allowed=false`.
Operator actions are limited to ADB reads, the install, and `am start` of ShyBlack's own activity. **No input is sent to other apps.** Steps that change phone settings, open other apps, lock, force-stop or reboot are performed by the user.

## Install (`logs/install.txt`)

| Item | Result |
|---|---|
| APK | `app-debug.apk` SHA-256 `f598e7688c0f46cb2265227adf7c32b5e50e85501a745a8e8f4191e3f2dccc53` |
| `adb install -r` (data kept) | Success, 03:57:32Z (09:27:30 IST) |
| Safety lock after install | unchanged (test mode true, real actions false) |
| Process / a11y / FGS | new PID 10429; a11y re-bound by Android without user action; FGS foreground `specialUse` |
| New instrumentation | `screen-state screen=on trigger=connected monitoring=running` at 09:27:33.462; `diag_screen_context` persisted |

## Live offers on the new build (natural, not induced)

| Time (IST) | Fare | Pickup | Eligibility | Gate / dispatch | Screen |
|---|---|---|---|---|---|
| 09:27:57 | ₹223 | 0.7 km | eligible | **blocked / blocked_by_safety_gate (no tap)** | on |
| 09:28:04 | ₹32 | 1.7 km | ignored (below minimum) | not_reached | on |

Foreground at 09:28: ShyBlack (Rapido card drawn over it). This is detection with a non-ride app in front, but ShyBlack's own app is not an "ordinary app" for V4.

## Steps

| Step | Status | Evidence |
|---|---|---|
| V1 | Inputs all ACTIVE (`logs/V1_inputs.txt`); **pill reading pending user confirmation** | screenshots deleted, see the privacy note |
| V2–V9 | pending user actions | — |

**Privacy note:** two screenshots taken for V1 captured a live Rapido card with addresses and a personal Telegram notification. Both were deleted immediately and not kept anywhere. No further screenshots are taken during this run.
