# Validation Audit

Classes: **A** startup-only · **B** monitoring-session · **C** per-offer · **D** immediate pre-action
safety · **E** post-action verification · **F** diagnostic / bookkeeping.

Verdicts: **Keep** (essential), **Optimise** (redundant work; the protection itself stays),
**Investigate** (needs measurement before change). No check is classed as removable.

## 1. Per accessibility event (main thread, before any window read)

| # | Check | Location | Class | Verdict |
|---|---|---|---|---|
| 1 | Own package never analysed | `handleAccessibilityEvent` → `isSelfPackage` | C | Keep |
| 2 | Platform enabled in settings | `handleAccessibilityEvent` | C | Keep |
| 3 | Manual UPI protection active → stop | `store.isManualUpiProtectionActive()` | C | Keep (dynamic) |
| 4 | Protected / payment app foreground or visible → secure mode | `SecureAppPolicy.isProtected`, `visibleProtectedPackage(settings)` (only for non-ride events) | C | Keep (dynamic) |
| 5 | Monitoring active | `store.isMonitoringActive()` | C | Keep (dynamic) |
| 6 | Relevant event type | `isRelevantEvent` | C | Keep |
| 7 | Non-ride events throttled to 800 ms | `EVENT_CAPTURE_MIN_INTERVAL_MS` | F | Keep |
| 8 | Bookkeeping writes per ride event (`store.recordRideContext` → `apply()`, `recordUberWindowEventIfPackage`, `recordDiagnosticEvent`) | `handleAccessibilityEvent` | F | Optimise (P3): batch/rate-limit |

## 2. Per capture (main thread)

| # | Check | Location | Class | Verdict |
|---|---|---|---|---|
| 9 | generation / secure / monitoring / protected re-check | `captureScreen` | C | Keep |
| 10 | Full window enumeration + tree traversal of every ride-app root | `inspectRelevantWindows`, `collectText` | C | **Optimise (P1)** — see PERFORMANCE_BOTTLENECKS B1 |
| 11 | `activeWindowPackage()` extra IPC (`rootInActiveWindow`) per capture and again in inspection | `captureScreen`, `inspectRelevantWindows` | C | Optimise (P2): reuse one read per pass |
| 12 | Clickable-ancestor walk per label node | `collectText` → `clickableAncestor` | C | Keep (correct target); covered by B1 prefetch |

## 3. Per offer (worker thread)

| # | Check | Location | Class | Verdict |
|---|---|---|---|---|
| 13 | Fare extraction, ambiguity, confidence | `FareExtractor`, `RupeeMisreadRecovery` | C | Keep |
| 14 | Pickup distance known and ≤ max (fail closed) | `PickupDistancePolicy` | C | Keep |
| 15 | Minimum fare | `AutoAcceptPolicy` | C | Keep |
| 16 | Expired offer / stale frame | `OfferExpiry`, fareless-frame hold | C | Keep |
| 17 | Duplicate offer (signature 20 s, recent-offer store) | `signatureDedupe`, `store.isDuplicateRecentOffer` | C | Keep |
| 18 | **Entitlement #1** — full token signature verification | `evaluateAndRecord` (`EntitlementGate.isValid`, line ~1713) | C | Keep (decision) |
| 19 | **Entitlement #2** — full re-verification only to choose notification wording | `evaluateAndRecord` → `AutoAcceptStatusText.state(entitled = EntitlementGate.isValid(this))` (line ~2054) | F | **Optimise (P2)**: reuse #1's result for the text; it never authorises anything |
| 20 | Single-flight claim | `ActionSingleFlightGuard.tryClaim` | D | Keep |
| 21 | UC1 Uber capability (Uber only) | `uberTapsAllowed` | D | Keep |
| 22 | Phone call #1 | `phoneCallBlocks()` before queueing | D | Keep |

## 4. Immediate pre-tap (main thread, `executeAcceptAction`)

| # | Check | Class | Verdict |
|---|---|---|---|
| 23 | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` (compile-time constant) | A | Keep (free) |
| 24 | `isDispatchAuthorized`: monitoring, secure app, UPI, test mode, production switch | D | Keep (all dynamic) |
| 25 | **Entitlement #3** — full re-verification inside #24 | D | Keep (the authorising check). Investigate cost (signature verify + Firebase `currentUser` + `Settings.Global` read) — not yet measured |
| 26 | Phone call #2 | D | Keep |
| 27 | Foreground platform conflict (`activeWindowPackage`) | D | Keep |
| 28 | `actionNode.refresh()` (stale node) | D | Keep |
| 29 | Node package = platform | D | Keep |
| 30 | Visible / enabled / clickable | D | Keep |
| 31 | Label still an accept label | D | Keep |
| 32 | Phone call #3 (just before click) | D | Keep — calls can start within ms; cost is one `AudioManager.getMode()` |

## 5. Post-action

| # | Check | Class | Verdict |
|---|---|---|---|
| 33 | Platform-window classification (confirm / still offering / failure phrase) | E | Keep; **gap**: Rapido 11-character loading window leaves UNVERIFIED (RELIABILITY R3) |
| 34 | OCR verification on selected attempts | E | Optimise (P1): runs on main thread, contributes to 1.5–3.3 s event delays (B2) |
| 35 | Claim release only on FAILED | E | Keep |

## 6. Session-level caching — what may and may not move to Monitoring start

| Candidate | Can be session-cached? | Reason |
|---|---|---|
| ComplianceGate constant | Already free | compile-time |
| Accessibility capability / permission readiness | Already startup (`MonitoringCapabilityPolicy`) | — |
| Settings | Already cached (`DetectionStore.loadSettings` → `cachedSettings`, invalidated on save) | — |
| Entitlement token **signature** | **Partly**: the signature of an unchanged token string cannot change; a per-token-string memo of the *signature result* would be safe. Uid, session, revocation, boot count and **token age** must still be checked every time | Changing this touches subscription verification, which the owner has frozen ("Do not change … Subscription checks"). Needs explicit approval and a cost measurement first. |
| Monitoring active, secure/UPI app, phone call, foreground app, node freshness, label | **No** | Dynamic; can change between offer and tap |

## 7. Answers to "is a validation incorrectly blocking offers?"

* No pre-tap block (`accept-dispatch-blocked`) occurred in any capture since 07:14 (0 lines).
* The 07:05 ₹83 offer: History shows Outcome "Not accepted", Native state "Action failed",
  no "What happened" reason and no action method. A recorded pre-tap block always carries a
  reason and the stage `dispatch_blocked`, which History renders as "Tap blocked by safety
  check". The ₹83 row has neither, so **it was not recorded as a safety block**. Its real cause
  cannot be proven: the logcat for 07:05 was pruned (see RELIABILITY R5). Status: unresolved.
