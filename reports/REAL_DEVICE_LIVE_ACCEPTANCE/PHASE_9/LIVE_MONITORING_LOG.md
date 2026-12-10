# Phase 9 — Live Monitoring Log

Session: 2026-12-09, device `ZN5224DQ2V`
Monitoring window: ~21:20:30 – 21:39:26 IST (accessibility disabled), service
stopped 21:41–21:42. Authorized maximum was 60 minutes; session ended early
because of the stale-build blocker (see `FINAL_VERDICT.md`).

## Arming sequence (authorized)

1. Operator authorization obtained: real auto-accept for this session, Uber-only,
   phone declared free.
2. Accessibility enabled via secure settings:
   `com.shyblack.../.accessibility.ShyBlackAccessibilityService`, `accessibility_enabled=1`.
   Verified `Bound services:{ShyBlack Smart Ride Accepter ...}` and
   `Enabled services:{{...ShyBlackAccessibilityService}}`.
3. Monitoring started from the dashboard; `MonitoringForegroundService` running
   with `isForeground=true foregroundId=1001`,
   `intent=com.shyblack.ride.action.START`.
4. Dashboard showed `MONITORING`; floating overlay showed `SHYBLACK ₹30 MIN RUNNING`.

## Environment during monitoring

- Uber Driver online (screenshot `uber_online_2131.png`, "You're online").
- Screen kept awake with `svc power stayon usb` during the test; reverted to
  `false` afterwards.
- The phone was intermittently in personal use by the owner (Google/Gmail
  `PeopleActivity`, launcher). Uber was relaunched when focus fell to the home
  screen; when Gmail was active, Uber stayed backgrounded and no offers could be
  inspected.
- The screen dozed once (~21:23:3x) and was woken / keyguard dismissed; the
  period while dozing is not valid for detection.

## Detection telemetry

- The app continuously inspected the Uber window (window summaries, node-skip
  `not-offer` / `short-text`, OCR fallback on the lower screen band).
- First `ShyBlackDiag` after arming: `21:20:54.668`.
- Last `ShyBlackDiag` before disarm: `21:39:20.918`.
- Detection records in this session: **5 `detect` lines** (all the same offer),
  **8 `ocr-candidate ... offer=true`** lines (the same offer re-scanned).
- Real off-platform content was never logged; capture was limited to app tags
  (`ShyBlackDiag`, `ShyBlackTiming`, `ShyBlackAutoAcceptTest`), `AndroidRuntime`,
  and `ActivityTaskManager`, to keep personal notification content out of logs.

## Genuine offer observed

At **21:27:58** an Uber offer was detected:

```
ocr-candidate pkg=com.ubercab.driver platform=uber len=219 confirm=true \
  fare=162.17 label=MATCH offer=true
detect pkg=com.ubercab.driver platform=uber farePaise=16217 minimumPaise=3000 \
  pickupKm=null maxPickupKm=3.0 eligibility=eligible testMode=false expired=false \
  actionTarget=true duplicate=false ... action=MATCH decision=false \
  gate=not_reached dispatch=not_reached state=acceptancePending \
  reason=Fare ₹162.17 meets minimum ₹30.00
```

The same ₹162.17 offer was re-detected at 21:29:18–21:29:28 (8 OCR hits, 5
`detect` records, all `duplicate=true` after the first). Every record had
**`pickupKm=null`**, so `decision=false` and `dispatch=not_reached`.

No other offers were observed. No acceptance was attempted.

## Disarm sequence

1. Accessibility disabled: `enabled_accessibility_services` empty,
   `accessibility_enabled=0`; `dumpsys accessibility` → `Enabled services:{}`,
   `Bound services:{}`.
2. App force-stopped once; note that re-opening the app auto-restored the
   persisted monitoring intent, so monitoring was then stopped through the app.
3. App STOP → confirmation "Emergency stop?" → "Stop now". Dashboard now shows
   **STOPPED**, "Monitoring stopped. No offers will be processed."
4. `svc power stayon false`; `stay_on_while_plugged_in=0`.
5. Final counts on device: **DETECTED 2 / ELIGIBLE 2 / IGNORED 0 / ACCEPTED 0**
   (includes the prior 06:17 Rapido record; this session added the ₹162.17 Uber
   record).

## Monitoring conclusion

The monitoring/detection pipeline worked and found a genuine eligible Uber
offer. Acceptance was never attempted because pickup distance was `null` on the
installed (stale) build. No platform confirmation exists.
