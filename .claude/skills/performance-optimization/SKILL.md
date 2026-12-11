---
name: performance-optimization
description: Measure and reduce ShyBlack detection latency, OCR frequency and cost, main-thread work, SharedPreferences I/O, memory/bitmap usage, battery drain, polling (800 ms tick, 1 s Flutter sync) and APK size, without reducing detection coverage or reliability. Use for "slow", "battery drain", "phone heats up", "too much OCR", "lag", or latency targets.
---

# Performance Optimization

## Objective
Measurable improvements (before/after numbers) in latency, CPU, battery, I/O or size, with detection
coverage and safety unchanged.

## When to use
Latency complaints, battery/thermal issues, ANR/jank, excessive OCR, large APK, slow history UI.

## Known hot spots (verify current state first)
| Area | Where | Issue ID |
|---|---|---|
| OCR every ~1.5 s while idle ride window visible; 1 h ride-context tick | `ShyBlackAccessibilityService` `captureScreen`/`periodicInspection`, `RIDE_CONTEXT_TTL_MS` | H2 |
| Prefs write per accessibility event (all apps); whole-file rewrites incl. JSON blobs | `DetectionStore.recordAccessibilityEvent`, diagnostics recorders | H6 |
| Full window-tree traversal on main looper; active root traversed twice | `inspectRelevantWindows` | H6 / dead-code list |
| `loadSettings()` parsed on every event | `handleAccessibilityEvent` | — |
| Latency history sorted on every detection (500 entries) | `recordDetectionLatency` | — |
| Flutter 1 s polling of snapshot + pending | `MonitoringController._ensureTimer` | — |
| ML Kit bundled twice; test-screen assets in release; 82.5 MB APK | `build.gradle.kts`, `pubspec.yaml` | dead-code list |

## Required inspection steps
1. Establish a baseline on the same device/build (label REAL DEVICE or EMULATOR):
   - Latency: `ShyBlackTiming platform=… totalMs=` samples; Diagnostics p50/p95/p99.
   - OCR rate: count `ocr-start` per minute idle vs. during offers.
   - CPU/battery: `adb shell dumpsys batterystats --reset`, run N minutes, then `dumpsys batterystats <pkg>`;
     `adb shell top -n 1 | grep shyblack`; `dumpsys gfxinfo` for UI.
   - I/O: count prefs commits (instrument temporarily in a debug build only, then remove the instrumentation).
   - Memory: `adb shell dumpsys meminfo <pkg>`.
   - Size: `flutter build apk --release --analyze-size` (or APK file size per ABI).
2. Read the code path you intend to change and its tests.

## Workflow
1. State the target metric and a coverage guard. Example: "Reduce idle OCR to ≤ 1/10 s while keeping
   detection of offers with an empty accessibility tree within 2 s."
2. Change one thing at a time. Prefer event-driven triggers, change-detection (skip OCR when window
   bounds/text signature unchanged), throttled diagnostics writes, caching parsed settings with
   invalidation on `syncSettings`, and moving traversal off the main thread only where node APIs allow.
3. Re-measure with the same protocol and sample size. Report deltas with sample counts.
4. Run full unit suites; run detection regression (`ride-detection-engine` validation) on device if the
   trigger/cadence changed.

## Safety restrictions
- Never optimize by removing necessary coverage: no disabling OCR fallback, periodic inspection, retries,
  or platforms unless the user explicitly approves the trade-off with numbers.
- Never skip safety checks (secure-app, dispatch re-validation, dedupe) for speed.
- Do not change `notificationTimeout`, event types or flags in `accessibility_service_config.xml` without
  verifying no offer types are lost.
- Remove any temporary profiling instrumentation before finishing.

## Validation checklist
- [ ] Baseline and after numbers, same device/build/protocol, with sample sizes.
- [ ] Coverage guard demonstrated (offer still detected within stated time).
- [ ] Tests pass.
- [ ] No safety gate altered.

## Expected deliverables
`PERFORMANCE_METRICS.md`-style table (metric, baseline, after, delta, n, method, environment label),
changed files, coverage evidence.

## Failure handling
- No device for measurement: deliver code-level analysis only and label it "estimated, not measured".
- Improvement reduces coverage: revert or present the trade-off for decision.
- Noisy measurements: increase sample size and report variance. Don't cherry-pick.

## Example triggers
- "ShyBlack drains my battery while Uber is open."
- "Reduce time from offer appearing to Match tap."
- "Why is the APK 82 MB?"
- "Stop OCR running constantly."
