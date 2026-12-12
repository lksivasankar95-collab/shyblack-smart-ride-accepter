# Action-Event Lifecycle: history identity vs action identity

## Current model (code as of this investigation)

`evaluateAndRecord` runs per frame and creates one record per non-duplicate frame. The record then moves through these states:
- `acceptanceAuthorized`
- `actionAttempted`, written on the worker **after** the main-thread click
- `actionExecuted` or failed
- verification

- The record id is the only action identity. There is **no action-event id**.
- History (`offers` table) is keyed by record id, but `insertIfNew` deduplicates by `dedupe_key` within 30 s. **A deduplicated record's action events are silently lost** (`applyNativeState` → `missing`, retried until the 24 h expiry).

## Gaps against the requirements

| Requirement | Current state | Gap |
|---|---|---|
| Unique action-event ID per physical attempt | None | Missing |
| Stable offer identity shared by duplicates | Native `""` for Rapido; Dart key differs | **Defect** (root cause) |
| History dedupe cannot hide action events | `insertIfNew` drops record B with its tap | **Defect** (UNIT `defect t8`) |
| Counters / DB / dashboard reconcile | Dashboard 1 tap vs 2 native `click_executed`; `diag_auto_accept_dispatch_count` also counts blocked | **Defect** (UNIT `defect t9`) |
| Tap time and method persisted before or atomically with dispatch | Written on the worker after `performAction` | Gap (a crash between the click and the write loses it) |
| Tap time and method survive a pre-advanced insert | Record A: `action_method` / `acceptance_attempted_at` NULL (F2) | Defect (F2, from the debug validation) |
| Attempts distinguished from successes | `actionAttempted` vs `actionExecuted` exist | OK at the record level |

## Proposed model (not implemented)

1. **Offer identity** (`OfferActionKey`): platform + farePaise + pickup (0.1 km) + action label. Text-independent, and shared by the OCR and a11y paths. Native and Dart compute it from the **same** inputs.
2. **Action event** (new table `action_events`, append-only): `action_event_id`, `offer_key`, `record_id`, `claimed_at`, `method`, `status` (claimed / refused / dispatched / failed). It is written **before** dispatch (synchronous `commit()`), then updated. It is never deduplicated.
3. **History** may keep deduplicating offers. The dashboard "Tap sent" is counted from `action_events` with status `dispatched`, not from offer rows.
4. A refused duplicate trigger is itself recorded as an action event (`refused`, `heldBy=<id>`). Duplicates therefore stay visible.
