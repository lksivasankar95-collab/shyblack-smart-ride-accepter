# Before / After Comparison

**Only the "before" is measured on the device. The "after" columns are code-level facts or
estimates, not device measurements.** The new build is not installed.

## Behaviour (code-level, UNIT-tested)

| Area | Before (`0d05526` + L1–L3, installed 07:50) | After (this working tree) |
|---|---|---|
| Late native event for a row already in that or a later state | Detail dropped (`ignored`) | Missing detail merged (`detailMerged`); state unchanged |
| FAILED row whose tap event was dropped | "No automatic tap" | Tap method kept → "Automatic tap — app did not accept" |
| Failed row with no evidence (old rows) | "No automatic tap", no reason | "Not recorded — …" (explicit unknown) |
| Rapido check, visible inconclusive window | Ends at attempt 9 (~5.6 s) as UNVERIFIED | Re-read every 2 s up to 20 s; then `verify_timeout` |
| Final UNVERIFIED reason | `verify_unverified` | `verify_timeout` (or `verify_superseded`) |
| Overlapping taps, same platform | Both chains read the same screen; the older could take the newer's result | Older chain ends as `verify_superseded` (result unknown) |
| Result-check reads (Rapido, fast phase) | Up to 10 full reads on **main** | ≤ 3 on main (OCR attempts), rest on `shyblack-verify` |
| Late result after service destroy | Could post to a shut-down worker | Dropped (`destroyed` guard) |
| `rapido-event-late` lines | 1 per late event (993 per 10 min) | Outliers ≥ 1 s + 1 summary per 5 s |
| `slow-inspection` lines | 1 per pass ≥ 40 ms (375 per 10 min) | Outliers ≥ 200 ms + 1 summary per 5 s |
| `rapido-target` lines | Every pass (224 per 10 min) | Changes only |
| Durable offer evidence | None (logcat only, 256 KiB) | Journal ≤ 512 KiB, critical tier protected, exportable |

## Device metrics (REAL DEVICE, before only)

| Metric | Before (n, p50 / p95 / max) | After |
|---|---|---|
| Verification read on main, attempt 0 | 7 taps: 93–456 ms | **not measured** |
| First check delay (scheduled +200 ms) | +216 … +2,339 ms | **not measured** |
| `rapido-event-late` delivery | 993: 524 / 2,318 / 3,300 ms | **not measured** |
| Receipt → click | 8: 168 / 288 / 288 ms | **not measured** (Fix 2 touches post-tap work only) |
| ShyBlack log lines per 10 min | 2,059 | **not measured** (estimate: well under half) |

## How to measure "after" (requires approval to install)

1. Install the verified QA-signed `app-release.apk` with `adb install -r`. This forces auto-accept
   OFF; the owner decides whether to re-enable it.
2. Collect ≥ 30 Rapido cards. Compare `rapido-event-late-summary` during verification windows,
   `accept-verify … attempt=0 executedToObservedMs`, the `offMain=true` share, and lines per 10 min.
3. Check one real History row for method and reason, and the Diagnostics export `eventJournal`.
