# History Reliability Analysis

## Data path (verified in code)

1. Native `DetectionStore.addPending(record)` (worker, `commit()`) — offer JSON with its initial
   `acceptanceState` (BRIDGE_KEYS: pickup, decisionCode, autoDecision, safetyResult, dispatchResult,
   interactionMode, notificationStatus — **no outcome stage/reason/method**).
2. Every later change: `DetectionStore.updatePendingAcceptanceState(id, state, detail)`:
   * rewrites `acceptanceState` **inside the pending offer JSON** if it is still queued, and
   * appends a durable state event `{eventId, recordId, state, at, stage, reason, actionMethod,
     verificationSource, verificationResult, evidence}` (cap `MAX_STATE_EVENTS = 200`).
3. Flutter polls every 1 s (`monitoring_controller.dart:310`): inserts pending offers, then applies
   state events via `SqliteRideOfferRepository.applyNativeState`.
4. `applyNativeState` writes state **and** detail columns only if
   `current.canAdvanceTo(state)` (`lib/domain/entities/ride_offer.dart:91–102`): returns false when
   `this == next`, when the current state is terminal, or when the rank does not increase.

## What can be lost, and when

| Field | Column | Lost when the offer row is inserted already in a later/terminal state? |
|---|---|---|
| Failure reason | `outcome_reason`, `failure_reason` | **Yes** — event ignored |
| Stage (dispatch_blocked / dispatch / verification) | `outcome_stage` | **Yes** → History cannot say "Tap blocked by safety check" |
| Tap method | `action_method` | **Yes** → "No automatic tap" shown although a tap may have been sent |
| Dispatch timestamp | `acceptance_attempted_at` | **Yes** — set only on the `actionAttempted/actionExecuted` transition |
| Confirmation result | `verification_source/_result/_evidence` | **Yes** |
| Final status | `acceptance_state` | No — carried in the pending JSON |

Later events never **overwrite** earlier detail (only non-null columns are written; comment
"Phase 2" in `applyNativeState`). The defect is **discarding**, not overwriting.

## When does the record arrive late?

Whenever the 1 s Flutter poll has not consumed the pending offer before the native state changes.

* **Common case (tap method / dispatch time):** the tap is executed 82–288 ms after receipt, usually
  before the next 1 s poll. The record then arrives as `actionExecuted`, the `actionExecuted` event
  (which carries `action_method` and sets `acceptance_attempted_at`) is equal → ignored. The method is
  masked in the UI for CONFIRMED (`acceptance_method='native-verified'`) and UNVERIFIED
  (`outcome.tapSent`), but **shows as "No automatic tap" after a FAILED verification**.
* **Terminal case (everything lost):** if the poll is ≥ ~2 s late, the record arrives already
  `acceptanceFailed`; the stage/reason event is ignored too. A normal FAILED verification would show
  "What happened: App showed a failure — not accepted" (`OutcomeReasonText`, key `verify_failed`);
  the ₹83 row shows **no** "What happened" row at all → this terminal case. Whether its terminal
  event was a safety block or a verification failure cannot be told from the row.
* Why a poll could be ≥ 2 s late (Flutter in background, engine busy) is **not verified**.

## Device evidence

₹83 (07:05:06) detail sheet (local screenshot `reports/RAPIDO_MISSED_OFFERS/screens/detail_83.png`):
"Native state: Action failed", "Outcome: Not accepted", no "What happened" row, "Acceptance method:
No automatic tap — notification for manual action". Consistent with the mechanism above.
**Not yet done:** the ₹130 (07:14, logged `accept-dispatch … clicked=true`, then FAILED) detail sheet —
if it also says "No automatic tap", the defect is confirmed on device. Requires opening ShyBlack;
the phone was in use (YouTube) during this review.

## Fix (proposal)

In `applyNativeState`: when the transition is not allowed **because the row already has that
state or a terminal state**, still write detail columns that are currently NULL (never change
state, never overwrite non-null). Keep the rule that a lower-rank state never downgrades the row.
Tests: (a) record inserted `acceptanceFailed`, then `actionExecuted(method=node)` +
`acceptanceFailed(dispatch_blocked, failed_stale_action_node)` → method, attempted_at, stage,
reason stored, outcome `actionBlocked`; (b) existing "invalid transitions ignored" test still
passes for a non-terminal row; (c) `acceptedConfirmed` is still never set from a non-executed row.
