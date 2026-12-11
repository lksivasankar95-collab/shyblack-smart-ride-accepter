# Live Observation (Phase 3)

Label: **REAL DEVICE**.

## Status: INCOMPLETE. No Uber offer was observed before the device disconnected.

| Time (IST) | Event |
|---|---|
| 09:39:12 | One investigation logcat capture started → `logs/investigation_logcat.txt` |
| 09:40 | Read-only observer armed: Monitor `btycug9tg` plus `logs/observe_offer.sh`. It never taps and never injects input. |
| 09:41:53.569 | `input_interaction` → `6d330ae com.ubercab.driver`. No ShyBlack offer detection or dispatch went with it, so this was a **physical touch in the Uber app**, not an offer and not a ShyBlack tap. |
| 09:43:32 | Last line captured |
| ≤ 09:47:34 | `adb devices` empty: the phone disconnected from the PC, logcat exited with code 255, and the observer went with it |

- **Offers observed:** 0. The `obs/` directory is empty.
- **Screenshots taken:** 0.
- **Physical Match taps recorded:** 0.

## Auto-accept during this phase
Phase 3 requires that nothing is tapped automatically. Auto-accept was still **ON**: it was enabled at 09:10 and could not be changed from outside without operating the phone.

The phone was in use the whole time, with a call active from 09:35 and Chrome in front. I did not tap the phone. I asked the driver to switch auto-accept off themselves. No ShyBlack dispatch happened between 09:38 and the disconnect.

## Observer design (for the rerun)
On each `detect … platform=uber` line, `logs/observe_offer.sh` records:
1. `getevent -lt /dev/input/event8` for 14 s. Only physical touchscreen contacts appear here, so a driver tap is recorded and an accessibility injection is not.
2. `dumpsys input` lines for the Uber and ShyBlack windows: flags, frame, occlusion mode.
3. The `dumpsys accessibility` window list.
4. `dumpsys window` lines for the Uber windows.
5. Screenshots at +0, +2, +5 and +9 s, **only while the Uber card window exists**. This avoids capturing the driver's other apps.

`input_interaction` lines in the logcat capture then show which window received each touch: a driver tap, or a ShyBlack gesture if auto-accept was on.

## Comparison data already available (from earlier, REAL DEVICE)
See INPUT_PATH_COMPARISON.md:
- ShyBlack gestures at 08:52:29, 09:20:04 and 09:28:09 were delivered to the Uber window and ignored.
- The driver reports that a finger tap on Match accepts the ride. That has **not yet been captured** in this investigation.
