# Build Report: run 2026-12-13 08:03

## Repository state (`logs/repo_state.txt`)
| Item | Value |
|---|---|
| Branch | `platform-aware-fixes-1.0.14` |
| HEAD | `3b82a0d76731b10f64a8369aafb4bc13d2458ab4` ("Fix minimum fare mismatch: remove hidden Rapido ₹50/2.0 km override") |
| Source changes (`lib android test pubspec.yaml`) | **none**. The only working-tree changes are report/log files from earlier sessions (untouched) |
| Code changes in this run | **none**. No build or test failure needed fixing |

## Signing configuration (`logs/signing_env.txt`)
- `android/app/build.gradle.kts` reads `SHYBLACK_KEYSTORE_PATH`, `SHYBLACK_KEY_ALIAS`, `SHYBLACK_KEYSTORE_PASSWORD`, `SHYBLACK_KEY_PASSWORD`. All four are **SET** in the Windows User scope of `rx-100\acer`, checked without printing values.
- Keystore: `E:\Shy Black\signing\shyblack_smart_ride_qa.jks`. It is the owner-created **QA key** (created 2026-12-13 07:38:49), outside the repo and not the old evidence/QA key. `keytool` opened it and the alias is a `PrivateKeyEntry` (CN=SIVA, OU=SHYBLACK, RSA-3072, valid to 2054).
- Values were loaded from the User scope into the build process only. They were never echoed or written to a file.

## Pre-build checks (UNIT)
| Check | Result | Evidence |
|---|---|---|
| `flutter analyze` | **PASS**: no issues | `logs/flutter_analyze.txt` |
| Flutter tests | **PASS**: 302/302 | `logs/flutter_test.txt` |
| Kotlin tests (`--rerun-tasks`, all 106 tasks executed) | **PASS**: 434/434, 43 suites, 0 skipped, 0 failures | `logs/kotlin_test.txt` |

## Release build
`flutter build apk --release` → **exit 0** (Gradle `assembleRelease` 44.7 s; end 08:08:12). Log: `logs/build_release.txt`.

| Item | Value (`logs/apk_verification.txt`) |
|---|---|
| Path | `build/app/outputs/flutter-apk/app-release.apk` (86,796,029 bytes) |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| Version | `1.0.14` (versionCode **16**), targetSdk 36, minSdk 28 |
| Debuggable | no |
| `apksigner verify` | **Verifies**: v2 scheme, 1 signer |
| Signer certificate | CN=SIVA, OU=SHYBLACK, O=SHYBLACK, L=CHENNAI, ST=TAMILNADU |
| Certificate SHA-256 | `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| **APK SHA-256** | `274ecf5330946afd95f3215dcaa09cf0f4abb8d7d3b9339cbb48b8cce430645e` |

The APK is byte-identical to the 07:46 build from the same commit, so the build is reproducible.

Note: this is a release build signed with a **QA key**. Later updates to this phone must use the same key, or `install -r` fails.

**Build: PASS**
