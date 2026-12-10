# Phase 10 — Source and Build Verification

Date: 2026-12-09
Device: `ZN5224DQ2V` — moto g57 power (`mumba_gp`), Android 17 / SDK 37

## Repository state

- Branch: `main`
- HEAD: `b588f3af137fd213185645e3e395506f1867683b`
- Commit: `b588f3a` — “Resolve core acceptance blockers and lock detection contracts”
- Commit time: `2026-12-08 09:54:52 +0530`
- `b588f3a` is an ancestor of the current HEAD.

### Working-tree changes built into this APK (uncommitted)

| File | Change |
|---|---|
| `android/app/src/main/kotlin/.../accessibility/PickupDistancePolicy.kt` | Structured pickup diagnostics, line-aware label parsing, “away” cue, Uber unlabeled-pair fallback, `NOT_REQUIRED` status, per-km and drop/trip exclusion |
| `android/app/src/main/kotlin/.../accessibility/ShyBlackAccessibilityService.kt` | Uber pair-inference opt-in, `pickupRawText` / `pickupParseError` / `pickupDiagnostic` logging, `offerId` in detection and acceptance logs |
| `android/app/src/test/java/.../accessibility/PickupDistancePolicyTest.kt` | 11 new pickup tests; 24 total in the class |

`git diff --stat`: 3 files changed, 377 insertions(+), 34 deletions(-).

## Build

- Command: `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain`
- Working directory: `android/`
- Signing: existing local E2E release credentials loaded into the build process from the local evidence credentials file; no secret values written to this report.
- Result: `BUILD SUCCESSFUL in 5m 15s` (`244 actionable tasks: 64 executed, 180 up-to-date`).
- Flutter release build, Kotlin release compile, R8 minification, resource shrinking, lintVital, and release packaging all completed.

## APK artifact

- Primary path: `build/app/outputs/flutter-apk/app-release.apk`
- Mirrored path: `build/app/outputs/apk/release/app-release.apk`
- Size: `87,049,753` bytes
- Modified: `2026-12-09 22:40:30`
- SHA-256: `CBC2441CFB74475DACC41B8ED797DB0DF0FB2F8B2D88EF5518BC9940FAA9DB58`

## Signing verification

`apksigner verify --print-certs`:

- V2 signer DN: `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN`
- Certificate SHA-256: `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
- Certificate SHA-1: `5974419ecf0f0989353f142d3687a80d3697253b`

The previously installed base APK has the same certificate SHA-256, so the new APK was installed over the existing package with `adb install -r` and data preserved.

## Install verification

- Install command: `adb -s ZN5224DQ2V install -r build/app/outputs/flutter-apk/app-release.apk`
- Result: `Success`
- Package: `com.shyblack.shyblack_smart_ride_accepter`
- `versionName=1.0.0`, `versionCode=1`
- `lastUpdateTime=2026-12-09 22:41:49`
- `flags=0x0` (not debuggable)
- `apkSigningVersion=2`
- Signature set unchanged: `signatures=[95e20b44]`

## DEX verification

The release `classes.dex` was inspected directly. The following Phase 10 strings are present:

- `pickupRawText`
- `pickupParseError`
- `pickupDiagnostic`
- `pair_order`
- `accept-dispatch`
- `accept-verify`

This confirms the diagnostics and acceptance-correlation code survived R8 minification and packaging.

## Unit tests

Command: `.\gradlew.bat :app:testDebugUnitTest --no-daemon --console=plain`

Result: **172 tests, 0 failures, 0 errors, 0 skipped**.

`PickupDistancePolicyTest`: **24 tests, 0 failures**.

## Pre-install device safety state

- Accessibility: `accessibility_enabled=0`, `enabled_accessibility_services=null`
- ShyBlack services: none running
- `stay_on_while_plugged_in=0`
- Dashboard at launch: **STOPPED**
- Production auto accept: **ON** (persisted but inert)
- Accessibility card: **off**
- Minimum fare: **₹30**
- Platforms visible: Rapido, Uber, Ola

## Conclusion

A fresh release APK containing the Phase 10 pickup diagnostics and Uber unlabeled-pair fallback is built, signed with the existing release key, and installed over the previous package with data preserved. Runtime verification of the new `pickupStatus` / `pickupSource` / `pickupRawText` / `pickupParseError` / `offerId` fields requires a live Uber offer and is still pending.
