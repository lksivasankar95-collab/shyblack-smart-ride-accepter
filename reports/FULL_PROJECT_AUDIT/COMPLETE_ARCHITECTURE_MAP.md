# Complete Architecture Map — ShyBlack Smart Ride Accepter

Audit date: 2026-12-14. Branch `platform-aware-fixes-1.0.14` @ `0d05526` plus the uncommitted
diagnostics-only lines L1–L3 (see IMPLEMENTATION note in EXECUTIVE_SUMMARY.md).
Source of truth: code. Line numbers refer to the working tree at audit time.

## 1. Size

| Area | Files | Lines |
|---|---|---|
| Kotlin main (`android/app/src/main/kotlin/...`) | 60 | 13,869 |
| — `ShyBlackAccessibilityService.kt` | 1 | 4,401 (32 % of all Kotlin) |
| — `database/DetectionStore.kt` | 1 | 1,947 (81 `@Synchronized` members, 13 methods ending in `commit()`) |
| — `MainActivity.kt` (MethodChannel) | 1 | 799 |
| Dart `lib/` | 68 | 14,118 |
| Kotlin JVM tests | 53 files | see TEST_COVERAGE_AUDIT.md |
| Dart tests | 30 files | see TEST_COVERAGE_AUDIT.md |

## 2. Components

| Layer | Component | Role |
|---|---|---|
| Flutter UI / state | `lib/features/*` (Riverpod 3), `lib/data/repositories/sqlite_ride_offer_repository.dart` | Dashboard, History, Settings, Diagnostics, Subscription; SQLite `shyblack_smart_ride.db` v5 |
| Flutter ↔ native | `lib/core/services/native_bridge.dart`, `MainActivity.kt` | MethodChannel `com.shyblack.ride/control`; Flutter **polls** native every 1 s (`monitoring_controller.dart:310`) for pending offers and state events |
| Detection | `ShyBlackAccessibilityService` | `onAccessibilityEvent` (main thread) → `captureScreen` → `inspectRelevantWindows` → `collectText` recursive traversal; 800 ms periodic tick (`PERIODIC_INSPECTION_MS`), adaptive cadence |
| OCR fallback | `takeScreenshot` + ML Kit (`ocrRegion`), `OcrSchedulingPolicy`, `RupeeMisreadRecovery` | Uber card (no a11y text) and Rapido "no-fare" frames (`ocr-assist-start reason=no-fare`) |
| Decision (pure, unit-tested) | `FareExtractor`, `PickupDistancePolicy`, `AutoAcceptPolicy`, `OfferReevaluationPolicy`, `PlatformInteractionPolicy` | Fare ≥ minimum, pickup ≤ max, fail closed on missing pickup / ambiguous fare |
| Duplicate safety | `ActionSingleFlightGuard`, `ActionClaimLifecyclePolicy`, signature dedupe (20 s), `store.isDuplicateRecentOffer` | One action per offer |
| Dispatch | `executeAcceptAction` (node `ACTION_CLICK`, Rapido) / gesture path (Uber) | Pre-tap re-validation (see VALIDATION_AUDIT.md) |
| Verification | `verifyAcceptAction` / `completeVerify`, `AcceptanceConfirmationPolicy`, `VerificationRetryPolicy` | Re-reads platform windows + OCR; CONFIRMED / STILL_OFFERING / FAILED / UNVERIFIED |
| Persistence (native) | `DetectionStore` (SharedPreferences `shyblack_detection_store`) | Settings cache, pending-offer JSON queue, durable state-event queue, diagnostics |
| Entitlement | `EntitlementGate` / `EntitlementPolicy` | Server-signed token re-verified on every call (signature, uid, session, boot, age) |
| Lifecycle | `MonitoringForegroundService`, heartbeat, `MonitoringRestartReceiver` | Restore after update/boot; **forces auto-accept OFF after `MY_PACKAGE_REPLACED`** |
| Compliance | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` | Hard stop before any click |

## 3. Data flow: Rapido offer → result (as implemented)

```
Rapido adds overlay window (TYPE_APPLICATION_OVERLAY, top card, e.g. 0,115-1080,719)
  │  Android creates AccessibilityEvent (eventTime = uptime in system/app)
  ▼
[MAIN] onAccessibilityEvent ── recordDiagnosticEvent, windowPackages.record, store.recordRideContext,
  │                            UPI/secure-app checks, store.loadSettings (cached), isMonitoringActive
  │   coalesces: removeCallbacks(scheduled); handler.post(captureScreen)
  ▼
[MAIN] captureScreen → inspectRelevantWindows
  │      getWindows() ; per window: window.root ; rootInActiveWindow
  │      collectText(root): node-by-node getChild() IPC, clickableAncestor() parent walks
  │      → WindowSnapshot(text, actionNode=CONFIRM copy)          ← 50–600 ms measured (L2)
  ▼
[WORKER] evaluateAndRecord
  │      FareExtractor / PickupDistancePolicy / AutoAcceptPolicy
  │      EntitlementGate.isValid #1 (signature verify)
  │      single-flight claim (accept-single-flight-granted)
  │      EARLY DISPATCH queued here (before persistence)  → handler.postAtFrontOfQueue
  │      store.addPending(record)  (SharedPreferences commit)
  │      NotificationHelper.showEligibleOffer … EntitlementGate.isValid #2 (status text only)
  ▼
[MAIN] executeAcceptAction (postAtFrontOfQueue: waits for the running main-thread task)
  │      loadSettings, isDispatchAuthorized (monitoring, secure app, UPI, test mode,
  │      production switch, EntitlementGate.isValid #3), phone call, foreground conflict,
  │      node.refresh(), node package, visible/enabled/clickable, label, phone call again
  │      actionNode.performAction(ACTION_CLICK)               ← accept-dispatch
  ▼
Rapido: pop-up tap → Rapido full-screen page slides in (shows the order + CONFIRM briefly)
  │      → in-order page ("Go to pickup"…)  OR  "Sorry, this order was accepted by another captain"
  ▼
[MAIN] verifyAcceptAction every 300 ms (fast) / 2 s (late), OCR on some attempts
  │      → completeVerify → store.updatePendingAcceptanceState (durable state event, commit)
  ▼
[Flutter, 1 s poll] peekStateEvents → SQLite update (offers.acceptance_state, outcome_* columns)
  ▼
History UI (OfferOutcomeX / AcceptanceMethodText / OutcomeReasonText)
```

Thread evidence (13 Dec log with thread ids, `live_logcat_session.txt`): `win-large`, `rapido-target`,
`accept-dispatch`, `accept-verify` = main thread (240/106/3/20 lines); `detect`,
`accept-single-flight-granted`, `notify-eligible` = worker thread.

## 4. Rapido UI observed on device (Rapido 5.104.0)

* Offer = overlay card at the top of the screen with a full-width yellow button. On 2026-12-14
  07:55 it was labelled **"Accept"** and the card was a **stack** ("See 2 more orders").
  ShyBlack's label policy maps it to the CONFIRM action (`rapido-target label=CONFIRM`).
* After a tap on the overlay, Rapido opens its full-screen order page (window type 1) that
  still shows the order and a CONFIRM button for ~1 s while the server allocates the order,
  then shows the in-order page or "Sorry, this order was accepted by another captain"
  (string present in Rapido's own resources).
