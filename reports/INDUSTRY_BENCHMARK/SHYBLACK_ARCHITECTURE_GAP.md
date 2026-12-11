# ShyBlack Architecture Gap (Phase 3, read-only audit)

Code audited: 1.0.9+11, the working tree on top of commit 14f6310.

`android/...` means `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/`.

## Pipeline as implemented

| Stage | Implementation | Status |
|---|---|---|
| Offer detected | a11y events + 800 ms tick; `WindowInspectionPolicy`, `WindowSelectionPolicy`; OCR fallback (`OcrOfferPolicy`, `OcrSchedulingPolicy`, ML Kit) | REAL DEVICE: Uber ✔, Rapido ✔ (1 offer, 12-11 06:08), Ola ✘ (no offers) |
| Platform identified | `RidePlatform.fromPackage` (`com.ubercab.driver`; `com.rapido.rider`/`.captain`; Ola packages); OCR source package must match | ✔ (CODE + REAL DEVICE for Uber/Rapido) |
| Details extracted | `FareExtractor`, `RupeeMisreadRecovery`, `UberOrderDetectionEngine` (Uber fare selector), `PickupDistancePolicy` | Uber ✔ REAL DEVICE. Rapido/Ola: unit tests only. |
| Rules | `AutoAcceptPolicy`, `OfferEvaluator`: min fare (paise), max pickup, fail-closed on missing pickup or ambiguous fare | ✔ UNIT + REAL DEVICE (Uber) |
| Duplicate / re-evaluation | `OfferIdentity`, `OfferDedupePolicy` (TTL 2 min, reappear 30 s), `OfferReevaluationPolicy` (1.0.8, one claim within 20 s) | ✔ UNIT; REAL DEVICE dedupe ✔ (09:20, 09:28) |
| Current offer validated | `GestureSettlePolicy` (two matching screenshot reads); `DispatchAuthorizationPolicy` (monitoring, secure-app, foreground conflict, topmost a11y window at the point) | ✔, but see G1/G2 |
| Control identified | `ActionLabelPolicy` (Match/Confirm/Accept + Tamil; negative words excluded); node click via `executeAcceptAction`; OCR label → `MatchButtonBounds` | Uber ✔ REAL DEVICE; Rapido/Ola labels CODE only |
| Green target | `TargetIndicatorOverlay`, shown **only when `platform == UBER`** | Uber ✔ REAL DEVICE (1.0.7–1.0.9) |
| Interaction | `ACTION_CLICK` (node path) or `dispatchGesture` 100 ms (OCR path); one per offer | Uber: delivered, ignored (0/11) |
| Verification | `verifyAcceptAction` + `AcceptanceConfirmationPolicy`; OCR or a11y; only CONFIRMED counts | ✔ (correctly reports STILL_OFFERING) |
| History | `DetectionStore` pending queue → Flutter sqflite | ✔ |
| Manual workflow | heads-up notification "Open {platform}" + "Details"; no acceptance from the notification | ✔ |

## Gaps

| # | Gap | Evidence | Severity |
|---|---|---|---|
| G1 | **No phone-call gate.** Nothing checks call state before dispatch. | `grep TelephonyManager\|CALL_STATE\|isInCall` → no hits. REAL DEVICE 09:36:00: a tap was dispatched during an active call. | High (safety) |
| G2 | **Dispatch-time freshness gap.** The last pixel confirmation can be about 290 ms before `dispatchGesture`. The a11y window list may lag InputDispatcher. | 09:36:00: settle screenshot at .25, dispatch at .54, `input_interaction` showing no app window. The offer was already gone. | High (safety) |
| G3 | **Uber automatic acceptance does not work, and cannot legitimately be made to.** | 0/11, delivered but ignored (`reports/UBER_INPUT_INVESTIGATION/`) | Blocker (platform) |
| G4 | **Platform logic is not separated into adapters.** Uber has its own engine; Rapido and Ola share generic label/keyword logic. Their button layout and confirmation phrases are unverified. | CODE; THREE_PLATFORM audit | Medium |
| G5 | **The green indicator is Uber-only.** Rapido and Ola get no highlight. | `if (platform == RidePlatform.UBER) showTargetThenTap` | Medium |
| G6 | The "swipe to accept" label is recognised, but only taps are dispatched. A swipe control would not be operated correctly. | `ActionLabelPolicy`, single-point stroke | Low until verified live |
| G7 | **There is no per-platform "manual only" mode.** Auto-accept is one global switch, so Uber keeps receiving taps that can only fail. | Settings / `AutoAcceptPolicy` | Medium |
| G8 | Rapido/Ola confirmation phrases for verification are unverified. | THREE_PLATFORM audit | Medium |

## Compared with competitors
- ShyBlack is ahead of every publicly inspectable tool on validation, dedupe, stale-offer handling and independent verification (COMPETITOR_COMPARISON.md).
- No competitor shows a legitimate method that ShyBlack lacks.
- The one extra technique found, Jeeny's 1 ms "strict touch handler" trick, is circumvention and is excluded.
