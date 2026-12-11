# Phase 2: Critical Fix Report (H1–H6)

All results in this report are **UNIT** (JVM/Dart). Real-device confirmation is **BLOCKED** (see `DEVICE_VALIDATION_REPORT.md`).

## H1: Root-less window attribution: FIXED (UNIT)

- **Root cause.** `packageName` came only from `window.root`, so a window without a root could never get a platform.
- **Fix.** New `accessibility/WindowPackageRegistry.kt` records `AccessibilityEvent.windowId → AccessibilityEvent.packageName`. Both values are populated by the system; window titles and the foreground app are never used.
  - Only ride packages are stored. A later non-ride event for the same window id removes the entry.
  - Entries expire after 120 s and are pruned when the window disappears.
  - `inspectRelevantWindows` and `currentDispatchWindows` call `WindowPackageRegistry.resolve(rootPackage, registered)`. The root's package always wins.
- **Tests** in `DetectionSchedulingTest` (4): root-less attribution; root wins; non-ride and stale entries never attributed; disappeared windows forgotten.

## H2: OCR workload: FIXED (UNIT); device measurement BLOCKED

- **Adaptive cadence.** `AdaptiveInspectionCadence` replaces the fixed 800 ms tick and the 1 h TTL:
  - 800 ms for 15 s after a ride event;
  - 2 s up to 2 min;
  - 5 s up to 10 min;
  - then no capture. The loop keeps a 5 s heartbeat only to heal the FGS and flush diagnostics.
- **Tick count.** Simulated ticks in the hour after the last ride event fall from **4,500 to under 300** (test `cadence ticks in a one hour idle period are bounded`).
- **Unchanged-screen gate.** `OcrIdleGate` is keyed on window id + crop bounds + the window's text signature.
  - An unchanged screen that produced no offer is not OCR'd again for 10 s (3 s for root-less windows).
  - Any change in text, bounds or window triggers OCR immediately, so new offers are not delayed.
  - Rejections are recorded as `unchanged-screen`.
- **Timeout and cancellation.** `OcrInFlightTracker` replaces the `ocrInFlight` boolean.
  - It has a 6 s timeout and a generation check; late callbacks of a timed-out or cancelled job are ignored and the screenshot buffer is closed.
  - Entering a protected app or destroying the service cancels the job.
- **Measurement.** OCR-per-minute on the device is **NOT VERIFIED** because ADB is unavailable. The prior baseline in the audit was 31–34 `ocr-start`/min.
- **Tests** in `DetectionSchedulingTest` (7).

## H3: Separate acceptance states; blocked action never suppresses the notification: FIXED (UNIT)

- **Lifecycle.** New `AcceptanceLifecycle` with states: eligible (`driverActionRequired`), authorized (`acceptanceAuthorized`), requested (`acceptancePending`), attempted (`actionAttempted`), blocked (`actionBlocked`), simulated (`actionSimulated`), executed (`actionExecuted`), unverified (`acceptanceUnverified`), failed (`acceptanceFailed`), confirmed (`acceptedConfirmed`).
- **Initial state.** The persisted initial state is computed by `AcceptancePipeline.initialState` from pre-dispatch facts only.
  - `actionAttempted` is written immediately before a click or gesture.
  - `actionExecuted` is written only after `performAction` returns true or the gesture completes.
  - `acceptedConfirmed` comes only from verification.
- **Order of operations** in `evaluateAndRecord`: persist (`addPending`, synchronous `commit()`) → notification (`shouldNotifyEligible`, independent of action) → dispatch outcome.
- **Tests:** `AcceptancePipelineTest` (9); `AutoAcceptPolicyTest` `eligible notification is independent of the action outcome`; Dart `acceptance_lifecycle_test.dart` transition tests.

## H4: Durable, idempotent native→Flutter state delivery: FIXED (UNIT)

- **State events.** Each `updatePendingAcceptanceState` call now also appends a durable event to `pending_state_events` (SharedPreferences, `commit()`).
  - Each event has a unique UUID `eventId`, `recordId`, `state` and `at`.
  - It still patches the pending record when that record is present.
  - Forward-only transitions are enforced natively with `AcceptanceLifecycle.canTransition`.
- **New MethodChannel methods:**
  - `getPendingStateEvents`, `acknowledgeStateEvents(ids)` (returns the removed count).
  - `acknowledgeDetections` now returns the removed count.
- **Flutter.** `syncNow`:
  1. Ingests detections (SQLite transaction), then acknowledges them. If insertion throws, nothing is acknowledged and the detections are redelivered.
  2. Fetches state events and applies each in a transaction (`SqliteRideOfferRepository.applyNativeState`, forward-only via `AcceptanceState.canAdvanceTo`).
  3. Acknowledges only events that were applied, ignored as replays, or are older than 24 h with no matching record.
  4. Keeps unmatched recent events for retry.
- **Idempotency.**
  - `addPending` ignores a record whose id is already queued.
  - `insertIfNew` uses `ConflictAlgorithm.ignore` on the id.
  - Replayed state events are no-ops.
  - Acknowledgement failures now propagate (`NativeBridgeException`), so they are not treated as success.
- **Tests:** Dart `durable native state events` (3), `the same native id is idempotent`; Kotlin lifecycle tests.

## H5: Thread safety: FIXED (UNIT for policies; service threading by code review)

- **Single store.** `DetectionStore` has a private constructor and `DetectionStore.get(context)` returns one process-wide instance. All four call sites were changed (the manifest declares no extra process), so `@Synchronized` is now a process-wide lock.
- **Shared fields.** `@Volatile` on `securePackage`, `eventGeneration`, `lastRidePackage`, `lastRidePlatform` and `lastRideEventElapsed`. OCR state is held in the synchronized `OcrInFlightTracker`.
- **Main-thread dispatch.** `executeAcceptGesture` now posts `executeAcceptGestureOnMain` to the main handler; the node click was already on the handler.
- **Teardown.** `onDestroy` calls `handler.removeCallbacksAndMessages(null)`, cancels OCR and flushes diagnostics.
- **Limitation.** There are no instrumented tests for `ShyBlackAccessibilityService` threading; this is listed as unresolved.

## H6: Accessibility-event I/O: FIXED (UNIT)

- **Batching.** `recordAccessibilityEvent` now updates an in-memory `DiagnosticsBatcher`, persisted at most every 5 s and forced before `diagnostics()` is read.
  - Only ride and protected-app packages become "last event". Other apps' package names are no longer written to disk.
- **Throttling.** `recordWindowInspection` (counter batched; health written only on change or every 5 s), `recordUberWindowEventIfPackage` and `recordRideContext` go through `WriteThrottle`.
- **Settings cache.** `loadSettings()` is cached and invalidated on every write path in the singleton.
- **Not throttled.** Offer data (`addPending`) and state events are synchronous `commit()`s and are never batched.
- **Tests** in `DetectionSchedulingTest` (3): batching, forced flush, write throttle.

## Files changed (Phase 1 + 2)

- **New Kotlin:**
  - `platform/ComplianceGate.kt`
  - `accessibility/AcceptanceLifecycle.kt` (lifecycle + `AcceptancePipeline`)
  - `accessibility/WindowPackageRegistry.kt`
  - `accessibility/OcrSchedulingPolicy.kt`
  - `accessibility/OfferEvaluator.kt`
  - `database/DiagnosticsBatcher.kt`
  - `service/MonitoringStatusPolicy.kt`
- **Modified Kotlin:**
  - `ShyBlackAccessibilityService.kt`, `AutoAcceptPolicy.kt`, `DispatchAuthorizationPolicy.kt`, `ActionLabelPolicy.kt`, `AcceptanceConfirmationPolicy.kt`, `PickupDistancePolicy.kt`, `UberOrderDetectionEngine.kt`
  - `DetectionStore.kt`, `OfferDedupePolicy.kt`, `OfferIdentity.kt`
  - `FareExtractor.kt`, `RupeeMisreadRecovery.kt`
  - `MainActivity.kt`, `MonitoringForegroundService.kt`, `MonitoringRestartReceiver.kt`, `NotificationHelper.kt`
- **Resources:** `AndroidManifest.xml`, `res/values/strings.xml`, `res/xml/accessibility_service_config.xml`, new `res/xml/data_extraction_rules.xml`, `proguard-rules.pro`.
- **Dart:**
  - New: `lib/core/compliance.dart`.
  - Modified: `native_bridge.dart`, `monitoring_state.dart`, `ride_offer.dart`, `ride_offer_repository.dart`, `sqlite_ride_offer_repository.dart`, `sqlite_settings_repository.dart`, `monitoring_controller.dart`, `offers_controller.dart`, `settings_controller.dart`, 8 UI pages, `detection_lab_page.dart`.
- **Tests:**
  - New Kotlin: `AcceptancePipelineTest.kt`, `DetectionSchedulingTest.kt`, `MediumFixRegressionTest.kt`, `OfferEvaluatorTest.kt`, `service/MonitoringStatusPolicyTest.kt`.
  - Modified Kotlin: `AutoAcceptPolicyTest.kt`, `DispatchAuthorizationPolicyTest.kt`.
  - New Dart: `test/acceptance_lifecycle_test.dart`. Modified Dart: `test/persistence_test.dart`.

## Test results after Phase 2–4 (UNIT)

See `evidence/final/` (`flutter_analyze.txt`, `flutter_test.txt`, `gradle_test.txt`, `kotlin-test-results/`). Counts are summarised in `FINAL_MASTER_REPORT.md`.

## Unresolved

- No instrumented or Robolectric tests exercise `ShyBlackAccessibilityService` itself (threading, OCR callbacks, dispatch); these paths are covered only by the extracted pure policies.
- The OCR frequency reduction is unmeasured on a real device (ADB unavailable).
