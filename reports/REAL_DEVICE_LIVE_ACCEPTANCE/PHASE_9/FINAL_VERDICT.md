# Phase 9 — Final Verdict

Session: 2026-12-09, device `ZN5224DQ2V`
Report set: `reports/REAL_DEVICE_LIVE_ACCEPTANCE/PHASE_9/`

## VERDICT: BLOCKED

Reason: the installed APK is **stale** relative to the current
pickup-distance/acceptance fix, so the live test cannot validly verify
auto-accept. A genuine eligible Uber offer was detected, but the installed build
reported `pickupKm=null`, never opened the safety gate, and never dispatched an
acceptance. No platform confirmation exists. The safety gate was **not**
bypassed.

## Session counts (this session only)

| Metric | Count |
| --- | --- |
| Total genuine offers | **1** (Uber ₹162.17; detected/re-scanned 8×) |
| Fare-eligible offers | 1 |
| Offers with known pickup distance | **0** |
| Ineligible offers | 0 |
| Authorized acceptance attempts | **0** |
| Confirmed accepted rides | **0** |
| Failed attempts | 0 |
| Unverified attempts | 0 |
| Session duration (armed) | **≈19 min 26 s** (60-min limit not reached) |
| Average detection latency | ≈ **540 ms** (app-reported 547 ms) |
| Maximum acceptance latency | **N/A** (no dispatch) |

## Evidence of the genuine offer

```
12-09 21:27:58.449 ocr-candidate pkg=com.ubercab.driver platform=uber len=219 \
  confirm=true fare=162.17 label=MATCH offer=true
12-09 21:27:58.453 detect pkg=com.ubercab.driver platform=uber farePaise=16217 \
  minimumPaise=3000 pickupKm=null maxPickupKm=3.0 eligibility=eligible \
  expired=false actionTarget=true duplicate=false action=MATCH decision=false \
  gate=not_reached dispatch=not_reached state=acceptancePending
```

## Root cause (build validity)

- Installed APK `lastUpdateTime` = **2026-12-08 08:12:29**.
- Latest source commit `b588f3a` = **2026-12-08 09:54:52**
  ("Resolve core acceptance blockers and lock detection contracts").
- The current source logs `pickupStatus=` / `pickupSource=`
  (`ShyBlackAccessibilityService.kt:1221-1222`); the **running app's** `detect`
  line does not. The installed binary predates the commit that added
  `PickupDistanceStatus` (KNOWN_DISTANCE / DISTANCE_NOT_VISIBLE /
  EXTRACTION_FAILED / INVALID_DISTANCE) and made automatic acceptance require a
  valid pickup distance.
- Therefore `pickupKm=null` on this build cannot be distinguished between
  "distance not visible" and "extraction failed", and the acceptance path could
  not be exercised.

If the deployed build is evaluated strictly as-is, its behavior is an
acceptance-execution failure (no dispatch despite a genuine eligible offer with a
visible MATCH action). But because the binary predates the fix, the single
overall verdict is **BLOCKED**: the test did not run against the current code.

## Additional findings

- **State mislabel:** the app records `acceptanceState="acceptancePending"` for
  any fare-eligible offer even when `decision=false`; History showed this offer as
  "ELIGIBLE / Awaiting driver" although it was gate-blocked and never dispatched.
- **Rapido blocked:** `com.rapido.captain` is not installed; operator chose
  Uber-only. No Rapido live offer was possible.
- **Device use:** the phone was intermittently used by the owner (Gmail/launcher)
  and dozed once; Uber was relaunched when at the home screen. This did not
  affect the recorded offer evidence.
- No source code was modified, no safety gate was changed, no data was cleared,
  no ride was accepted, and no fake offer was created.

## Safety state at end

- Accessibility: **OFF** (`Enabled services:{}`)
- Monitoring: **STOPPED**; dashboard "Monitoring stopped. No offers will be processed."
- `stay_on_while_plugged_in`: 0 (reverted)
- Production auto accept: still **ON** in persisted config, but inert because
  accessibility is off and monitoring is stopped.

## Recommended next step (requires operator approval)

Build and install the APK from the current source (commit `b588f3a` or later),
then run a new authorized Uber-only session. That build should log
`pickupStatus` / `pickupSource`, and — if a real offer exposes a known pickup
distance ≤ 3 km — exercise the dispatch and allow verification of
`acceptedConfirmed` + a platform confirmation screen.

## Evidence locations

`evidence/phase9_20261209_2111/`:
- `logcat_shyblack.txt` (full session, 1.9 MB)
- `offer_detection_evidence.log`, `offer_212758.log`
- `uber_online_2131.png` (Uber online, no customer data)
- `p9_history.xml`, `p9_diag2.xml`, `p9_final_dashboard.xml`, and other UI dumps
- `logcat_pid.txt`, `logcat_err.txt` (empty)

Reports: `DEVICE_PREFLIGHT.md`, `LIVE_MONITORING_LOG.md`, `DETECTED_OFFERS.md`,
`ACCEPTANCE_EVENT_LOG.md`, `PERFORMANCE_METRICS.md`, `FINAL_VERDICT.md`.
