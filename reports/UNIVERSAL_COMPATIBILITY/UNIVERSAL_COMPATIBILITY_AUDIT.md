# Universal Compatibility Audit (Phase 1)

Date: 2026-12-12. Commit `6102402` (branch `platform-aware-fixes-1.0.14`). Read-only: no code
changed. `svc` = `android/.../accessibility/ShyBlackAccessibilityService.kt` (3 584 lines).
Labels: **CODE** = read from source; **REAL DEVICE** = evidence in `reports/` from the
developer's Motorola only. No other device has ever been tested.

Declared range: `minSdk = 28` (Android 9), `targetSdk = flutter.targetSdkVersion`
(`android/app/build.gradle.kts:30-31`).

## 1. Component inventory

| Component | Location | Device-sensitive behaviour | Verified on |
|---|---|---|---|
| AccessibilityService config | `res/xml/accessibility_service_config.xml` | `canPerformGestures`, `canTakeScreenshot` (API 30+), `flagRetrieveInteractiveWindows`, `notificationTimeout=0` | Motorola |
| Event handling + 800 ms tick | svc:196 `handleAccessibilityEvent`, `DetectionCadence` | OEM event throttling, background kill of the a11y process | Motorola |
| Window inspection | svc:2493 `inspectRelevantWindows`, `WindowInspectionPolicy`, `WindowSelectionPolicy`, `WindowPackageRegistry` | Overlay window types, keyguard windows, null roots | Motorola |
| Node traversal | svc:3445 `collectText` (depth 48, 6 000 chars, ancestor depth 3) | Rapido build / font scale changes tree shape | Motorola |
| Foreground package | svc:834 `activeWindowPackage` | Launcher package differs per OEM (only used for conflict check) | Motorola |
| OCR fallback | svc:888 `tryOcrFallback`, svc:1953 `ocrRegion`, ML Kit | **API ≥ 30 only** (svc:576, 905, 1958, 2188); screenshot rate limit; FLAG_SECURE | Motorola |
| Gesture dispatch | svc:2045 `settleAndDispatchGesture`, svc:3108 `executeAcceptGesture` | Needs two fresh screenshots (≤100 ms at tap); density/resolution-independent (coordinates come from the live screen) | Motorola, **Uber only** (Uber ignores taps) |
| Node click dispatch | svc:2936 `executeAcceptAction` | `refresh()` timing, foreground conflict, audio mode | Motorola, Rapido (14 dispatches) |
| Verification | svc:3290 `verifyAcceptAction`, `AcceptanceConfirmationPolicy`, `VerificationRetryPolicy`, `ConfirmationWindowPolicy` | English phrases; Rapido needs OCR (API 30+) | Motorola, Rapido (6 CONFIRMED, all OCR) |
| Rapido parsing | `FareExtractor`, `PickupDistancePolicy` (`pair_order`), `RupeeMisreadRecovery` | Layout, language, units | Motorola, English Rapido |
| Safety gates | `ComplianceGate` (true), `AutoAcceptEnablePolicy`, `DispatchAuthorizationPolicy`, `CallSafetyPolicy`, `DispatchFreshnessPolicy`, `GestureSettlePolicy`, `SecureAppPolicy`, `OperatorControlPolicy` | `AudioManager.mode` semantics vary by OEM/Bluetooth | UNIT + Motorola |
| Foreground service | `service/MonitoringForegroundService.kt` (specialUse, API 34 branch :185), heartbeat | OEM task killers (MIUI, ColorOS, Funtouch) | Motorola |
| Boot/update restore | `service/MonitoringRestartReceiver.kt` | OEM autostart permission (Xiaomi, Vivo, Oppo, Realme) blocks BOOT_COMPLETED | Motorola |
| Overlays | `floating/FloatingControlPanel.kt`, `TargetIndicatorOverlay.kt` | `SYSTEM_ALERT_WINDOW`; MIUI has an extra "display pop-up windows while running in background" permission | Motorola |
| Permissions | `MainActivity.kt:529-533` (`overlayGranted`, battery opt.), POST_NOTIFICATIONS on 33+ (:560) | Reported to Flutter; no OEM-specific checks | Motorola |
| Native state | `database/DetectionStore.kt` (SharedPreferences) | none | Motorola |
| Flutter state / UI | `lib/features/*`, `dashboard_stats.dart`, `ride_offer.dart` | none, but hides pipeline stages (see root-cause report §2) | n/a |

## 2. Gaps against the mission's Phase 3 / 4 requirements

| Requirement | Present? | Evidence |
|---|---|---|
| Runtime permission diagnostics | Partial: a11y, overlay, battery optimization, notifications | `MainActivity.kt:529-533` |
| Accessibility service recovery | Partial: foreground service + restore receiver; no detection that the OS silently unbound the service (known Xiaomi/Oppo behaviour) | `service/*` |
| Background execution monitoring | Partial: heartbeat; no "app standby bucket" / background-restricted check (`ActivityManager.isBackgroundRestricted`, API 28+) | none |
| Battery optimization diagnostics | Yes (boolean only), no OEM power manager guidance | `MainActivity.kt:111,533` |
| Overlay compatibility | Boolean only; MIUI background-popup permission not detectable via public API | `FloatingControlPanel.kt:45` |
| Density/resolution independence | Yes: no hard-coded coordinates; targets come from node bounds or live OCR boxes | grep: no fixed x/y in `svc` |
| Android version capability detection | Implicit `SDK_INT` checks; not surfaced to user or diagnostics | svc:576 etc. |
| Manufacturer profiles | **None**: `Build.MANUFACTURER/MODEL` are never read | grep `android/` |
| Graceful degradation | Partial: on API < 30 OCR assist and OCR verify are skipped silently; the user is never told that auto-accept cannot be verified on their phone | svc:576, 1958 |
| Device diagnostics export (PII-free) | **None** | — |
| Per-stage counters (detected / eligible / authorized / dispatched / verified) | **No**: Flutter shows detected/eligible/accepted; native keeps last-result fields only | `dashboard_stats.dart`, Diagnostics page |
| Explicit state machine | Partial: native `AcceptanceLifecycle` (forward-only ranks) + Dart mirror; no MONITORING/OFFER_PARSED/EXPIRED transitions, no per-offer stage record | `AcceptanceLifecycle.kt`, `ride_offer.dart:67-79` |

## 3. Existing safety mechanisms (must be preserved)

Duplicate dispatch: `OfferIntakeGuard` in-flight keys, `isDuplicateRecentOffer`,
`isPendingDuplicate`, `claimReevaluation` (one claim / 20 s), gesture
`failed_duplicate_dispatch_suppressed`. Stale references: `refresh()` + label recheck
(node), settle + raw-luma freshness ≤100 ms (gesture), window-ownership check
(`gestureWindowStillPresent`). Incorrect association: verification only from the offer window
or windows first seen after the action (`ConfirmationWindowPolicy`, N20). False-positive
acceptance: only CONFIRMED from strong phrases writes `acceptedConfirmed`; driver reports
are stored as unverified. **These already cover most of Phase 5. The plan reuses them and
adds no parallel mechanism.**

## 4. OEM-specific risk notes (not tested; from public Android behaviour, to be verified per device)

| OEM | Main risk to this app |
|---|---|
| Xiaomi HyperOS/MIUI | Autostart off by default; a11y service killed after task swipe; background pop-up permission for overlays |
| Oppo ColorOS / Realme UI / Vivo Funtouch | Aggressive background freezing; autostart permission; a11y disabled after updates |
| Samsung One UI | "Sleeping apps" / "Deep sleeping apps" lists; generally keeps a11y bound |
| OnePlus OxygenOS (≥12, ColorOS base) | Same as Oppo |
| Motorola My UX / Pixel | Close to AOSP; the developer's phone is Motorola |

None of these can be fixed in code; the app can only **detect and tell the user**
(e.g., "ShyBlack's accessibility service was unbound at 21:14"). No setting is changed
behind the user's back.
