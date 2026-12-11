# Release Build Report — Auto-Accept Mission

Label: **REAL BUILD** (host build plus on-device install verification). Date: 2026-12-11.

| Item | Value | Evidence |
|---|---|---|
| Package | `com.shyblack.shyblack_smart_ride_accepter` | `logs/apk_info.txt` (aapt2 badging) |
| Version | **1.0.2 (versionCode 4)**, bumped from 1.0.1+3 so the build cannot be confused with the earlier APK | `pubspec.yaml`, `logs/apk_info.txt` |
| Build command | `flutter build apk --release` with env-based signing (`SHYBLACK_KEYSTORE_*`; secrets kept out of logs and reports) | `logs/release_build.txt` |
| Build finished | 2026-12-11 06:44:01 +0530 (APK mtime); Gradle assembleRelease took 326.1 s | `logs/apk_info.txt`, `logs/release_build.txt` |
| Size | 86,549,977 bytes | `logs/apk_info.txt` |
| SHA-256 | `67558ab9c70aa55b5b3f567466fe0ff40a6874bfb90c7227704742c7e2283204` | `logs/apk_info.txt` |
| Signature | apksigner **Verifies**, V2 signer `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN` | `logs/apk_info.txt` |
| Cert SHA-256 | `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` (same QA cert as 1.0.1, so an in-place update works) | `logs/apk_info.txt` |
| Packaged a11y config | `canPerformGestures=true`, `canTakeScreenshot=true`, `notificationTimeout=0` (read from the shrunk resource `res/-N.xml`) | `logs/apk_info.txt` |
| Compliance gate compiled in | The dex contains the string "Automatic acceptance is available; it runs only when enabled in Settings." (the `ComplianceGate.STATUS_LABEL` that exists only when the gate is true) | `logs/apk_info.txt` |
| Stale APK guard | The old `app-release.apk` was deleted before the build. The installed APK on the device hashes to the same SHA-256 | `logs/install.txt` |

Note: QA keystore, not a Play upload key. Not for store distribution.

## Subsequent builds (same signing, same verification; logs `apk_info_r2/r3.txt`, `release_build_r2/r3.txt`)
| Version | Built | SHA-256 | Reason |
|---|---|---|---|
| 1.0.3 (5) | 07:02:32 | `c5a913f585874899ce4a0ee74a6374822e3aa9a70a801c1610361c3e4220a9d9` | Zero-km pickup fix (F2); release decision log (F3). The first attempt was killed by host memory pressure and rebuilt in the foreground |
| **1.0.4 (6)** (installed, final) | 07:18:07 | `ecbe8cd0d2a07be2d6d1829848f5bc764131a089ed785d2f64f3775bf9099723` | M6 safety fix (F4) |
All three: apksigner Verifies, cert `cbec7421…63a6`, `canPerformGestures=true`, `canTakeScreenshot=true`, `notificationTimeout=0`, gate string present in dex.
