# Latency Analysis

- Source: on-device Diagnostics panel, `diagnostics_final.xml`
- Window: 2026-12-08 08:26:36 → 08:58:03 IST

## Measured detection latency
| Metric | Value |
|---|---|
| Last detection latency | 255 ms |
| p50 | 203 ms |
| p95 | 413 ms |
| p99 | 730 ms |
| Maximum | 827 ms |

## Configured cadence / limits
- Inspection tick interval: 1800 ms
- OCR minimum interval: 1500 ms
- Signature dedupe window: 20000 ms
- Accessibility `notificationTimeout`: 50 ms (config) / 250 ms (reported by dumpsys)

## Interpretation
- Median detection latency (~0.20 s) is comfortably below the 1.8 s tick and the ~1.5 s OCR floor,
  so offers are recognized well within a normal offer display duration.
- Worst observed latency (0.83 s) is still below one tick interval; no offer in the window showed a
  latency spike that would cause it to be missed by the cadence.
- Because OCR is single-in-flight, worst-case added delay when both platforms offer simultaneously
  is roughly the other platform's OCR duration (sub-second here).
- The on-device timings confirm the pipeline is responsive for real live offers.

## Verdict
**PASS** — latency distribution is within acceptable bounds for live offer detection.
