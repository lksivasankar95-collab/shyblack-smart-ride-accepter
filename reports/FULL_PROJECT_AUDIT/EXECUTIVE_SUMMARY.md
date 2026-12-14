# Executive Summary — ShyBlack Full Project Audit (2026-12-14)

**Scope:** whole repo (60 Kotlin / 13.9 k lines, 68 Dart / 14.1 k lines), plus REAL DEVICE logs from
13 Dec 23:08–23:49 and 14 Dec 07:14–08:00 (moto g57 power, Rapido 5.104.0).
**Mode:** audit only. No production code was changed during the audit; see "Audit-time state".

## Bottom line

1. **ShyBlack's decision logic is fast and correct.** Fare and pickup parsing plus the decision take
   ≈ 10 ms. Every ignored or rejected offer today matched the driver's ₹75 / 2.8 km settings. There
   were no duplicate taps and no false safety blocks in the captured logs.
2. **The time goes into reading the screen on the main thread.** Each read of Rapido's card is a
   node-by-node round trip into Rapido (50–300 ms, up to 607 ms). It runs on the same thread that
   receives new events and sends the tap. Card → tap is 168 ms P50 / 288 ms max today; most of that
   is screen reading and queueing, not checking.
3. **After a tap, the main thread stalls for 1.5–3.3 s** (verification OCR plus long periodic reads).
   An offer arriving in that window is seen late.
4. **History loses the reason for failed or blocked taps** when an offer reaches Flutter after its
   state already changed (R1, proven in code). This is why the ₹83 (07:05) entry shows no reason and
   "No automatic tap". Together with a 256 KiB on-device log buffer, it made the ₹83 cause
   unrecoverable.
5. **A possible real miss:** Rapido's new stacked card ("See 2 more orders") showed one order with
   a 2.0 km pickup whose fare could not be read for ~20 s. A local screenshot capture is armed to
   find out why.
6. **Lost offers:** in all 8 tap samples the tap reached Rapido. 3 were lost with Rapido's own
   failure text. Win/loss did not follow ShyBlack's speed in this small sample.

## Classification

| Type | Items |
|---|---|
| **Proven defects** | R1 (detail dropped on late sync); B1 (slow main-thread reads, measured); B2 (post-tap stalls, measured); B7 (log volume vs 256 KiB buffer, measured) |
| **Suspected — need instrumentation or evidence** | R4 (stacked-card fare unreadable → possible missed eligible offer); R3 (UNVERIFIED after Rapido loading screen); B5 entitlement cost; B9 lock contention; impact of B2 on a real second offer |
| **Safe optimisations** | B1 prefetch, B6 single active-window read, B5(a) reuse for notification text*, B4 OCR back-off, B7 log rate-limit |
| **Platform limitations** | Rapido's server allocation ("accepted by another captain"); paint time not observable; Uber ignores taps |

\* B5(a) touches subscription code (frozen by the owner) → explicit approval required.

## Tests

Kotlin 528/528 · `flutter analyze` clean · Flutter 354/354 · release build signed with QA cert ·
no integration test suite exists.

## Audit-time state (disclosed)

* Installed on the phone since 07:50:25 (as an update, data kept): a release build of `0d05526`
  **plus diagnostics-only lines L1–L3** (window-added timing, late-event / slow-inspection timing,
  failure-phrase name) and their 2 unit tests. They were added *before* the audit instruction
  arrived, in response to the previous request. They change no decision or check. They are
  uncommitted.
* A latency change (B1 prefetch) was drafted, then **reverted** when the audit instruction arrived;
  it is kept only as `proposed_patches/P1_node_prefetch.diff` (not compiled, not installed).
* Nothing committed or pushed. Logs and screenshots with rider data are local and gitignored.

Reports: COMPLETE_ARCHITECTURE_MAP · END_TO_END_LATENCY_AUDIT · VALIDATION_AUDIT ·
PERFORMANCE_BOTTLENECKS · RELIABILITY_AUDIT · SECURITY_SAFETY_AUDIT · TEST_COVERAGE_AUDIT ·
PRIORITIZED_FIX_PLAN · FINAL_AUDIT_VERDICT.
