# Next Implementation Prompt — ShyBlack (prepared 2026-12-14)

Act as a Senior Android/Kotlin + Flutter engineer on ShyBlack Smart Ride Accepter
(branch `platform-aware-fixes-1.0.14`, base `0d05526` + uncommitted diagnostics L1–L3).
Read first: `CLAUDE.md`, `reports/INDEPENDENT_IMPLEMENTATION_REVIEW/*`,
`reports/FULL_PROJECT_AUDIT/*`. Code is the source of truth.

## Scope — implement in this order, one fix per step, tests green after each

### Fix 1 — History keeps event detail (R1)
* Problem: `lib/domain/entities/ride_offer.dart` `AcceptanceState.canAdvanceTo` returns false for
  equal/terminal states, so `lib/data/repositories/sqlite_ride_offer_repository.dart`
  `applyNativeState` returns `ignored` and drops `action_method`, `acceptance_attempted_at`,
  `outcome_stage`, `outcome_reason`, `failure_reason`, `verification_*`.
* Change: when the transition is refused **because the row is already in that state or a terminal
  state**, write only detail columns that are currently NULL; set `acceptance_attempted_at` if NULL
  and the event is `actionAttempted/actionExecuted`. Never change `acceptance_state`; never
  overwrite non-null; never set `acceptedConfirmed` from here. Return a new result value
  (e.g. `detailMerged`) so the controller still acknowledges the event.
* Tests (`test/outcome_persistence_test.dart`): row inserted `actionExecuted` + event
  `actionExecuted(method=node)` → method stored; row inserted `acceptanceFailed` + events
  `actionExecuted(node)`, `acceptanceFailed(dispatch_blocked, failed_stale_action_node)` →
  outcome `actionBlocked`, reason stored; existing "invalid transitions ignored" test unchanged.

### Fix 2 — Verification does not give up on Rapido's loading screen (R3)
* Problem: `VerificationRetryPolicy.nextDelayMs` uses late polls only when
  `platformWindowCount == 0`; ₹76 (07:55:35) ended UNVERIFIED at attempt 9 with a visible
  11-character Rapido window.
* Change: also allow late polls (2 s, within 60 s) when the outcome is UNVERIFIED and the platform
  window text is shorter than a threshold / contains no offer, confirmation or failure phrase.
  Pass the needed signal from `verifyAcceptAction`. UNVERIFIED is never accepted; no re-tap.
* Tests: `VerificationRetryPolicyTest` (new cases), `RapidoVerificationTest` unchanged.

### Fix 3 — Logging that keeps evidence (B7)
* `rapido-target`: log only when selection/bounds change per window.
* L2: replace per-event `rapido-event-late` lines with one per-second summary
  (`count, max, p50`), keep `slow-inspection` threshold, add `nodes=` count.
* Optional: app-private JSONL ring (2 × 512 KiB) of `offerId, stage, reason, method, deltas` only;
  exported via the existing redacting Diagnostics export. No screen text, addresses or names.

### Fix 4 — Node prefetch A/B (B1)
* Start from `reports/FULL_PROJECT_AUDIT/proposed_patches/P1_node_prefetch.diff`; review it, do not
  apply blindly. API ≥ 33 only, fallback unchanged.
* Acceptance: on device, ≥ 30 Rapido cards per build; `slow-inspection` P50/P95/max and
  `eventToIdentifiedMs` improve; `nodes=` counts and `rapido-target` selections unchanged.
  Reject otherwise.

### Fix 5 — Stacked Rapido card (R4) — only after evidence
* Needs one local screenshot of a fare-less stacked order (watcher writes
  `reports/RAPIDO_MISSED_OFFERS/screens/fareless_auto_*.png`, gitignored). Build an anonymised
  fixture (no addresses/names) and extend Rapido card parsing. Missing fare must still fail closed.

### Fix 6 — Post-tap main-thread load (B2)
* Skip the periodic full pass while a verification for the same platform is running; move
  verification window reads + OCR result classification to the worker; keep taps on main.
* Tests: cadence-policy unit test; device: `rapido-event-late` during verification.

## Non-negotiable rules
1. Do not remove, skip, cache or weaken any dynamic safety check (foreground, freshness, target
   identity, monitoring, secure/UPI app, phone call, duplicate protection, entitlement validity).
2. Do not change ComplianceGate, the auto-accept switch, settings, Firebase, subscription checks,
   signing keys or fingerprints. Entitlement changes (B5) need separate written approval.
3. No real platform action without explicit per-session authorization; never count a dispatched tap
   as accepted; label results UNIT / SIMULATED / EMULATOR / REAL DEVICE.
4. Never hide, skip or delete failing tests. Run `cd android && ./gradlew :app:testDebugUnitTest`,
   `flutter analyze`, `flutter test` after every fix.
5. Build with the existing QA keystore (env vars), verify cert SHA-256 `9a964a13…515239` before
   `adb install -r`; never uninstall, never wipe data. Installing forces auto-accept OFF — tell the
   owner; never re-enable it yourself.
6. Before any `adb input`: check focus and call state; never interrupt a trip.
7. Do not commit or push without the owner's request. Never commit logs/screenshots with rider data.
8. Report exact files changed, test counts, before/after metrics with n, and unresolved blockers.

## Completion criteria
* Fix 1–3: unit tests added and passing, full suites green, release build installed, one REAL
  DEVICE History row showing method + reason for a FAILED or blocked offer.
* Fix 4/6: device metrics before/after with n ≥ 30 cards; no change in detection decisions.
* Fix 5: fixture from real layout; no tap without a fare.
* Final report in `reports/IMPLEMENTATION_<date>/` with verdict PASS / PARTIAL PASS / BLOCKED.
