# Failure Analysis

## F1: Diagnostics "Persisted" shows a wrong time (genuine bug, FIXED in source, NOT in the installed APK)
- **Symptom (REAL DEVICE):** Diagnostics → Persistence & notification → "Persisted **01:33:58**" for an offer detected
  at 06:08:29 (`08_diagnostics_2.png`).
- **Root cause:** `ShyBlackAccessibilityService.kt` passed `SystemClock.elapsedRealtime()` (ms since boot) to
  `DetectionStore.recordPersisted()`. Dart `DiagnosticsSnapshot._time()` treats the value as epoch millis.
- **Proof:** `/proc/uptime` = 504,382 s at 06:10:54, so uptime at 06:08:29 ≈ 504,237 s = 5 d 20:03:57. As epoch that is
  1970-01-06 20:03:57 UTC, which is **01:33:57 IST**, matching the display.
- **Scope:** only "Persisted" is affected in the UI. `lastExtractedAt` / `lastDecidedAt` also store elapsed time, but no
  screen displays them. Latency values are unaffected (they correctly use the monotonic clock).
- **Fix:** `recordPersisted(System.currentTimeMillis())`; `persistedAt` remains monotonic for latency arithmetic
  (`ShyBlackAccessibilityService.kt` ~1316). Kotlin tests re-run after the fix: see FINAL_VERDICT.
- **Not done:** no new APK was built or installed with this fix. The installed APK (`d8ca591f…`) still has the bug.
  No regression test was added: the call site is inside the AccessibilityService, which has no JVM test harness (known gap).

## F2: Accessibility service briefly unbound at 06:10:04 (test artifact, not an app defect)
- **Symptom:** watcher `live=[pid=25255 fg=1 a11y=0]` at 06:10:04, rebound at 06:10:08 with the same PID.
- **Root cause:** my `adb shell uiautomator dump` calls. System log at 06:10:04.424:
  `AccessibilityManagerService: changeCurrentUserForTestAutomationIfNeededLocked(0)` → UiAutomation connected, which
  suppresses other accessibility services while it runs. Matching entries at 06:09:52–53 correspond to earlier dumps.
- **Action:** stopped using uiautomator during the live window; screenshots only. Note for future sessions: **do not run
  `uiautomator dump` while waiting for offers**, because offers during that gap would be missed.

## F3: Release build attempt 1 failed (operator error)
- Sourcing `signing-credentials.txt` in bash broke on an unquoted Windows path with spaces, so signing env vars were empty and
  `packageRelease` failed. Fixed by parsing values individually. No code change.

## F4: Screen-off test inconclusive (environment)
- `stay_on_while_plugged_in=2` (USB) re-woke the screen in 0.9 s; with it temporarily set to 0, the screen was still
  woken by another source (ride app or driver) after ~8 s. Service survived both, but a sustained screen-off/Doze test was
  not achieved. Setting restored to 2.

## F5: Coverage gaps (environment, not failures)
- Ola account "Documents under review", so no Ola offers possible.
- No Uber offer arrived in the ~16-min window.
- No low-fare, over-pickup-limit, OCR-path or duplicate-reappearance cases occurred.
- Pickup distance is not visible in release evidence (UI does not show it; debug logs stripped, DB not readable without
  `run-as`). **Recommendation:** show `pickupDistanceKm`/`pickupStatus` in History detail or Diagnostics so release builds
  can be validated.

## F6: Acceptance blocked (by design, not a failure)
See AUTO_ACCEPT_EXECUTION_REPORT.md. The user chose to keep `ComplianceGate` off.

## Other observations
- Build is from an uncommitted working tree (≈65 changed/untracked files) on top of `14f6310`; not reproducible from git.
- APK is QA-signed (`CN=ShyBlack E2E`); no production signing identity is configured.
- The ShyBlack floating panel and the Rapido/Uber bubbles overlap at top-left, partly covering ride-app content
  (`03_fg_*.png`). Worth checking that the panel never covers an Accept button the driver needs.
