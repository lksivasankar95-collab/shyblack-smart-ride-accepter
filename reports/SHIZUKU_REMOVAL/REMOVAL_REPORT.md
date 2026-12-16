# Shizuku Removal Report

Date 2026-12-16 · Branch `platform-aware-fixes-1.0.14` (base `af5dc32`) · Labels: **UNIT**, **BUILD** (host). No device action: nothing installed, uninstalled or cleared. Not committed.

## Result
Zero active Shizuku integration remains. Background Reliability was kept as an independent feature with its own Settings entry. The diff against `af5dc32` is now **3 tracked files, +32 / −1**, plus the new reliability files.

## Files deleted (all were uncommitted Shizuku additions)
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/shizuku/`: `ShizukuManager.kt`, `ShizukuPermissionManager.kt`, `ShizukuServiceConnection.kt`, `ShizukuStatus.kt` (incl. `ShizukuStatusPolicy`), `ShizukuDiagnostics.kt`
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/shizuku/`: `ShizukuStatusPolicyTest.kt` (18 tests), `ShizukuSafetyTest.kt` (7 tests)
- `lib/features/shizuku/`: `shizuku_status.dart`, `shizuku_bridge.dart`, `shizuku_controller.dart`, `shizuku_page.dart` (settings screen, status card, Allow/Turn-off buttons, `com.shyblack.ride/shizuku` channel, Riverpod providers)
- `test/shizuku_integration_test.dart` (13 tests)

## Files restored to HEAD (`git checkout`; their only changes were Shizuku)
- `android/app/build.gradle.kts`: removed `dev.rikka.shizuku:api:13.1.5` and `dev.rikka.shizuku:provider:13.1.5`
- `android/app/src/main/AndroidManifest.xml`: removed the `rikka.shizuku.ShizukuProvider` provider and the `<queries>` entry `moe.shizuku.privileged.api`. The merged `moe.shizuku.manager.permission.API_V23` and `moe.shizuku.client.V3_SUPPORT` meta-data are gone because the AAR is gone. No other permission was touched

## Files modified
| File | Change vs HEAD |
|---|---|
| `android/.../MainActivity.kt` | One import, plus a `com.shyblack.ride/reliability` MethodChannel registration (replaces the Shizuku registration; no Shizuku init) |
| `lib/features/settings/settings_page.dart` | One import, plus a "Background reliability" `_NavTile` after Diagnostics (replaces "Shizuku (optional)") |
| `pubspec.yaml` | `1.0.23+25`, kept from the release step because that version is installed on the phone |

## Files created (Background Reliability, independent of Shizuku)
| File | Purpose |
|---|---|
| `android/.../reliability/BackgroundReliabilityPolicy.kt` | Pure: reason and bucket names, disruptive-kill and crash classification, warnings, report map |
| `android/.../reliability/BackgroundReliabilityReporter.kt` | Standard APIs for ShyBlack only: `PowerManager.isIgnoringBatteryOptimizations`, `ActivityManager.isBackgroundRestricted`, `UsageStatsManager.appStandbyBucket`, `getHistoricalProcessExitReasons` (own package, last 5, API 30+). Every probe is guarded |
| `android/app/src/test/.../reliability/BackgroundReliabilityPolicyTest.kt` | 6 UNIT tests |
| `lib/features/background_reliability/background_reliability.dart` | Model, bridge (never throws), Riverpod `FutureProvider.autoDispose` |
| `lib/features/background_reliability/background_reliability_page.dart` | Settings screen and `BackgroundReliabilityCard` (existing theme); "Battery settings" button reuses the existing `openBatteryOptimizationSettings` |
| `test/background_reliability_test.dart` | 7 UNIT and widget tests |

### Preserved, plus two intentional improvements
- **Preserved:** battery-optimization status, standby bucket, process-exit history, crash/ANR reporting.
- **Added:** background-execution status (`isBackgroundRestricted`).
- **Fixed (device finding F1, 2026-12-16):** the old warning "Android stopped ShyBlack 2 time(s)" counted an isolated WebView sandbox exit and an idle cached-process cleanup.
  - Now only **main-process** exits whose importance at death was **below CACHED (400)** count as disruptive kills.
  - Helper-process exits are hidden from the list.
  - Unit test `REAL DEVICE 2026-12-16 exit history no longer over-counts kills` reproduces the device's exit list and expects 0 kills.

## Tests before / after
| Suite | Pre-Shizuku HEAD `af5dc32` | With Shizuku (earlier today) | After removal |
|---|---|---|---|
| `flutter analyze` | — | No issues | **No issues found** |
| `flutter test` | 368 passed | 381 passed | **375 passed**, 0 failed (368 + 7 reliability) |
| Kotlin `:app:testDebugUnitTest` (task executed) | 609 / 60 suites | 634 / 62 suites | **615 / 61 suites**, 0 failures, 0 errors, 0 skipped (609 + 6 reliability) |

All 368 pre-existing Flutter tests and 609 pre-existing Kotlin tests still pass. They include the ride-detection, fare, pickup, OCR-recovery, dispatch, ComplianceGate and persistence suites. No existing test was changed or removed.

## Build results (`flutter clean` → `pub get` → analyze → tests → builds; all exit 0)
| APK | Size | SHA-256 | Notes |
|---|---|---|---|
| `build/app/outputs/flutter-apk/app-debug.apk` | 216,020,311 B | `3f26fa6ccaad0a954ec22b1f7bf889949a539b1ec4f32c347a9335507b6b57bc` | 1.0.23 (25) |
| `build/app/outputs/flutter-apk/app-release.apk` | 91,817,395 B | `4f3901494af0d9dbfae1f68274780dabb921d7f2fbfbd1a207b300e70ede3846` | 1.0.23 (25); `apksigner verify` exit 0; v2; cert `CN=SIVA, OU=SHYBLACK…`, SHA-256 `9a964a13…515239` (QA key, same as the phone) |

**Shizuku remnant scan of both APKs:**
- `aapt2 dump xmltree AndroidManifest.xml`: 0 `shizuku|rikka` matches.
- `classes*.dex`: 0 `Lrikka/shizuku` / `Lmoe/shizuku` matches.
- Release `mapping.txt`: 0 `rikka`/`moe.shizuku` classes.
- The reliability channel string is present.

This build overwrote the earlier Shizuku release APK at the same path (that one had SHA-256 `286c5849…53cd`).

## Remaining references (repository search: `shizuku|rikka|dev.rikka|ShizukuStatusPolicy`, excluding `build/`, `.dart_tool/`, `reports/`, `evidence/`)
| Location | Kept because |
|---|---|
| `android/.../accessibility/UberInteractionCapabilityPolicy.kt:18` (KDoc: "no input injection, no Shizuku/ADB, no evasion") | Pre-existing safety documentation from before this work; states a prohibition, not a use |
| `.claude/skills/project-audit/references/known-issues.md:211` (UC1 entry) | Pre-existing audit history |
| `reports/SHIZUKU_INTEGRATION/`, `reports/SHIZUKU_IMPLEMENTATION/`, `reports/RELEASE/` | Historical reports (allowed); not referenced by the app |

No active source, build file, manifest, test or UI references Shizuku.

## Existing features: intact
- **Untouched code:** `git diff` against `af5dc32` is **0 lines** for `accessibility/`, `platform/` (incl. ComplianceGate: `PLATFORM_ACCEPTANCE_AUTHORIZED = true`, unchanged), `database/`, `service/`, `ocr/`, `lib/core`, `lib/domain`, `lib/data`, `lib/features/monitoring`, `lib/features/fare_detection`, `lib/features/ride_history`, `build.gradle.kts` and `AndroidManifest.xml`.
- **Data and settings:** the SQLite schema (v5) and DetectionStore are unchanged, and the minimum fare stays a stored setting (₹30 on the phone). No auto-accept setting was changed.
- **Live verification:** this is UNIT and BUILD evidence. Live behaviour of this build is **not verified**, because it was not installed.

## Installed: 1.0.24+26 (owner instruction "bump to 1.0.24+26, build release and install it")

### Build
| Field | Value |
|---|---|
| APK | `build/app/outputs/flutter-apk/app-release.apk`, 91,817,395 B |
| SHA-256 | `20927da1424983aeffaa87bbee1e056d4e21ee3089de21ea15362579b0a3915a` |
| Version | `versionName 1.0.24`, `versionCode 26`; not debuggable |
| Signing | `apksigner verify` exit 0; cert SHA-256 `9a964a13…515239` (QA key = phone) |
| Shizuku scan | 0 matches in the manifest and in `classes*.dex` |

The version bump is the only source change since the tests above (375 Flutter / 615 Kotlin), so they were not re-run.

### Install (REAL DEVICE)
- **Pre-checks (07:53):** `mCallState=0`. Focus was VLC. The only ride window was Ola's DashboardActivity with `isVisible=false`; no offer window.
- **`adb install -r`** at 07:53:52 → **Success** at 07:53:58. The phone now reports `versionName=1.0.24`, `versionCode=26`, `lastUpdateTime 07:53:57`. `firstInstallTime 2026-12-13 08:56:00` is **unchanged** (in-place update, data kept) and the signature is unchanged.

### Post-install checks (REAL DEVICE)
| Check | Result |
|---|---|
| Accessibility enabled and bound | PASS (`enabled_accessibility_services` lists ShyBlack; Bound services 1) |
| No crash | PASS (process 5279; no `AndroidRuntime`/`FATAL`) |
| Shizuku gone from the installed package | PASS (`dumpsys package` has no `shizuku` entry) |
| Auto-accept reset after update | PASS as designed (`auto-accept-forced-off … MY_PACKAGE_REPLACED`) |
| Monitoring status | **`restart-broadcast … status=stopped platforms=3`**; foreground service not running. Monitoring was already stopped **before** this install: the 07:19 and 07:21 screenshots showed the panel RUNNING, but the 07:53 pre-install window list has no ShyBlack panel. The restore kept the stored state. **Owner confirmed they pressed Stop** before the install. Not a defect: the update correctly preserved the stopped state |
| Background use (app-op) | `cmd appops get … RUN_ANY_IN_BACKGROUND: ignore`, i.e. Android's **Restricted** battery mode for ShyBlack. With 1.0.24 the page should show "Background use: Restricted"; not yet seen on screen. Also: not in the `deviceidle` whitelist; standby bucket 10 (active) |
| Background reliability page | **NOT YET CAPTURED.** 07:57:38 screencap showed VLC; an incoming call (dialer `InCallActivity`, 07:57:08) interrupted; no ShyBlack activity resume in the event log since the install |
| Background reliability page, History, OCR, offer detection | **NOT VERIFIED** (needs the owner to open screens or a ride app) |

## Device state (before this install; superseded)
- The phone still runs the **Shizuku-containing** 1.0.23 (25) release installed at 07:18 (SHA-256 `286c5849…`). Shizuku is inactive there, because it is not installed and Android 17 is unsupported.
- To get the clean build onto the phone, bump the version first (e.g. 1.0.24+26) so the two builds can be told apart, rebuild, then install with `adb install -r` after approval.
- Same signing key, so data is kept. The update resets auto-accept to OFF, as designed.
