---
name: automated-testing
description: Write, run and assess ShyBlack automated tests, covering Dart unit tests, Flutter widget tests, sqflite migration tests (sqflite_common_ffi), Kotlin JVM unit tests for policies and extractors, integration and regression tests, and end-to-end validation plans, all with measurable pass/fail criteria. Use when adding tests, running the suites, investigating failures, or measuring coverage gaps.
---

# Automated Testing

## Objective
Trustworthy, reproducible test evidence: exact commands, exact counts, explicit pass/fail criteria,
and nothing hidden or skipped.

## When to use
- "Run the tests", "add tests for X", "why is this test failing", "what's not covered".
- As the verification step of any other skill.

## Required inspection steps
1. List current tests (`ls test/`, `find android/app/src/test -name "*Test.kt"`) and read the test file nearest the change.
2. Read the code under test to confirm the behavior the assertions should encode.
3. Record the previous pass counts from the latest evidence folder to detect lost tests.

## Test inventory (re-list before relying on it)
- Dart: `test/*.dart` (fare parser, decision engine, pickup distance, platform adapters, dedupe,
  offer identity, monitoring session, acceptance state, persistence/migrations, secure app policy,
  decision rule examples). Persistence uses `sqfliteFfiInit()` + `databaseFactoryFfi`.
- Kotlin JVM: `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/**` (accessibility
  policies, Uber engine, pickup, window selection/inspection, dedupe/identity, text normalizer,
  fare extractor + latency, operator control, secure app, keyword encoding). JUnit 4.
- Not covered: `ShyBlackAccessibilityService` orchestration, dispatch/verify, `DetectionStore`,
  services/receiver, `MainActivity` bridge, Flutter widgets/pages, Dart↔Kotlin parity.

## Commands
```bash
flutter analyze
flutter test                                # all Dart tests
flutter test test/fare_parser_test.dart     # single file
flutter test --reporter expanded
cd android && ./gradlew :app:testDebugUnitTest
cd android && ./gradlew :app:testDebugUnitTest --tests "*PickupDistancePolicyTest*"
# Kotlin reports: build/app/reports/tests/testDebugUnitTest/index.html (root build/ dir)
```
Save outputs to `evidence/<topic>_<timestamp>/` when the task produces evidence. Note that
PowerShell redirection writes UTF-16.

## Workflow
1. Define pass/fail criteria before running: e.g. "0 failures, 0 skipped, ≥ previous count (122 Dart
   as of 2026-12-10), analyzer 0 issues".
2. Run the narrowest relevant suite first, then the full suites.
3. New test design:
   - Arrange real (redacted) screen text as fixtures; one behavior per test; descriptive names.
   - Include negative and boundary cases (fare == min, min−1 paise, pickup == max, expired, duplicate at TTL edge).
   - Keep Android-free logic testable; if a test needs Android APIs, extract a pure policy instead of
     adding Robolectric without approval.
4. Regression tests must fail on the pre-fix code. Verify by temporarily reverting locally or by reasoning shown in output.
5. For parity, when Dart mirrors Kotlin rules, add mirrored fixtures to both suites and note any intentional divergence.
6. E2E plans: hand off to `real-device-testing`; label results accordingly.

## Safety restrictions
- Never delete, skip (`skip:`, `@Ignore`), loosen assertions, or raise tolerances to get green.
- Never change production code just to make a test easier, unless that is the explicit task.
- Tests must not perform real platform actions or require network.
- Fixtures must not contain real rider PII.

## Validation checklist
- [ ] Commands and environment (Flutter/Dart/JDK versions) recorded.
- [ ] Counts: total / passed / failed / skipped per suite.
- [ ] Failures listed with test name and first assertion message.
- [ ] Criteria met or explicitly not met.

## Expected deliverables
Test summary table plus the failing-test list, new test files, and `TEST_RESULTS.md` via
`engineering-reporting` if a report is requested.

## Failure handling
- Environment failure (pub get offline, Gradle daemon, Kotlin incremental cache across drives): report
  verbatim and retry once with `--no-daemon` or after `flutter pub get`. Never report it as a test pass.
- Flaky test: rerun up to 3 times, report the flake rate, and open it as an issue. Don't mask it.
- Pre-existing failures: report them separately from failures your change introduced.

## Example triggers
- "Run all tests and tell me what fails."
- "Add regression tests for the 7-as-rupee OCR misread."
- "What parts of the auto-accept path have no tests?"
- "Write a migration test for schema v6."
