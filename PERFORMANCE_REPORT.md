# Performance Report

Audit date: 2026-12-04

## Instrumentation present

The native pipeline records event-to-identification, identification-to-extraction, extraction-to-decision, decision-to-persistence, total latency, and rolling p50/p95/p99/max values. This is the correct boundary for measuring decision latency without inventing device-independent claims.

Current controls include:

- Immediate scheduling for supported ride-package events.
- 800 ms throttling for unrelated-app events and an 800 ms periodic inspection cadence.
- 1,500 ms minimum OCR interval.
- 2,500 ms event TTL.
- Single-threaded decision worker.
- Maximum extracted text length 6,000 and traversal depth 48.
- In-flight, signature, native queue, and SQLite deduplication.
- OCR crop selection and self-overlay masking.

## Audit changes affecting performance/reliability

- Accessibility action-node ownership is now deterministic, eliminating leaked candidates and invalid post-traversal handles.
- Package visibility was reduced without removing driver-app notification navigation.
- Dart files were normalized; no architectural rewrite or extra background polling was introduced.

## Measurements

No fresh latency sample was produced because native tests/build and a physical Android device were unavailable. The 50 ms target is therefore not claimed. Source-level timing is measured with `SystemClock.elapsedRealtime`, but real latency depends on OEM accessibility delivery, window availability, tree size, screenshot/OCR fallback, ML Kit warm-up, CPU state, and storage.

For final validation, collect cold/warm samples on each supported Android version and report p50/p95/p99 separately for node-tree detection and OCR fallback. Do not combine UI polling delay with native decision latency.

## PHASE 2 VALIDATION

No new latency measurement was possible. Kotlin compilation and tests were not reached, and the connected device is ADB-unauthorized. No fabricated benchmark or historical result is reported as current evidence.

After authorization and installation, capture native diagnostic p50/p95/p99/max values for at least 100 synthetic node-tree detections and 100 OCR fallbacks. Record CPU, memory, wakeups, and battery impact during a 30-minute idle monitoring interval and an active synthetic-offer interval. Keep `realPlatformActionsAllowed=false` throughout.

## PHASE 3 VALIDATION

The device is now ADB-authorized, but no compiled ShyBlack APK is available and the package is not installed. Therefore no CPU, memory, battery, startup, OCR, or detection-latency sample was collected. Performance measurements remain blocked by release-candidate production, not device authorization.
