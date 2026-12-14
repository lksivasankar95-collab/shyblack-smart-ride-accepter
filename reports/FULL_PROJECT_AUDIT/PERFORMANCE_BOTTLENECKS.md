# Performance Bottlenecks

Evidence: REAL DEVICE logcat (see END_TO_END_LATENCY_AUDIT.md). "Measured" = from logs;
"Not measured" = stated as such, never estimated as fact.

## B1 — Window inspection runs node-by-node over IPC on the main thread (P1, measured)

* **Where:** `ShyBlackAccessibilityService.inspectRelevantWindows()` → `window.root` and the
  recursive `collectText()` (`node.getChild(index)` per child; `clickableAncestor()` parent walks).
  Invoked from `captureScreen()` on `Handler(Looper.getMainLooper())`.
* **Evidence:** 376 passes ≥ 40 ms in 7.5 min (P50 54–58 ms, P95 119–177 ms, max 607 ms);
  27.9 s of main-thread time. A single Rapido overlay root (~200 characters) costs 50–300 ms.
  The ₹101 tap waited behind a 307 ms pass; events queued behind it arrived 239–300 ms late.
* **Root cause:** each uncached `getChild()` is a round trip into Rapido's process, answered by
  Rapido's UI thread, which is itself busy animating the card. Content-change events from the
  card animation also invalidate the accessibility cache, so passes rarely hit the cache.
* **Fix (proposed, not applied):** request subtree prefetch on API 33+
  (`AccessibilityWindowInfo.getRoot(FLAG_PREFETCH_DESCENDANTS_HYBRID)`,
  `AccessibilityNodeInfo.getChild(i, FLAG_PREFETCH_DESCENDANTS_HYBRID)`). Same nodes, same text,
  same checks. Patch: `proposed_patches/P1_node_prefetch.diff` — **not compiled, not
  tested, not installed**: the audit instruction arrived first and the change was reverted. Second step, larger: move the
  traversal off the main thread (node APIs are callable from a worker); dispatch stays on main.
* **Regression risk:** low for prefetch (API-gated, fallback to current calls); medium for
  thread move (recycling/ownership of node copies, ordering with verification).
* **Test:** real-device before/after on `slow-inspection` distribution and `eventToIdentifiedMs`;
  unit tests unchanged (traversal is not JVM-testable).

## B2 — Post-tap verification and periodic passes stall the main thread for seconds (P1, measured)

* **Where:** `verifyAcceptAction()` (main thread, OCR on some attempts via `ocrRegion`), plus the
  800 ms `periodicInspection` running full inspections of Rapido's transition windows.
* **Evidence:** bursts at 07:53:59 (2.2 s late events) and 07:55:37 (1.5–1.8 s; a 528 ms periodic
  pass with 2 roots, then 248 ms). `win-added` events for new windows delivered up to 2.8 s late.
* **Impact:** a second offer arriving within ~3 s after a tap is seen up to 3.3 s late. Not yet
  observed causing a specific lost offer — impact on a real second offer is **suspected**.
* **Fix:** run verification window reads and OCR result handling off the main thread; skip the
  periodic full pass while a verification cycle for the same platform is in progress (the
  verification already reads those windows).
* **Risk:** medium. **Test:** device: event-late distribution during verification; JVM: cadence
  policy test for "verification in progress → periodic skipped".

## B3 — Dispatch waits for whatever is running on the main thread (P1, measured)

* **Where:** `executeAcceptAction` → `handler.postAtFrontOfQueue { … }`.
* **Evidence:** `queuedToStartMs` P50 20, max 80 ms. Front-of-queue cannot pre-empt a running
  inspection (B1).
* **Fix:** resolved by B1/B2 (shorter main-thread tasks). No change to the checks themselves.

## B4 — Repeated OCR on fare-less Rapido frames (P2, measured)

* **Where:** `ocr-assist-start platform=rapido reason=no-fare` (OCR assist scheduling).
* **Evidence:** 115 OCR-assist starts in 10 min; for one stacked card (window 9719) every
  100–500 ms for ~20 s, none produced a fare (see RELIABILITY R4).
* **Fix:** back off per window+content signature after N failed attempts; first find out why the
  fare is unreadable (R4) — this is a detection defect first, a cost problem second.

## B5 — Redundant entitlement verification (P2, partly measured)

* **Where:** `EntitlementGate.isValid()` is evaluated 3× per eligible offer: decision
  (`evaluateAndRecord`, ~line 1713), notification wording (~line 2054) and pre-tap
  (`isDispatchAuthorized`, ~line 3475). Each re-parses the stored token, verifies its signature,
  reads Firebase `currentUser` and `Settings.Global.BOOT_COUNT`.
* **Evidence:** call sites are certain; the per-call cost is **not measured** (it is inside
  `startToExecutedMs` P50 56 ms together with 9 other checks).
* **Fix:** (a) reuse the decision's result for the notification wording (it authorises nothing) —
  safe; (b) measure #3 before considering any memoisation. Subscription checks are frozen by the
  owner: (b) needs explicit approval.

## B6 — Extra `rootInActiveWindow` reads (P2, code evidence)

* `activeWindowPackage()` and `rootInActiveWindow` are read separately in `captureScreen`, in
  `inspectRelevantWindows` and before the tap. Each is an IPC. The pre-tap read must stay
  (foreground check); the others can share one read per pass. Cost not measured.

## B7 — Logging volume vs a 256 KiB log buffer (P2, measured)

* `adb logcat -g`: main buffer 256 KiB. ShyBlack wrote ~1,900 lines in 10 min with the diagnostics
  build; `rapido-event-late` alone 993 lines, `slow-inspection` 376, `rapido-target` 224.
* **Impact:** on-device evidence is lost within minutes (the 07:05 ₹83 lines were gone by 07:13).
* **Fix:** rate-limit `rapido-target` (log on change only) and aggregate L2 lines (one summary per
  second); persist the decision/block reason in the database (R1) rather than relying on logcat.

## B8 — Flutter polls native every second (P3, code evidence)

* `monitoring_controller.dart:310` `Timer.periodic(1 s)` → MethodChannel peek of pending offers and
  state events. Not on the detection path (native decides and taps on its own). Cost not measured.
  Contributes to R1 (state can change between polls). Event-driven push over the existing
  EventChannel (no Dart listener today) is the structural alternative.

## B9 — Per-event bookkeeping writes (P3, code evidence)

* `store.recordRideContext` (`apply()`), `recordDiagnosticEvent`, `recordUberWindowEventIfPackage`
  run on every ride-app event on the main thread. `apply()` is asynchronous but the editor and
  map copy are not free; `DetectionStore` has 81 `@Synchronized` members, so a worker-thread
  `commit()` (13 methods, e.g. `addPending`, `updatePendingAcceptanceState`) can make a main-thread
  getter wait. Lock contention is **suspected, not measured**.
