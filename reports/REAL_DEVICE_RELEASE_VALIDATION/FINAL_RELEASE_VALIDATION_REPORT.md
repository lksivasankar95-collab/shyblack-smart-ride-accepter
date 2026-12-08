# Final Release Validation Report

Date: 2026-12-08 (Asia/Kolkata)
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
Feature: configurable pickup distance (Pickup KM)
Device: moto g57 power, Android 17 / API 37, USB ADB

## Final disposition

The feature is committed and pushed, the release APK is built and release-signed, and the APK was installed over the existing app without clearing data. Pickup setting changes and persistence across restart were verified on the real device.

Real-device pickup filtering against an actual offer and live-platform background detection could **not** be completed. This report does not claim production readiness.

## Results summary

| Area | Status | Notes |
|---|---|---|
| Feature commit and push | PASS | `5820a801eb99f8b48447fa75a51ea3cdcd16c32b` on `origin/main` |
| Secret hygiene | PASS | No credentials, keystore, or key.properties committed |
| `flutter analyze` | PASS | No issues found |
| Dart tests | PASS | 111 tests |
| Kotlin unit tests | PASS | 135 tests, 0 failures/errors/skipped |
| 2 km and 5 km boundary harness | PASS | 1.99/2.00/2.01 and 4.99/5.00/5.01 |
| Signed release build | PASS | `app-release.apk`, SHA-256 `8FE7CC321377AB0C0B85B1B89D2D735760B67C151F9D5191FF143B85E676F8A7` |
| APK package metadata | PASS | `com.shyblack.shyblack_smart_ride_accepter`, 1.0.0 (1), minSdk 28, targetSdk 36 |
| APK signature | PASS | v2 verified, RSA 2048, `CN=ShyBlack E2E, OU=QA` |
| Signature compatibility with installed app | PASS | Installed and new APK certificate SHA-256 both `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` |
| USB install over existing app | PASS | `adb install -r` Success; firstInstallTime preserved |
| App launch | PASS | Dashboard rendered, navigation reachable |
| Pickup default 2 km on device | PASS | Settings and pickup page showed 2 km |
| Change to 5 km on device | PASS | Save confirmation shown; active range 5 km |
| Persistence across app restart | PASS | 5 km still active after force-stop/relaunch |
| Restore default 2 km | PASS | Final device state returned to 2 km |
| Real-device boundary filtering (4.99/5.00/5.01) | BLOCKED | No authorized live offer; Detection Lab synthetic samples rejected earlier on currency-symbol OCR |
| Background detection uses latest saved value | BLOCKED on device, static PASS | Service reloads settings per detection; accessibility off and no live offer |
| Live platform detection | NOT TESTED | Driver apps offline; no real requests; no acceptance taps |
| Regression (accessibility/OCR/adapters) | PASS on host, PARTIAL on device | Automated suites pass; release app/UI works; native live path untested; Detection Lab ₹ OCR issue observed |

## Acceptance criteria

| Criterion | Status |
|---|---|
| 1. Pickup distance configurable from app UI | PASS for UI/persistence; live filtering BLOCKED |
| 2. Configurable pickup range supports intended values | PASS (automated/static) |
| 3. Saved configuration is used by detection logic | PASS (automated/static); real-device live BLOCKED |
| 4. Offer beyond configured distance is rejected | PASS (automated); real-device BLOCKED |
| 5. Offer within configured distance is accepted | PASS (automated); real-device BLOCKED |
| 6. Missing/unreadable distance does not reject by itself | PASS (automated tests) |
| 7. Release APK is directly testable | PASS |
| 8. App installed on USB device | PASS |
| 9. Background/live platform detection tested | NOT TESTED |
| 10. Evidence reports complete | PASS |

## Important observations

1. **Pre-existing production auto-accept state was ON.**
   The installed app's persisted data initially showed `Production auto accept: ON` with `Real platform actions: BLOCKED`. The auto-accept decision switch was turned OFF through the app UI. Final state was `Production auto accept: OFF`, `Real platform actions: BLOCKED`, `Auto Accept outcome: PRODUCTION_OFF`. No real platform action was performed.

2. **Detection Lab currency OCR issue on this device.**
   The bundled Rapido/Uber/Ola synthetic samples were processed, and ML Kit recognized the pickup line (`Pickup 2.1 km away`) but did not recognize the `₹` amount as a currency-denominated fare. The engine rejected with `0% confidence - No currency-denominated fare found` before the pickup gate. This is fail-closed behavior and not evidence of a pickup-policy failure, but it prevents using those samples for on-device pickup boundary validation. It should be investigated separately.

3. **No live platform test was attempted.**
   The Uber Driver app was observed offline. It was not put online, no real ride request was received, and no acceptance taps were sent. This avoids altering the driver account or accepting a genuine ride without authorization.

## Exact artifacts and evidence

- Commit: `5820a801eb99f8b48447fa75a51ea3cdcd16c32b`
- Release APK: `E:\Shy Black\shyblack_smart_ride_accepter\build\app\outputs\flutter-apk\app-release.apk`
- APK SHA-256: `8FE7CC321377AB0C0B85B1B89D2D735760B67C151F9D5191FF143B85E676F8A7`
- Certificate SHA-256: `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
- Analyze log: `E:\Shy Black\push-analyze.log`
- Dart test log: `E:\Shy Black\push-flutter-test.log`
- Kotlin test log: `E:\Shy Black\postbuild-kotlin-test.log`
- Boundary harness log: `E:\Shy Black\pickup-final-boundaries-all.log`
- Build log: `E:\Shy Black\release-build-signed.log`
- Install log: `E:\Shy Black\device-install-release.log`

## Residual blockers

1. No authorized live offer was available, so real-device pickup rejection/acceptance at 4.99/5.00/5.01 km remains unverified.
2. Accessibility service was not enabled and monitoring was not started; native background pickup filtering was not exercised against a live offer.
3. The installed release is signed with the available local E2E/QA identity. Production identity ownership was not independently verified.

## Recommended next steps

1. Authorize a controlled live test with a driver account or sanctioned simulator.
2. Enable accessibility and monitoring, set pickup to 5 km, and verify real offers at 4.99, 5.00, and 5.01 km.
3. Confirm `pickupKm` and `maxPickupKm` in diagnostics/logcat for each offer.
4. Investigate the `₹` OCR behavior on this device separately.
5. Re-run the final validation with the production signing identity before any production release claim.
