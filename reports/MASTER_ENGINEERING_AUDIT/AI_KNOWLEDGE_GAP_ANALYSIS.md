# AI Knowledge Gap Analysis

Why earlier AI coding sessions produced a project that is careful at the policy level, yet
failed the first external user and still cannot explain why. This is based on the repository
history (14 commits; `669640d` alone ships versions 1.0.5–1.0.14 in 380 files) and on
137 markdown reports (21 in the repo root, 116 under `reports/`).

## 1. Classification of the root failures

| # | Factor | Observed in this repo | Type |
|---|---|---|---|
| 1 | Missing architectural specification | No written contract for stages, states, reasons or platform adapters. Each session added a policy object next to the 3 584-line service. | **Design gap** |
| 2 | Missing source of truth | 21 root reports from 2026-12-01..10 contradict code (`CLAUDE.md` says so). E.g. `PROJECT_COMPLETION_REPORT.md` (2026-12-01) lists "Completed Features". Sessions re-read stale prose. | **Knowledge gap (process)** |
| 3 | Insufficient real-device evidence | Everything was validated on one Motorola, API 37, English Rapido. "Works" silently meant "works on this phone". | **Knowledge gap (empirical)** |
| 4 | Incomplete acceptance criteria | Success was "dispatch + verify on the dev phone". There was no criterion for "a second user can tell what happened". The observability gap was never a requirement. | **Design gap** |
| 5 | Incorrect test assumptions | 51 % of Dart tests target non-production code; Kotlin tests cover pure policies only; test counts were reported as quality. | **Implementation / process** |
| 6 | Changes conflicting with existing modules | UI kept a pre-auto-accept model ("Awaiting driver" = manual confirmation) after native auto-accept was added; the dashboard caption still says "Verified by Uber" after Uber became manual-only; the manual sheet can overwrite a native verified state (S1). Native work never revisited Flutter semantics. | **Implementation defect from partial context** |
| 7 | Repeated symptom-level fixes | N-series: each live failure (N8 stale coords, N13 height ratio, N14 first frame, N16 freshness, N17 Rapido layout, N18 keyguard verify, N20 old screen) got a targeted patch. Each patch was reasonable, but no step generalised it (adapters, fixtures, capability model). | **Process gap** |
| 8 | Missing independent review | Sessions verified their own changes; reports written by the same agent that wrote the code. Errors in counting survive (this audit corrected its own same-day double count: 6 → 3 CONFIRMED). | **Process gap** |
| 9 | Missing platform feasibility analysis | Uber auto-Match took six versions (1.0.5–1.0.10, 17 gesture dispatches) before the conclusion "external protection" was reached; Play policy and platform terms were never evaluated up front. | **Knowledge gap (external)** |
| 10 | Incorrect PASS/SUCCESS definitions | "Accepted" has been used for: tap delivered, verify CONFIRMED, screenshot showing in-order screen, and driver report. The UI shows a fourth meaning. | **Design gap** |

**External platform limitations (not AI failures):** Uber discarding a11y input; Ola account
unavailable; Play policy on autonomous Accessibility actions; platform terms.

## 2. What actually went right

- Safety design is consistently good: fail-closed defaults, layered gates, no bypass attempts,
  honest labelling in most reports since 2026-12-10 (e.g. PLATFORM_AWARE_FIXES records
  4/9 lost Rapido offers rather than hiding them).
- Known-issues register (`.claude/skills/project-audit/references/known-issues.md`) is the
  best single source of truth in the repo.

## 3. Countermeasures (built into the roadmap)

| Gap | Countermeasure |
|---|---|
| No spec | `TARGET_ARCHITECTURE.md` stage/state/reason contract, versioned with the code |
| Stale prose | Move pre-2026-12-10 root reports under `reports/archive/` (moved, never deleted); `CLAUDE.md` points to the register + this audit |
| One device | Device matrix exit rule; every result labelled with device + build |
| Weak criteria | Definition of Done per phase includes "visible to the driver and exportable" |
| Test illusion | Fixtures from real devices; orchestration extracted into testable units; Detection Lab tests separated |
| Partial context edits | Any change to lifecycle semantics must update Kotlin, Dart and UI in one change, enforced by a shared transition-table test |
| Self-review | `/code-review` or a second agent reviews every phase before installation on a device |
| PASS ambiguity | Fixed vocabulary: DETECTED, APPROVED, DISPATCHED, VERIFIED, DRIVER-REPORTED |
