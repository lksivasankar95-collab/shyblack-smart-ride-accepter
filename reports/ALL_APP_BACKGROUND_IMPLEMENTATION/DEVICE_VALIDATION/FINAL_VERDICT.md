# Final Verdict: Autonomous Device Validation (DEBUG BUILD — NOT RELEASE)

**Safety: PASS.** Test mode on and real actions false at every check. Production auto-accept is off. Zero real dispatch lines. Every eligible natural offer was `blocked_by_safety_gate`. No taps or swipes were sent to the phone.

**Detection (this phone only):**
- PASS with Chrome, WhatsApp, YouTube and the Dialer in front;
- PASS while locked with the screen on;
- PASS for accessibility, notification and force-stop state reporting in the UI;
- BLOCKED: Instagram (not installed), screen-off ≥10 min, reboot.

**Action:** DISABLED by design. The ₹94 duplicate-tap incident is unresolved; the same identity defect was re-observed in test results and in Uber OCR records.

## Key findings

1. The new status states are truthful on device. After force-stop and relaunch the old UI would have said "MONITORING"; the new one says "ACCESSIBILITY OFF".
2. **Force-stop removes ShyBlack from Android's enabled accessibility services.** Recovery needs the user to reopen the app *and* re-enable accessibility.
3. Revoking notifications kills the process; Android restarts it automatically.
4. A Rapido card can be read while the phone is locked (screen on).
5. The dashboard counts only history rows; test-mode decisions are excluded (O1).

## Run interruption (stated plainly)

- Claude Code stopped the V5 script because the host was critically low on memory.
- ADB was lost at ~09:56:57 IST; the session resumed ≈8.5 h later (12:26Z).
- The temporary USB stay-awake setting (`stay_on_while_plugged_in=2`) stayed in force during that gap. It is now restored to 0.
- **Monitoring was found stopped**: `monitoring_status=stopped` at 09:57:02.914 IST, cause **UNKNOWN** (log lost; none of the operator's scripts send a stop).
- V6 and V9 were not started, so as not to override a possible user decision under memory pressure.

## Current device state (12:27Z)

Monitoring stopped; FGS not running; accessibility bound; test mode on; real actions off; production auto-accept off; stay-awake 0.

## Operator changes to the phone (all restored)

| Change | Restored |
|---|---|
| Accessibility setting toggled (V2) and re-enabled after force-stop (V8) | yes, to the exact original value |
| Notification permission revoked/granted (V3) | yes, flags identical |
| Recents task removed, force-stop, relaunch (V8) | — |
| `stay_on_while_plugged_in` (V5) | yes, 0 |

## Privacy

- Two early screenshots (V1) and one V2 crop captured a Rapido card with addresses or a personal notification; all were deleted immediately.
- The final pill crops contain only ShyBlack's status pill.
- Logs are redacted of OCR screen text.
