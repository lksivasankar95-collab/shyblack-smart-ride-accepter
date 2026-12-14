# Complete Pipeline Analysis (Rapido node path)

`svc` = `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`.
Latency sources: L = `reports/REAL_DEVICE_LIVE_ACCEPTANCE/logs/live_logcat_session.txt` + `reports/RAPIDO_MISSED_OFFERS/live_logcat_rapido_20261214_0714.txt` (local, gitignored). n = 8 taps unless stated. "—" = not measured.

| # | Stage | File / function | Thread | P50 | P95 | Max | Failure modes | Blocks another offer? | Evidence |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Offer appears (paint) | Rapido | — | — | — | — | not observable to an a11y service | — | platform limitation |
| 2 | Window added / a11y event created | Android | system | — | — | — | — | — | `win-added` stamp (L1) |
| 3 | Event received | `svc.onAccessibilityEvent` → `handleAccessibilityEvent` | **main** | 191 (`deliveryMs`) | 354 | 354 | late when main busy; window-added events up to 2,824 ms late | Yes — main looper is shared | L, L1/L2 |
| 4 | Platform validation, secure/UPI, monitoring | `handleAccessibilityEvent` | main | — | — | — | fail closed | Yes (same thread) | code |
| 5 | Window read / offer extraction | `captureScreen` → `inspectRelevantWindows` → `collectText` | **main** | 54–58 (passes ≥40 ms, n=376) | 119–177 | 607 | per-node IPC; cache invalidated by card animation | **Yes** | L2 `slow-inspection` |
| 6 | Fare / distance parsing | `FareExtractor`, `PickupDistancePolicy` | worker | 9 | 17 | 17 | fare null on stacked card (R4) | No | L `identifiedToExtractedMs` |
| 7 | Eligibility decision | `evaluateAndRecord`, `AutoAcceptPolicy` | worker | 1 | 3 | 3 | — | No | L |
| 8 | Entitlement #1/#2 | `EntitlementGate.isValid` | worker | — | — | — | revoked/expired → no tap | No | code |
| 9 | Single-flight claim, call check #1, queue | `svc` ~2300–2340 | worker→main | 3 (`decidedToQueued`) | 6 | 6 | refused claim → blocked | No | L |
| 10 | Wait for main thread | `handler.postAtFrontOfQueue` | main | 20 | 80 | 80 | waits behind stage 5/14 | **Yes** | L `queuedToStartMs` |
| 11 | Dynamic safety + target re-check | `executeAcceptAction` (authorization incl. entitlement #3, call ×2, foreground, `refresh()`, package, visible/enabled/clickable, label) | main | 56 (incl. click) | 82 | 82 | any check → `accept-dispatch-blocked reason=…` | Yes | L `startToExecutedMs` |
| 12 | Action dispatch | `actionNode.performAction(ACTION_CLICK)` | main | (in 11) | | | `clicked=false` → `failed_click_returned_false` | — | L `clicked=true` 8/8 |
| 13 | Android input delivery → Rapido | Android/Rapido | — | — | — | — | not observable | — | platform limitation |
| 14 | Platform response observed | `verifyAcceptAction` / `completeVerify` | **main** (+ ML Kit async) | 2,305–2,774 (CONFIRMED) | — | 5,567 (UNVERIFIED) | loading screen → UNVERIFIED (R3) | **Yes** (stage-5 style reads + OCR, 1.5–3.3 s event delays) | L, L2 |
| 15 | Final confirmation | `AcceptanceConfirmationPolicy.classify` | main | — | — | — | needs 2 Rapido phrases or a common phrase | — | code |
| 16 | History persistence | `DetectionStore.updatePendingAcceptanceState` (commit) → Flutter 1 s poll → `applyNativeState` | worker / Dart isolate | ≤ 1 s poll | — | — | **detail dropped when record arrives terminal (R1)** | No | code + History screenshot |

Totals: receipt → click P50 168 / P95 288 ms (n=8). Card first seen → click 47–177 ms.

## Two-stage validation design (proposal — nothing implemented)

**Stage 1 — at Monitoring start (and on the listed invalidation):**

| Check | Cache key / invalidation |
|---|---|
| ComplianceGate | compile-time constant; nothing to cache |
| Accessibility service bound, overlay, notification permission | `onServiceConnected` / `onUnbind`; permission-change broadcast; re-check on every Monitoring start |
| Settings (minimum fare, max pickup, platforms, auto-accept switch) | already cached in `DetectionStore.cachedSettings`, invalidated on every save — keep |
| Entitlement token **signature** | memo keyed by the exact token string; invalidated by `ingestToken`, `clearToken`, `markSessionRevoked`, `clearAll`, `setSession`. **Requires owner approval (subscription checks are frozen).** |
| Platform package/version (Uber capability UC1) | already keyed by version code |

**Stage 2 — every offer and immediately before the tap (never cached):** current foreground
window/package, offer freshness (fare-less/exit frame, expiry), platform/target identity
(`refresh()`, node package, label, visible/enabled/clickable), entitlement **validity** (uid,
session, revocation, boot count, token age — cheap once the signature is memoised), duplicate
protection, monitoring active, secure/UPI app, phone call.

Expected gain from Stage 1: unknown until `EntitlementGate.isValid` is timed (one log line).
Without that measurement it is not worth touching subscription code.
