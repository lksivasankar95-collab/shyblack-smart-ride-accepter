# Shizuku Implementation Report

Date 2026-12-16 · Branch `platform-aware-fixes-1.0.14` (base `af5dc32`, 1.0.22+24, version not bumped) · Labels: **UNIT**, **BUILD**, **DOCS**. There is **no REAL DEVICE** result: no device was connected and nothing was installed.

## Context
The earlier audit (`reports/SHIZUKU_INTEGRATION/FINAL_RECOMMENDATION.md`) recommended NO-GO for ride automation. The owner then asked for an optional integration that is limited to legitimate operations. This implementation therefore has three limits:
- It is **read-only diagnostics** only.
- It **runs no shell commands at all**.
- It is **isolated** from detection, decision and dispatch.

## Architecture
```
Settings → "Shizuku (optional)" tile → ShizukuPage (ShizukuStatusCard + Background reliability)
   │ Riverpod: shizukuStatusProvider (AsyncNotifier), shizukuDiagnosticsProvider (FutureProvider.autoDispose)
   │ ShizukuBridge  ── MethodChannel "com.shyblack.ride/shizuku" (separate from com.shyblack.ride/control)
   │ MainActivity.configureFlutterEngine → ShizukuManager.get(ctx).start() + handler
ShizukuManager ─ ShizukuStatusPolicy (pure) ─ ShizukuPermissionManager ─ ShizukuServiceConnection ─ ShizukuDiagnostics
   │ official dev.rikka.shizuku:api/provider 13.1.5 (Binder to the Shizuku server)
Android system APIs (own app only): PowerManager, UsageStatsManager, ActivityManager.getHistoricalProcessExitReasons
```

## Files created
| File | Purpose |
|---|---|
| `android/.../shizuku/ShizukuStatus.kt` | `ShizukuState`, `ShizukuCompatibility`, `ShizukuProbe`, **`ShizukuStatusPolicy`** (pure state machine and Android-version gate), `BoundedErrorLog`, `ShizukuSnapshot.toMap()` |
| `android/.../shizuku/ShizukuPermissionManager.kt` | Guarded `checkSelfPermission`, `shouldShowRequestPermissionRationale` and `requestPermission` |
| `android/.../shizuku/ShizukuServiceConnection.kt` | Binder received (sticky), binder dead and permission-result listeners on the main looper; idempotent attach/detach |
| `android/.../shizuku/ShizukuDiagnostics.kt` | `ShizukuDiagnosticsPolicy` (pure: probe list, exit-reason and standby-bucket names, background warnings) plus the collector |
| `android/.../shizuku/ShizukuManager.kt` | Singleton facade, own prefs file `shyblack_shizuku` (`user_disconnected`), MethodChannel handler |
| `android/app/src/test/.../shizuku/ShizukuStatusPolicyTest.kt` | 18 UNIT tests |
| `android/app/src/test/.../shizuku/ShizukuSafetyTest.kt` | 7 UNIT tests: isolation scan, forbidden-API scan, manifest guard |
| `lib/features/shizuku/shizuku_status.dart` | Dart model mirroring `toMap()` |
| `lib/features/shizuku/shizuku_bridge.dart` | Channel client; every failure becomes `unavailable` (never throws) |
| `lib/features/shizuku/shizuku_controller.dart` | Riverpod providers |
| `lib/features/shizuku/shizuku_page.dart` | Settings screen and `ShizukuStatusCard` (existing theme: `AppColors`, `ShyCard`, `InfoBanner`, buttons) |
| `test/shizuku_integration_test.dart` | 13 UNIT and widget tests |
| `reports/SHIZUKU_IMPLEMENTATION/*.md` | These reports |

## Files modified
| File | Change |
|---|---|
| `android/app/build.gradle.kts` | Added `dev.rikka.shizuku:api:13.1.5` and `dev.rikka.shizuku:provider:13.1.5` |
| `android/app/src/main/AndroidManifest.xml` | Added `rikka.shizuku.ShizukuProvider` (exported, guarded by signature-level `INTERACT_ACROSS_USERS_FULL`) and a `<queries>` entry for `moe.shizuku.privileged.api` |
| `android/.../MainActivity.kt` | One import, plus registration of the second channel in `configureFlutterEngine`. The existing control channel is untouched |
| `lib/features/settings/settings_page.dart` | One import, plus one `_NavTile` ("Shizuku (optional)") after Diagnostics |

No other file changed. Database schema (v5), `DetectionStore`, ComplianceGate, policies and the accessibility service are all untouched.

## MethodChannel API (`com.shyblack.ride/shizuku`)
| Method | Returns |
|---|---|
| `getShizukuStatus` | Status map: `state, explanation, compatibility, maxSupportedSdk, sdkInt, androidRelease, installed, managerVersion, running, serverVersion, serverMode, authorized, canRequestPermission, lastEvent, lastEventAt, errors[]` |
| `checkShizukuPermission` | `{granted, status}` |
| `requestShizukuPermission` | `{requested, reason: dialog_shown / already_granted / <state> / request_failed, status}` |
| `getShizukuDiagnostics` | `{status, device, app{batteryOptimizationIgnored, standbyBucket, recentExits[], warnings[]}, shizuku{serverVersion, serverPatchVersion, serverMode, seLinuxContext, serverPermissions{}} or null, remoteAvailable}` |
| `disconnectShizuku` | Status map. ShyBlack-side only: it stops listening and sets `user_disconnected`. It cannot and does not revoke the grant in Shizuku |

## Implemented capabilities
1. Detects whether the Shizuku manager is installed (package query) and whether its server is running (`pingBinder`). Sui (root) counts as running without the manager.
2. Checks server version (pre-v11 is unsupported), authorization, and permanent denial.
3. Monitors service start, restart (`binder_received`), stop (`binder_dead`), grant and denial. Revocation is detected on the next status read.
4. Recovers on restart: the sticky binder listener and stateless re-probing on every refresh mean ShyBlack never needs restarting.
5. **Android-version gate:** above API 36 (the newest that official Shizuku 13.6.0 documents), the state is `COMPATIBILITY_UNVERIFIED`. Permission is then neither queried nor requested, and no remote diagnostics run.
6. Diagnostics:
   - **Standard-API data about ShyBlack itself**, available without Shizuku: battery-optimization state, standby bucket, last 5 own-process exit reasons, and background-reliability warnings.
   - **Read-only Shizuku server facts**, in READY state only: version, patch, mode (adb or root), SELinux context, and whether the server holds 5 listed permissions. ShyBlack uses none of those permissions.
7. A bounded error log (10 entries, 200 characters each) shown on screen. Logcat tag `ShyBlackShizuku`.
8. Crash safety: every Shizuku call is wrapped (`Throwable`), and every Dart call falls back to `unavailable`.

## Not implemented (by design; see SECURITY_AUDIT.md)
Shell commands (`newProcess`, UserService, `ShizukuBinderWrapper`, `transactRemote`), input injection, screen capture, settings writes, permission grants, log reading, force-stop, `Shizuku.exit()`, and any link to ride detection or acceptance.
