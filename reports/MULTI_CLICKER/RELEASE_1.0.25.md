# Multi-clicker: release 1.0.25+27

Date: 2026-12-16. Owner request: "Settings > Multi-clicker" taps one dragged or typed
position repeatedly, unlimited until Stop monitoring. Start/stop uses the existing
Start/Stop monitoring button.

## Build (verified)
| Item | Value |
|---|---|
| Version | 1.0.25 / versionCode 27 |
| APK | `build/app/outputs/flutter-apk/app-release.apk`, 91,883,143 B |
| SHA-256 | `20429c7d0e642d7fcc5b7b8d9c7a9c9d1cb2e2d52e9704e3a0a344d9238c51f1` |
| Signer | apksigner exit 0, cert SHA-256 `9a964a13…515239` (same QA key) |
| Shizuku in dex | 0 matches |

## Tests (UNIT, run before the version bump; code unchanged by the bump)
- `flutter analyze`: no issues
- Flutter: 381/381 passed (6 new in `test/multi_clicker_test.dart`)
- Kotlin: 623/623 passed, 62 suites, 0 failed/skipped (8 new in `MultiClickerPolicyTest`)

## Install (REAL DEVICE, ZN5224DQ2V, Android 17)
- Pre-check: `mCallState=0`, screen dozing, no ShyBlack overlay. No taps sent.
- `adb install -r` 09:43:39 to 09:43:46: Success. versionName 1.0.25, versionCode 27,
  `firstInstallTime 2026-12-13 08:56:00` unchanged (data kept).
- Accessibility service bound; 0 FATAL EXCEPTION after install.
- `restart-broadcast MY_PACKAGE_REPLACED status=stopped`: monitoring stayed stopped, as before.
- Multi-clicker was never enabled, so no forced-off line was logged. Default is OFF.

## Not yet verified on the device
- Multi-clicker page, drag overlay, manual entry, and actual tapping on Rapido. These need the owner.
- Uber and Ola previously ignored every accessibility tap (17/17, 9/9). Expect the same here.
