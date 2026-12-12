# Target Architecture (offline-first, single process)

Designed after the audit and **evolutionary**: every existing policy object is kept and
moved, not rewritten. No servers, no new frameworks beyond what is already in use
(Kotlin, Flutter, Riverpod, sqflite). Robolectric is suggested for tests only.

## 1. Principles

1. **One machine, one vocabulary.** Native owns the offer state machine; Dart only displays
   it. States: DETECTED → PARSED → {REJECTED | APPROVED | HELD(reason)} → DISPATCHED →
   VERIFYING → {VERIFIED_ACCEPTED | FAILED(reason) | UNVERIFIED | EXPIRED}. Driver reports
   live in a separate field and never change this state.
2. **Every stage emits a structured result** `{stage, outcome, reason, ms}` into the offer's
   trace. No screen text, no addresses.
3. **Platform differences live in adapters**, not in `if (platform == …)` branches.
4. **Capabilities are explicit.** The device and the ride app each have a capability profile.
   The engine degrades by capability and says so.
5. **Fail closed, and report it.** Every refusal is visible to the driver with a reason.

## 2. Components (Kotlin)

```
AccessibilityService (thin: lifecycle + event fan-in)
   │
   ├── CaptureLayer           ← inspectRelevantWindows, collectText, WindowPackageRegistry,
   │      └ produces ScreenSnapshot{windows, nodes, ocr?}          (moved from svc)
   │
   ├── PlatformAdapter (interface) ── RapidoAdapter / UberAdapter / OlaAdapter
   │      fun owns(pkg); fun recognise(snapshot): OfferCandidate?
   │      fun parse(candidate): ParsedOffer {fare, pickup, confidence, source}
   │      fun acceptTarget(snapshot): Target? (node | ocr box | none)
   │      fun interaction(): AUTO_SUPPORTED | MANUAL_ONLY(reason) | UNVERIFIED
   │      fun classifyAfterAction(snapshot): CONFIRMED | FAILED | STILL_OFFERING | UNKNOWN
   │      (reuses FareExtractor, UberOrderDetectionEngine, PickupDistancePolicy,
   │       ActionLabelPolicy, AcceptanceConfirmationPolicy per platform)
   │
   ├── OfferEngine (pure, no Android types)
   │      OfferStateMachine + AutoAcceptPolicy + dedupe policies → Decision + StageTrace
   │
   ├── ActionExecutor          ← executeAcceptAction / gesture path + all existing gates
   ├── Verifier                ← verifyAcceptAction + retry policy; per-adapter classifier
   ├── DeviceCapabilities      ← SDK, OEM, screenshot, gestures, bg-restriction, standby
   │                              bucket, overlay, battery, a11y bind history, font scale
   └── OfferLedger             ← append-only per-offer events {offerId, seq, stage, state,
                                  reason, ms, at}; idempotent by (offerId, seq)
```

## 3. Ledger and persistence

- **Phase A (low risk):** keep the current prefs queue + Flutter SQLite, but extend the state
  event to `{recordId, state, reason, stage, ms, at}` and the record payload to include
  pickup km/status/source, decision, mode, dispatch path, verify source. Schema v6: additive
  nullable columns + `offer_events` table. Fixes L1–L4 with minimal disruption.
- **Phase B (optional, only if Phase A shows loss):** move the ledger to a native SQLite file
  owned by the service, with Flutter reading it through the bridge. This removes the
  200-event cap and the dependency on the Flutter process being alive. Not justified yet.

Idempotency: event id = `offerId:seq`; Dart upserts; transitions validated by one shared
transition table (JSON) loaded by both Kotlin and Dart tests.

## 4. Diagnostics and export

`DeviceCompatibilityReport` = DeviceCapabilities + last N offer traces (reason codes and
timings only) + service health (bind/unbind, heartbeat, restores). Exported as JSON through
the share sheet on the user's request only. A deny-list unit test guards PII (no addresses, no
screen text, no ids, minute-resolution times).

## 5. Graceful degradation matrix

| Missing capability | Behaviour |
|---|---|
| Screenshot API (API < 30) | a11y-only; Rapido acceptance marked "cannot be verified on this Android version" up front |
| Accept node absent, OCR available | OCR gesture path (existing gates) |
| Accept node and OCR absent | highlight impossible; notify driver; HELD(no_target) |
| Platform MANUAL_ONLY (Uber) | highlight + notify; never dispatch |
| Adapter UNVERIFIED (Ola) | dispatch allowed only after the driver explicitly opts in for that platform with a warning (product decision) |
| Background restricted / a11y unbound | persistent notification + diagnostics status BLOCKED |

## 6. What is deliberately **not** proposed

Microservices, cloud sync, remote config, analytics, a rewrite of the policies, or any
technique that defeats platform protections (false `isAccessibilityTool`, input injection,
touch relays).
