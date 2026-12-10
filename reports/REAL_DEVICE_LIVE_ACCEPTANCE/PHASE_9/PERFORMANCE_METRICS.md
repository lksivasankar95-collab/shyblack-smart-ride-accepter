# Phase 9 — Performance Metrics

Session: 2026-12-09, device `ZN5224DQ2V`. All times from device logcat.

## Headline

- **Acceptance latency (dispatch → platform confirmation): NOT MEASURABLE.**
  0 dispatches, 0 confirmations.
- **Detection latency measured:** ≈ **540 ms** from the first OCR trigger for the
  offer to the `detect` decision log. The app's Diagnostics independently
  reported **547 ms** for this offer.

## Offer O-1 timing (Uber ₹162.17)

| Stage | Timestamp | Delta |
| --- | --- | --- |
| First OCR trigger for offer crop | 21:27:57.913 | — |
| OCR text extracted (`rawLen=219`) | 21:27:58.425 | **512 ms** |
| OCR candidate classified (`offer=true`) | 21:27:58.449 | 24 ms |
| `detect` decision logged | 21:27:58.453 | 4 ms |
| **Trigger → decision** | | **540 ms** |

Breakdown requested by Phase 9:

| Metric | Value |
| --- | --- |
| Offer appearance → detection | ≈ 540 ms (proxy: first OCR trigger) |
| Detection → fare extraction | 512 ms (OCR extraction into `fare=162.17`) |
| Eligibility processing | ~4–28 ms (candidate → policy → detect log) |
| Decision → action dispatch | **N/A** (`decision=false`) |
| Action dispatch → confirmation | **N/A** (no dispatch) |

## Duplicate re-detections

The same offer was re-scanned at 21:29:18–21:29:28 (8 OCR hits, 5 decision
records). Each was `duplicate=true` after the first; all had `pickupKm=null` and
`decision=false`. Re-scan cadence was roughly 1.5–2.5 s.

## App-reported diagnostics (this session)

| Metric | Value |
| --- | --- |
| Detection latency | **547 ms** |
| p50 / p95 / p99 | 200 / 438 / 640 ms |
| Maximum latency | 827 ms |
| Last dispatch result | `not_reached` |
| Safety gate result | `not_reached` |
| Acceptance verification | `blocked_by_safety_gate` |
| Service starts / restarts | 21 / 9 |

(p50/p95/p99/max are the app's rolling historical values, not single-event
measurements; the 547 ms is this offer.)

## What cannot be claimed

- No detection→dispatch latency.
- No dispatch→confirmation latency.
- No "auto-accept in N ms" claim. The fast path was never entered because the
  pickup-distance gate held `decision=false`.

## Session duration

- Armed monitoring: ~21:20:00 – 21:39:26 → **≈19 min 26 s**
  (ended early on the stale-build blocker; authorized max 60 min, not reached).
- Monitoring service fully stopped ~21:41:50; final safe state 21:42:03.
