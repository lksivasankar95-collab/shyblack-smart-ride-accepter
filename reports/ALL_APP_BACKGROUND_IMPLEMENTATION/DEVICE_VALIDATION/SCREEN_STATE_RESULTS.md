# V5 Locked Screen / V6 Screen Off

## V5: locked, screen on (`logs/V5_locked.txt`, `logs/V5_decisions.txt`)

Method: `svc power stayon usb` (temporary), SLEEP then WAKEUP key events. The PIN was never entered.

| Time (IST) | Observation | Evidence |
|---|---|---|
| 09:55:13 | locked: `screen-state screen=off` → `screen=locked trigger=SCREEN_ON`; `isKeyguardShowing=true`; FGS, a11y, heartbeat 2.4 s | ADB + app log |
| 09:55:53 / 09:56:27 | `isKeyguardShowing=false` while the device was still locked. Interpreted as the keyguard being occluded by a show-when-locked activity; inference, not verified | ADB |
| **09:56:17** | **natural Rapido ₹96, pickup 0.2 km, read from node text with `screen=locked`**; eligible; gate **blocked**, no tap | natural offer |
| — | counts persisted: `locked.ride_event=358`, `locked.detection_node=1`, `locked.detection_ocr=0` | app instrumentation |
| ~09:56:57 | ADB/logcat lost; script later stopped by the host (low memory). `stay_on` remained 2 until restored to 0 at 12:26Z (≈8.5 h) | ADB |

**Verdict: PASS** for one natural offer read while locked with the screen on (USB powered, stay-awake on). OCR while locked: **NOT VERIFIED** (no OCR detection in the window).

## V6: screen off ≥ 10 min

**BLOCKED / NOT RUN.**
- The unplugged requirement cannot be met autonomously.
- The run was stopped before V6 because of host memory pressure, an 8-hour gap and monitoring being stopped at 09:57:02 IST (see `FINAL_VERDICT.md`).
- Earlier evidence remains about 8 s of screen-off service survival only (PARTIAL).
