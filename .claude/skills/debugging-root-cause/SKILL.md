---
name: debugging-root-cause
description: Systematic root-cause investigation and minimal fix for ShyBlack bugs (Flutter or Kotlin): reproduce, collect evidence, isolate the failing component, prove the cause, apply the smallest safe fix, add a regression test, verify. Use for any reported bug, crash, wrong decision, missed/duplicate offer, or flaky behavior. Never guess.
---

# Debugging & Root Cause

## Objective
Every fix is backed by a demonstrated cause, a regression test that failed before the fix, and
verification after it.

## When to use
Any "X is broken / wrong / crashes / sometimes fails". For domain context, also consult
`ride-detection-engine`, `fare-validation-engine`, `auto-accept-engine`, `android-native-engineering`,
or `flutter-development`.

## Rules
1. Never guess. A hypothesis is not a root cause until evidence confirms it.
2. Reproduce first (unit test, logcat sequence, or device steps). If you cannot reproduce, say so.
3. Fix the cause, not the symptom. Do not add catch-alls, retries, sleeps or broadened regexes to mask it.
4. Smallest safe change; no drive-by refactors.
5. Never weaken safety gates to make the bug disappear.

## Required inspection steps
1. Read the code of the suspected stage end-to-end, plus its tests.
2. Read the most recent relevant evidence (logcat, Diagnostics, DB rows) before forming hypotheses.
3. Check `git log -p` for recent changes to the files involved.

## Workflow
1. **Define**: expected vs actual, platform, build (versionCode/commit), device, frequency, first seen.
2. **Check the register**: `.claude/skills/project-audit/references/known-issues.md` may already explain it.
3. **Collect evidence**:
   - Logcat tags `ShyBlackDiag` (node-skip reasons, OCR reasons), `ShyBlackTiming` (detect/dispatch/verify),
     `ShyBlackService`, `ShyBlackRestart`, `AndroidRuntime` (crashes).
   - Diagnostics map (`getDiagnostics`: `lastError`, `lastOcrRejection`, `acceptanceVerification`,
     `windowInspection`, counters).
   - UI dump/screenshot of the screen at failure, SQLite rows, prefs XML (debug `run-as`).
4. **Isolate**: walk the pipeline stage by stage (event → capture → snapshot filters → extract → decide →
   persist → Flutter sync → UI) and find the first stage whose output is wrong.
5. **Prove**: write a failing test at that stage (JVM test for pure Kotlin policies, `flutter test` for Dart,
   device steps for lifecycle/threading). For races, show the interleaving from code and logs.
6. **Fix** minimally; keep pure logic in `*Policy.kt` where possible.
7. **Verify**: new test passes; full suites pass (`flutter test`, `./gradlew :app:testDebugUnitTest`);
   device re-check if the bug was device-only (label REAL DEVICE).
8. **Record**: if it was a known issue, mark it FIXED with the commit in the register.

## Safety restrictions
- No real platform actions during reproduction unless authorized (see `auto-accept-engine`).
- Do not delete logs or evidence. Add new evidence in a new folder.
- Don't commit raw logs with rider PII.

## Validation checklist
- [ ] Reproduction documented.
- [ ] Root cause stated with file:line and evidence.
- [ ] Regression test fails without the fix and passes with it.
- [ ] Full test suites pass, with counts.
- [ ] No unrelated changes in the diff.

## Expected deliverables
Short failure analysis (symptom, reproduction, root cause, fix, tests, verification, residual risk);
use `FAILURE_ANALYSIS.md` format from `engineering-reporting` if a file is requested.

## Failure handling
- Cannot reproduce: report the evidence gathered, ranked hypotheses with what would confirm each, and stop. Do not ship speculative fixes.
- Root cause in third-party app/OS behavior: document it; propose a contained mitigation and ask before implementing.
- Fix requires a safety-relevant change: present options and get approval.

## Example triggers
- "Offers are recorded twice sometimes."
- "The app crashes when I open Diagnostics."
- "Auto accept log says failed_stale_offer_window every time."
- "Monitoring status is stuck on Starting."
