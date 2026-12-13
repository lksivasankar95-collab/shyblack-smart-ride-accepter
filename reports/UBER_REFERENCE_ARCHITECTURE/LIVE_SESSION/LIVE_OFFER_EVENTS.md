# Live offer events (REAL DEVICE, 2026-12-14 03:56:18 – 04:07:40 IST)

Source: `live_logcat_session.txt` (gitignored, local only). ShyBlack logs numbers and flags only, so there are no addresses or rider data. Capture stopped by the owner at about 04:07 (planned 30 min).

## Totals
| Measure | Value |
|---|---|
| Uber `detect` lines | 30 |
| New-offer records (`duplicate=false`) | 9 |
| Repeat sightings correctly marked duplicate | 21 |
| Fare values seen | ₹86.30 (03:59–04:03), ₹86.35 (04:05–04:06) |
| Source | OCR on 30/30 |
| Fare parsed | 30/30 |
| Pickup | KNOWN 27 (0.0 km with a short ETA, or 0.3 km), EXTRACTION_FAILED 3 |
| Trip distance | not logged by ShyBlack (only the pickup is used) |
| Action target found by OCR | 30/30 (`MATCH` or `CONFIRM`) |
| Rapido/Ola detections | 0 |

The same ₹86.30 card appeared repeatedly over 4 minutes. Uber evidently re-presented it after it was not accepted. The logs cannot tell whether this was one rider request or several requests with the same fare.

## New-offer records
| Time | Fare | Pickup | Status | Label | ShyBlack decision |
|---|---|---|---|---|---|
| 03:59:02.031 | ₹86.30 | 0.0 km | KNOWN | MATCH | gesture tap **sent** 03:59:02.881 |
| 03:59:26.460 | ₹86.30 | 0.0 km | KNOWN | CONFIRM | blocked: duplicate action |
| 04:01:22.050 | ₹86.30 | 0.0 km | KNOWN | MATCH | gesture tap **sent** 04:01:22.515 → final **STILL_OFFERING** |
| 04:01:46.314 | ₹86.30 | 0.0 km | KNOWN | CONFIRM | blocked: duplicate action |
| 04:03:21.883 | ₹86.30 | 0.0 km | KNOWN | MATCH | gesture tap **sent** 04:03:22.317 |
| 04:03:44.296 | ₹86.30 | — | EXTRACTION_FAILED | CONFIRM | not eligible (pickup unknown, fails closed) |
| 04:05:01.821 | ₹86.35 | 0.0 km | KNOWN | MATCH | blocked: confirmation stale (175 ms) |
| 04:06:01.629 | ₹86.35 | — | EXTRACTION_FAILED | MATCH | not eligible (pickup unknown) |
| 04:06:46.802 | ₹86.35 | 0.3 km | KNOWN | MATCH | blocked: target changed before dispatch |

**3 real gesture taps were sent** while auto-accept was ON. **0 were confirmed by Uber.** One ended `STILL_OFFERING` after 10 checks. The other two have no final verdict in the log: the uiautomator dumps at 03:59:02 and 04:03:22 paused ShyBlack's accessibility service during their verification. UC1 counted one rejection (`uber-capability streak=1 capability=UNKNOWN`).

Detection latency for the first record, event → identified (screenshot + OCR): **581 ms**; event → tap: 1 448 ms. Target confidence 90 %.
