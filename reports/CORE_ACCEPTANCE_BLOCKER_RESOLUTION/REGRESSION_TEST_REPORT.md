# Regression Test Report

Prepared: 2026-12-08
Scope: full regression for the core acceptance blocker resolution. No live
auto-accept session, no real taps, Production Auto Accept OFF.

## Commands and results

| Check | Command | Result |
| --- | --- | --- |
| Dart analysis | `flutter analyze` | **No issues found** |
| Dart tests | `flutter test` | **122 passed, 0 failed** |
| Kotlin unit tests | `.\gradlew --no-daemon :app:testDebugUnitTest` | **163 tests / 18 classes, 0 failures, 0 errors, 0 skipped** |
| Debug build | `flutter build apk --debug` | **Success** (`build/app/outputs/flutter-apk/app-debug.apk`) |
| Release build | `flutter build apk --release` | **Success** (`build/app/outputs/flutter-apk/app-release.apk`, 86,483,257 bytes) |

Release APK SHA-256:

```
92BB376FFF86447BBE15B1DEEA69A76820BE06EB15A4B069E6E5A1F4F57501F5
```

Signer (apksigner V2 certificate SHA-256), unchanged identity:

```
cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6
```

## New / updated tests

Kotlin:

- `PickupDistancePolicyTest` — 15 tests (status matrix, per-km exclusion, drop
  exclusion, Tamil unit, extracted-vs-text precedence)
- `ActionLabelPolicyTest` — 5 tests (Latin/Tamil labels, whole-token, rejections)
- `RidePlatformKeywordEncodingTest` — 4 tests (exact code points, no U+FFFD /
  mojibake)
- `OcrOfferPolicyTest` — 9 tests (still green after delegating label parsing)
- `UberOrderDetectionEngineTest` — 15 tests (fare/category/action regression)

Dart:

- `test/pickup_distance_test.dart` — new `PickupDistance status` group (9 cases)
  plus the existing parser/gate tests

## Detection regression coverage

Fixtures exercise:

- Uber fare selection, per-km and premium exclusion, rupee-glyph recovery,
  ambiguity rejection
- Rapido/Ola fare and offer-signal detection
- pickup parsing (English and Tamil units) and status classification
- action-label recognition (Latin + Tamil) and ambiguity/disabled rejection
- offer identity/dedupe and keyword encoding

## Notes

- The release APK was **built but not installed**. Installing would alter the
  device's current safety state; deployment should be an operator-controlled
  step followed by a post-install check that Production Auto Accept is OFF.
- No on-device live taps or production actions were performed in this task.
