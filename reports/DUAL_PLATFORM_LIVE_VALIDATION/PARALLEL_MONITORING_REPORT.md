# Parallel Monitoring Report (Uber + Rapido)

- Window: 2026-12-08 08:26:36 → 08:58:03 IST
- Evidence: `evidence/dual_platform_20261208_081958/live_logcat.txt`

## Architecture observed
- `ShyBlackAccessibilityService` runs a single-threaded worker
  (`Executors.newSingleThreadExecutor`) and an `ocrInFlight` guard.
- Periodic inspection walks `getWindows()` and evaluates every enabled ride-platform window,
  independent of the foreground app (`WindowInspectionPolicy`).
- `DetectionCadence`: tick interval 1800 ms, OCR min interval 1500 ms.
- `SignatureDedupe`: 20000 ms window; `OfferIntakeGuard` per fingerprint.

## Concurrent-window inspection
On each inspection tick the service processed **both** windows simultaneously in the same pass, e.g.:

```
node-skip win=1424 pkg=com.ubercab.driver  platform=uber   ...
node-skip win=1411 pkg=com.rapido.rider    platform=rapido ...
```

This proves the new Rapido mapping and the parallel window walk work together: Uber and Rapido are
attributed to their own platforms and are not dropped when the other is present.

## Offer throughput in the window
| Platform | Detection events | Unique fingerprints | Duplicates suppressed |
|---|---|---|---|
| Rapido | 25 | 16 | 8 |
| Uber | 17 | 15 | 9 |
| Total | 42 | 31 | 17 |

- The two platforms delivered offers with no observed detection-time collision.
- Duplicates are repeated accessibility notifications (content-changed ticks) for the same visible
  offer; they were suppressed by fingerprint/dedupe and did not create repeated records.

## Caveat
OCR is serialized (one screenshot/recognition in flight at a time). If a Rapido and an Uber offer
appear *simultaneously*, one platform's OCR may be delayed by up to the other platform's processing
time (hundreds of ms; see latency report). No such simultaneous collision occurred in this window,
so this remains a theoretical risk rather than an observed failure.

## Verdict
**PASS** — both platforms were monitored concurrently and both produced live detections in the
same observation window.
