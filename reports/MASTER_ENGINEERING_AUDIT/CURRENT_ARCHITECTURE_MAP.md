# Current Architecture Map and One-Offer Data Flow

Commit `6102402`. `svc` = `ShyBlackAccessibilityService.kt`. Evidence labels: CODE, UNIT,
REAL DEVICE (moto g57 power, Android 17 / API 37, the only device ever tested).

## 1. Layering as built

| Layer | Owner of truth | Notes |
|---|---|---|
| Decision + action | **Native** (Kotlin, in the a11y service process) | All production decisions; Flutter cannot veto a tap in flight |
| Native state | `DetectionStore` (SharedPreferences, JSON blobs) | settings mirror, status, pending queue, state events, last-result diagnostics |
| Durable history | Flutter `sqflite` (`offers`, schema v5) | populated by polling native every 1 s |
| Presentation | Flutter + Riverpod | reads SQLite and native snapshots |

Two stores hold overlapping truth (native prefs + Flutter SQLite), joined by an ack-based
queue. That is workable (H4 fixed loss of state events), but every field not copied over the
bridge is lost (see §3).

## 2. One offer, stage by stage

| # | Stage | Input → Output | Class / method | Errors / timeouts | Persisted | Tests | REAL DEVICE |
|---|---|---|---|---|---|---|---|
| 1 | Event intake | `AccessibilityEvent` (any app; `packageNames=null`, svc:447) → scheduled capture | svc `onAccessibilityEvent` :196, `handleAccessibilityEvent` :205; 800 ms tick (`DetectionCadence`) | secure-app pause; intake TTL (`OfferIntakeGuard`) | `recordAccessibilityEvent` (batched) | `DetectionCadenceTest`, `OfferIntakeGuardTest` | Rapido, Uber |
| 2 | Window capture | windows → `WindowInspection{roots, ocrCandidates}` | `inspectRelevantWindows` :2493; `WindowInspectionPolicy.shouldInspect` | null roots → `WindowPackageRegistry`; failure reason recorded | `recordWindowInspection` | `WindowInspectionPolicyTest` | Rapido, Uber |
| 3 | Text + target | node tree → text (≤6 000 chars, depth ≤48), `actionNode` | `collectText` :3445, `ActionLabelPolicy.labelFor` | label = `text + " " + contentDescription` (:3457) | none | `ActionLabelPolicyTest` (policy only) | Rapido node found (9/9) |
| 3b | OCR assist / fallback (API ≥30) | screenshot crop → ML Kit `Text` → text + `GestureTarget` | `runOcrAssist` :739, `tryOcrFallback` :888, `findOcrActionTarget` :1072 | API <30: skipped silently (:576, :905); rate limits; FLAG_SECURE | `recordOcrInvocation/Completion/Rejection` | `OcrOfferPolicyTest`, `WindowSelectionPolicyTest` | Uber (OCR), Rapido (verify only) |
| 4 | Offer recognition | text → bool | `FareExtractor.looksLikeOffer` :104; Uber: `UberOrderDetectionEngine.isUberOrderText` | keywords English + Tamil | none | `FareExtractorTest`, `UberOrderDetectionEngineTest` | yes |
| 5 | Parse + eligibility | text → `OfferEvaluation{reading, pickup, eligibility}` | `OfferEvaluator.evaluate` :20-58 | ambiguous → MANUAL_REVIEW; conf < 0.6 → REJECTED | `recordFareExtracted`, `recordDecision` (last only) | `OfferEvaluatorTest`, `FareExtractorTest`, `PickupDistancePolicyTest` | yes |
| 6 | Auto decision | evaluation + settings → `AutoAcceptDecision` | `AutoAcceptPolicy.evaluate` :80; `PlatformInteractionPolicy.mode` | fail-closed on pickup/expiry/duplicate | `detect` Log.i only | `AutoAcceptPolicyTest`, `AutoAcceptMissionTest` | yes |
| 7 | Dedupe | fingerprint/dedupeKey → duplicate? | `SignatureDedupe`, `isDuplicateRecentOffer`, `claimReevaluation`, `isPendingDuplicate` | 20 s re-claim | prefs | `OfferDedupePolicyTest`, `OfferReevaluationPolicyTest` | yes |
| 8 | Record | → `DetectionRecord` → pending queue | `evaluateAndRecord` :1501, `store.addPending` | | prefs pending JSON | none | yes |
| 9 | Dispatch | record + node/target → click/gesture | `dispatchRealAccept` :1904 → `executeAcceptAction` :2936 / `settleAndDispatchGesture` :2045 → `executeAcceptGestureOnMain` :3128 | every block → `recordDispatchBlocked` → `acceptanceFailed` + reason | state event (**state only**) | policies only; **svc untested** | Rapido node 9; Uber gesture 17 |
| 10 | Verify | windows/OCR after tap → `Outcome` | `verifyAcceptAction` :3290, `completeVerify` :3358 | fast 10×300 ms, late 2 s up to 60 s with no window | state event | `AcceptanceConfirmationPolicyTest`, `RapidoVerificationTest`, `ConfirmationWindowPolicyTest` | Rapido 3 CONFIRMED / 4 FAILED / 2 UNVERIFIED |
| 11 | Bridge | pending JSON + state events → Dart | `MainActivity` `getPendingDetections`, `getPendingStateEvents`, `acknowledge*` | ack only after SQLite commit | | `persistence_test.dart` (Dart side) | yes |
| 12 | Persist | `DetectionEvent` → `offers` row; state → `applyNativeState` | `sqlite_ride_offer_repository.dart` | forward-only `canAdvanceTo` | SQLite | `persistence_test`, `acceptance_lifecycle_test` | yes |
| 13 | Present | rows → dashboard / history | `DashboardStats.fromOffers`, `RideOffer.resolvedAcceptanceState`, pages | — | — | `persistence_test` (counter) | screenshots |

## 3. Where information is lost or transformed incorrectly

| # | Loss | Location | Consequence |
|---|---|---|---|
| L1 | Pickup distance, pickup status/source never stored | no column in `offers` (`app_database.dart:38-66`); not in `DetectionRecord` payload | Driver cannot see why an "eligible" offer was not auto-accepted (N2) |
| L2 | Auto decision (`decision`, `gate`, `dispatch`, `mode`) not stored per offer | only `detect` Log.i and last-result diagnostics | "Eligible" ≠ "approved" is invisible |
| L3 | Block / failure reason dropped at bridge | state event = `{eventId, recordId, state, at}` (`DetectionStore.kt:1474-1479`) | "Action failed" with no why |
| L4 | Dispatch path, verify source/attempt not stored | log only | can't separate node vs gesture, a11y vs OCR outcomes |
| L5 | Intermediate states collapsed | `RideOffer.resolvedAcceptanceState` (`ride_offer.dart:211-244`) | authorized / blocked / simulated / executed all show "Action pending" |
| L6 | "Awaiting driver" derived from manual field only | `ride_offer.dart:9`; rows `ride_history_page.dart:275`, `monitoring_page.dart:313` | verified accepts still say "Awaiting driver" |
| L7 | Dashboard "Accepted" caption hard-coded "Verified by Uber" | `dashboard_page.dart:408` | wrong platform; Uber can never be auto-accepted in this build |
| L8 | "Eligible" counter is fare-only | `dashboard_stats.dart:37-44` vs `OfferEvaluator.kt:53-58` | over-reads approvals |
| L9 | Confidence threshold setting not sent to native | `app_settings.dart:15` vs `FareExtractor.kt:321,337` | UI setting has no production effect |
| L10 | Device identity absent | no `Build.*` reads in `android/` | failures cannot be correlated to devices |

## 4. Threading and concurrency

- Detection evaluation is serialised on one worker; dispatch runs on main with
  `postAtFrontOfQueue`; bookkeeping after a click goes back to the worker, so the
  ATTEMPTED → EXECUTED → verification order is preserved (CODE, svc:3030-3061).
- `DetectionStore` is a synchronised singleton (H5 fixed).
- Risk: dispatch-blocked paths call `store` synchronously on the main thread
  (`recordDispatchBlocked` :2877, prefs commit). Small, but it adds main-thread I/O on the tap path.
