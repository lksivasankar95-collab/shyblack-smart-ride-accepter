# Phase 9 — Acceptance Event Log

Session: 2026-12-09, device `ZN5224DQ2V`. Times IST.

> There were **no acceptance attempts** and **no platform confirmations** in this
> session. The table records the arming, the genuine offer, the gate outcome, and
> the disarm/safety events.

| Time | Event | Detail |
| --- | --- | --- |
| ~21:09 | ADB recovered | Server restart; `ZN5224DQ2V device`; phone was physically connected but not enumerated initially. |
| ~21:10 | Preflight | Device, app v1.0.0, permissions, driver apps, battery 78% USB. |
| ~21:13 | Config read | Production auto accept ON, Test mode OFF, Test decision OFF, Real actions ALLOWED, ₹30, 3 km, Rapido/Uber/Ola. |
| ~21:14 | Safety check | Accessibility OFF, no process, monitoring STOPPED — **not armed from prior session**. |
| ~21:18 | Authorization | Operator: authorize real auto-accept (≤60 min), Uber-only, phone free. |
| ~21:19 | Note | `com.rapido.captain` not installed → Rapido blocked. |
| ~21:20:00 | Arm | Accessibility enabled + bound; process started. |
| ~21:20:30 | Monitor start | `MonitoringForegroundService isForeground=true`, dashboard MONITORING, overlay RUNNING. |
| 21:20:54.668 | Telemetry | First `ShyBlackDiag` after arming. |
| ~21:22 | Uber foreground | Uber Driver online ("You're online"); app inspecting Uber window (`not-offer`). |
| ~21:23:3x | Screen doze | Device dozed/locked; woken, keyguard dismissed, `stayon usb` set. |
| 21:27:57.913 | Offer arrives | First OCR trigger for the offer crop. |
| 21:27:58.425 | OCR text | `rawLen=219` extracted. |
| 21:27:58.449 | Candidate | `ocr-candidate ... confirm=true fare=162.17 label=MATCH offer=true`. |
| 21:27:58.453 | Decision | `detect ... pickupKm=null ... decision=false gate=not_reached dispatch=not_reached`. **No acceptance.** |
| 21:29:18–28 | Re-detections | Same ₹162.17 offer re-scanned (8 OCR hits); `duplicate=true`; still `pickupKm=null`, `decision=false`. |
| ~21:30–21:37 | Monitoring | Uber foreground; owner briefly used Gmail; no new offers. |
| 21:39:20.918 | Last telemetry | Last `ShyBlackDiag` before disarm. |
| 21:39:26 | Disarm | Accessibility disabled; `Enabled services:{}`, `Bound services:{}`; force-stop. |
| ~21:41:50 | Stop service | App STOP → "Stop now"; dashboard STOPPED, "No offers will be processed." |
| 21:42:03 | Final state | Accessibility OFF, monitoring stopped; production auto accept remains ON in persisted config. |

## Explicit non-events

- `real_action_dispatched`: **0**
- `acceptedConfirmed` / `accepted_confirmed`: **0**
- `acceptanceUnverified`: **0**
- Any tap/gesture acceptance action: **0**
- `decision=true`: **0**

## Safety outcome

The device was left **disarmed and stopped** (accessibility OFF, foreground
monitoring stopped). Persisted `Production auto accept` remains ON, but with
accessibility OFF and monitoring STOPPED no offers will be processed. The
operator may turn production auto accept OFF if desired.
