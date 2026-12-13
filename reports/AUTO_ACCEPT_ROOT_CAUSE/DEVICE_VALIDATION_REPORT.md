# Device Validation Report

Label: **REAL DEVICE (read-only checks only)**. No install, no taps, no real platform action.

## Checks performed (2026-12-13, 22:03–22:30 IST)

| Check | Result |
|---|---|
| ADB identity | `ZN5224DQ2V`, moto g57 power (`ro.serialno` matches) |
| Uptime | 8 days 11:59 at 22:03:58, so no reboot near the ₹108 event (rules out C for this instance) |
| Installed app | `com.shyblack.shyblack_smart_ride_accepter` 1.0.14 (16), lastUpdateTime 2026-12-13 19:45:00, release (not debuggable: `run-as` refused) |
| Installed signer | v2 cert SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (QA key) |
| New build signer | the same cert, so `install -r` would be accepted |
| AccessibilityService | enabled in `enabled_accessibility_services`; `ServiceRecord …ShyBlackAccessibilityService` bound |
| Call state | `mCallState=0` at 22:03 |
| Foreground at 22:30 | `com.dts.freefiremax` (owner actively using the phone) |
| Logcat buffer | starts 21:55:49, so the ₹108 event has rotated out |
| Session capture | `logs/live_logcat_session.txt` (gitignored): **0** ShyBlack lines (no offers during the session) |

## Not done, and why

1. **The fixed build was not installed.** The working tree holds another session's uncommitted
   changes to subscription/payment code (`functions/*`, `lib/features/subscription/*`), so the APK
   built here would ship them to the owner's live driving phone. The phone was also in active use.
   Installing it is the owner's call.
2. **No controlled real-acceptance test.** Real taps in Rapido/Uber/Ola need explicit per-session
   authorization (CLAUDE.md rule 7), and none was given. Platform authorization for automated
   acceptance is undocumented (known issue B2; `ComplianceGate` is enabled by the owner's decision).
3. **No genuine eligible offer was observed** during the session.

## Results by category

| Category | Result |
|---|---|
| Automatic success | NOT OBSERVED |
| Action rejection | NOT OBSERVED |
| Timeout | NOT OBSERVED |
| Manual acceptance | NOT OBSERVED (the ₹108 row is the owner's report, read from their description) |

## How to validate after installing

`adb logcat -v threadtime -s ShyBlackTiming ShyBlackDiag` and look for:
- `accept-single-flight-granted` → `accept-dispatch-blocked reason=failed_*` → `accept-single-flight-released … why=pre_tap_block:…` (case D now releases).
- `accept-dispatch … dispatched=true` followed by `heldStatus=DISPATCHED` on any later refusal (status wiring).
- A refused duplicate shows "Action blocked" plus the new text in History, not "Action failed".
