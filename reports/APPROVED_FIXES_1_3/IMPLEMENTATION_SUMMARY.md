# Implementation Summary — Approved Fixes 1–3 (2026-12-14)

Branch `platform-aware-fixes-1.0.14`, base `0d05526` plus diagnostics L1–L3 (pre-existing,
uncommitted). Rollback: `baseline/pre_fix_working_tree.diff` holds the tree before this phase.
`git diff` against it and remove the new files listed below. Recovery audit after the dropped
connection: `RECOVERY_STATUS.md`.

## Files changed by this phase

| Fix | Modified | New |
|---|---|---|
| 1 | `lib/data/repositories/sqlite_ride_offer_repository.dart`, `lib/domain/repositories/ride_offer_repository.dart`, `lib/features/ride_history/offers_controller.dart`, `lib/domain/entities/offer_outcome.dart`, `lib/features/ride_history/ride_history_page.dart` | `test/history_detail_preservation_test.dart` |
| 2 | `android/.../accessibility/ShyBlackAccessibilityService.kt`, `android/.../accessibility/VerificationRetryPolicy.kt`, `android/.../accessibility/RapidoVerificationTest.kt` (test) | `android/.../accessibility/VerificationSessions.kt`, `android/.../accessibility/VerificationSessionsTest.kt` |
| 3 | `ShyBlackAccessibilityService.kt`, `android/.../service/MonitoringRestartReceiver.kt`, `android/.../MainActivity.kt`, `lib/features/diagnostics/diagnostics_export.dart`, `test/diagnostics_export_test.dart` | `android/.../database/EventJournal.kt`, `android/.../accessibility/DiagnosticRateLimiter.kt`, `EventJournalTest.kt`, `DiagnosticRateLimiterTest.kt` |

Also modified, from before this phase (L1–L3): `AcceptanceConfirmationPolicy.kt` and
`AcceptanceConfirmationPolicyTest.kt`.

## Per fix

| | Root cause | Solution | Tests added | Status |
|---|---|---|---|---|
| 1 History | Refused native events dropped their detail when the row arrived after the state changed | Same-transaction merge of missing detail; explicit "Not recorded" | 11 Dart | Complete (UNIT) |
| 2 Result checking | Verification reads ran on the main thread (93–456 ms each, ≤ 10 per tap); late phase only without a window; no ownership between overlapping taps | Off-main reader for non-OCR node attempts, ownership sessions, 20 s visible-window late phase, `verify_timeout`/`verify_superseded`, crash guard | 10 Kotlin + 1 Dart (+1 rewritten) | Complete (UNIT); partly main-bound (OCR attempts, Uber) |
| 3 Logging | 77% of lines from 3 per-event diagnostics; no durable evidence | Outlier lines + 5 s summaries, change-only target logs, bounded two-tier journal, export | 15 Kotlin + 1 Dart | Complete (UNIT) |

## Results

| Check | Result |
|---|---|
| Kotlin | 553/553 |
| Flutter | 366/366 |
| `flutter analyze` | clean |
| Debug APK | built |
| Release APK | built; QA cert verified; 1.0.14 (16) |
| Install | **not installed** (not approved) |

See TEST_RESULTS.md, the three fix reports, BEFORE_AFTER_COMPARISON.md,
SAFETY_REGRESSION_REPORT.md and FINAL_VERDICT.md.
