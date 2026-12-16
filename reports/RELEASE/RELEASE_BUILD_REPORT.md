# Release Build Report: 1.0.23+25

Date 2026-12-16 · Branch `platform-aware-fixes-1.0.14` (base `af5dc32`, uncommitted working tree: Shizuku module and version bump) · Label: **BUILD** (host).

## Phase 1: Pre-build audit
| Check | Result |
|---|---|
| Git status | 4 tracked files modified (`build.gradle.kts`, `AndroidManifest.xml`, `MainActivity.kt`, `settings_page.dart`) plus `pubspec.yaml` (version). Untracked: `shizuku/` (Kotlin, 5 files), 2 Kotlin tests, `lib/features/shizuku/` (4 files), 1 Dart test, reports. Nothing committed |
| Shizuku files | Present: `ShizukuStatus.kt`, `ShizukuPermissionManager.kt`, `ShizukuServiceConnection.kt`, `ShizukuDiagnostics.kt`, `ShizukuManager.kt` |
| Manifest | `rikka.shizuku.ShizukuProvider` (authority `com.shyblack.shyblack_smart_ride_accepter.shizuku`, guarded by `INTERACT_ACROSS_USERS_FULL`); `<queries>` `moe.shizuku.privileged.api`; merged `moe.shizuku.manager.permission.API_V23`; meta `moe.shizuku.client.V3_SUPPORT`. All confirmed inside the release APK (`aapt2 dump xmltree`) |
| Dependencies | Official `dev.rikka.shizuku:api:13.1.5`, `provider:13.1.5` (Maven Central latest) |
| R8 | `isMinifyEnabled=true`, `isShrinkResources=true`, `proguard-rules.pro` unchanged; Shizuku consumer rule from the AAR |
| App ID / version | `com.shyblack.shyblack_smart_ride_accepter`; 1.0.22+24 → **1.0.23+25** (`pubspec.yaml` is the only version source, as in earlier bumps) |
| Signing config | Environment-based (`SHYBLACK_KEYSTORE_PATH/_KEY_ALIAS/_KEYSTORE_PASSWORD/_KEY_PASSWORD`), loaded from User-scope env into the build process; values never printed. Keystore file `shyblack_smart_ride_qa.jks` (the owner's QA key, the same key as the installed app). No key generated |
| ComplianceGate | `PLATFORM_ACCEPTANCE_AUTHORIZED = true` (Kotlin) and `kPlatformAcceptanceAuthorized = true` (Dart): unchanged, as requested |
| Ride detection code | `git diff` over `accessibility/` and `platform/` is **0 lines**; `database/`, `service/`, `lib/core`, `lib/features/fare_detection`, `lib/features/monitoring` unchanged |

## Phase 4: Build and tests
| Step | Result |
|---|---|
| `flutter analyze` | No issues found |
| `flutter test` | **381 passed**, 0 failed |
| `./gradlew :app:testDebugUnitTest` | Task executed; **634 tests / 62 suites, 0 failures, 0 errors, 0 skipped** |
| `flutter build apk --release` | **Built** in 444 s |

## Release APK
| Field | Value |
|---|---|
| Path | `E:\Shy Black\shyblack_smart_ride_accepter\build\app\outputs\flutter-apk\app-release.apk` |
| SHA-256 | `286c5849fab50748e99d89a077f53ff2e972d74e245aa7c94d6dc001607653cd` |
| Size | 91,850,663 bytes (87.6 MB) |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| Version | versionName `1.0.23`, versionCode `25` |
| SDK | minSdk 28, targetSdk 36, compileSdk 36 |
| Debuggable | No (no `application-debuggable` in badging) |
| Signature | `apksigner verify`: **Verifies**, v2 scheme, 1 signer |
| Certificate | `CN=SIVA, OU=SHYBLACK, O=SHYBLACK, L=CHENNAI, ST=TAMILNADU, C="+91"`, SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| R8 | `build/app/outputs/mapping/release/mapping.txt` (33.7 MB, written 07:15 with the APK). App classes are renamed (e.g. `ShizukuManager -> l5.d`). Framework entry points keep their names: `ShyBlackAccessibilityService`, `rikka.shizuku.ShizukuProvider`, `moe.shizuku.api.BinderContainer` |

## Signing compatibility with the installed app (REAL DEVICE read)
The installed `base.apk` (1.0.22, pulled with `adb pull`, SHA-256 `605f3192…88b7`) has the same certificate SHA-256 `9a964a13…515239`. An in-place update (`adb install -r`) therefore keeps the app's data; no uninstall is needed.
