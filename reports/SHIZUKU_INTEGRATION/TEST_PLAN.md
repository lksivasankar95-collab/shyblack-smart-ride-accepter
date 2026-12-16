# Phase 6: Test Plan (prepared, NOT executed)

Status: **no test in this plan has been run.** There is no Shizuku code to test. No device was connected (2026-12-16), and installing APKs on the phone was out of scope.

This plan applies only if the diagnostics-only module in PROPOSED_ARCHITECTURE.md is ever built. Every result must be labelled UNIT, EMULATOR or REAL DEVICE. No step may tap a ride app or accept a ride.

## A. Unit (JVM, `cd android && ./gradlew :app:testDebugUnitTest`)

| ID | Test | Pass criterion |
|---|---|---|
| U1 | `ShizukuAvailabilityPolicy`: not installed, installed but not running, running but unauthorized, authorized, binder dead, version below minimum | Each input maps to exactly one state; READY only when every condition holds |
| U2 | `ShizukuCommandAllowlist` exact set | Equals the four read-only commands; rejects `input`, `screencap`, `uiautomator`, `am`, `pm grant`, `settings put`, `logcat`, and any other package name |
| U3 | Output filter | Output lines naming other packages are removed |
| U4 | Isolation (architecture test) | No class under `accessibility/`, `platform/` or `database/` references `rikka.shizuku` |

## B. Device state matrix (EMULATOR first, then REAL DEVICE only with owner approval)

| ID | Scenario | Expected |
|---|---|---|
| D1 | Shizuku not installed | Status NOT_INSTALLED; detection unaffected |
| D2 | Installed, server not started | NOT_RUNNING |
| D3 | Running, permission denied | NOT_AUTHORIZED; no retry loop (logcat) |
| D4 | Authorized | READY; diagnostics return within 3 s |
| D5 | Server stopped mid-session | BINDER_DEAD within 1 s; no crash; accessibility detection continues |
| D6 | Server restarted | Returns to READY without restarting ShyBlack |
| D7 | Wireless debugging switched off / Wi-Fi lost | Server state reported correctly; no effect on detection |
| D8 | Reboot | Shizuku NOT_RUNNING (expected, per docs); ShyBlack monitoring restored by `MonitoringRestartReceiver`; auto-accept forced OFF (M6) |
| D9 | Android 17, official Shizuku 13.6.0 | Expected UNSUPPORTED or failure; record the exact behaviour |
| D10 | App in background / home screen for 60 min | No added wakeups (`dumpsys alarm`, `batterystats`) |

## C. Regression (must pass with and without Shizuku)
- R1: `flutter analyze` and `flutter test` pass with counts unchanged or higher.
- R2: `./gradlew :app:testDebugUnitTest` passes with counts unchanged or higher.
- R3: AccessibilityService regression. A REAL DEVICE genuine offer is detected from the background. Compare the `ShyBlackTiming` detect latency with the earlier baseline (68 ms Rapido). Observation only, with no taps.
- R4: OCR regression. `ocr-start`→`ocr-text` distribution versus the baseline (220–1080 ms) over at least 20 runs.
- R5: Secure-app protection. Opening GPay or PhonePe still enters secure mode, and the Shizuku module performs no calls while it is active.
- R6: Never run `uiautomator dump` during live windows (it suppresses ShyBlack on this phone).

## D. Battery
- B1: `dumpsys batterystats --reset`, then a 2-hour idle-shift comparison of Shizuku-off versus Shizuku-on (server running, wireless debugging on). Report mAh and wakelocks for ShyBlack, Shizuku and adbd.

## E. Permission failures
- P1: revoke Shizuku permission while the app runs; the state flips to NOT_AUTHORIZED and nothing crashes.
- P2: disable ShyBlack's accessibility service; `MonitoringCapabilityPolicy` reports ACCESSIBILITY_DISABLED, and the Shizuku module does **not** re-enable it.

## Out of scope (forbidden)
Real ride acceptance, any `input` or injection test against ride apps, FLAG_SECURE capture attempts, and installing on the owner's phone without approval in that session.
