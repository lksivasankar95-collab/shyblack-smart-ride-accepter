# Release Build Report

| Item | Result |
|---|---|
| `flutter build apk --release` | **BLOCKED**: *"Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, SHYBLACK_KEY_ALIAS, SHYBLACK_KEYSTORE_PASSWORD, and SHYBLACK_KEY_PASSWORD in the authorized build environment."* (`logs/build_release.txt`, exit 1). None of the four variables is set in this environment |
| Fresh release APK | **Not produced** |
| December 11 APK | `build/app/outputs/flutter-apk/app-release.apk`, 86,582,741 bytes, 2026-12-11 23:11:45. **Stale; not reused, not this release** |
| Credentials | None created, exposed or committed |
| Debug APK (validated on the device) | `app-debug.apk`, 234,663,292 bytes, 2026-12-12 20:34:15, SHA-256 `e0a472fcc96c2ce16ebf2ce2463511f337ca2a2f862d4b77be5fa6fd1d7fd9fc`, package `com.shyblack.shyblack_smart_ride_accepter`, versionName 1.0.14, versionCode 16, signer **CN=Android Debug** (`logs/debug_apk.txt`). **Debug-signed: NOT a production release** |

To release, the owner sets the four variables on the authorized build machine, runs `flutter build apk --release`, and records `sha256sum`, `apksigner verify --print-certs` (must not be Android Debug) and `aapt2 dump badging`. A release-signed APK cannot upgrade the debug install in place. Uninstalling erases History, so export it first or use the second device.
