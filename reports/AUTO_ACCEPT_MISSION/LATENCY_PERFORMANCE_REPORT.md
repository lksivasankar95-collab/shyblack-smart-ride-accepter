# Latency & Performance Report

Label: **REAL DEVICE**, measured from `ShyBlackTiming accept-dispatch` lines (release build, `SystemClock.elapsedRealtime`). **n = 3** real dispatches, so percentiles are indicative only. No numbers are estimated.

| Stage | T-points | min | p50 | p95 | max |
|---|---|---|---|---|---|
| Detection (event → offer identified, includes screenshot + ML Kit OCR) | T1→T2 | 299 | 334 | 398 | 405 ms |
| Extraction (fare/pickup parse) | T2→T3 | 1 | 2 | 2 | 2 ms |
| Decision (eligibility + auto-accept policy) | T3→T4 | 0 | 0 | 0 | 0 ms |
| Dispatch queued | T4→T5 | 1 | 1 | 1 | 1 ms |
| Queue wait (front-of-queue on main) | T5→T6 | 0 | 0 | 0 | 0 ms |
| Re-validation + gesture dispatch | T6→T7 | 24 | 26 | 44 | 46 ms |
| **Local end-to-end (event → tap dispatched)** | T1→T7 | **326** | **363** | **444** | **453 ms** |
| Gesture completion (system) | after T7 | 88 | 106 | 108 | 108 ms |
| Platform confirmation | — | not available: no acceptance occurred | | | |

- `deliveryMs=-1` for all three: they were OCR-path detections (periodic or OCR trigger), not a single accessibility event, so event-delivery latency could not be measured for them.
- **The 1 ms target was not met and cannot be met.** ShyBlack's own decision work is about 0–3 ms. Screen capture plus OCR (~300–400 ms) dominates, because Uber's offer card has no accessibility text. Re-validation, which includes window and secure-app checks, adds ~25–45 ms. Any platform round-trip would come on top of that.
- Optimisations shipped: `notificationTimeout` 250 → 0 ms, tap before disk bookkeeping (early dispatch), `postAtFrontOfQueue` dispatch, and async bookkeeping on the worker.
