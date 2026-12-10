# Live Auto-Accept Test Report

Session: 2026-12-09 ~20:14–20:30 +05:30
Device: `ZN5224DQ2V` (moto g57 power, Android 17)
Package: `com.shyblack.shyblack_smart_ride_accepter` v1.0.0 (versionCode 1)
Objective: prove whether genuine live ride offers are auto-accepted end-to-end.

## Final result: BLOCKED

No genuine live ride offer was received before the device disconnected. The
detection engine was observed running against Uber Driver, but every captured
screen was correctly classified as **not an offer**. Consequently no eligibility
decision, no auto-accept dispatch, and no platform confirmation occurred.

This session did **not** produce a PASS and does **not** claim one.

## Operator authorization obtained before any device change

1. Accessibility service enablement — authorized.
2. Real ride acceptance with Production auto accept armed — authorized, with the
   driver able to fulfil accepted rides.
3. Scope: all platforms including Rapido (Rapido Captain app unavailable).

## Configuration at test time (read-only UI dump + logcat)

| Setting | Value |
| --- | --- |
| Production auto accept | **ON** |
| Test mode | OFF |
| Test decision flag | OFF |
| Real platform actions | **ALLOWED** |
| Minimum fare | ₹30.00 |
| Pickup distance limit | 3 km |
| Enabled platforms | Rapido, Uber, Ola |
| Accessibility service | Enabled (bound) for the test window |
| Monitoring / foreground service | Started 20:25:55 IST, `isForeground=true` |
| UPI protection | Inactive at start |

## Live test execution

| Time (IST) | Event |
| --- | --- |
| 20:25:55 | Monitoring started from the dashboard; foreground service running. |
| ~20:26:00 | Uber Driver brought to foreground for a genuine-offer attempt. |
| 20:26:05–20:26:17 | Uber window present (id 2208, small overlay, text length 0) → skipped `short-text` / `not-visible-ride-window`. |
| 20:26:20–20:27:30 | Uber Driver large window present; accessibility text length = 126, classified `not-offer`. |
| 20:27:05–20:27:30 | OCR fallback ran on lower display band, read 64 chars, `confirm=false fare=null label=null offer=false` → `ocr-no-offer`. |
| 20:29:2x | Owner returned to Paytm (live payment) and the screen locked/was unlocked during the window. |
| 20:29:35–20:29:40 | Window summary `ride=0` (no ride app foreground). |
| 20:29:42 | ADB link lost; device disappeared (`device 'ZN5224DQ2V' not found`). |

The detection pipeline demonstrably worked: window enumeration, accessibility
text extraction, OCR fallback and fail-closed offer classification all executed.
There was simply no offer on screen.

## Scenario matrix

| # | Scenario | Result |
| --- | --- | --- |
| 1 | Eligible offer above minimum fare | **NOT OBSERVED** — no genuine offer received |
| 2 | Offer below minimum fare | **NOT OBSERVED** |
| 3 | Offer exactly at minimum fare | **NOT OBSERVED** |
| 4 | Multiple consecutive offers | **NOT OBSERVED** |
| 5 | Offer while another app is foreground | **NOT OBSERVED** |
| 6 | Offer while driver app is foreground | **NO OFFER** — Uber was foreground and was inspected (text len 126 / OCR len 64) but the screens were not offers |

## Offer counts (this session only)

| Metric | Count |
| --- | --- |
| Total genuine offers observed | **0** |
| Eligible offers | 0 |
| Ineligible offers | 0 |
| Auto-accept attempts | **0** |
| Platform-confirmed acceptances | **0** |
| Failed acceptance attempts | 0 |
| Unverified acceptance attempts | 0 |

## What was NOT done

- No fake offers were generated.
- No ride was booked or accepted by this session.
- No acceptance tap or gesture was dispatched.
- No source code was modified; no safety gate was changed.
- No application data/history was cleared.

## Evidence

- `evidence/live_accept_20261209_2025/logcat_full.txt`
  - `ShyBlackDiag` window/OCR lines, e.g.:
    - `20:26:05.573 ... win#3 ... pkg=com.ubercab.driver ... len=0 platform=uber skip=short-text`
    - `20:27:22.156 ... pkg=com.ubercab.driver ... len=126 ... reason=not-offer`
    - `20:27:23.277 ... ocr-candidate pkg=com.ubercab.driver ... confirm=false fare=null label=null offer=false`
    - `20:27:23.277 ... ocr-no-offer pkg=com.ubercab.driver ... confirm=false`
  - No `ShyBlackTiming`, no `detect pkg=`, no `dispatch=`, no acceptance/click/gesture lines during the session.
- `evidence/live_accept_20261209_2025/shyblack_evidence_slice.txt` (filtered extract).
- `evidence/live_accept_20261209_2025/uber_now.xml` (call screen captured while attempting to foreground Uber).
- `evidence/live_accept_20261209_2025/uber_state2.xml` (Paytm payment screen active near disconnect).
- `reports/REAL_DEVICE_LIVE_ACCEPTANCE/DEVICE_PREFLIGHT.md`.

## Conclusion

Live auto-accept execution was **not verified**. The test is **BLOCKED** because
no genuine live offer arrived before the device disconnected. Detection-only
activity must not be reported as auto-accept success.
