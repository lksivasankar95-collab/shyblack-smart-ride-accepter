# Test Results (2026-12-16)

All results are **UNIT** or **BUILD** (host machine). **No REAL DEVICE or EMULATOR test was run.** No device was connected (`adb devices` was empty), and installing was not authorised.

## Baseline vs after (same machine)
| Suite | Baseline (untouched HEAD `af5dc32`, separate worktree) | After the change | Delta |
|---|---|---|---|
| `flutter analyze` | — | **No issues found** | — |
| `flutter test` | 368 passed | **381 passed**, 0 failed | +13 (new `test/shizuku_integration_test.dart`) |
| `./gradlew :app:testDebugUnitTest` | 609 tests / 60 suites, 0 failures, 0 errors, 0 skipped | **634 tests / 62 suites, 0 failures, 0 errors, 0 skipped** | +25 (`ShizukuStatusPolicyTest` 18, `ShizukuSafetyTest` 7) |
| `flutter build apk --debug` | — | **Built** `build/app/outputs/flutter-apk/app-debug.apk` (216,133,207 B, SHA-256 `8e37ea8f…ca30`) | — |
| R8 release minify (`:app:minifyReleaseWithR8`) | — | **BUILD SUCCESSFUL** (4 m 54 s). `mapping.txt`: `rikka.shizuku.ShizukuProvider` and `moe.shizuku.api.BinderContainer` keep their names (manifest reference and the AAR's consumer rule) | — |
| `flutter build apk --release` | — | **Not run**: release signing environment (`SHYBLACK_KEYSTORE_*`) is not configured here, and the build script's `packageRelease` guard refuses unsigned packaging by design | — |

No existing test was changed, skipped or deleted.

## Required scenarios
| Scenario | Covered by | Result | Label |
|---|---|---|---|
| Shizuku unavailable (no native handler / old build) | Dart `bridge fallbacks: no native handler` | Pass | UNIT |
| Native error / broken server | Dart `native error`; Kotlin `probe failure is ERROR` | Pass | UNIT |
| Not installed | Kotlin `NOT_INSTALLED`; Dart `not installed` | Pass | UNIT |
| Permission denied | Kotlin `permanent deny`; Dart `permission denied request is not re-shown` | Pass | UNIT |
| Permission revoked | Kotlin `granted is READY, revoked falls back to NOT_AUTHORIZED` | Pass | UNIT |
| Disconnected (server stopped) | Kotlin `NOT_RUNNING`; Dart `disconnect and service-stopped states` | Pass | UNIT |
| User disconnect | Kotlin `user disconnect wins over a grant` | Pass | UNIT |
| Service restart | Kotlin `server restart after binder death returns to READY` | Pass (policy level) | UNIT |
| Android 17 compatibility | Kotlin `android 17 is unverified even when granted`, `permission is never queried on unverified android`; widget `android 17 shows no allow and no turn-off button` | Pass | UNIT |
| UI states | 4 widget tests (`ShizukuStatusCard`) | Pass | UNIT (widget) |
| Isolation from detection/dispatch | `ShizukuSafetyTest` source scan | Pass | UNIT |
| No commands / injection / capture / exit | `ShizukuSafetyTest` forbidden-API scan | Pass | UNIT |
| Manifest guard | `ShizukuSafetyTest` manifest test | Pass | UNIT |
| AccessibilityService regression | Existing Kotlin suites (unchanged, all pass); no service code changed | Pass | UNIT only. **Live detection not re-verified** |
| OCR regression | Existing OCR/fare suites pass; no OCR code changed | Pass | UNIT only |

## Not tested (requires a device; see `reports/SHIZUKU_INTEGRATION/TEST_PLAN.md` §B)
- Real binder received / dead events and the real Shizuku consent dialog.
- Behaviour with Shizuku actually installed on Android 17.
- Wireless-debugging loss.
- Reboot.
- Battery impact.
- Background operation over a shift.
