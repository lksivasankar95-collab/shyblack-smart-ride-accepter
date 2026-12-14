# Audit vs Implementation Comparison

Review time 2026-12-14 ≈ 08:15. Branch `platform-aware-fixes-1.0.14`, HEAD `0d05526`.
Working tree: 3 modified files (diagnostics L1–L3 + 2 tests), untracked `reports/FULL_PROJECT_AUDIT/`.

## Expected paths

| Path | Exists? |
|---|---|
| `reports/FULL_PROJECT_AUDIT/` | Yes — 10 reports + `proposed_patches/` (written today by this assistant) |
| `reports/FULL_PROJECT_AUDIT/IMPLEMENTATION/` | **No — missing.** No implementation phase has been run |
| `proposed_patches/` (repo root) | **No — missing.** The only proposal is `reports/FULL_PROJECT_AUDIT/proposed_patches/P1_node_prefetch.diff` |
| Other diffs | `reports/RAPIDO_AUTO_ACCEPT_FIX/logs/gate_off_commit_8e4115e.diff` (historical evidence, unrelated to these findings) |

## Comparison

| Audit finding (source) | Proposed fix | Actual implementation (code) | Test evidence | Before | After | Status |
|---|---|---|---|---|---|---|
| R1 History drops reason/method/timestamps on late sync (`RELIABILITY_AUDIT.md` R1) | Merge NULL detail columns when state unchanged | None. `ride_offer.dart:92` still `if (this == next …) return false`; `applyNativeState` still returns `ignored` with no write | None (gap confirmed: `test/outcome_persistence_test.dart` always inserts `acceptanceAuthorized`) | ₹83 07:05 row: no reason, "No automatic tap" | — | **NOT FIXED** |
| R2 ₹83 cause | Needs R1 + retention | — | — | unknown | unknown | **UNVERIFIED** (evidence lost) |
| R3 UNVERIFIED after Rapido loading screen | Extend verification | None | None | ₹76: `attempt=9 final=true windows=1`, 5.6 s | — | **NOT FIXED** (root cause now proven, see POST_TAP_BLOCKING_ANALYSIS.md) |
| R4 stacked card fare unreadable | Parse after screenshot | None; auto-screenshot watcher armed, **0 captures** (no fare-less card since 07:55) | None | window 9719 fare null ~20 s | — | **UNVERIFIED** |
| B1 node-by-node main-thread reads | Prefetch patch | **Not applied.** `inspectRelevantWindows` uses `window.root`; `collectText` uses `node.getChild(index)` | Patch never compiled or tested | slow-inspection P50 54–58 / P95 119–177 / max 607 ms | — | **NOT FIXED** |
| B2 post-tap stall 1.5–3.3 s | Off-main verify; skip periodic during verify | None | None | event-late P95 2,318 / max 3,300 ms | — | **NOT FIXED** |
| B3 dispatch queue wait | via B1/B2 | None | — | queuedToStart P50 20 / max 80 ms | — | **NOT FIXED** |
| B4 repeated OCR on fare-less frames | Back-off | None | — | 115 OCR-assist starts / 10 min | — | **NOT FIXED** |
| B5 entitlement verified 3× per eligible offer | Reuse for notification text; measure | None | — | cost unmeasured | — | **NOT FIXED / UNVERIFIED** |
| B6 extra `rootInActiveWindow` reads | One read per pass | None | — | unmeasured | — | **NOT FIXED** |
| B7 log volume vs 256 KiB buffer | Rate-limit, durable log | None. L2 (added today) **increased** volume: `rapido-event-late` 993 lines/10 min | — | 07:05 evidence lost by 07:13 | worse | **REGRESSION (diagnostics only)** — see LOGGING_AND_EVIDENCE_ANALYSIS.md |
| Diagnostics L1–L3 (pre-audit request) | add timing + failure phrase | **Implemented, uncommitted, installed 07:50:25** | Kotlin 528/528 incl. 2 new L3 tests; device lines present (`win-added` 157, `slow-inspection` 376, `rapido-event-late` 993) | — | — | **FIXED (as instrumentation)**; L3 phrase line **unverified on device** (no FAILED outcome since install) |

No report in the repository claims any of the FULL_PROJECT_AUDIT fixes as PASS, so there is no
"reported PASS" to refute for these items. Older reports contradict current code/logs (e.g.
`THREE_PLATFORM_ACCEPTANCE_AUDIT/FINAL_VERDICT.md` "No platform has shown an accepted-ride state",
while today's capture has 4 Rapido `outcome=CONFIRMED` verifications (plus 2 FAILED, 1 UNVERIFIED)) — they are stale, as
CLAUDE.md warns.
