# Phase 1: Project Audit (read-only)

Date: 2026-12-16. Branch `platform-aware-fixes-1.0.14`, HEAD `af5dc32` (1.0.22+24).
No source code was changed. Labels: **CODE** means read from source. **REAL DEVICE** means taken from earlier committed reports; no new device data was captured this session because `adb devices` returned no device.

`K` = `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter`, `svc` = `K/accessibility/ShyBlackAccessibilityService.kt` (5,508 lines).

## 1. AccessibilityService (CODE)
- **Config** (`res/xml/accessibility_service_config.xml`):
  - Event types: `typeWindowStateChanged|typeWindowContentChanged|typeWindowsChanged|typeViewScrolled|typeViewClicked`.
  - Flags: `flagIncludeNotImportantViews|flagReportViewIds|flagRetrieveInteractiveWindows`.
  - Capabilities: `canRetrieveWindowContent`, `canPerformGestures`, `canTakeScreenshot`.
  - `notificationTimeout=0`.
  - `isAccessibilityTool` is **not** declared, which is correct: see `reports/INDUSTRY_BENCHMARK/ANDROID_INPUT_RESEARCH.md` §2.
- **Lifecycle:** `onServiceConnected` (svc:246) restores the ride context, re-enters secure-app mode, starts the cadence and screen tracking, heals the foreground service (`ensureMonitoringService`, throttled to 30 s), and schedules the 800 ms `periodicInspection`. `onInterrupt` (458) and `onDestroy` (467) set the crash guard first.
- **Window enumeration:** `getWindows()` with `flagRetrieveInteractiveWindows`. Package attribution goes through `WindowPackageRegistry`, so root-less overlay windows are still identified. Selection and inspection happen in `WindowSelectionPolicy` and `WindowInspectionPolicy`.

## 2. Offer detection pipeline (CODE)
The pipeline runs in this order:
1. An accessibility event arrives, or the 800 ms periodic tick fires (`PERIODIC_INSPECTION_MS`, adaptive through `OcrSchedulingPolicy` / `AdaptiveInspectionCadence`).
2. Ride windows are selected.
3. Node text is collected (`MAX_NODE_SCAN=800`, `MAX_DEPTH=48`).
4. `OfferEvaluator` runs `FareExtractor`, `RupeeMisreadRecovery`, `UberOrderDetectionEngine` and `PickupDistancePolicy`.
5. `AutoAcceptPolicy` decides.
6. `DispatchAuthorizationPolicy` re-validates.
7. The action runs.
8. `AcceptanceConfirmationPolicy` verifies the result.

Dedupe and identity are handled by `OfferDedupePolicy`, `OfferIdentity`, `ActionSingleFlightGuard` and `OfferReevaluationPolicy`.

REAL DEVICE (from earlier reports): Rapido detection on a release build took 68 ms from the background/home screen (`known-issues.md` B3 update, 2026-12-11).

## 3. OCR (CODE)
- ML Kit Text Recognition (`svc:1126`), `InputImage.fromBitmap(cropped, 0)` (svc:1219).
- The capture is cropped to the offer window. ShyBlack's own overlays are masked out (`applyMasks`), and the result is cleaned by `OcrOfferPolicy.sanitize`.
- Throttling:
  - `OCR_MIN_INTERVAL_MS = 1_500` (self-imposed).
  - `SCREENSHOT_MIN_INTERVAL_MS = 350` (Android's `takeScreenshot` limit is about 333 ms).
  - `OCR_TIMEOUT_MS = 6_000`.
  - `OcrIdleGate`, plus a per-key rejection memory (`OcrSchedulingPolicy.shouldOcr`).
- REAL DEVICE (`reports/REAL_DEVICE_LIVE_ACCEPTANCE/PERFORMANCE_METRICS.md`): OCR start→text took 220–1080 ms (mean ≈ 430 ms), and classification took 5–10 ms. **Recognition time dominates, not capture time.**

## 4. Screenshot capture (CODE)
`AccessibilityService.takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, …)` is called at svc:1175 (detection), 2679 (settle re-capture) and 2907 (dispatch-freshness re-capture). The HardwareBuffer is copied to a Bitmap, cropped, masked, recognised and recycled. Nothing is written to disk. FLAG_SECURE windows come back blank (Android behaviour).

## 5. Gestures and touch (CODE)
- **Node path:** `performAction(ACTION_CLICK)` (svc:3998). For Ola, the steps are ACTION_FOCUS, ACTION_SELECT, ACTION_CLICK, then a parent click (svc:4308–4358).
- **Gesture path:** `dispatchGesture` (svc:4397, 4790). Taps last 100 ms (300 ms on Uber). Before the tap, `GestureSettlePolicy` (re-capture and settle) and `DispatchFreshnessPolicy` (label pixels must be ≤ 100 ms old) both run.
- **Ola chain:** `OlaAcceptStrategy` runs steps a–f with `MAX_CHAIN_MS=4000`. It waits while the "ACCEPT IN n" node is disabled (`ENABLE_POLL_MS=150`) and never taps a disabled node.
- **Uber:** `UberInteractionCapabilityPolicy` (UC1) stops Uber taps after 3 consecutive STILL_OFFERING results. The source comment says: *"This is not something ShyBlack may work around (no input injection, no Shizuku/ADB, no evasion)."*
- `CallSafetyPolicy` (no dispatch during a call), `TargetIndicatorOverlay` and `MatchButtonBounds` provide the green driver highlight.

## 6. Background execution (CODE)
- **Foreground service:** `MonitoringForegroundService`, `foregroundServiceType="specialUse"` with a subtype disclosure (manifest).
- **Heartbeat and restore:** `MonitoringRestartReceiver` handles BOOT_COMPLETED, QUICKBOOT_POWERON and MY_PACKAGE_REPLACED. Auto-accept is forced OFF on restore (M6/N6).
- **Self-heal:** the accessibility service restarts a killed foreground service (`ensureMonitoringService`).
- **Battery:** `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is declared, and the settings intent is exposed (`openBatteryOptimizationSettings`).

## 7. Permission management (CODE)
- Manifest permissions: FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, RECEIVE_BOOT_COMPLETED, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS. Accessibility is bound through BIND_ACCESSIBILITY_SERVICE.
- `MainActivity.permissionMap()` (MainActivity.kt:732) reports four booleans: accessibilityEnabled (secure setting plus AccessibilityManager), overlayGranted, notificationsEnabled and batteryOptimizationIgnored.
- `MonitoringCapabilityPolicy` turns these into states such as `ACCESSIBILITY_DISABLED`.
- The manifest has **no** PACKAGE_USAGE_STATS, NotificationListenerService, WRITE_SECURE_SETTINGS or Shizuku dependency.

## 8. ComplianceGate and safety controls (CODE)
- `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true`. The owner re-enabled it on 2026-12-13, and the KDoc says no platform has given written authorization. The Dart mirror is `kPlatformAcceptanceAuthorized`.
- `PlatformInteractionPolicy.MANUAL_ONLY = emptySet()`.
- The production switch defaults to OFF. It can be armed only through the confirmed Settings dialog within 60 s (`AutoAcceptEnablePolicy`) and is reset after a reboot or update.
- Test mode forces `realPlatformActionsAllowed=false`. `OperatorControlPolicy.allowsIntentControls(debuggable)` keeps ADB/intent controls debug-only.
- `DispatchAuthorizationPolicy` re-checks monitoring, secure-app state, the foreground platform, node freshness and window ownership.
- `SecureAppPolicy` protects GPay, PhonePe and Paytm, plus systemui, IMEs, the permission controller and the package installer.

**Conflict with this task's Phase 5:** the task says "Keep productionAutoAcceptEnabled=false unless a documented, officially authorized integration is available". The code currently lets the driver enable auto-accept on every platform without platform authorization, by an explicit owner decision on 2026-12-13. This audit **did not change it** (no code changes allowed). The owner must decide which instruction stands. See SECURITY_AND_COMPLIANCE.md §4.

## 9. Platform specifics (CODE and earlier REAL DEVICE evidence)

| Platform | Packages | Accept control | Earlier REAL DEVICE result |
|---|---|---|---|
| Rapido | `com.rapido.captain`, `com.rapido.rider` | Accessibility node exposed; ACTION_CLICK | First confirmed automatic acceptance 22:21:54; verify CONFIRMED 22:56:24 (N18) |
| Uber | `com.ubercab.driver` | No node. The card is one `UberComposeView` in an `APPLICATION_OVERLAY` window, so OCR and gesture only | Gesture delivered (`input_interaction`) and ignored. 17/17 earlier, plus 9 under UC1, 0 confirmed. A finger tap works |
| Ola | `com.olacabs.driver`, `com.olacabs.oladriver` | Node "ACCEPT IN n", `enabled=false` for about 5–6 s | Once enabled, all five accessibility methods were delivered and ignored. Cards are often withdrawn about 2.6 s in (2026-12-15) |

## 10. Existing Shizuku position in the repo
Shizuku is already referenced and **rejected**, but only for the input-injection use:
- `reports/UBER_OLA_AUTOMATION_RESEARCH/EXTERNAL_PROJECT_AUDIT.md:42–58`: a third-party "Rider" project uses Shizuku/ADB tap injection for Uber and Ola. Verdict: REJECT.
- `reports/UBER_OLA_AUTOMATION_RESEARCH/UBER_ROOT_CAUSE.md:60`, `IMPLEMENTATION_DETAILS.md:48`.
- `UberInteractionCapabilityPolicy.kt` KDoc.

No earlier report looked at Shizuku for **non-input** uses (diagnostics, lifecycle, capture). This audit covers those.
