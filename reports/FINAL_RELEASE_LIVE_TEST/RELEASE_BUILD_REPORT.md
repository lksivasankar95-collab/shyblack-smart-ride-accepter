# Release Build Report

Date: 2026-12-11 (IST, +0530) · Host: Windows 11, Git Bash · Flutter 3.44.8 (stable, rev 058e0af2c2)
Source: branch `main` at `14f6310` **plus uncommitted working-tree changes** (≈45 modified + 20 untracked files,
including `ComplianceGate.kt`, `AcceptanceLifecycle.kt`, `OfferEvaluator.kt`; see `git status`). The build is NOT
reproducible from a commit until those changes are committed.

No source code was changed in this session.

## Pipeline results (UNIT / BUILD)

| Step | Command | Exit | Result | Log |
|---|---|---|---|---|
| Dependencies | `flutter pub get` | 0 | resolved (20 packages have newer incompatible versions; informational) | `logs/pub_get.txt` |
| Static analysis | `flutter analyze` | 0 | **No issues found** (109.1 s) | `logs/analyze.txt` |
| Dart/Flutter tests | `flutter test` | 0 | **134 passed, 0 failed** | `logs/flutter_test.txt` |
| Kotlin JVM tests | `gradlew.bat :app:testDebugUnitTest` | 0 | **247 tests, 0 failures, 0 errors, 0 skipped** (29 suites, counted from JUnit XML) | `logs/kotlin_test.txt` |
| Integration tests | — | — | **NOT RUN**: repo has no `integration_test/` directory | — |
| Release build (attempt 1) | `flutter build apk --release` | 1 | **FAILED**: signing variables not loaded (my shell-sourcing of the credentials file broke on a path with spaces; not a code defect) | first run, overwritten |
| Release build (attempt 2) | `flutter build apk --release` | 0 | **Built** `build\app\outputs\flutter-apk\app-release.apk (82.5MB)` | `logs/release_build.txt` |

Exit codes are recorded in `logs/exits.txt`.

## Signing

Release signing reads `SHYBLACK_KEYSTORE_PATH/_KEY_ALIAS/_KEYSTORE_PASSWORD/_KEY_PASSWORD`. None were set at process,
User or Machine scope. The only available key is the local QA keystore
`evidence/usb_e2e_20261204_200917/shyblack_e2e_release.jks` (alias from its companion credentials file), which earlier
device releases also used. Values were exported into the build process only and were not printed or written to any report.

**This APK is QA-signed (`CN=ShyBlack E2E, OU=QA`), not signed with a production/Play identity.**

## Build configuration notes
- `isMinifyEnabled = true`, `isShrinkResources = true` (R8).
- ProGuard strips `Log.d` / `Log.v` in release, so per-offer detection lines are absent from release logcat.
- APK size 86,517,085 bytes (82.5 MB); ML Kit text recognition is bundled (known issue: large APK).

## Safety state compiled into this build
- `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` (Kotlin) and `kPlatformAcceptanceAuthorized = false` (Dart).
- `accessibility_service_config.xml`: `canRetrieveWindowContent`, `canTakeScreenshot`; **no `canPerformGestures`**.
