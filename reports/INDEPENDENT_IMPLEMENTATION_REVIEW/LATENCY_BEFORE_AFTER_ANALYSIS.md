# Latency Before / After Analysis

## There is no "after" yet

No latency fix (B1–B6) has been implemented (AUDIT_VS_IMPLEMENTATION_COMPARISON.md). The only
code change since `0d05526` is diagnostics (L1–L3), which adds logging work but no logic.
A before/after comparison is therefore **not possible**, and none is claimed.

## Baseline to beat (REAL DEVICE)

| Metric | Source | n | P50 | P95 | Max |
|---|---|---|---|---|---|
| receipt → click (`eventToExecutedMs`) | 13–14 Dec logs | 8 | 168 | 288 | 288 |
| event hand-over (`deliveryMs` at dispatch) | same | 8 | 191 | 354 | 354 |
| window read, passes ≥ 40 ms | L2, 07:50–07:58 | 376 | 54–58 | 119–177 | 607 |
| main-thread wait before tap (`queuedToStartMs`) | logs | 8 | 20 | 80 | 80 |
| pre-tap checks + click (`startToExecutedMs`) | logs | 8 | 56 | 82 | 82 |
| Rapido events delivered ≥ 100 ms late | L2 | 993 | 524 | 2,318 | 3,300 |
| historical detection latency (8 Dec, older build, Diagnostics panel) | `reports/DUAL_PLATFORM_LIVE_VALIDATION/LATENCY_ANALYSIS.md` | — | 203 | 413 | 827 |

The 8 Dec numbers measure event → persisted on an older build and are not directly comparable
(different end point; persistence now happens after the early dispatch).

## Does the L1–L3 build itself change latency?

Possibly slightly: L2 logs every Rapido event delivered ≥ 100 ms late (993 lines in 10 min).
`Log.i` costs are small but non-zero and on the main thread. No measurement isolates this; the
next build should aggregate L2 (LOGGING_AND_EVIDENCE_ANALYSIS.md) before any A/B comparison.

## Required measurement protocol for the next phase

1. Same phone, same Rapido version, Rapido online, auto-accept state recorded.
2. ≥ 30 Rapido cards per build (detections, not only taps) for window-read and hand-over metrics;
   all taps for receipt→click.
3. Report n, P50, P95, max per metric; same scripts for before and after.
4. Never infer acceptance from speed: Rapido's server allocates the order.
