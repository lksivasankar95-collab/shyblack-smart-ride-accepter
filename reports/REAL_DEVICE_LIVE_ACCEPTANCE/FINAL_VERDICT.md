# Final Verdict

Session: 2026-12-09, device `ZN5224DQ2V`
Report set: `reports/REAL_DEVICE_LIVE_ACCEPTANCE/`

## VERDICT: BLOCKED

Live auto-accept was **not verified**. No genuine live ride offer was received
before the device disconnected, so no offer could be accepted and no platform
confirmation could be observed. This is not a PASS and not a FAIL of the
auto-accept path — it is a blocked test.

## Counts (this session)

| Metric | Count |
| --- | --- |
| Genuine live offers observed | **0** |
| Eligible offers | 0 |
| Ineligible offers | 0 |
| Auto-accept attempts | **0** |
| Platform-confirmed acceptances | **0** |
| Failed acceptance attempts | 0 |
| Unverified acceptance attempts | 0 |

## Why BLOCKED

1. No genuine offer appeared while Uber Driver was inspected (accessibility text
   126 chars, OCR 64 chars) — all frames classified `not-offer`.
2. The device disconnected at 20:29:42 and could not be reattached (polling for
   ~60 s found nothing).
3. Disarm commands could not run; the last known device state was ARMED.
4. The device was in active personal use (live call, then Paytm payment) and
   Rapido Captain was not installed.

## What was positively verified

- Accessibility service enabled and bound; monitoring foreground service
  running (`isForeground=true`).
- Detection pipeline executed (window enumeration, accessibility text, OCR) and
  failed closed on non-offer screens with no false positives and no actions.

## SAFETY WARNING — device likely left armed

When the ADB link dropped, all five disarm commands failed with
`device not found`. At that moment:

- Accessibility service: **ENABLED**
- Monitoring foreground service: **RUNNING**
- Production auto accept: **ON**
- Real platform actions: **ALLOWED**

If the linking/unplugging is resolved, first action must be to disarm:

```
adb -s ZN5224DQ2V shell settings put secure enabled_accessibility_services ""
adb -s ZN5224DQ2V shell settings put secure accessibility_enabled 0
adb -s ZN5224DQ2V shell dumpsys accessibility    # confirm Enabled services:{}
```

Then have the operator press **STOP** and turn **OFF** production auto accept in
the app until a controlled test can be scheduled. Do not leave the phone armed
unless the driver intends live auto-accept while online.

## Required conditions for a passing retest

1. Stable USB/ADB and authorized debugging for the whole window.
2. Driver online on the target platform and receiving real offers.
3. A captured genuine offer card (not a home/map screen).
4. Positive pickup distance so `AutoAcceptPolicy` is not blocked by the safety
   gate.
5. Platform-side confirmation of the acceptance for any PASS claim.
6. Test when the phone is not in personal use; Rapido Captain installed if
   Rapido coverage is required.

## Evidence

- `evidence/live_accept_20261209_2025/logcat_full.txt`
- `evidence/live_accept_20261209_2025/shyblack_evidence_slice.txt`
- `evidence/live_accept_20261209_2025/uber_now.xml`
- `evidence/live_accept_20261209_2025/uber_state2.xml`
- `LIVE_AUTO_ACCEPT_TEST_REPORT.md`, `ACCEPTANCE_EVENT_LOG.md`,
  `FAILURE_ANALYSIS.md`, `PERFORMANCE_METRICS.md`, `DEVICE_PREFLIGHT.md`
