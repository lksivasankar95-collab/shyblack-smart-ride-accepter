# Regression Test Report (UNIT)

Run on 2026-12-13, Windows, local working tree (it includes another session's uncommitted subscription changes).

## Totals

| Suite | Command | Result |
|---|---|---|
| Kotlin JVM | `android\gradlew.bat :app:testDebugUnitTest` | **499 tests, 0 failures, 0 errors, 0 skipped** (50 classes). BUILD SUCCESSFUL in 3m 38s |
| Flutter analyze | `flutter analyze` | **No issues found** |
| Flutter tests | `flutter test` | **345 passed, 0 failed** ("All tests passed!") |
| Targeted Dart | `flutter test test/acceptance_method_classification_test.dart test/duplicate_tap_incident_test.dart test/offer_outcome_test.dart` | 29 passed |
| Release build (SUPERSEDED, see FINAL_VALIDATION_REPORT) | `flutter build apk --release` (signing env only; **entitlement key missing, so this APK fails closed and was never installed**) | Built `app-release.apk`, 91,604,263 bytes, SHA-256 `0850b8287365a08bd8bcb85dab807463b3b456d875530287b34b55cbd1b6e24f`. apksigner v2 cert SHA-256 `9a964a13…bf515239`, the same as the installed app |

Kotlin per-class: `AutoAcceptRootCauseTest` 13/13, `DuplicateTapIncidentTest` 17/17 (existing D1 tests unchanged and passing).
Integration tests: the repo has no `integration_test/` directory, so none were run.

## Requested scenarios → tests

| # | Scenario | Test | Expected |
|---|---|---|---|
| 1 | New eligible offer after a previous offer | `t01_newOfferAfterPreviousOfferIsGranted` | granted |
| 2 | Repeated frames of the same offer | `t02_repeatedFramesOfOneOfferGetOneGrant` (30 frames) | 1 grant |
| 3 | Same offer from multiple sources (node + OCR) | `t03_sameOfferFromTwoSourcesIsOneClaim` | 2nd refused |
| 4 | Previous action failed, lock cleanup | `t04_preTapFailureReleasesTheLock` (9 pre-tap reasons; before/after contrast) | before: refused; after: granted |
| 5 | Previous action succeeded, duplicate suppressed | `t05_deliveredTapKeepsSuppressingDuplicates` | refused, `heldStatus=DISPATCHED`; CONFIRMED/STILL_OFFERING/UNVERIFIED do not release |
| 6 | New offer after the previous offer's timeout | `t06_newOfferAfterHoldTimeoutIsGranted` | refused inside the hold (refusals extend it), granted after |
| 7 | Two different offers, identical fares | `t07_identicalFaresDifferentOffers` | after a delivered tap: refused (documented); after a no-tap attempt: granted |
| 8 | Same fare, different pickup | `t08_sameFareDifferentPickupIsOneActionKey` | one action key (fail closed); other platform independent |
| 9 | Dispatch rejected by the platform | `t09_platformRejection` | API reject → `DISPATCH_FAILED`, held; verify FAILED → released |
| 10 | Action timeout and safe retry | `t10_timeoutAndRebootSafeRetry` | UNVERIFIED keeps the hold; pre-reboot claim discarded; ms skew still held |
| 11 | Manual acceptance history classification | `acceptance_method_classification_test.dart` group 11 (4 tests, includes the exact ₹108 row) | "Manual — you reported accepting (no tap sent)" |
| 12 | Automatic acceptance success classification | group 12 (5 tests) | verified → automatic; delivered → "not confirmed"; approved alone → no tap; FAILED → "did not accept" |
| – | Release isolation, unknown reasons, refusal state | `releaseNeverTouchesAnotherAttemptsClaim`, `unknownOrEmptyReasonsKeepTheClaim`, `refusalIsRecordedAsBlockedNotFailed` | pass |

No test was skipped, deleted or weakened.

## Limits

These are UNIT tests of the guard and policies. The service wiring (`ShyBlackAccessibilityService`)
is Android-bound and has no JVM test. It was verified by compiling (debug + release) and by code
reading only. It is **not** verified on the device (see DEVICE_VALIDATION_REPORT).
