# Detection Recovery

Each fix maps to a confirmed root cause in `DETECTION_ROOT_CAUSE.md`. The architecture is unchanged:
no new polling, no new OCR triggers, no threshold or settings changes.

| ID | Root cause | Fix | Files | Tests (UNIT) |
|---|---|---|---|---|
| DR1 | Seven different rejections were logged as `not-visible-ride-window` | `WindowInspectionPolicy.decide()` returns a `Verdict` with its own wire reason (`small-ride-window`, `no-bounds`, `off-screen`, `platform-disabled`, `package-mismatch`, `not-ride-platform`, `no-package`); `shouldInspect()` delegates to it, so behaviour is unchanged | `accessibility/WindowInspectionPolicy.kt`, `ShyBlackAccessibilityService.captureScreen` | `WindowInspectionPolicyTest`: `floatingBubblesFromDeviceLogsAreSmallRideWindowsNotVisibilityFailures` (device geometry), `everyRejectionHasItsOwnReason`, `acceptedWindowsSayWhy`, `shouldInspectAgreesWithDecide` |
| DR2 | Active-window race: root added with `bounds = null` | Use the active root node's own screen bounds (`getBoundsInScreen`, positive size only) | `ShyBlackAccessibilityService.inspectRelevantWindows` | `rootBoundsFixLetsAFullScreenActiveRaceWindowThrough` (policy level; the node call itself needs a device) |
| DR3 | Rapido/Ola identity key `""` → fingerprint dedupe → duplicate records | `OfferIdentity.forDetection` (Uber unchanged; others use the resolved action label); pickup-compatibility rule (unknown or ≤ 0.3 km) in every native dedupe path and in Flutter `insertIfNew` | `database/OfferIdentity.kt`, `database/OfferDedupePolicy.kt`, `database/DetectionStore.kt`, `lib/data/repositories/sqlite_ride_offer_repository.dart` | `DuplicateTapIncidentTest.fixed_*` (Kotlin), `duplicate_tap_incident_test.dart` `fixed: …`, `pickupCompatible mirrors native tolerance` |
| DR4 | O1: test-mode decisions not persisted to history | Test mode calls `addPending` for non-duplicates and records the gate's state event (`actionBlocked`); test-result log unchanged | `ShyBlackAccessibilityService.evaluateAndRecord` | No pure unit (service code); **REAL DEVICE check in `REAL_DEVICE_VALIDATION.md`** |
| DR5 | Flutter merged different offers with the same fare | Same pickup rule as native | `sqlite_ride_offer_repository.dart` | `fixed: same fare, different pickup are separate offers (device 09:46)` |

## Behaviour changes (intentional, stated)

1. Rapido/Ola re-renders of one card no longer create extra records (native and test mode).
2. Two offers with the same fare and label but pickups more than 0.3 km apart are separate records on both sides. Before, native split them only by text fingerprint, and Flutter merged them.
3. All platforms: a key match whose pickups differ by more than 0.3 km is no longer a duplicate. For Uber the key is unchanged, but this extra rule now applies.
4. In test mode, eligible and ineligible offers now appear in History and in the dashboard counters as detected/eligible. "Tap sent" and "Accepted" are unaffected (`actionBlocked` is neither).
5. Log reasons changed (DR1). Anything grepping for `not-visible-ride-window` must use the new reasons.

## Not changed (considered, no evidence)

- Event handling and the 800 ms periodic tick: device logs show offers identified 81–190 ms after the event; no missed-offer evidence.
- OCR fallback triggers: Uber OCR detection worked with other apps in front (V4).
- Fare parsing: 0 wrong fares among this session's natural offers (see `REAL_DEVICE_VALIDATION.md`).
- Service lifecycle and reconnection: covered by the earlier V2/V3/V8 runs (REAL DEVICE).
