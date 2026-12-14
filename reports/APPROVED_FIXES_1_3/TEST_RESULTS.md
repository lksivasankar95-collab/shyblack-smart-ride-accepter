# Test Results — Approved Fixes 1–3 (2026-12-14)

All results are **UNIT** (JVM / Dart VM, sqflite ffi). No emulator, no device run of the new code.

| Suite | Command | Result | Baseline | Δ |
|---|---|---|---|---|
| Kotlin | `cd android && gradlew.bat :app:testDebugUnitTest` | **553 / 553 pass, 0 failed, 0 skipped, 56 classes** | 528/528, 53 classes | +25 |
| Flutter analyze | `flutter analyze` | **No issues found** | clean | — |
| Flutter | `flutter test` | **366 / 366 pass** | 354/354 | +12 |
| Debug build | `flutter build apk --debug` | **Built** `app-debug.apk` (242,889,613 B) in 216 s | — | — |
| Release build | `flutter build apk --release` (QA keystore from user env) | **Built** `app-release.apk` 87.5 MB in 348 s | — | — |
| Release signature | `apksigner verify --print-certs` | cert SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (= QA cert); versionCode 16, versionName 1.0.14 | — | — |
| Release APK SHA-256 | `Get-FileHash` | `9FB78351872B10FC5DA8BB6A27CFA13937CC84F289DF0696152E374F0360F77D` | — | — |

## Count changes explained

**Kotlin +25.** The count is 528 − 1 + 26:

| Change | Tests |
|---|---|
| Rewritten | `visibleWindowEndsLatePhase`, intentional (see RESULT_CHECKING_FIX_REPORT.md); it is not deleted or hidden: its old assertion is quoted in the new test's KDoc |
| Added, RapidoVerificationTest | 5 |
| Added, VerificationSessionsTest | 6 |
| Added, EventJournalTest | 9 |
| Added, DiagnosticRateLimiterTest | 6 |

**Flutter +12:** `history_detail_preservation_test.dart` (11) and `diagnostics_export_test.dart` (1).

## Failure seen and resolved during the work

* After the Fix 2 policy change: 527/528, with `RapidoVerificationTest.visibleWindowEndsLatePhase`
  failing (`expected null, but was 2000`). Cause: the test encoded the old rule that Fix 2
  deliberately changes (R3, live ₹76). Resolved by an explicit, documented rewrite of that one
  assertion. No production change was made to satisfy it.
* Dart compile error, a stray `}` in `offer_outcome.dart`, was fixed before any test run counted.
* One wrong expected median in a new test (`p50=300` → `524`, sorted 6-sample median index 3) was
  corrected before the recorded run.

## Requested categories

| Category | Where |
|---|---|
| Database migration | No migration needed (v7 unchanged). Existing on-disk v7 database stays readable (`history_detail_preservation_test`) and the existing `schema v6 adds nullable evidence columns` test passes |
| History regression | `history_detail_preservation_test` (11), `outcome_persistence_test`, `acceptance_lifecycle_test`, `duplicate_tap_incident_test`, `acceptance_method_classification_test` |
| Concurrency | `VerificationSessionsTest` (overlapping offers, late older tap), `EventJournalTest.fullQueueDropsAreCountedAndNeverBlockTheCaller` |
| Result timeout | `RapidoVerificationTest` (20 s bound, `verify_timeout`, bounded chain) |
| Logging rotation | `EventJournalTest` (limits, rotation, critical survival, failure-safe) |

## Not done

* Nothing was installed. The real-device validation of the new code is pending owner approval.
* There are no instrumented or integration tests in the repo.
