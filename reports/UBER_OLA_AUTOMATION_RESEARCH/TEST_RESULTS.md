# Test Results — 2026-12-13

## Automated (UNIT)

| Suite | Command | Result |
|---|---|---|
| Kotlin JVM | `cd android && gradlew.bat :app:testDebugUnitTest` | **514 tests, 0 failures, 0 errors, 0 skipped** (52 classes, run 18:22:21Z) |
| Flutter | `flutter test` | **346 passed, 0 failed** |
| Static analysis | `flutter analyze` | **No issues found** |

Baseline before this task: Kotlin 505 (after NT1), Flutter 345. No test was removed, skipped or weakened.

### New tests

`UberInteractionCapabilityPolicyTest` (9, UNIT, mock outcome sequences):

| Test | Task Phase 7 item |
|---|---|
| `freshInstallMayTap` | genuine offer, first interaction |
| `threeTapsLeftOnScreenStopUberTaps` | ACTION_CLICK/gesture refusal; no indefinite retry |
| `realDeviceSequenceEndsBlocked` | replays the REAL DEVICE outcome sequence (5 STILL_OFFERING, 4 UNVERIFIED) |
| `unverifiedAndFailedAreNotEvidence` | unconfirmed interaction / interaction timeout |
| `aConfirmedAcceptanceResetsTheStreak` | acceptance confirmation |
| `uberUpdateGivesAFreshTrial` | app-version-specific behaviour |
| `rapidoAndOlaAreNeverAffected` | platform separation |
| `withheldTapIsRecordedAsBlockedNotFailed` | outcome recording |
| `driverIsToldNoTapIsSent` | dispatched tap never presented as acceptance |

Also new:

- `AutoAcceptStatusTextTest` (6, NT1): the REAL DEVICE 23:15 Rapido case reproduced; a tap line is never "accepted".
- `test/uber_platform_ignored_taps_reason_test.dart` (1): History text.

Phase 7 items already covered by existing suites (unchanged, all passing):

- Repeated accessibility frames and duplicate offers: D1/AR1 `AutoAcceptRootCauseTest`, `OfferDedupePolicy`.
- Delayed fare and pickup rendering: `PickupDistancePolicy` and `UberOfferVisibilityTest`.
- OCR fallback and text-blind Uber windows: `UberOfferVisibilityTest`, OCR policy tests.
- Target changes before dispatch: `DispatchAuthorizationPolicy` tests.

**No Ola-specific mock-screen tests were written.** No real Ola card exists to model them on, and tests built on an invented layout would certify guesses.

## Real device

| Step | Status |
|---|---|
| Uber detect-only on the new build | **NOT RUN**: the APK is not installed (install pending the owner's go-ahead) |
| Uber real tap | **NOT RUN, and not requested**: Uber is BLOCKED (UBER_ROOT_CAUSE.md) |
| Ola detect-only | **NOT RUN**: no Ola offer available |
| Ola real tap | **NOT RUN**: no explicit approval; no offer |

Device evidence cited in the other reports is from earlier sessions (12-08 … 12-13), already in `reports/` and `evidence/`.
