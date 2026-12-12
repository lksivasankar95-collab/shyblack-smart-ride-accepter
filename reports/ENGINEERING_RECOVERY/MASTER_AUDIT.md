# Master Audit (Phase 0)

Date: 2026-12-12 (IST). Auditor: Claude Code (engineering recovery task).
Evidence labels: UNIT, REAL DEVICE, CODE (source reading). No EMULATOR runs were made.

## 1. Repository and build identity

| Item | Value | Source |
|---|---|---|
| Branch | `platform-aware-fixes-1.0.14` (tracks `origin/platform-aware-fixes-1.0.14`) | `git branch -vv` |
| HEAD | `6102402` "Add live device screenshots and remaining report images" (2026-12-11 23:23 +0530) | `git log` |
| `main` | `14f6310` (behind this branch) | `git branch -vv` |
| Remote | `origin` → GitHub `lksivasankar95-collab/shyblack-smart-ride-accepter` | `git remote -v` |
| Version | `1.0.14+16` | `pubspec.yaml` |
| Installed on device at start | 1.0.14 (versionCode 16), debug, installed 2026-12-12 09:27:30; SHA-256 `f598e768…` per `ALL_APP_BACKGROUND_IMPLEMENTATION/DEVICE_VALIDATION_RUN.md` | `dumpsys package` |
| Source revision of the installed APK | HEAD `6102402` **plus uncommitted work** from four 2026-12-12 sessions (Phase 0–3 remediation, duplicate-tap investigation, all-app/background) | reports + `git status` |
| Uncommitted at start | 24 modified tracked files (+1,509/−120), 159 untracked (sources, tests, reports, logs) | `git status` |

**Finding A1:** the installed builds of 2026-12-12 were never committed. The reports of those sessions describe their changes; this recovery commits them together with its own changes (see `FINAL_VERDICT.md` for the list).

## 2. Architecture (verified against code)

As described in `CLAUDE.md`. Additions since the CLAUDE.md map:
- `ScreenContextTracker`, `MonitoringCapabilityPolicy` (10 monitoring states);
- `OutcomeReporting` (`DecisionReason`, `StateEventDetail`, `OutcomeStage`);
- `ActionSingleFlightGuard` (proposed earlier, wired by this recovery);
- schema **v6** (CLAUDE.md still says v5).

## 3. Status of previous reports vs evidence

| Report claim | Verdict |
|---|---|
| "First confirmed automatic acceptance Rapido 22:21:54" (N18) | Software-verified by OCR; not server-confirmed. The wording must stay "software-verified" |
| DEBUG_LIVE_VALIDATION: ₹94 `ACCEPTED_CONFIRMED` | Software verification only; the same offer got two taps (D1). Independent confirmation from Rapido: pending (owner) |
| ALL_APP_BACKGROUND V4/V5 PASS | Supported by redacted logs (`device_run_raw.txt`): natural offers with Chrome/WhatsApp/YouTube/Dialer in front and while locked |
| "not-visible-ride-window" as a detection problem | **Misread.** See `DETECTION_ROOT_CAUSE.md` §1: idle floating bubbles |
| CLAUDE.md "schema v5" | Stale (v6) |
| Root-level reports (20+) | Often stale or contradictory (known); not relied on |

## 4. Defects found (open at the start of this task)

| ID | Severity | Defect | Disposition |
|---|---|---|---|
| D1 | Critical | Duplicate physical tap per offer (empty Rapido identity + no single-flight guard) | **Fixed** (UNIT) |
| DR1 | Medium (observability) | One label for seven skip reasons | **Fixed** (UNIT) |
| DR2 | Low | Active-window race → bounds null | **Fixed** (UNIT, policy level) |
| O1 | Medium | Test-mode decisions not in history | **Fixed**; REAL DEVICE check in `REAL_DEVICE_VALIDATION.md` |
| DR5 | Medium | Flutter merged distinct same-fare offers | **Fixed** (UNIT) |
| U4 | Low | "Accept"/"Accept" node not allowlisted | **Fixed** (UNIT) |
| S3 | Medium | FAILED read from all windows | **OPEN by design decision** (existing test; tried and reverted, see `ACCEPTANCE_PIPELINE_AUDIT.md`) |
| F2 | Low | `action_method` lost for pre-advanced records | OPEN |
| N2 | Low | Pickup not visible in release UI | OPEN (pickup is stored since v6, not displayed) |
| U5 | Low | English-only phrases | OPEN |
| — | — | `markDispatched` not wired (claim status informational) | OPEN (no safety impact) |

## 5. Reproduction of failures (where possible)

- D1 mechanism: reproduced in UNIT (`DuplicateTapIncidentTest` Part 1). Re-observed in REAL DEVICE logs: ₹33 recorded twice, 09:46:39/41.
- "not-visible-ride-window": reproduced on the device in this session (2,431 lines in 7 min on the pre-fix build) and explained.
- O1: reproduced on the device in this session. Pre-fix natural offers at 18:13–18:19 produced `RESULT` lines only; none reached the history queue (verified in `REAL_DEVICE_VALIDATION.md`).
