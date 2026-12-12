# Duplicate Action Investigation (incident D1)

Original incident: Rapido ₹94, 2026-12-12 08:50:32–33. Two native `click_executed` events on two
record ids, 1.37 s apart. Full write-up: `reports/DUPLICATE_TAP_INCIDENT/`. This file records
what the recovery confirmed, fixed and left open.

## 1. Root cause (CONFIRMED earlier, re-confirmed here)

1. **Identity.** `evaluateAndRecord` built `dedupeKey` from Uber-only fields, so the key was `""` for every Rapido/Ola offer. Dedupe fell back to the text fingerprint. A frame whose text changed became a new record.
2. **No action guard.** `dispatchRealAccept` → `executeAcceptAction` had no per-offer single-flight check. The gesture path's `gestureDispatchedOffers` is keyed by record id, so a new record id passes it.
3. **History hid it.** Dart recomputed the key with `actionLabel`, so record B was dropped by `insertIfNew` and its action events could not attach.

**New REAL DEVICE evidence of mechanism 1 (no taps; test mode):** Rapido ₹33 / 0.5 km was recorded at 09:46:39.433 (`0f218b0b`) and again at 09:46:41.148 (`a4ba2e74`), both `duplicate=false` (`device_run_raw.txt`).

## 2. Fixes (UNIT-tested; installed on the device; no real tap sent)

| Layer | Change | File |
|---|---|---|
| Native identity | `OfferIdentity.forDetection`: Uber unchanged; other platforms use the resolved action label (the same input as Dart) | `database/OfferIdentity.kt` |
| Native dedupe | A key match also needs a compatible pickup (unknown on either side, or within 0.3 km); applies to recent-offer, pending-queue, re-evaluation and test-mode dedupe | `database/OfferDedupePolicy.kt`, `DetectionStore.kt` |
| Test-mode dedupe | Uses the same key and pickup rule as production (it used the fingerprint only) | `DetectionStore.isDuplicateTestOffer` |
| **Action single-flight** | `ActionSingleFlightGuard` is wired into `dispatchRealAccept`, before every node click or gesture and every re-evaluation dispatch. Key = platform + fare. Claims are committed (`commit()`) to SharedPreferences `action_single_flight_claims` before the tap and survive process death. Hold: 60 s since the last sighting. A refusal records `acceptanceFailed` / stage `dispatch_blocked` / reason `blocked_duplicate_action` and logs `accept-single-flight-refused … heldBy=<actionEventId>` | `accessibility/ActionSingleFlightGuard.kt`, `ShyBlackAccessibilityService.kt` |
| Flutter dedupe | `insertIfNew` applies the same pickup rule, so history no longer hides a native record that native kept separate | `lib/data/repositories/sqlite_ride_offer_repository.dart` |

### Why the action key is coarser than the record key

The record key separates ₹33/0.5 km from ₹33/1.1 km (history must show both). The **action** key is platform + fare only:
- Pickup and label can be read differently on two frames of one card (OCR vs node text; distance order inference).
- Either difference would allow a second tap. One offer must never get two attempts, so the guard fails closed.

**Cost (stated, not hidden):** a different offer with exactly the same fare on the same platform, within 60 s of the last claimed sighting, is not auto-tapped. It is still detected, recorded and shown to the driver.

## 3. Requirements check

| Requirement | Status | Evidence |
|---|---|---|
| One offer never triggers multiple acceptance attempts | **Implemented** | UNIT: `t1` (50 events → 1 grant), `t2` (64 concurrent threads → 1 grant, ×20), `fixed_actionKeyIgnoresPickupAndLabelReadDifferences` (records A and B 1.37 s apart → 1 grant). REAL DEVICE: **NOT VERIFIED** (no taps authorized in this task) |
| Idempotency by stable offer/action identity | Implemented | `OfferActionKey`; claims persisted (`t7`, `fixed_claimsPersistThroughCodecAcrossRecreation`) |
| Action events preserved when history dedupes | Implemented | Every claim and refusal has a unique `actionEventId` (`t8`); a refused record gets its own state event; Flutter keeps rows native keeps (`fixed: same fare, different pickup…`) |
| Timestamps and execution method | Already present (Phase 2/L3): `acceptance_attempted_at`, `action_method` (node/gesture), stage/reason. **Open:** F2 (method can be lost when the detection is ingested already advanced), not changed here | `DEBUG_LIVE_VALIDATION/LIVE_OFFER_EVENTS.md` §4 |
| No automatic retry | Guaranteed by the guard (`t6`) | UNIT |

## 4. Open items

- The guard's `markDispatched` status update is not wired, so claims stay `CLAIMED` after the tap. Blocking does not depend on it; it is informational only.
- F2 (action method lost for pre-advanced records) is unchanged.
- Device proof that the guard refuses a second real tap needs a real tap, which this task does not authorize. **NOT VERIFIED.**
