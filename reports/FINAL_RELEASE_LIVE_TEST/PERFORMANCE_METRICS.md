# Performance Metrics (REAL DEVICE unless stated)

Sample size: **1 genuine offer.** None of these figures is statistically meaningful; they are single observations.

| Metric | Value | Source / method |
|---|---|---|
| Detection latency (event → persisted) | **68 ms** | Diagnostics "Detection latency"; p50/p95/p99/max all 68 ms (n=1) |
| Pipeline total duration (last offer pipeline) | **59 ms** | Diagnostics "Total duration" |
| Decision latency (separately) | not exposed in release (debug-only `decidedToPersistedMs` log stripped) | — |
| Detection → alert notification | ≈4 s **upper bound**: offer `detectedAt` 06:08:29.362; watcher first saw the notification at 06:08:33 (2–5 s poll, so imprecise) | notification `when`, watcher |
| Dispatch latency | N/A: no dispatch (gate) | — |
| Confirmation latency | N/A | — |
| Duplicate detections | 0 (Diagnostics "Duplicates prevented 0"; 1 row / 1 notification) | Diagnostics, History |
| False positives | 0 observed (1 detection, consistent with a real Rapido offer; fare value not independently cross-checked against the Rapido screen, which was not captured) | — |
| Failed dispatches | 0 (none attempted) | Diagnostics |
| Confirmed acceptances | 0 | Diagnostics |
| Accessibility events observed | 2,050 → 2,069 during ~20 s of browsing Diagnostics (06:10) | Diagnostics |
| Service restarts | 1 start / 0 restarts | Diagnostics "Service starts / restarts" |
| Process stability | same PID 25255 from 05:55 launch to 06:13 end; 0 crash-buffer entries | `pidof`, `logcat -b crash` |

## Build metrics (BUILD)
| Item | Value |
|---|---|
| `flutter analyze` | 109.1 s |
| Kotlin unit tests | BUILD SUCCESSFUL in 1 m 10 s |
| Release Gradle task | 52.1 s (second attempt; first failed on signing env) |
| APK size | 86,517,085 bytes |

Not measured: battery drain, OCR frequency (no OCR observed), memory, long-run Doze behavior.
