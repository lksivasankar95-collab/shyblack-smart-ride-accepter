# Complete Source Inventory

Audit date 2026-12-12, commit `6102402`, version `1.0.14+16` (`pubspec.yaml`). Every file
below was enumerated with `find`/`wc -l`. "Prod path" = whether the file participates in
the production detection → decision → action → verification path.

`K/` = `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/`.

## 1. Kotlin, main (48 files, 10 770 lines)

| File | Lines | Role | Prod path | JVM tests |
|---|---|---|---|---|
| `K/accessibility/ShyBlackAccessibilityService.kt` | 3 584 | Event intake, window capture, node traversal, OCR, decision orchestration, dispatch (node + gesture), verification, overlay highlight | **Yes (core)** | **None** |
| `K/database/DetectionStore.kt` | 1 690 | SharedPreferences store: settings, status, heartbeat, pending queue, state events, dedupe, diagnostics, test mode | Yes | None (only `OfferDedupePolicy`) |
| `K/MainActivity.kt` | 611 | MethodChannel `com.shyblack.ride/control` (28 methods), permission queries | Yes | None |
| `K/accessibility/PickupDistancePolicy.kt` | 433 | Pickup-distance extraction / inference | Yes | `PickupDistancePolicyTest` |
| `K/platform/FareExtractor.kt` | 379 | Generic fare extraction, `looksLikeOffer`, confidence constants, `decide` | Yes | `FareExtractorTest`, `FareLatencyTest` |
| `K/accessibility/UberOrderDetectionEngine.kt` | 370 | Uber-only parser | Yes (Uber) | `UberOrderDetectionEngineTest` |
| `K/floating/FloatingControlPanel.kt` | 289 | Floating overlay control | Yes (UI) | None |
| `K/service/NotificationHelper.kt` | 236 | Notifications | Yes | None |
| `K/service/MonitoringForegroundService.kt` | 216 | specialUse FGS, 5 s heartbeat, START_STICKY | Yes | None |
| `K/accessibility/TargetIndicatorOverlay.kt` | 197 | Green target box / status strip | Yes (UI) | None |
| `K/platform/RupeeMisreadRecovery.kt` | 192 | OCR "₹→7" recovery | Yes (OCR) | via `FareExtractorTest` |
| `K/platform/RidePlatform.kt` | 175 | Platform enum: packages + keyword lists | Yes | `RidePlatformKeywordEncodingTest` |
| `K/accessibility/AutoAcceptPolicy.kt` | 136 | Decision + gate result | Yes | `AutoAcceptPolicyTest`, `AutoAcceptMissionTest` |
| `K/accessibility/WindowSelectionPolicy.kt` | 132 | OCR crop/window selection (`OcrTargetSelector`) | Yes | `WindowSelectionPolicyTest` |
| `K/accessibility/AcceptanceConfirmationPolicy.kt` | 129 | Verification phrase classifier | Yes | `AcceptanceConfirmationPolicyTest`, `RapidoVerificationTest` |
| `K/accessibility/OcrSchedulingPolicy.kt` | 123 | OCR cadence, `OcrIdleGate` | Yes | `DetectionSchedulingTest` |
| `K/accessibility/AcceptanceLifecycle.kt` | 120 | Lifecycle enum, `AcceptancePipeline` | Yes | `AcceptancePipelineTest` |
| `K/accessibility/ActionLabelPolicy.kt` | 115 | Accept-label allowlist, `ActionTargetSelector` | Yes | `ActionLabelPolicyTest` |
| `K/accessibility/OcrOfferPolicy.kt` | 106 | OCR offer acceptance rules | Yes | `OcrOfferPolicyTest` |
| `K/accessibility/DispatchAuthorizationPolicy.kt` | 105 | Pre-dispatch re-validation | Yes | `DispatchAuthorizationPolicyTest` |
| `K/accessibility/OfferEvaluator.kt` | 103 | Fare + pickup → eligibility | Yes | `OfferEvaluatorTest` (38 lines) |
| `K/accessibility/MatchButtonBounds.kt` | 101 | OCR label → button box | Yes (gesture) | `MatchButtonBoundsTest` |
| `K/accessibility/DetectionCadence.kt` | 94 | Periodic tick cadence | Yes | `DetectionCadenceTest` |
| `K/database/OfferIdentity.kt` | 81 | Offer identity digest | Yes | `OfferIdentityTest` |
| `K/database/DiagnosticsBatcher.kt` | 78 | Batched diagnostics writes | Yes | None |
| `K/accessibility/WindowInspectionPolicy.kt` | 73 | Which windows to inspect | Yes | `WindowInspectionPolicyTest` |
| `K/accessibility/WindowPackageRegistry.kt` | 71 | windowId → package memory | Yes | None |
| `K/ocr/TextNormalizer.kt` | 69 | Fingerprints / stable keys | Yes | `TextNormalizerTest` |
| `K/accessibility/VerificationRetryPolicy.kt` | 68 | Verify cadence (fast/late) | Yes | `RapidoVerificationTest` (partial) |
| `K/platform/SecureAppPolicy.kt` | 66 | Protected payment apps | Yes | `SecureAppPolicyTest` |
| `K/database/OfferDedupePolicy.kt` | 63 | Dedupe rules | Yes | `OfferDedupePolicyTest` |
| `K/accessibility/GestureSettlePolicy.kt` | 56 | Settle re-check | Yes (gesture) | `GestureSettlePolicyTest` |
| `K/accessibility/DispatchFreshnessPolicy.kt` | 55 | ≤100 ms raw-capture freshness | Yes (gesture) | `DispatchFreshnessPolicyTest` |
| `K/service/MonitoringStatusPolicy.kt` | 55 | Status resolution | Yes | `MonitoringStatusPolicyTest` |
| `K/accessibility/OfferReevaluationPolicy.kt` | 53 | One re-claim within 20 s | Yes | `OfferReevaluationPolicyTest` |
| `K/service/MonitoringRestartReceiver.kt` | 52 | Boot/update restore, forces auto-accept OFF | Yes | None |
| `K/accessibility/PlatformInteractionPolicy.kt` | 45 | AUTO/MANUAL per platform (Uber MANUAL) | Yes | `PlatformInteractionPolicyTest` |
| `K/accessibility/ConfirmationWindowPolicy.kt` | 43 | Which windows may confirm (N20) | Yes | `ConfirmationWindowPolicyTest` |
| `K/accessibility/OcrAssistPolicy.kt` | 42 | When OCR supplements a11y | Yes | **None** |
| `K/accessibility/OfferIntakeGuard.kt` | 36 | In-flight / TTL guard | Yes | `OfferIntakeGuardTest` |
| `K/platform/SecureAppSession.kt` | 32 | Secure-app debounce | Yes | None |
| `K/platform/ComplianceGate.kt` | 29 | Build switch (**true**) | Yes | indirect |
| `K/accessibility/CallSafetyPolicy.kt` | 22 | Audio-mode call gate | Yes | `CallSafetyPolicyTest` |
| `K/accessibility/AutoAcceptEnablePolicy.kt` | 21 | 60 s arm window | Yes | `AutoAcceptEnablePolicyTest` |
| `K/service/MonitoringActions.kt` | 13 | Intent action names | Yes | n/a |
| `K/platform/OperatorControlPolicy.kt` | 11 | Debug-only ADB controls | Yes | `OperatorControlPolicyTest` |

Kotlin tests: 35 files, 4 638 lines, **339 `@Test`**, all pure JVM. No Robolectric, no mocks,
no `AccessibilityNodeInfo`, no `androidTest/`.

## 2. Dart, `lib/` (50 files, 9 989 lines)

| Area | Files | Prod path | Notes |
|---|---|---|---|
| App shell | `main.dart`, `app.dart`, `features/dashboard/home_shell.dart`, `features/splash/splash_page.dart` | UI | |
| Core | `core/compliance.dart` (`kPlatformAcceptanceAuthorized = true`), `core/dependencies.dart`, `core/providers.dart`, `core/money.dart`, `core/theme/*`, `core/widgets/shy_widgets.dart` | UI/config | |
| Bridge | `core/services/native_bridge.dart` (334) | **Yes** | MethodChannel client; EventChannel declared but unused |
| OCR (Dart) | `core/services/ocr_service.dart` (44) | **No** | Detection Lab only; production OCR is native ML Kit |
| Persistence | `core/database/app_database.dart` (166, schema v5), `data/repositories/sqlite_ride_offer_repository.dart` (268), `sqlite_settings_repository.dart` (89) | **Yes** | |
| Domain entities | `domain/entities/*` (10 files) incl. `ride_offer.dart` (403), `dashboard_stats.dart`, `diagnostics_snapshot.dart`, `detection_event.dart`, `app_settings.dart` | **Yes** | Dart mirror of the native lifecycle |
| Domain use cases | `domain/usecases/monitoring_session.dart`, `offer_deduplicator.dart` | Partial | |
| Controllers (Riverpod) | `features/monitoring/monitoring_controller.dart` (1 s sync loop), `features/fare_settings/settings_controller.dart`, `features/ride_history/offers_controller.dart`, `features/permissions/permissions_controller.dart` | **Yes** | |
| Screens | dashboard, monitoring (+controls), ride_history, settings, fare_settings, pickup_distance, platform_selection, permissions, upi_safety, diagnostics, detection_lab | UI | |
| **Non-production parser** | `features/fare_detection/fare_parser.dart` (369), `fare_decision_engine.dart` (147), `pickup_distance.dart` (129), `adapters/platform_adapters.dart` (156) | **No** | Used only by Detection Lab and `decision_rule_examples.dart` |

Dart tests: 12 files, **134 tests**. 68 of them (51 %) test the non-production parser
(`fare_parser_test` 17, `fare_decision_engine_test` 18, `pickup_distance_test` 20,
`platform_adapters_test` 10, `decision_rule_examples_test` 3). No widget tests, no
`integration_test/`.

## 3. Android declarations (`android/app/src/main/AndroidManifest.xml`)

| Kind | Declaration | Notes |
|---|---|---|
| Permissions | FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, RECEIVE_BOOT_COMPLETED, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | No INTERNET permission (offline-first, consistent with disclosures) |
| Activity | `.MainActivity` (exported launcher) | |
| Service | `.service.MonitoringForegroundService` (specialUse, subtype text discloses auto-accept) | |
| Receiver | `.service.MonitoringRestartReceiver` (exported; BOOT_COMPLETED, QUICKBOOT_POWERON, MY_PACKAGE_REPLACED) | |
| A11y service | `.accessibility.ShyBlackAccessibilityService` + `res/xml/accessibility_service_config.xml` (`canRetrieveWindowContent`, `canPerformGestures`, `canTakeScreenshot`, `flagRetrieveInteractiveWindows`, `flagIncludeNotImportantViews`, `flagReportViewIds`, no `isAccessibilityTool`) | `packageNames` set to null at runtime (svc:447): events from **all** apps |
| `<queries>` | com.rapido.captain, com.rapido.rider, com.ubercab.driver, com.olacabs.driver, com.olacabs.oladriver | Ola packages never observed on a device |
| Backup | `allowBackup=false`, data extraction rules | |

## 4. Build and release configuration

| Item | Value | Source |
|---|---|---|
| minSdk / targetSdk / compileSdk | 28 / Flutter default / Flutter default | `android/app/build.gradle.kts:30-31` |
| Java/Kotlin target | 17 | same |
| Release | R8 minify + shrink resources; signing only from `SHYBLACK_*` env vars; `packageRelease` fails without them | same |
| ProGuard | keeps framework components + all ML Kit; strips `Log.d`/`Log.v` | `android/app/proguard-rules.pro` |
| Native deps | `com.google.mlkit:text-recognition:16.0.1` + Flutter plugin `google_mlkit_text_recognition` (bundled twice, see known issues) | gradle, `pubspec.yaml` |
| Flutter deps | flutter_riverpod 3.5, sqflite 2.4.6, intl, path_provider | `pubspec.yaml` |
| Shipped assets | `assets/test_screens/` (Detection Lab samples) ship in release | `pubspec.yaml` |

## 5. Feature flags and safety gates

| Flag / gate | Value / default | Where | Enforced at |
|---|---|---|---|
| `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` | **true** (owner decision 2026-12-11) | `K/platform/ComplianceGate.kt` | every authorization path |
| `kPlatformAcceptanceAuthorized` | **true**; must mirror native by hand | `lib/core/compliance.dart` | UI only |
| `automaticAcceptanceEnabled` | false; ON only via dialog + native 60 s arm | `AutoAcceptEnablePolicy`, `settings_page.dart` | decision + dispatch |
| Forced OFF after reboot/update | always | `MonitoringRestartReceiver` | native |
| Uber MANUAL-only | `MANUAL_ONLY = {UBER}` | `PlatformInteractionPolicy` | decision |
| Test mode | forces `realPlatformActionsAllowed=false` | `DetectionStore.enableAutoAcceptTestMode` | native |
| Operator ADB controls | debuggable builds only | `OperatorControlPolicy` | MainActivity |
| Dispatch re-validation | monitoring, secure/UPI, foreground conflict, node refresh/package/label, window ownership | `DispatchAuthorizationPolicy`, svc:2936-3074, 3128+ | dispatch |
| Phone-call gate | `AudioManager.mode != NORMAL` blocks | `CallSafetyPolicy` | dispatch (twice) |
| Gesture freshness | settle re-check, raw capture ≤100 ms | `GestureSettlePolicy`, `DispatchFreshnessPolicy` | gesture dispatch |
| Fail-closed pickup | missing/over-limit pickup never accepts | `AutoAcceptPolicy.kt:80` | decision |
| Protected apps / UPI | never analysed | `SecureAppPolicy`, svc:1327-1342 | intake |
| Confidence threshold | **0.6 fixed in native**; Flutter setting not synced | `FareExtractor.kt:321,337` | eligibility |

## 6. Background workers and threads

| Executor | Location | Work |
|---|---|---|
| Main looper `handler` | svc:50 | window capture, dispatch (`postAtFrontOfQueue`), verify scheduling, overlays |
| Single-thread `worker` | svc:51 | `evaluateAndRecord`, store bookkeeping (preserves order) |
| ML Kit callbacks | svc `tryOcrFallback`, `ocrRegion` | OCR results posted back |
| FGS heartbeat | `MonitoringForegroundService` (5 s) | liveness |
| Flutter timer | `monitoring_controller.dart` (1 s) | `getMonitoringSnapshot`, drain pending detections + state events |

No WorkManager, no JobScheduler, no alarms.

## 7. Dependency map

```
Flutter UI (features/*)
   └─ Riverpod controllers ── NativeBridge (MethodChannel) ──► MainActivity ──► DetectionStore (prefs)
        │                                                                      ▲
        └─ SQLite repositories (offers, settings; schema v5)                   │
                                                                               │
ShyBlackAccessibilityService ──────────────────────────────────────────────────┘
   ├─ capture: WindowInspectionPolicy, WindowPackageRegistry, WindowSelectionPolicy, OcrSchedulingPolicy
   ├─ text: collectText → ActionLabelPolicy ; ML Kit → OcrOfferPolicy, RupeeMisreadRecovery, MatchButtonBounds
   ├─ parse/decide: OfferEvaluator → FareExtractor | UberOrderDetectionEngine, PickupDistancePolicy
   │                 AutoAcceptPolicy, PlatformInteractionPolicy, AutoAcceptEnablePolicy, ComplianceGate
   ├─ dedupe: OfferIntakeGuard, SignatureDedupe, OfferDedupePolicy, OfferReevaluationPolicy, OfferIdentity
   ├─ act: DispatchAuthorizationPolicy, CallSafetyPolicy, GestureSettlePolicy, DispatchFreshnessPolicy
   ├─ verify: AcceptanceConfirmationPolicy, ConfirmationWindowPolicy, VerificationRetryPolicy
   ├─ lifecycle: AcceptanceLifecycle / AcceptancePipeline → DetectionStore.updatePendingAcceptanceState
   └─ UI: TargetIndicatorOverlay, NotificationHelper
MonitoringForegroundService ─ heartbeat ─► DetectionStore ; FloatingControlPanel
MonitoringRestartReceiver ─► DetectionStore.forceAutomaticAcceptanceOff ─► FGS restore
```

Dart `features/fare_detection/*` and `core/services/ocr_service.dart` are leaves used only by
the Detection Lab. They do not feed the production path.
