# Dual-Platform Live Validation — Preflight Report

- Date: 2026-12-08 (IST)
- Device: moto g57 power, Android 17 / API 37, serial `ZN5224DQ2V`, USB/ADB
- App: `com.shyblack.shyblack_smart_ride_accepter` 1.0.0 (versionCode 1, minSdk 28, targetSdk 36)
- Installed APK SHA-256: `2FA760B9CED87FBBE6A4CA3BE9B8593E66F8C1FBBDBCC042C1196DD3C7290782`
- Signer: `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN`
  - Certificate SHA-256: `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
- Evidence directory: `evidence/dual_platform_20261208_081958/`

## Build provenance
- Rebuilt from `main` after applying the Rapido package-mapping patch.
- `flutter test test/platform_adapters_test.dart` → all passed.
- `:app:testDebugUnitTest` (FareExtractorTest, WindowInspectionPolicyTest) → `BUILD SUCCESSFUL`.
- `flutter build apk --release` → success (82.5 MB).
- Installed in place with `adb install -r`; `firstInstallTime` preserved (2026-12-04 21:05:53), `lastUpdateTime` 2026-12-08 08:12:29.
- Installed APK hash equals the freshly built APK hash (verified by pulling `base.apk`).

## Permissions / services
- Accessibility service: **CONNECTED / bound**, capabilities 161, events
  `TYPE_VIEW_CLICKED, TYPE_WINDOW_STATE_CHANGED, TYPE_WINDOW_CONTENT_CHANGED, TYPE_VIEW_SCROLLED, TYPE_WINDOWS_CHANGED`.
- Monitoring foreground service: **ALIVE**, `Monitoring intent = RUNNING`.
- Floating overlay permission (`SYSTEM_ALERT_WINDOW`): not granted (panel therefore not shown).
- Notifications: enabled.

## App settings at start
- Minimum fare: Rs 30
- Maximum pickup distance: 3 km
- Enabled platforms: Rapido, Uber, Ola
- Notifications: ON
- Floating control panel: ON
- **Production auto accept: OFF** (persisted; verified across a relaunch)
- UPI protection: Inactive

## Driver apps
- `com.ubercab.driver` 4.608.10001 — **online** ("You're online" / "Finding trips")
- `com.rapido.rider` 5.102.1 — **ON DUTY** (combined rider/captain app; captain mode)
- `com.olacabs.oladriver` 9.9.2.7.2 — installed, not part of this run
- `com.rapido.captain` — **not installed** on this device

## Blocker resolved before the run
The previously installed build mapped Rapido only to `com.rapido.captain`, but the installed captain app is
`com.rapido.rider`. That made Rapido detection structurally impossible. The patch added
`com.rapido.rider` to `RidePlatform.RAPIDO`, to the manifest `<queries>`, and to the Dart
`knownPackages`; the corresponding negative tests were updated.

## Result
Preflight: **PASS**. Both driver apps were online and both platform windows were inspectable by the
accessibility service before the 30-minute window began (verified in logcat:
`pkg=com.ubercab.driver platform=uber` and `pkg=com.rapido.rider platform=rapido`).
