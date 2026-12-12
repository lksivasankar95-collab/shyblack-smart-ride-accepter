# State Machine Audit

## 1. What exists

**Native** `AcceptanceLifecycle` (`AcceptanceLifecycle.kt`): ranks
`driverActionRequired 10 → acceptanceAuthorized 20 → acceptancePending 30 →
actionAttempted 40 → {actionBlocked*, actionSimulated*, actionExecuted} 50 →
acceptanceUnverified 60 → acceptanceFailed* 70 → acceptedConfirmed* 80` (* terminal).
`canTransition`: forward-only by rank, terminal never left, CONFIRMED only from EXECUTED or
UNVERIFIED. Enforced in `DetectionStore.updatePendingAcceptanceState` (:1455) for the pending
copy. The state event is appended regardless, and Dart re-checks.

**Dart** mirror `AcceptanceState` (`ride_offer.dart:15-95`): same ranks plus 7 states native
never emits (`idle, offerDetected, fareExtracted, fareValidated, eligible, ineligible,
unknown`) and driver-side `dismissed`. `canAdvanceTo` mirrors native. Display goes through
`resolvedAcceptanceState()`.

Detection-side states (IDLE, MONITORING, DETECTED, PARSED) exist only implicitly
(monitoring status in `DetectionStore`, log lines). There is no per-offer record of them.

## 2. Mapping to the mission's formal machine

| Mission state | Current equivalent | Gap |
|---|---|---|
| IDLE / MONITORING | `DetectionStore.status` (STOPPED/STARTING/RUNNING/PAUSED) | not per offer (fine) |
| DETECTED / PARSED | implicit in `evaluateAndRecord`; only the `detect` log | not recorded |
| ELIGIBLE | `eligibility` column (fare-only) | conflated with "approved" (L8) |
| BLOCKED (pre-dispatch, by policy) | `driverActionRequired` (manual/fail-closed) or `actionBlocked` | no reason stored |
| AUTHORIZED | `acceptanceAuthorized` | displayed as "Action pending" |
| ACTION_DISPATCHED | `actionAttempted` → `actionExecuted` | displayed as "Action pending" |
| RESPONSE_PENDING | `actionExecuted` / `acceptanceUnverified` (retrying) | no distinction between "still verifying" and "gave up" |
| VERIFIED_ACCEPTED | `acceptedConfirmed` | OK |
| REJECTED | eligibility rejected/ignored | OK |
| EXPIRED | Dart-only time rule for `driverActionRequired`/`acceptancePending` (`isExpiredAt`) | **no native EXPIRED; authorized/attempted never expire** |
| FAILED | `acceptanceFailed` (+ `dismissed` driver-side) | reason dropped at bridge (L3) |

## 3. Defects

| ID | Severity | Defect | Evidence | Effect |
|---|---|---|---|---|
| S1 | **High** | Manual confirmation sheet overwrites native verified state. `canConfirm` (`ride_history_page.dart:312`) ignores `acceptanceState`; `updateDriverConfirmation` (`sqlite_ride_offer_repository.dart:130-158`) writes `acceptance_state` unconditionally, bypassing `canAdvanceTo`. | CODE | A verified accept becomes `acceptanceUnverified` (Accepted counter −1) or `dismissed`. Explains part of observation E |
| S2 | Medium | No timeout/recovery state. A record left in `acceptanceAuthorized` or `actionAttempted` (service killed between decision and click, handler queue dropped) stays non-terminal forever and shows "Action pending" | CODE (`isExpiredAt` covers only two states) | Ghost "pending" rows |
| S3 | Medium | Verification FAILED considers **all** platform windows, while CONFIRMED is restricted to confirmable windows (N20). A stale "You missed the order" text from a previous offer can mark a new, successful tap FAILED (terminal, so a later CONFIRMED is refused) | `AcceptanceConfirmationPolicy.classify`: `platformTexts.any { isFailed }` | False negative. Possible instance: back-to-back 22:35:15/22:35:16 both FAILED (unproven) |
| S4 | Low | Wire name `acceptancePending` = native ACTION_REQUESTED, but Dart also uses `acceptancePending` as the generic fallback for every unmapped eligible state | `ride_offer.dart:244` | ambiguous meaning |
| S5 | Low | `gestureDispatchedOffers` (one-tap guard) is in memory only; after a service restart, a re-claimed offer could in theory be tapped again. Bounded by the 20 s re-claim window and recent-offer dedupe in prefs | svc:3151 | very low |
| S6 | Low | State events are appended even when the pending-copy transition is illegal; correctness relies on the Dart check | `DetectionStore.kt:1463-1480` | fine today; fragile |
| S7 | Info | Dart declares 7 never-used states | `ride_offer.dart:15-37` | confusion for future agents |

## 4. Races and duplicates reviewed: OK

- Node path: click on main; ATTEMPTED/EXECUTED queued on the single worker before the
  verification (≥200 ms later) queues its result. Order preserved (svc:3030-3061).
- Gesture path: ATTEMPTED is queued synchronously after `dispatchGesture` returns. `onCompleted`
  runs on the same main looper later, so EXECUTED is queued after it (svc:3197-3274).
- Duplicate dispatch: in-flight key, signature dedupe, recent-offer dedupe (prefs),
  pending duplicate check, one re-claim per 20 s, one gesture per record. No duplicate tap
  appears in REAL DEVICE logs (9 Rapido, 17 Uber, all distinct offer ids).
- False acceptance: only verification writes `acceptedConfirmed`; Dart refuses CONFIRMED except
  from EXECUTED/UNVERIFIED. **Exception: S1 can lower but never raise; no path fabricates acceptance.**

## 5. Recommended formal machine (target)

Keep the native enum as the single machine and add: `EXPIRED` (terminal; from
AUTHORIZED/ATTEMPTED/EXECUTED/UNVERIFIED after a per-stage deadline), a `reason` code on every
terminal transition, and a `stage` trace. The driver report becomes a **separate field**
that never writes `acceptance_state`. Exhaustive transition-table tests in Kotlin and Dart
are generated from one shared table (JSON fixture) so the two mirrors cannot drift.
