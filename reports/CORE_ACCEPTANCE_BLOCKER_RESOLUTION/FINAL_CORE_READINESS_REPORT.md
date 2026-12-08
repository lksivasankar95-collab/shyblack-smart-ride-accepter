# Final Core Readiness Report

Prepared: 2026-12-08
Scope: closure of the three core acceptance blockers. Production Auto Accept
OFF throughout; no real platform taps; no live auto-accept session.

## Status matrix

| Area | Status | Evidence |
| --- | --- | --- |
| UBER_DETECTION | **PASS** | 17 in-window detections / 15 unique, fares ₹36.04–163.20, `actionTarget=true` 17/17 |
| RAPIDO_DETECTION | **PASS** | 25 in-window detections / 16 unique post package-mapping fix, fares ₹50–250 |
| PICKUP_DISTANCE_EXTRACTION | **BLOCKED** | `pickupKm=null` 48/48; route region outside OCR crop; node tree has no pickup text. Status-aware, no-invention contract implemented + tested |
| UBER_TARGET_RESOLUTION | **PASS** | OCR label `MATCH`, `actionTarget=true` 17/17 |
| RAPIDO_TARGET_RESOLUTION | **BLOCKED** | `actionTarget=false` 25/25; no stable accessible target (0 content-desc, empty NAF Compose views, no accept id) |
| ELIGIBILITY_DECISION | **PASS** | Fare/eligibility computed; 34 persisted offers all ELIGIBLE with reasons |
| ACCEPTANCE_AUTHORIZATION | **BLOCKED** | Requires a known pickup distance (and for Rapido a target); neither is available |
| REAL_PLATFORM_ACCEPTANCE | **NOT_TESTED** | Production OFF + safety gate; no taps performed |

## Blocker outcomes

1. **Pickup distance** — root cause identified: distance not present in the
   captured crop / accessible text. Per-km earning rate (`₹13.01/km`) was
   proven NOT to be pickup via the stable identity fields. Implemented explicit
   `KNOWN_DISTANCE` / `DISTANCE_NOT_VISIBLE` / `EXTRACTION_FAILED` /
   `INVALID_DISTANCE` statuses, never 0, never invented, drop/rate excluded.
   Live read is `DISTANCE_NOT_VISIBLE`. **BLOCKED** for live value.
2. **Rapido accept target** — no real, stable, permitted target exists in the
   evidence; no coordinate guessing. Label-only Tamil accept recognition,
   disabled-node exclusion, and ambiguous-crop rejection added. **BLOCKED**.
3. **Indic keywords** — audit shows valid UTF-8 Tamil with 0 replacement /
   mojibake characters; the earlier appearance was a PowerShell console
   artifact. Encoding locked by a code-point regression test.

## Regression

- `flutter analyze`: clean
- Dart tests: 122 passed
- Kotlin tests: 163 / 18 classes passed
- Debug build: success
- Release build: success, 86,483,257 bytes,
  SHA-256 `92BB376FFF86447BBE15B1DEEA69A76820BE06EB15A4B069E6E5A1F4F57501F5`
- Signer cert SHA-256 `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
  (unchanged signing identity)

## Final device state (ZN5224DQ2V)

- App process: **not running** (`pidof` empty)
- Foreground service: **none** (`MonitoringForegroundService` absent)
- Monitoring: **STOPPED**
- Accessibility: `accessibility_enabled=0`, `enabled_accessibility_services`
  empty, `Bound services:{}`
- `stay_on_while_plugged_in = 0`
- Top activity: `com.rapido.rider/.preorder.multi.presentation.activity.OrderAcceptanceActivity`
  showing the idle captain shell (`Searching for orders...`, `0 Orders`)
- Production Auto Accept: **OFF** (not modified this task; last verified OFF
  2026-12-08 and persisted; no reinstall or settings write performed)
- Pending actions: **none**; no taps or gestures dispatched
- Device interaction this task: read-only `uiautomator dump`, screenshots to
  temp, and settings/dumpsys queries for evidence (temp PII files deleted)

## Release artifact

- `build/app/outputs/flutter-apk/app-release.apk` (built, **not installed**)
- Deployment is intentionally left operator-controlled; after install, verify
  the Production toggle reads OFF before any monitoring.

## Residual risks

- `com.rapido.rider` is a combined captain/rider app. It is monitored because
  captain mode runs there, but rider-mode booking screens could produce false
  positives. A captain-mode gate is required before production auto-accept.
- Pickup distance remains unavailable until the route/pickup region is added to
  the OCR capture (needs controlled detection-only live validation).
- Rapido accept control exposes no accessibility semantics; gesture OCR may be
  the only option and is not sanctioned/validated.
- Do not reuse the prior auto-accept enable/verification path without
  re-checking the persisted Production toggle after any reinstall.

## Recommendation

Keep Production Auto Accept OFF. Do not mark real acceptance as validated.
Next controlled steps: (a) capture a real Rapido offer-time node/OCR sample,
(b) add the pickup route region to a detection-only OCR crop and validate with
fixtures from that sample, (c) re-run qualification before any deployment.
