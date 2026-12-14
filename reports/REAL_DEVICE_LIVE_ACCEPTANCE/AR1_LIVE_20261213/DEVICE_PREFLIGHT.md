# Device Preflight (Phase 1), 2026-12-13 23:00–23:10 IST

## Repository
| Item | Value |
|---|---|
| Branch | `platform-aware-fixes-1.0.14` (in sync with origin after the earlier push) |
| HEAD | `9dd3844 fix(ride-acceptance): release unconsumed action claims safely` (AR1 fix present) |
| Working tree | clean except untracked `reports/AUTO_ACCEPT_ROOT_CAUSE/logs/` (kept, not modified) |

## Device (REAL DEVICE)
| Item | Value |
|---|---|
| ADB | `ZN5224DQ2V device product:mumba_gp model:moto_g57_power transport_id:25` |
| Model / Android | moto g57 power, Android 17 (SDK 37), `motorola/mumba_gp/mumba:17/A171WAAH.31-9-17/933d2-e0dc5d:user/release-keys` |
| Installed before | 1.0.14 (16), firstInstallTime 08:56:00, lastUpdateTime 22:58:07, SHA-256 `2079fce4…1a04c` |
| Installed signer | `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| Accessibility | enabled (`accessibility_enabled=1`; ShyBlack service in `enabled_accessibility_services`) |

## Build and tests (UNIT)
| Check | Result |
|---|---|
| Build env | 5 User-scope variables loaded (4 signing + `SHYBLACK_ENTITLEMENT_PUBLIC_KEY`); values not printed |
| Release APK | `build/app/outputs/flutter-apk/app-release.apk`, 91,604,263 bytes, built 23:06:32 |
| APK SHA-256 | `2079fce4485517cbaf87e083493c9a8ade7ef1d7a5f6c009cd356f0a01f1a04c`: byte-identical to the installed APK (reproducible build of the same source) |
| Signer | `9a964a13…bf515239`, matches the installed app (existing QA key) |
| Entitlement public key in dex | present; DER SHA-256 `cbaf8f47…761754` = the deployed backend signing key |
| `flutter analyze` | No issues found |
| `flutter test` | 345 passed, 0 failed |
| Kotlin `:app:testDebugUnitTest --rerun` | 499 tests, 0 failures, 0 errors, 0 skipped (real run 17:37:40–17:37:49 UTC) |
