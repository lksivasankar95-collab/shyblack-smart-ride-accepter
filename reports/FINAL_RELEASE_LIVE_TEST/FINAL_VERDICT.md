# Final Verdict

## **PARTIAL PASS**

The release build, installation, permissions/services and live detection of a genuine offer are independently verified.
Acceptance execution and confirmation were not verified: they are **BLOCKED by design** (`ComplianceGate` off; the user
chose on 2026-12-11 to keep it off).

Device: moto g57 power (ZN5224DQ2V), Android 17 / SDK 37 · Build: `1.0.1+3`, APK SHA-256
`d8ca591f2887d06048c0c42b9d7fd1ebdf1a535a4a8464cdfe4a2e979117527f`, QA-signed `CN=ShyBlack E2E`.

| Phase | Outcome | Label | Report |
|---|---|---|---|
| 1 Audit | Done. Acceptance disabled by `ComplianceGate=false` + no gesture capability; min fare ₹50, max pickup 2 km, confidence 60%, auto-accept OFF | — | this folder |
| 2 Device preflight | PASS: 1 authorized device, stable USB, 65 G free, app not previously installed | REAL DEVICE | DEVICE_INSTALLATION_REPORT |
| 3 Tests + build | PASS: analyze 0 issues; Flutter 134/134; Kotlin 247/247 (0 skipped); release APK built and v2-verified. No integration tests exist. | UNIT / BUILD | RELEASE_BUILD_REPORT, APK_SIGNATURE_AND_HASH |
| 4 Install | PASS: fresh install, installed hash = built hash, launches without crash | REAL DEVICE | DEVICE_INSTALLATION_REPORT |
| 5 Permissions/services | PASS: a11y bound, notifications, overlay, battery exemption, FGS (specialUse) alive; survives app switching. Screen-off **PARTIAL** (≈8 s only). | REAL DEVICE | DEVICE_PERMISSION_REPORT |
| 6 Live detection | PASS for 1 genuine Rapido offer (₹152, background, 68 ms, persisted, alerted, no duplicate). Uber: no offer arrived. Ola: BLOCKED (account under review). Pickup distance not observable. | REAL DEVICE | LIVE_OFFER_DETECTION_REPORT |
| 7 Auto-accept | **BLOCKED (by design)**: dispatch `not_reached`, 0 taps, 0 acceptances | REAL DEVICE | AUTO_ACCEPT_EXECUTION_REPORT |
| 8 Stability | PARTIAL: ~16 min, same PID throughout, 0 crashes, 0 restarts; most edge cases not encountered | REAL DEVICE | PERFORMANCE_METRICS |

## Code changed in this session
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`:
  `recordPersisted(System.currentTimeMillis())` instead of `elapsedRealtime()` (FAILURE_ANALYSIS F1).
  Kotlin tests after the fix: **247 passed, 0 failed, 0 skipped** (`logs/kotlin_test_after_fix.txt`).
  **Not included in the installed APK**: a rebuild and `adb install -r` are needed to ship it.
- `.claude/skills/project-audit/references/known-issues.md`: added N1–N3 and a B3 update.
- No safety gate, test or existing report was modified or removed.

## Device state left behind
ShyBlack `1.0.1+3` installed, monitoring **RUNNING**, accessibility enabled, notifications/overlay granted, battery
exemption added, production auto-accept OFF. `stay_on_while_plugged_in` restored to 2. Ride apps untouched (launched
only; no taps inside them).

## Unresolved blockers
1. Real acceptance needs documented platform authorization plus a deliberate code change (user declined).
2. Uber detection on this release not yet observed with a real offer; Ola account not active.
3. Pickup distance not visible on release builds (N2), so the pickup filter is unverifiable on device.
4. Build from an uncommitted working tree; QA signing identity only.
