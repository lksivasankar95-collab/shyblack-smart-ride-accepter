---
name: real-device-testing
description: Validate ShyBlack on a physical Android phone over ADB, covering connectivity, APK install/upgrade, permissions, AccessibilityService and foreground-service status, background and home-screen detection, screen-off/on and Doze, reboot recovery, database persistence, genuine offer detection, and acceptance verification only when explicitly authorized. Use whenever results must come from a real device.
---

# Real-Device Testing

## Objective
Produce reproducible, timestamped real-device evidence for each test case, labeled REAL DEVICE, with
honest PASS / FAIL / BLOCKED / NOT RUN outcomes.

## When to use
- "Test on my phone", "verify on device", "does it survive reboot", "is detection working in background".
- After native lifecycle/detection changes, before a release verdict.
Commands: `references/adb-commands.md`.

## Authorization tiers (ask before each tier above 0, and record the answer)
| Tier | Actions | Approval |
|---|---|---|
| 0 Read-only | `adb devices`, `getprop`, `dumpsys`, logcat, screencap, uiautomator dump, `run-as` reads | none |
| 1 App state | install/upgrade (`install -r`), start/stop monitoring, toggling ShyBlack settings, test mode | user approval |
| 2 Device state | reboot, Doze force-idle, screen toggling, changing accessibility settings, `force-stop` | user approval (warn: force-stop may disable the accessibility service) |
| 3 Real platform action | letting production auto-accept act on a live offer | explicit per-session authorization naming device + platform; see `auto-accept-engine` preconditions |

Never uninstall the app or clear its data unless the user explicitly asks (destroys history/evidence).

## Required inspection steps
1. `adb devices -l`: exactly one target, or pick `-s <serial>`; record model, Android version, SDK, OEM.
2. Installed build: `pm path`, versionCode/versionName, SHA-256 of the installed APK, and compare to the
   intended build artifact.
3. Baseline status: accessibility enabled, FGS running, overlay permission, notification permission,
   battery-optimization whitelist, ShyBlack status from Diagnostics/prefs.

## Workflow
1. Create `evidence/<topic>_<YYYYMMDD_HHMM>/`. Start a filtered logcat capture into it.
2. Run the applicable cases and record command, time, observed result, and evidence file for each:
   - **T1 Connectivity & build identity**
   - **T2 Install/upgrade (tier 1)**: data preserved after `install -r` (offers count before/after).
   - **T3 Permissions & services**: accessibility bound (`dumpsys accessibility`), FGS present, heartbeat fresh.
   - **T4 Foreground detection**: ride app foreground, genuine offer → `detect offerId=` line.
   - **T5 Background/overlay detection**: launcher or another app foreground while the offer appears.
   - **T6 Screen off/on and Doze (tier 2)**: monitoring status and heartbeat after wake.
   - **T7 Reboot recovery (tier 2)**: `ShyBlackRestart restart-broadcast`, service restored, accessibility still enabled.
   - **T8 Persistence**: pull DB (debug) and confirm offers rows match logcat detections.
   - **T9 Safety**: open a protected payment app → secure-app state active, no capture; UPI protection blocks capture.
   - **T10 Acceptance (tier 3 only)**: follow `auto-accept-engine` step 4; otherwise mark NOT RUN.
3. For "genuine offer" cases you need a real offer from the platform. If none arrives in the session
   window, mark BLOCKED (no offer). Do not substitute Detection Lab images, synthetic notifications or
   replayed text.
4. Restore any tier-1/2 state you changed (e.g. disable test mode) and record that you did.

## Safety restrictions
- No real acceptance without tier-3 authorization; keep production auto-accept OFF otherwise and verify it's OFF in Diagnostics.
- Never interact with payment apps beyond opening them for T9; never enter credentials.
- Do not commit evidence containing rider names, phone numbers or addresses. Redact or exclude, and note the redaction.
- Do not use `adb shell input tap` to operate ride apps.

## Validation checklist
- [ ] Device identity and installed-APK SHA-256 recorded.
- [ ] Each case has a timestamped evidence file.
- [ ] Outcomes use PASS/FAIL/BLOCKED/NOT RUN; no case reported PASS without evidence.
- [ ] Authorization answers recorded for tiers 1–3.
- [ ] Device left in documented state.

## Expected deliverables
Evidence folder plus a results table (case, tier, outcome, evidence path, notes). Write `TEST_RESULTS.md`/
`EVIDENCE_INDEX.md` in the evidence folder via `engineering-reporting` when asked for reports.

## Failure handling
- Device unauthorized/offline: stop, ask the user to accept the RSA prompt / reconnect.
- Accessibility disabled after install or force-stop: report it. Re-enable only through Settings UI by the
  user or with tier-2 approval.
- Logcat UTF-16 when redirected through PowerShell: capture via Git Bash or convert with `iconv -f UTF-16`.

## Example triggers
- "Install the new build on my phone and check background detection."
- "Verify monitoring restarts after reboot."
- "Check whether a real Uber offer is detected with the screen locked."
- "I authorize one real auto-accept test on Rapido on device ZN5224DQ2V."
