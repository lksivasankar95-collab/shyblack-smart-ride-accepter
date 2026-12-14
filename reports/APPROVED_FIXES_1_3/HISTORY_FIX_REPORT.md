# Fix 1 — History Detail Preservation

**Evidence level: UNIT only.** Not installed on the phone (install not approved).

## Root cause (code-proven)

`SqliteRideOfferRepository.applyNativeState` refused any native event whose state the row
already had, or that came before it (`AcceptanceState.canAdvanceTo`: `this == next ||
isTerminalLifecycle` → false), and returned `ignored` **without writing the event's detail**.

An offer row reaches Flutter through the 1 s poll. A tap happens 82–288 ms after detection, so
the row usually arrives as `actionExecuted` (or already `acceptanceFailed`). The event carrying
`action_method`, the tap time, stage and reason was then discarded. The results:
* FAILED rows showed "No automatic tap".
* The ₹83 row (07:05) showed no "What happened" line at all.

## Solution

| File | Function / symbol | Change |
|---|---|---|
| `lib/data/repositories/sqlite_ride_offer_repository.dart` | `applyNativeState`, new `lateDetailColumns`, `_mergeColumns` | A refused event that is the row's own step, or an earlier one, merges its detail in the same transaction (rules below) |
| `lib/domain/repositories/ride_offer_repository.dart` | `NativeStateApplyResult.detailMerged`, `applyNativeState(…, eventAt)` | New result; the event time dates the merged tap |
| `lib/features/ride_history/offers_controller.dart` | `applyStateEvents` | Passes `event.at`; `detailMerged` is acknowledged and refreshes the list |
| `lib/domain/entities/offer_outcome.dart` | `AcceptanceMethodText.notRecorded`, `evidenceMissingFor`; reason texts `verify_timeout`, `verify_superseded` | Explicit "Not recorded" instead of a guess |
| `lib/features/ride_history/ride_history_page.dart` | detail sheet `actionText` | "Not recorded — reason unavailable" when there is no evidence |

Merge rules:
* The row's state never changes.
* Events ahead of the row, rows outside the native lifecycle (for example dismissed) and plain
  replays change nothing.
* An earlier step only fills NULL columns.
* The step that produced the row's state records its own stage, reason and verification.
* The tap method and first tap time are never overwritten.
* The merge never sets `native-verified` or accepted.
* Only differing values are written, so replays are idempotent.

**No migration:** every column already exists in schema v7. Old rows remain readable. Rows
written before this fix stay as they are; a failed row with no evidence now reads "Not
recorded" instead of "No automatic tap".

## Tests added (`test/history_detail_preservation_test.dart`, 11)

1. Tap method and time survive when the row arrives already executed.
2. Tap method survives a later verification failure, shown as a failed tap, not "no tap".
3. A row that arrives terminal keeps every earlier step (the ₹83 case).
4. A blocked offer keeps the exact block reason (`failed_stale_action_node`, `actionBlocked`).
5. An earlier event never overwrites existing detail.
6. Replays are idempotent; `insertIfNew` creates no duplicate row.
7. Events ahead of the row, and dismissed rows, are still refused.
8. A merge never marks an offer accepted.
9. A failed row with no evidence shows "not recorded"; an untapped eligible offer still shows "No automatic tap".
10. Timeout and superseded reasons are explicit and never accepted.
11. An existing on-disk v7 database stays readable and accepts merges.

Existing History and lifecycle tests are unchanged and pass (`outcome_persistence_test`,
`acceptance_lifecycle_test`, `duplicate_tap_incident_test`,
`acceptance_method_classification_test`).

## Remaining limitations

* Not yet verified on the device. It needs one real FAILED or blocked offer after installation.
* If the native pending-event queue itself overflowed (`MAX_STATE_EVENTS=200`), lost events cannot
  be recovered; the row then shows "Not recorded".
