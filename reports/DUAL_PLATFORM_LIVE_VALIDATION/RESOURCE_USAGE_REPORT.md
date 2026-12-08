# Resource Usage Report

- Window: 2026-12-08 08:26:36 → 08:58:03 IST (≈31.5 min)
- Evidence: `evidence/dual_platform_20261208_081958/live_logcat.txt` (2,849,940 bytes / 16,647 lines)

## Battery / thermal
| Metric | Start | End |
|---|---|---|
| Battery level | 93% | 94% |
| Charging | USB | USB |
| Temperature | 33.0 °C | 32.0 °C |

The device was USB-powered; the level increased slightly and temperature stayed flat. No thermal
pressure was observed during monitoring + OCR.

## Memory (app process)
| Metric | Start | End |
|---|---|---|
| TOTAL PSS | 77,349 KB (≈75.5 MB) | 124,090 KB (≈121 MB) |
| TOTAL RSS | 189,644 KB (≈185 MB) | 207,716 KB (≈203 MB) |
| Swap PSS | 166 KB | 25,134 KB |

- PSS rose during warm-up from ≈75 MB to ≈121 MB, then **stabilized around 120–124 MB** across the
  window (chunk 1: 123.9 MB, chunk 2: 122.9 MB, final: 124.1 MB). This is consistent with OCR model /
  bitmap cache warm-up rather than unbounded growth.
- Experience suggests continued long-run monitoring should be watched for steady-state memory, but no
  leak trend was observed over ~30 minutes.

## Service stability
- Monitoring foreground service: **ALIVE**, `Monitoring intent = RUNNING`.
- `Service starts / restarts = 16 / 8` (inflated by the rebuild, force-stops and relaunches performed
  during setup; no crash loop observed during the window).
- Last restore: `android.intent.action.BOOT_COMPLETED • OK`.

## Verdict
**PASS** — resource usage was stable over the 30-minute observation. Battery/thermal impact was
negligible; memory reached a stable plateau.
