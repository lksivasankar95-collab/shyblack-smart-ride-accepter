---
name: project-audit
description: Read-only architecture, code-quality, dependency, security, privacy and production-readiness audit of ShyBlack Smart Ride Accepter (Flutter + Kotlin AccessibilityService). Use when asked to audit, review, assess readiness, find bugs/blockers, or check Play-policy/disclosure compliance. Produces an evidence-backed findings report; never changes code.
---

# Project Audit

## Objective
Produce a verified, evidence-backed list of bugs, incomplete work, safety gaps and production
blockers, ranked by severity, with exact file:line references. Do not modify files.

## When to use
- "Audit the project", "is this production ready?", "find all bugs", "security review",
  "review dependencies", "check Play Store compliance", "what's broken?".
- Before a release decision (hand the verdict to `engineering-reporting`).

Not for fixing: hand confirmed findings to `debugging-root-cause` or the relevant domain skill.

## Required inspection steps
1. Read `CLAUDE.md` and `references/known-issues.md`. Re-verify each OPEN item still exists
   (code drifts); mark anything resolved with the commit that fixed it.
2. `git log --oneline -20` and `git status` to fix the audited revision.
3. Manifest & config: `android/app/src/main/AndroidManifest.xml`,
   `res/xml/accessibility_service_config.xml`, `res/values/strings.xml`,
   `android/app/build.gradle.kts`, `proguard-rules.pro`, `pubspec.yaml`.
4. Native pipeline end-to-end: `ShyBlackAccessibilityService.kt` (event → capture → inspect →
   evaluate → dispatch → verify), all `*Policy.kt`, `UberOrderDetectionEngine.kt`,
   `FareExtractor.kt`, `RupeeMisreadRecovery.kt`, `DetectionStore.kt`, `service/*`, `MainActivity.kt`.
5. Flutter side: `native_bridge.dart`, `monitoring_controller.dart`, `settings_controller.dart`,
   `offers_controller.dart`, repositories, `app_database.dart` migrations.
6. Tests: list `test/` and `android/app/src/test/`; note what is *not* covered.
7. Evidence: newest folder named in `evidence/LATEST_FINAL_DIR.txt`; grep logcat for
   `accept-dispatch`, `detect offerId=`, `ocr-start`, `Exception`. Logcat files may be UTF-16; convert first.
8. Root reports (`*_REPORT.md`, `PRODUCTION_READINESS.md`): compare their claims with the code.

## Workflow
1. **Map**: write a one-table architecture summary (layer, file, responsibility).
2. **Trace**: follow one offer through the pipeline and note every gate and side effect.
3. **Probe each dimension**:
   - Correctness: unreachable branches, wrong-order state writes, lost updates, races
     (multiple `DetectionStore` instances, worker vs main thread).
   - Safety: fail-closed behavior, dispatch re-validation, protected apps, kill switch, reboot behavior.
   - Policy/disclosure: user-facing strings vs actual capabilities (screenshots, gestures, auto-accept).
   - Privacy: PII in logs, retention, backups, exported components.
   - Performance: work per event, OCR frequency, prefs I/O, main-thread traversal.
   - Dependencies: `flutter pub outdated` (read-only), duplicate native/plugin libraries, APK size.
   - Tests: gaps between pure-policy tests and untested Android paths.
4. **Verify every finding** by quoting the code or log line. Drop anything you cannot show.
5. **Rank**: Blocker / High / Medium / Low / Dead-code. Separate *bug* from *risk* from *policy*.

## Safety restrictions
- Read-only. Do not edit, format, build artifacts into tracked paths, or delete files.
- Do not connect to a device or change device settings during an audit (use existing evidence).
- Do not paste addresses, phone numbers or other rider PII from evidence into the report.

## Validation checklist
- [ ] Every finding has file:line or log evidence.
- [ ] Known-issues entries re-verified (still OPEN or marked FIXED with commit).
- [ ] Documentation claims checked against code, not trusted.
- [ ] Simulated/unit evidence distinguished from real-device evidence.
- [ ] Build/test status stated with source (re-run vs. existing log, with date).

## Expected deliverables
- Audit report in the conversation (or files via `engineering-reporting` if requested):
  architecture summary, findings by severity, fix order, open questions.
- Optional: updated `references/known-issues.md` (only if the user asked for file changes).

## Failure handling
- Cannot read a file or evidence (encoding, size): say so and narrow the claim.
- Conflicting evidence: report both, mark UNRESOLVED, state what would settle it.
- Tooling unavailable (Flutter/Gradle): rely on existing logs and state their date.

## Example triggers
- "Analyze this entire project and list all bugs and production blockers."
- "Is ShyBlack ready for Play Store release?"
- "Do a security and privacy review of the accessibility service."
- "Which of the issues from the last audit are still open?"
