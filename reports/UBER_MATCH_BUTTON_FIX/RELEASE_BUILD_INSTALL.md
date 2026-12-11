# Release Build & Install — 1.0.5+7

| Item | Value |
|---|---|
| Version | 1.0.5 (versionCode 7), from `pubspec.yaml` |
| Built | 2026-12-11 07:45:51 +0530, `flutter build apk --release`, env signing (credentials not printed) |
| APK SHA-256 | `4d779d79f8ad9cc2e8a611b70c176f10b903ad43fdaf1387a91bad4740338423` |
| Size | 86,549,981 bytes (82.5 MB) |
| Signature | apksigner Verifies. V2 cert `CN=ShyBlack E2E`, SHA-256 `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` (same key as 1.0.4) |
| a11y config | `canPerformGestures=true`, `canTakeScreenshot=true`, `notificationTimeout=0` |
| Pre-build tests | analyze clean; flutter test 134/134; Kotlin 284/284 |
| Install | `adb install -r` → Success at 07:46:28 (in place, history preserved; no uninstall) |
| Device hash | `4d779d79…8338423`, identical to the built APK |
| Post-install | a11y bound (capabilities=161). Accessibility and foreground services running. Restore broadcast MY_PACKAGE_REPLACED OK |
| Auto-accept after update | OFF (M6 safety, screenshot `01_toggle_off_after_update.png`). Re-enabled through the Settings dialog at 07:47:19. Diagnostics: Production ON / Real actions ALLOWED (`02_diagnostics_native_on.png`) |

Logs: `logs/release_build.txt`, `logs/apk_info.txt`, `logs/install.txt`, `logs/enable_time.txt`.
