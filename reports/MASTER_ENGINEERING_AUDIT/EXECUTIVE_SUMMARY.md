# Executive Summary: Master Engineering Audit

Date 2026-12-12 · commit `6102402` · version 1.0.14+16 · **no production code changed**.

## What was audited

All 48 Kotlin files (10 770 lines), 50 Dart files (9 989 lines), 47 test files, the manifest,
the a11y config, build/release/ProGuard config, every feature flag and safety gate, and the
REAL DEVICE evidence in `reports/` and `evidence/` (de-duplicated). Baseline tests: Kotlin
339/339, Flutter 134/134 passed. External sources: Google Play Accessibility policy,
the Android 16 data-sensitive views announcement, Uber community guidelines.

## Key findings

1. **The decision and safety core is sound.** Fail-closed, layered, re-validated at dispatch,
   no bypass of OS or platform protections, 0 false acceptances in 26 real taps.
2. **The UI misreports outcomes.** "Awaiting driver" ignores native results; five
   lifecycle states display as "Action pending"; "Eligible" means fare-only; the Accepted
   card says "Verified by Uber" (Uber is manual-only); and the manual confirmation sheet
   can **downgrade a verified acceptance** (S1). This is why the external user's screenshots
   cannot show what failed, and it explains the counter/history inconsistencies (observation E).
3. **The bridge loses the reasons.** Pickup distance, decision, dispatch path, block reason
   and verification source never reach the offer record.
4. **Evidence is one phone.** moto g57 power, Android 17. Rapido: 9 taps, 5 accepted (4 lost to
   faster captains), 3 software-verified. Uber: 0/17 (external protection). Ola: no data at all.
5. **Device compatibility is unmodelled.** No device identity, no capability reporting, no
   export. OCR features (incl. Rapido verification) silently disappear below API 30
   though minSdk is 28.
6. **Structure blocks safe change.** A 3 584-line service with zero tests, and no platform
   adapters (Ola is effectively generic and unverified).
7. **External limits are real.** Google Play prohibits autonomous Accessibility actions by
   non-accessibility tools. Uber's guidelines forbid others accepting on a driver's account.
   Rapido/Ola terms were not found. Uber auto-Match is not achievable without Uber's permission.

## Observations A–E resolved

| Obs. | Finding |
|---|---|
| A (dev device works) | True on that device: 5/9 accepted, 3 verified (REAL DEVICE) |
| B (external: 2 eligible, 0 accepted) | Cause undetermined; 4 code-supported hypotheses; the UI hides the stage (`reports/UNIVERSAL_COMPATIBILITY/RAPIDO_EXECUTION_ROOT_CAUSE.md`) |
| C (Uber "TAP MATCH YOURSELF") | Intentional MANUAL_ONLY after 0/17 ignored taps; requirement not achievable without Uber |
| D (Ola) | Never observed; BLOCKED |
| E (counters vs history) | Explained by S1, L6, L7, L8 (CODE) |

## Verdicts

Architecture PARTIALLY CORRECT · Detection PASS (1 device; Ola BLOCKED) · Parsing PASS ·
Eligibility PASS · Platform adapters FAIL · Execution Rapido PASS (1 device) / Uber BLOCKED /
Ola BLOCKED · Verification FAIL (coverage) · Device compatibility FAIL · Release readiness FAIL.

## Recommendation

Do **not** add automation. Run roadmap Phases 0–3 first (external evidence, truthful UI, stage
trace, device diagnostics + export), ≈1–1.5 weeks, none of which alters a decision rule. Then
refactor for testability (Phase 4) and introduce platform adapters (Phase 5).

## File index

`COMPLETE_SOURCE_INVENTORY.md` · `CURRENT_ARCHITECTURE_MAP.md` · `ARCHITECTURE_SCORECARD.md` ·
`KEEP_FIX_REDESIGN_MISSING.md` · `RAPIDO_FEASIBILITY_AND_AUDIT.md` ·
`UBER_FEASIBILITY_AND_AUDIT.md` · `OLA_FEASIBILITY_AND_AUDIT.md` ·
`ANDROID_ACCESSIBILITY_AUDIT.md` · `OCR_RELIABILITY_AUDIT.md` · `STATE_MACHINE_AUDIT.md` ·
`DEVICE_COMPATIBILITY_AUDIT.md` · `TEST_COVERAGE_GAP.md` · `AI_KNOWLEDGE_GAP_ANALYSIS.md` ·
`TARGET_ARCHITECTURE.md` · `DEVELOPMENT_ROADMAP.md` · `FINAL_ENGINEERING_VERDICT.md`

## Sources (external)

- Google Play Accessibility API policy: https://support.google.com/googleplay/android-developer/answer/10964491
- Android Developers Blog, Dec 2025, data-sensitive views: https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html
- Uber Community Guidelines: https://www.uber.com/us/en/drive/basics/uber-community-guidelines
