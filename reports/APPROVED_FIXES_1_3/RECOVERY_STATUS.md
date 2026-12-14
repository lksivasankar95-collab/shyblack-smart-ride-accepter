# Recovery Status — Approved Fixes 1–3 (2026-12-14)

Audit after the interrupted session ("Connection lost mid-response"). Nothing was reset, discarded,
committed, pushed, built into an APK or installed during this audit.

## 1. Git state

* Branch `platform-aware-fixes-1.0.14`, HEAD `0d05526`. **Nothing staged** (`git diff --cached` empty).
* Rollback point: `reports/APPROVED_FIXES_1_3/baseline/pre_fix_working_tree.diff` (the working tree
  *before* Fixes 1–3 = HEAD + diagnostics L1–L3).
* No files deleted.

| File | Status | Belongs to |
|---|---|---|
| `android/.../accessibility/AcceptanceConfirmationPolicy.kt` | M | **pre-existing** L3 diagnostics (before this phase) |
| `android/.../accessibility/AcceptanceConfirmationPolicyTest.kt` (test) | M | **pre-existing** L3 tests |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | M | pre-existing L1–L3 **+ Fix 2** |
| `android/.../accessibility/VerificationRetryPolicy.kt` | M | Fix 2 |
| `android/.../accessibility/VerificationSessions.kt` | **new** | Fix 2 |
| `lib/data/repositories/sqlite_ride_offer_repository.dart` | M | Fix 1 |
| `lib/domain/repositories/ride_offer_repository.dart` | M | Fix 1 |
| `lib/features/ride_history/offers_controller.dart` | M | Fix 1 |
| `lib/domain/entities/offer_outcome.dart` | M | Fix 1 |
| `lib/features/ride_history/ride_history_page.dart` | M | Fix 1 |
| `test/history_detail_preservation_test.dart` | **new** | Fix 1 tests |
| `reports/APPROVED_FIXES_1_3/` | new | baseline diff + this file |
| `reports/FULL_PROJECT_AUDIT/`, `reports/INDEPENDENT_IMPLEMENTATION_REVIEW/` | new (earlier) | audit reports, unchanged |

No unrelated or accidental modifications found. No safety gate, ComplianceGate, auto-accept
setting, Test Mode default, payment/phone-call/foreground/duplicate protection was touched.

## 2. The `active` / `superseded` / `status()` / `end()` code (VerificationSessions.kt)

Purpose (Fix 2 requirement "prevent stale results from being associated with a different offer"):
one result check owns each platform's screen. If a second offer on the same platform is tapped
while the first check runs, the first check is **superseded** and ends once as
`ACCEPTANCE_UNVERIFIED` with reason `verify_superseded` ("result unknown") — never accepted or failed.

* `active`: platform → (recordId, tap time). `begin()` lets the **later tap** own the screen, so an
  older tap's late-starting check can never take over a newer one.
* `superseded`: ids that lost ownership, bounded (16).
* `status()`: ACTIVE / SUPERSEDED / UNKNOWN. `end()`: called on the final step, clears both.
* The file is complete (written in full twice; the second, final version adds tap-time ordering).

## 3. Changes completed

**Fix 1 — History detail preservation (complete, tested):**
`applyNativeState(…, eventAt)` now merges detail when a refused event is the row's own step or
an earlier one (`lateDetailColumns`): fills only NULL columns, never changes state, never overwrites
the tap method / first tap time, never sets accepted. New result `detailMerged` (acknowledged and
refreshes the list). Rows with no evidence at all show "Not recorded — …" instead of "No automatic
tap". No schema change / migration needed (all columns exist in v7).

**Fix 2 — partial (code complete, compiles):**
* `VerificationRetryPolicy`: late re-reads also while a visible platform window shows nothing
  conclusive (UNVERIFIED), bounded to 20 s (`LATE_VISIBLE_WINDOW_MS`); no-window case keeps 60 s;
  final UNVERIFIED recorded as `verify_timeout`; `isNodeOcrAttempt`, `finalReason`.
* Service: `verifyAcceptAction` now dispatches; node-path non-OCR attempts read platform text on
  one `HandlerThread("shyblack-verify")` (`readPlatformTexts`), classification on main
  (`onVerificationRead`); OCR attempts and the Uber gesture path keep the old main path
  (`verifyOnMain`, the renamed original body). `endIfSuperseded` checked at every step;
  `finalizeVerification` = the old final worker block, with an explicit reason. Thread is quit in
  `onDestroy`. Read errors fall back to the original main path (no guessing).

## 4. Changes incomplete

1. **Kotlin test not yet updated:** `RapidoVerificationTest.visibleWindowEndsLatePhase` fails
   (`expected null, but was 2000`). This is the *intended* behaviour change of Fix 2 (R3); the
   assertion must be rewritten deliberately and documented — not skipped.
2. **No Kotlin tests yet** for `VerificationSessions`, `finalReason`, the 20 s visible-window bound.
3. **Dart texts missing** for the new reasons `verify_timeout` and `verify_superseded`
   (`OutcomeReasonText`): History would show the state but no "What happened" line for them.
4. **Fix 3 (logging) not started.**
5. Reports 1–8 of `APPROVED_FIXES_1_3/` not written.

## 5. Potential regressions found by inspection (to fix before resuming tests/build)

| # | Risk | Severity |
|---|---|---|
| R-a | After `onDestroy`, a read already running on the verify thread can still `handler.post` its result; `onVerificationRead` → `finalizeVerification` → `worker.execute` on a shut-down executor would throw `RejectedExecutionException` on the main thread. Needs a destroyed-guard (e.g. ignore results when `instance == null`/a `destroyed` flag). | **High (crash risk)** |
| R-b | OCR attempts (3, 6, 9, and late OCR attempts) still read windows on the main thread; Fix 2 reduces, not eliminates, main-thread verification work. Must be reported honestly. | Medium (limitation) |
| R-c | Late visible-window phase adds up to ~7 more attempts (≈2 OCR) per UNVERIFIED tap. Bounded, but more work than before. | Low |
| R-d | `windowFirstSeen.note` now also happens from off-main reads (stamped with the read start time); `WindowFirstSeen` is `@Synchronized`, and the note itself runs on main. | Low |

No syntax errors, no duplicated functions (each of `verifyAcceptAction`, `verifyOnMain`,
`completeVerify`, `finalizeVerification`, `endIfSuperseded`, `onVerificationRead`,
`readPlatformTexts` is defined once), state transitions consistent (final step always calls
`verificationSessions.end` exactly once per chain).

## 6. Tests run in this audit (UNIT)

| Suite | Result | Baseline |
|---|---|---|
| Kotlin `:app:testDebugUnitTest` (compiles all Kotlin incl. Fix 2) | **527 / 528 pass, 1 fail** (`visibleWindowEndsLatePhase`, intended change, see §4.1) | 528/528 |
| `flutter analyze` | No issues | clean |
| `flutter test` | **364 / 364 pass** (+10 = new Fix 1 tests) | 354/354 |

No APK built, nothing installed.

## 7. Safe to resume?

**Yes, with conditions.** The code is syntactically complete and compiles; Fix 1 is done and green.
Before continuing Fix 2: fix R-a, rewrite the one intended test assertion explicitly, add
VerificationSessions/timeout tests and the two Dart reason texts. Then Fix 3, full test runs,
debug/release build (no install), and the 8 reports.

Waiting for approval to resume.
