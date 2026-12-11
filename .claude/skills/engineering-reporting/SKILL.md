---
name: engineering-reporting
description: Write ShyBlack technical reports, covering audits, test results, failure analyses, performance metrics, evidence indexes and final verdicts, using standard files (EXECUTIVE_SUMMARY.md, TEST_RESULTS.md, FAILURE_ANALYSIS.md, PERFORMANCE_METRICS.md, EVIDENCE_INDEX.md, FINAL_VERDICT.md). Use when the user asks for a report, evidence package, or verdict, or when another skill's deliverable must be written to files.
---

# Engineering Reporting

## Objective
Reports a reader can trust: every claim traceable to evidence, simulated vs real results clearly
separated, failures and blockers stated plainly.

## When to use
After an audit, test run, device session, release build, performance work or bug fix, when a
written deliverable is requested. Create only the files the task actually needs.

## Location and naming
- Put new reports in the task's evidence folder `evidence/<topic>_<YYYYMMDD_HHMM>/`, next to the evidence
  they cite. Update `evidence/LATEST_FINAL_DIR.txt` only for final/acceptance runs, and only if asked.
- Never delete or rewrite existing root-level reports. If one is now wrong, say so in the new report
  ("Supersedes claim X in `ACCEPTANCE_INTEGRATION_REPORT.md` §7").

## Workflow
1. Decide which report files the task needs (often only one or two). Don't generate the full set by default.
2. Build the evidence list first (EVIDENCE_INDEX table, even if it isn't written to a file).
3. Fill the templates below from evidence only. Mark any unsupported row as NOT RUN, BLOCKED or "not verified".
4. Derive the verdict from the criteria table, not the other way round.
5. Run the validation checklist, then give the file paths and verdict in chat.

## Templates (use only the sections that apply)
**EXECUTIVE_SUMMARY.md**: scope, revision (commit), environment, 3–7 key findings, verdict, top blockers.

**TEST_RESULTS.md**: table `| Suite/Case | Env label | Command/Steps | Expected | Actual | Result | Evidence |`
with totals per suite (passed/failed/skipped). Result ∈ PASS, FAIL, BLOCKED, NOT RUN.

**FAILURE_ANALYSIS.md**: per failure: symptom, reproduction, evidence, root cause (file:line),
fix (or proposed), regression test, verification, residual risk.

**PERFORMANCE_METRICS.md**: `| Metric | Baseline | After | Δ | n | Method | Env label |`, plus percentile
definitions and device/build identity.

**EVIDENCE_INDEX.md**: `| File | What it shows | Captured at | Device/build | Redacted? |`.

**FINAL_VERDICT.md**: one of `PASS`, `PASS WITH CONDITIONS`, `FAIL`, `BLOCKED`, followed by the criteria
table (criterion, required evidence, met?), open blockers, and what would change the verdict.

## Required inspection steps
1. Identify the task's evidence folder and list its files. Every report claim must point into it or into code.
2. Record the commit hash (`git rev-parse --short HEAD`) and the device/build identity, if any.
3. Read any existing root-level report on the same topic so the new report can supersede it explicitly.

## Safety restrictions
- Never delete, rename or rewrite existing reports or evidence files.
- Never include secrets (keystore paths with passwords, tokens) or unredacted rider PII.
- Never upgrade a result's label (for example SIMULATED to REAL DEVICE) or its verdict without evidence.

## Rules
1. Environment labels on every result: UNIT, SIMULATED (test mode / synthetic screens), EMULATOR, REAL DEVICE.
2. No claim without evidence reference. "Implemented" ≠ "verified". Say which.
3. State numbers with sample size; no "fast", "reliable" or "works" without numbers.
4. Report failing tests, skipped cases and unresolved blockers prominently, not in footnotes.
5. List exact files changed (if any) and commit hash.
6. Redact rider PII (names, phones, addresses) and secrets. Note where you redacted.
7. Keep it concise. Link to evidence instead of pasting long logs.

## Validation checklist
- [ ] Every row has an evidence pointer or is marked NOT RUN/BLOCKED.
- [ ] Simulated and real results are in separate rows or sections.
- [ ] Verdict consistent with the criteria table.
- [ ] No contradictions with code (spot-check 3 claims).
- [ ] PII/secret scan done.

## Expected deliverables
Only the report files appropriate to the task, plus a short summary in chat with their paths and the verdict.

## Failure handling
- Evidence missing for a claim: downgrade it to "not verified". Don't drop the row.
- Conflicting evidence: present both and mark UNRESOLVED.

## Example triggers
- "Write the final test report for this device session."
- "Give me an executive summary and verdict for release 1.0.1."
- "Document the root cause of the duplicate-offer bug."
- "Create an evidence index for evidence/live_final_20261210_185953."
