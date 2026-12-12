# Release build report

Date: 2026-12-12. **Result: BLOCKED.** The release build was refused by the project's own signing gate.

## 1. Pre-build checks (BUILD / UNIT evidence)

| Check | Result | Evidence |
|---|---|---|
| Source changes inspected | **PASS** | Working tree = the Phase 1–3 changes (16 modified, 12 new files; see `reports/PHASE_0_3_REMEDIATION/IMPLEMENTATION_SUMMARY.md`) |
| Safety gates / eligibility unchanged | **PASS** | `git diff --name-only HEAD` lists no `*Policy*`, `*Gate*`, `FareExtractor`, `RupeeMisreadRecovery`, `UberOrderDetectionEngine` or `OfferEvaluator` file |
| Manifest, resources, ProGuard, `build.gradle.kts` | **PASS** (unchanged since HEAD) | Permissions: FOREGROUND_SERVICE(+SPECIAL_USE), POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, RECEIVE_BOOT_COMPLETED, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS; `allowBackup=false`; a11y service protected by `BIND_ACCESSIBILITY_SERVICE` |
| Accessibility config | **PASS** (unchanged) | Retrieves window content, gestures, screenshots, interactive windows |
| `flutter analyze` | **PASS** | No issues (`logs/flutter_analyze.txt`) |
| Flutter tests | **PASS** | 274/274 (`logs/flutter_test.txt`) |
| Kotlin tests | **PASS** | 351/351, 37 suites, 0 skipped (`logs/kotlin_test.txt`) |
| Package / version | **PASS** | `com.shyblack.shyblack_smart_ride_accepter`, `1.0.14+16` |
| Release minification | **PASS** | `isMinifyEnabled = true`, `isShrinkResources = true` |
| Signing configuration | **BLOCKED** | `SHYBLACK_KEYSTORE_PATH`, `_KEY_ALIAS`, `_KEYSTORE_PASSWORD` and `_KEY_PASSWORD` are unset in the process, User and Machine environments; no `key.properties` |

## 2. Build

`flutter build apk --release` → **exit 1**. It got through compilation and R8 (3 m 32 s), then stopped at:

```
Execution failed for task ':app:packageRelease'.
> Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, SHYBLACK_KEY_ALIAS,
  SHYBLACK_KEYSTORE_PASSWORD, and SHYBLACK_KEY_PASSWORD in the authorized build environment.
```

(`logs/build_release.txt`). This gate was **not** bypassed: no debug signing for release, no gradle edit.
