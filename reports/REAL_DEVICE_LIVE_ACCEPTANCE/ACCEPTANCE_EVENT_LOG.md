# Acceptance Event Log

Session: 2026-12-09, device `ZN5224DQ2V`
Timezone: IST (+05:30). All times from host transcript and device logcat.

Event types: `PREFLIGHT`, `AUTH`, `CONFIG`, `ARM`, `INSPECT`, `OFFER`,
`DECISION`, `ACTION`, `CONFIRM`, `BLOCK`, `INCIDENT`.

> No `OFFER`, `DECISION`, `ACTION`, or `CONFIRM` events occurred. There are no
> acceptance events to log because no genuine live offer reached the device.

## Timeline

| Time | Type | Source | Event |
| --- | --- | --- | --- |
| 20:14–20:22 | PREFLIGHT | host/adb | Device identity, app version, config, permissions, driver apps enumerated. Accessibility `accessibility_enabled=0` and no enabled services. |
| 20:22–20:23 | AUTH | operator | Operator authorized enabling accessibility and authorized real auto-accept for all platforms incl. Rapido. |
| ~20:23 | ARM | adb | Accessibility service set to `.../ShyBlackAccessibilityService`; `accessibility_enabled=1`. Verified bound + enabled. |
| 20:25:22 | CONFIG | device UI | Dashboard/settings confirmed: production auto accept ON, test mode OFF, real actions ALLOWED, ₹30 min, 3 km. |
| 20:25:55 | ARM | device UI | Monitoring started; `MonitoringForegroundService` running `isForeground=true foregroundId=1001`. |
| ~20:26:00 | INSPECT | adb | Uber Driver brought to foreground for a genuine-offer attempt. |
| 20:26:05.573 | INSPECT | logcat | `win#3 id=2208 pkg=com.ubercab.driver len=0 platform=uber skip=short-text` — small overlay, no text. |
| 20:26:05–20:26:17 | INSPECT | logcat | Repeated `node-skip ... reason=not-visible-ride-window`; no offer. |
| ~20:26:1x | BLOCK | adb/UI | Owner was on a live phone call (Google Dialer, call timer running); automated taps withheld. |
| 20:26:20–20:27:30 | INSPECT | logcat | Uber large window, accessibility text length 126, classified `reason=not-offer`. |
| 20:27:22.952→23.277 | INSPECT | logcat | OCR start→text 320 ms; `ocr-candidate confirm=false fare=null label=null offer=false`; `ocr-no-offer`. |
| 20:27:24.902→25.130 | INSPECT | logcat | OCR 220 ms; `ocr-no-offer`. |
| 20:27:26.408→27.498 | INSPECT | logcat | OCR 1080 ms; `ocr-no-offer`. |
| 20:27:28.313→28.547 | INSPECT | logcat | OCR 225 ms; `ocr-no-offer`. |
| 20:27:29.927→30.240 | INSPECT | logcat | OCR 307 ms; `ocr-no-offer`. |
| ~20:29:2x | INCIDENT | adb/UI | Owner active in Paytm (`Pay ₹80` payment flow); screen was locked; swiped up to unlock (no credential). Personal use — testing halted. |
| 20:29:35–20:29:40 | INSPECT | logcat | `win-summary windows=1 roots=1 ride=0 ocrCandidates=0 self=0 failure=none` — no ride app foreground. |
| 20:29:41 | INCIDENT | logcat | Last host `adb shell` queries responded (`dumpsys window/trust`). |
| 20:29:42 | INCIDENT | logcat | Final captured log line; ADB link lost immediately after. |
| 20:29:4x | BLOCK | adb | Five disarm commands returned `device 'ZN5224DQ2V' not found`; could not disable accessibility or stop monitoring. |
| 20:30–20:32 | BLOCK | adb | ~60 s polling `adb devices -l` returned no attached devices. |

## Non-events (explicitly absent)

- `OFFER`: 0 occurrences.
- `DECISION`/policy evaluation on an offer: 0 occurrences.
- `ACTION` (accept tap/gesture): 0 occurrences.
- `CONFIRM` (platform acceptance): 0 occurrences.
- `ShyBlackTiming`, `detect pkg=`, `dispatch=`, `click_attempted`, `gesture_`:
  0 occurrences after 20:25 on 2026-12-09.

## Incident summary

The device disconnected at 20:29:42 while accessibility was still enabled and
monitoring was still running. Disarm commands never executed. Last known device
state was **ARMED** (accessibility ON, monitoring ON, production auto accept ON,
real actions ALLOWED), then the link was lost. See `FINAL_VERDICT.md` for the
required manual disarm warning.
