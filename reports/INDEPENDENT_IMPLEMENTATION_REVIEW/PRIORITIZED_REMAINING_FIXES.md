# Prioritized Remaining Fixes

Scored 1 (low) – 5 (high). Order = reliability first, then latency, then cost.

| # | Fix | Latency gain | Reliability gain | Regression risk | Complexity | Testability | Needs owner approval because… |
|---|---|---|---|---|---|---|---|
| 1 | **History detail merge** (R1): fill NULL detail columns when state is unchanged/terminal | 0 | 5 | 1 | 1 | 5 (Dart unit) | — (History only) |
| 2 | **Verification late window with a visible but non-informative platform window** (R3) | 0 | 4 | 2 | 2 | 5 (Kotlin unit) | touches verification (no tap logic) |
| 3 | **Node prefetch** (B1) behind API gate + `nodes=` counter, device A/B | 3 (unknown size) | 2 | 2 | 2 | 3 (device) | detection path |
| 4 | **Log rate-limit + durable bounded event file** (B7) | 1 | 4 (evidence) | 1 | 3 | 4 | — |
| 5 | **Skip periodic full pass during same-platform verification; move verify reads/OCR handling off main** (B2) | 4 (post-tap) | 3 | 3 | 3 | 3 | detection/verification threading |
| 6 | **Stacked-card fare parsing** (R4) after a local screenshot of the layout | 0 | 5 if confirmed | 2 | 2 | 5 (fixture) | detection; fail-closed kept |
| 7 | Reuse decision-time entitlement result for notification wording only (B5a) | 1 | 0 | 1 | 1 | 4 | subscription code is frozen |
| 8 | Time `EntitlementGate.isValid`; then decide on token-signature memo (Stage 1 design) | ? | 0 | 2 | 2 | 4 | subscription code is frozen |
| 9 | One `rootInActiveWindow` per pass (B6) | 1 | 0 | 2 | 2 | 3 | — |
| 10 | Move traversal off main thread | 4 | 2 | 4 | 4 | 2 | structural |
| 11 | EventChannel push instead of 1 s polling (B8) | 0 | 3 (also shrinks R1 window) | 3 | 4 | 3 | bridge contract |

Not on the list (deliberately): anything that removes, skips or caches a dynamic safety check;
any change to duplicate-tap keys without a fixture; any change to ComplianceGate.
