# Data flow audit: reason propagation Kotlin → Flutter (Phase 2)

Date: 2026-12-12. Evidence level: **UNIT** (serialization tests on both sides of a shared fixture). No device run.

## 1. Path

```
evaluateAndRecord (svc)
  └─ DetectionRecord(+8 evidence fields) ─► DetectionStore.addPending (SharedPreferences JSON)
                                              └─ peekPending → toMap ─► MethodChannel getPendingDetections
                                                                          └─ NativeDetection.fromMap → OutcomeEvidence
                                                                              └─ RideOffer.toMap → offers (schema v6)
dispatch / verify (svc)
  └─ updatePendingAcceptanceState(id, state, StateEventDetail) ─► state-event queue JSON
                                              └─ peekStateEvents (+6 detail keys) ─► getPendingStateEvents
                                                                          └─ NativeStateEvent.fromMap
                                                                              └─ OffersController.eventDetail
                                                                                  └─ applyNativeState(detail) → offers
```

The acknowledge-after-commit ordering (H4) is unchanged. Events are acked only after the SQLite transaction commits.

## 2. Field-by-field (mission list)

| Required field | Source (Kotlin) | Bridge key | SQLite column | Status |
|---|---|---|---|---|
| offer ID / dedupe key | `DetectionRecord.id`, `dedupeKey` | `id`, `dedupeKey` | `id`, `dedupe_key` | already propagated |
| platform | `platform` | `platform` | `platform` | already |
| detected timestamp | `detectedAt` | `detectedAt` | `detected_at` | already |
| fare | `fare`, `farePaise` | same | `fare`, `fare_paise` | already |
| pickup distance | `pickupResult.distanceKm` | `pickupDistanceKm` | `pickup_distance_km` | **new** (L1) |
| pickup status / source | `pickupResult.status.wireName`, `.source` (sanitized) | `pickupStatus`, `pickupSource` | `pickup_status`, `pickup_source` | **new** |
| confidence | `confidence` | `confidence` | `ocr_confidence` | already |
| eligibility result | `eligibility` | `eligibility` | `eligibility` | already |
| eligibility reason | `decisionReason` (text) + `DecisionReason.code` | `decisionReason`, `decisionCode` | `decision_reason`, `decision_code` | code **new** (L2) |
| auto decision | `autoAccept.autoAcceptDecision` | `autoDecision` | `auto_decision` (0/1/NULL) | **new** |
| safety result | `gateResult` (not_reached/blocked/allowed) | `safetyResult` | `safety_result` | **new** |
| safety reason | dispatch-block reason via `StateEventDetail.blocked(reason)` | event `reason` + `stage=dispatch_blocked` | `outcome_reason`, `outcome_stage`, `failure_reason` | **new** (L3) |
| action attempted / blocked | `dispatchResult` | `dispatchResult` | `dispatch_result` | **new** |
| action method | node / gesture at each dispatch write | event `actionMethod` | `action_method` | **new** |
| dispatch result | lifecycle state + reason (click_executed, gesture_completed, failed_click_returned_false, …) | event `state`, `reason` | `acceptance_state`, `outcome_reason` | **new** reason |
| verification method | `source` in `completeVerify` (sanitized) | event `verificationSource` | `verification_source` | **new** (L4) |
| verification result | `AcceptanceConfirmationPolicy.Outcome.name` | event `verificationResult` | `verification_result` | **new** |
| evidence reference | `attempt=… executedToObservedMs=… windows=…` | event `evidence` | `verification_evidence` | **new** |
| final state | lifecycle state | event `state` | `acceptance_state` | already |
| error code | failure reason codes | event `reason` | `outcome_reason`, `failure_reason` | **new** |
| diagnostic message | not propagated on purpose | none | none | **excluded**: exception messages can contain screen text; only code `failed_exception` crosses |
| interaction mode | `interactionMode.wireName` | `interactionMode` | `interaction_mode` | **new** |

## 3. Every state write now carries detail

| Call site (svc, by function) | State | Stage | Reason | Method |
|---|---|---|---|---|
| re-evaluation claim | acceptanceAuthorized | decision | approved_on_reevaluation | none |
| pre-dispatch blocked or simulated | actionBlocked / actionSimulated | dispatch_blocked / decision | `outcome.reason` (sanitized) | none |
| `recordDispatchBlocked` | acceptanceFailed | dispatch_blocked | the block reason (e.g. failed_stale_action_node, failed_phone_call_active, failed_foreground_platform_conflict:pkg) | none |
| node click | actionAttempted → actionExecuted / acceptanceFailed | dispatch | click_started → click_executed / failed_click_returned_false | node |
| node exception | acceptanceFailed | dispatch | failed_exception (message dropped) | node |
| gesture dispatch | actionAttempted (+ acceptanceFailed if not dispatched) | dispatch | gesture_dispatched / failed_gesture_not_dispatched | gesture |
| gesture onCompleted / onCancelled | actionExecuted / acceptanceFailed | dispatch | gesture_completed / gesture_cancelled | gesture |
| `completeVerify` | from `verificationState(outcome)` | verification | verify_confirmed / verify_failed / verify_still_offering / verify_unverified | none (earlier method kept) |

Repository rule: only non-null detail fields are written. A later verification event therefore does not erase the `action_method` recorded at dispatch. This is tested in `outcome_persistence_test.dart`.

## 4. Nullability and old data

- Kotlin `fromJson` uses `isNull(key)`, which is also true for missing keys. Pending items written by an older build parse with null evidence.
- `peekStateEvents` sends every detail key, with null for events that have no detail.
- Dart parsing treats a wrong type as absent (e.g. `autoDecision: "true"` becomes null). It never coerces.
- Schema v6 adds 14 nullable columns with `ALTER TABLE … ADD COLUMN`. No existing column or row is rewritten, so no backup table was needed (unlike v4). Old rows read back as "not reported".

## 5. Sanitization at the boundary

`StateEventDetail.sanitize` keeps only `[A-Za-z0-9_.:=, -]` and at most 120 characters. It is applied to:

- every reason
- the pickup source
- the verification source

Free text (screen text, exception messages, addresses) cannot cross the bridge in the new fields. The existing `pickupAddress`/`dropAddress` fields are unchanged. They are Uber-only, retained 7 days, and excluded from the export.

## 6. What was not changed

No eligibility rule, threshold, gate, dispatch condition, duplicate check, tap target or tap timing was changed. `DecisionReason.code` reads the `AutoAcceptDecision` that `AutoAcceptPolicy.evaluate` already returned. A UNIT test builds each case through the real policy.
