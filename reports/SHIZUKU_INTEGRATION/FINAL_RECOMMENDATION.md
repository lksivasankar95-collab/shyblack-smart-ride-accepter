# Final Recommendation: Shizuku for ShyBlack Smart Ride Accepter

Date: 2026-12-16. Basis: CODE (HEAD `af5dc32`), DOCS (Shizuku, AOSP), REAL DEVICE results from earlier committed reports.

**No new device measurement was made**: no device was connected, and nothing was installed. No source code was changed.

## Verdict: **NO-GO**

Shizuku would not give ShyBlack a genuine, measurable improvement through any legitimate use. It is unnecessary for this project.

## Why

| Question | Answer | Evidence |
|---|---|---|
| Faster offer detection? | No. Accessibility events are push-based (68 ms measured); Shizuku can only poll | RIDE_AUTOMATION_ANALYSIS §1 |
| Better background reliability? | No, worse. The Shizuku server dies on every reboot and needs Wi-Fi to restart; the accessibility service is rebound by the system | Shizuku setup guide; PROJECT_AUDIT §6 |
| Faster OCR? | No. ML Kit takes 220–1080 ms and is the bottleneck; ShyBlack self-limits to 1.5 s, well above the screenshot floor; FLAG_SECURE stays black | REAL_DEVICE_LIVE_ACCEPTANCE/PERFORMANCE_METRICS |
| Lifecycle / notifications? | Standard APIs suffice (accessibility windows, UsageStats, NotificationListenerService) | ANDROID_PERMISSION_MATRIX |
| Permission diagnostics? | Small gain, debug-only; the developer already has ADB | PROPOSED_ARCHITECTURE |
| Uber/Ola accept taps? | Only through shell input injection, which is a **prohibited bypass** | RIDE_AUTOMATION_ANALYSIS §7 |
| Android 17 support? | **Official Shizuku (13.6.0) does not list Android 17**; community reports it is broken; only unofficial forks claim support | SHIZUKU_FEASIBILITY §6 |
| Security cost? | High. Shell-level injection, screen and log access over an app that already reads all ride screens, plus permanent wireless debugging | SECURITY_AND_COMPLIANCE §1 |

## Technically impossible requirements (or impossible within the rules)
1. **Shizuku that survives a reboot without root**: not possible with the official build, except v13.6 auto-start on a trusted Wi-Fi (Android 13+). Drivers on mobile data have no trusted Wi-Fi.
2. **Official Shizuku on Android 17 / the moto g57 power**: no official support as of this report.
3. **Making Uber or Ola accept automated taps without injection**: not possible. Both apps receive the accessibility events and discard them, and the only way around that is a bypass.
4. **Capturing FLAG_SECURE windows through Shizuku**: shell lacks `CAPTURE_SECURE_VIDEO_OUTPUT`.
5. **An officially authorized acceptance integration**: none exists for these driver apps.
6. **Measuring the Match/Accept button behaviour live in this task**: no device was connected and no live offers were available. Prior REAL DEVICE evidence was used instead.
7. **Battery measurements**: not performed (TEST_PLAN §D).

## What to do instead (optional, no Shizuku)
- Keep AccessibilityService as the only detection and interaction path. No change is needed.
- If field diagnostics are wanted, add standard-API signals: `ApplicationExitInfo` for kill reasons, and the own app's standby bucket.
- Keep Uber and Ola alert/highlight as the reliable path for the driver. Their apps ignore accessibility taps (REAL DEVICE, earlier).

## Open item for the owner
The current code allows auto-accept on all platforms without platform authorization (ComplianceGate `true`, owner decision 2026-12-13). That contradicts this task's Phase 5 rule. See SECURITY_AND_COMPLIANCE §4. **Unchanged; awaiting the owner's decision.**

## Files in this report
PROJECT_AUDIT.md, SHIZUKU_FEASIBILITY.md, ANDROID_PERMISSION_MATRIX.md, RIDE_AUTOMATION_ANALYSIS.md, PROPOSED_ARCHITECTURE.md, SECURITY_AND_COMPLIANCE.md, TEST_PLAN.md, FINAL_RECOMMENDATION.md (all new; no other file changed).

Tests: none run. This task changed documentation only, and no code changed.
