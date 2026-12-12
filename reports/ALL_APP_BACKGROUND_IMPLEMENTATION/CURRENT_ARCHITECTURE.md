# Current Architecture: monitoring (Phase 1 audit)

Audited 2026-12-12 on branch `platform-aware-fixes-1.0.14`. Labels: **CODE** = read from source; **REAL DEVICE** = moto g57 power only.
`svc` = `android/.../accessibility/ShyBlackAccessibilityService.kt`. Builds on `reports/UNIVERSAL_COMPATIBILITY/UNIVERSAL_COMPATIBILITY_AUDIT.md`; this report covers only what changed or was not covered there.

| Area | Where | Existing behaviour (before this project) |
|---|---|---|
| AccessibilityService config | `res/xml/accessibility_service_config.xml`, `svc.applyServiceInfo` | 5 event types (window state/content/windows changed, view scrolled/clicked), **not TYPE_ALL**. `packageNames = null` (all packages), justified in code by ride overlays owned by other packages. While a protected app is open: WINDOW_STATE_CHANGED only |
| Event handling | `svc.handleAccessibilityEvent` | Own package ignored. Platform derived only from the verified package (`RidePlatform.fromPackage`). Non-ride events throttled to one capture per 800 ms. Ride events processed immediately |
| Window inspection | `svc.inspectRelevantWindows` | Enumerates windows, but **collects text only from ride-platform windows** (`skipReason` self / null-root / transient / non-ride / platform-disabled). Root-less windows are attributed only through `WindowPackageRegistry`, which stores ride packages only |
| Periodic tick | `svc.periodicInspection`, `AdaptiveInspectionCadence` | 800 ms while a ride app was recently active; slows down, and stops after 10 min idle |
| OCR pipeline | `tryOcrFallback`, `ocrRegion`, ML Kit; `OcrSchedulingPolicy` | API ≥ 30 only (`takeScreenshot`). Rate-limited (1.5 s minimum). Masks own and other windows |
| Foreground service | `service/MonitoringForegroundService.kt` | `specialUse`, `START_STICKY`, ongoing notification, **5 s heartbeat on a main-looper Handler** (pauses in deep sleep). Stale after 90 s |
| Status | `MonitoringStatusPolicy.effective` | stopped / starting / running / paused / error from the monitoring intent + heartbeat. **`running` did not check that the AccessibilityService was bound**; `accessibilityConnected` in the snapshot meant "enabled in Settings" |
| Self-healing | `svc.ensureMonitoringService` | The a11y service restarts the FGS when the heartbeat is stale (rate-limited) |
| Boot/update | `MonitoringRestartReceiver` | BOOT_COMPLETED / MY_PACKAGE_REPLACED → restore if the intent was running |
| Battery | `MainActivity` | Battery-optimization exemption request + flag; `isBackgroundRestricted` and standby bucket in the device report. No OEM-specific handling |
| Permissions | `MainActivity.permissionMap` | a11y enabled, overlay, notifications, battery |
| Screen state | — | **None.** No screen-off, keyguard or interactive tracking anywhere |
| MethodChannel | `MainActivity`, `native_bridge.dart` | Flutter polls every 1 s: snapshot, pending detections, state events; acknowledges after the SQLite commit |
| Persistence | `DetectionStore` (SharedPreferences) → Flutter SQLite | `addPending` commit() before action; Flutter `insertIfNew` |
| Duplicate offers | intake guard, `signatureDedupe`, `isDuplicateRecentOffer`, `isPendingDuplicate`, Flutter dedupe | See `reports/DUPLICATE_TAP_INCIDENT/DUPLICATE_PREVENTION_AUDIT.md` |
| Duplicate actions | gesture-path record-id set only | **No per-offer single-flight guard** (incident root cause) |
| Privacy | `DetectionStore.recordAccessibilityEvent` | Non-ride package names are not persisted as "last event". The export is allow-list based |

## Findings that shaped this project

1. **REAL DEVICE + CODE:** in test mode (the safety lock in force), `evaluateAndRecord` sets `accepted = true` without `addPending`. Decisions are recorded only as auto-accept test results and in logcat, **not in Flutter history**. Device proof: offers at 09:00:22, 09:02:29, 09:02:41, 09:02:52 and 09:02:57 are in logcat but not in the SQLite `offers` table. Not changed here, because it is the action-test path. Documented as a validation limitation.
2. **CODE:** the UI could show "Monitoring" while the AccessibilityService was unbound. Fixed (see `BACKGROUND_LIFECYCLE.md`).
3. **CODE:** nothing measured screen-off or lock behaviour. Instrumentation added (see `SCREEN_OFF_CAPABILITY.md`).
