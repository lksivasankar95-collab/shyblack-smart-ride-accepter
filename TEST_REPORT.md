# Test Report

Audit date: 2026-12-04

## Inventory

- Dart test declarations: 88 across 9 files.
- Kotlin `@Test` declarations: 124 across 13 files after this audit.
- New regression cases: 3 (driver-confirmation elevation, legacy-backup deletion, release/debug operator-control policy).
- Test configuration: 88 Dart unit/database tests and 124 Kotlin/JVM unit tests. No `testWidgets` cases, `integration_test` directory, or Android `androidTest` source set currently exists.

## Commands actually executed

| Check | Result |
|---|---|
| Git initial status | PASS — clean before changes. |
| Dart formatter write pass (`dart format lib test`) | PASS — 56 files processed; 17 baseline files normalized. |
| Dart formatter verification (`--output=none --set-exit-if-changed`) | PASS — 56 files checked, 0 changes required. |
| `git diff --check` | PASS after code changes. |
| Flutter tool version via read-only-lock bypass | PASS — Flutter 3.44.6, Dart 3.12.2. |
| `dart pub get --offline` | BLOCKED — `sqflite_common_ffi` is absent from the local pub cache. |
| Online package restoration | BLOCKED — sandbox cannot reach pub.dev. |
| Project Gradle `testDebugUnitTest --offline` | BLOCKED during configuration — Kotlin Android plugin 2.3.20 is not in the readable cache and network access is unavailable. |
| Isolated pure-Kotlin audit harness | BLOCKED before test execution — Gradle could not consume a cached transitive compiler artifact in offline mode. No test result was claimed. |
| `flutter analyze` | BLOCKED by unresolved packages and read-only shared Flutter SDK cache. |
| `flutter test` | BLOCKED by the same dependency/toolchain constraints. |
| `flutter build apk --release` | BLOCKED; not claimed as successful. |

## Genuine totals for this run

- Automated test cases executed: 0.
- Passed: 0.
- Failed: 0.
- Blocked/discovered test cases: 212.
- Static/mechanical checks completed: source inventory, formatter, diff validation, contract scan, secret/network scan, manifest/security inspection.

Historical project reports mention earlier passing runs, but those results are intentionally not counted as evidence for this audit.

## Required follow-up environment

Provide a writable Flutter SDK cache or pre-populated project `.dart_tool`, pub cache containing the locked packages, Gradle cache containing Kotlin Android 2.3.20, and Android SDK. Then run:

```text
flutter clean
flutter pub get
dart format --output=none --set-exit-if-changed .
flutter analyze
flutter test
cd android && gradlew.bat testDebugUnitTest
cd .. && flutter build apk --release
```

Physical-device validation must cover permission denial/revocation, service restart, secure-app pause, overlay behavior, real synthetic offer fixtures, and OEM background restrictions. Real ride acceptance must remain disabled.

## PHASE 2 VALIDATION

### Dependency recovery evidence

- `curl -i https://pub.dev/api/packages/sqflite_common_ffi`: PASS (HTTP 200 metadata response).
- Dart online `pub get --enforce-lockfile`: BLOCKED by runner socket policy.
- Project-local offline cache recovery: 50 exact hosted lockfile artifacts copied; 21 exact hosted artifacts missing.
- `dart pub get --offline --enforce-lockfile`: BLOCKED at missing `sqflite_common_ffi` 2.4.7.
- Flutter `pub get` using a writable project Pub cache: BLOCKED because the shared Flutter SDK cache cannot write `libimobiledevice.stamp`.
- Actual project `testDebugUnitTest` with Gradle 9.1.0, isolated caches, and offline mode: BLOCKED during settings configuration because `org.jetbrains.kotlin.android` 2.3.20 is unavailable.

No dependency version or lockfile was changed.

### Actual test/build totals

- Discovered: 212 tests.
- Executed: 0.
- Passed: 0.
- Failed: 0.
- Blocked: 212.
- Kotlin compilation: not reached.
- Flutter compilation: not reached.
- Manifest merge: not reached.
- APK packaging: not reached.
- Release APK: not produced.

`flutter analyze`, `flutter test`, and `flutter build apk --release` were not redundantly launched after their common prerequisite (`flutter pub get`) failed. They remain blocked, not passed or failed.

### Authorized online-environment commands

Use a writable Flutter SDK installation and external caches, preserving `pubspec.lock`:

```powershell
$env:PUB_CACHE = 'D:\secure-build-cache\pub'
$env:GRADLE_USER_HOME = 'D:\secure-build-cache\gradle'
flutter clean
flutter pub get --enforce-lockfile
dart format --output=none --set-exit-if-changed .
flutter analyze
flutter test
Set-Location android
.\gradlew.bat testDebugUnitTest --console=plain --no-daemon
Set-Location ..
flutter build apk --release
```

The final release command additionally requires the four signing environment variables documented in `SECURITY_AUDIT.md`.

## PHASE 3 VALIDATION

The proposed online migration could not be completed from this runner. It remains unable to write the shared Flutter SDK or download Pub/Gradle artifacts. Consequently the prerequisite `flutter pub get` cannot complete and downstream analyze/test/build commands remain blocked rather than failed.

- Tests discovered: 212.
- Tests executed: 0.
- Passed: 0.
- Failed: 0.
- Skipped: 0.
- Blocked: 212.
- Flutter compilation: not reached.
- Kotlin compilation: not reached.
- Android release compilation and manifest merge: not reached.
- Release APK: not produced.

ADB now lists one authorized device, but the application package is absent and there is no current APK to install. Device test count remains zero.
