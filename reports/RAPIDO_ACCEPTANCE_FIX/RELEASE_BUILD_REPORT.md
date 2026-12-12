# Release Build Report

| Item | Result |
|---|---|
| `flutter build apk --release` | **BLOCKED**: Gradle stops with *"Release signing is not configured. Set SHYBLACK_KEYSTORE_PATH, SHYBLACK_KEY_ALIAS, SHYBLACK_KEYSTORE_PASSWORD, and SHYBLACK_KEY_PASSWORD in the authorized build environment."* (`logs/build_release.txt`, exit 1) |
| Release APK from this code | **None produced.** |
| Stale file warning | `build/app/outputs/flutter-apk/app-release.apk` (86.6 MB) is dated **2026-12-11 23:11**. It predates this code and is **not** this release. Do not distribute or install it as one |
| Signing status | No release keystore in this environment. Claude did not create a keystore: a self-generated key is not an authorized release identity, and it would block future upgrades signed with the real key |
| Debug APK (built, installed on the test phone) | `build/app/outputs/flutter-apk/app-debug.apk`, SHA-256 `2d722c4af811724437d4f7aa7ec3b84b7bf12117b7b521e7c3127c4ec6c4b206`, package `com.shyblack.shyblack_smart_ride_accepter`, version `1.0.14` (16), **debug-signed, debuggable. NOT a production release** |
| Gates before the build | flutter analyze clean; Flutter 296/296; Kotlin 431/431 |

## To produce the release (owner action)
1. On the authorized build machine, set the four `SHYBLACK_*` variables to the real release keystore.
2. Run `flutter build apk --release`, then record: `sha256sum build/app/outputs/flutter-apk/app-release.apk`; `apksigner verify --print-certs` (expect the release certificate, not "Android Debug"); `aapt dump badging` (package/version).
3. A release-signed APK cannot be installed over the current debug install (signature mismatch). Installing it means uninstalling first, which **erases offer history**. Export history and diagnostics first, or validate the release on the second device.
