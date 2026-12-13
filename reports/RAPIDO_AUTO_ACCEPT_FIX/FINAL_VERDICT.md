# Final Verdict: Rapido Auto-Accept Investigation (2026-12-13)

## **BLOCKED**: official acceptance authorization is missing

| Item | Result |
|---|---|
| Previous working implementation identified | **YES**: commit `669640d` (1.0.14, 2026-12-11); 3 Rapido accepts CONFIRMED by verification (22:56, 23:00, 23:08), node path, 112–236 ms event→tap |
| Exact regression identified | **YES**: commit `8e4115e` (2026-12-12 18:59) set `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` true → false. It was an **intentional owner decision** ("no ride platform has provided verified authorization"), not a bug. All Rapido offers since are MANUAL |
| Rapido detection | **PASS** (REAL DEVICE: 10 eligible + 1 ignored genuine offers, background included) |
| Fare and pickup filtering | **PASS** (over-limit pickup rejection not observed live; UNIT-tested) |
| Official acceptance authorization | **NOT VERIFIED**: none in the repository or provided. Rapido Captain's own in-app Auto Accept is the only official route found; not checked on the device (ride-app UI not operated) |
| Acceptance dispatch | **NOT TESTED**: gate blocks it by design; 0 dispatches |
| Actual Rapido acceptance confirmation | **NOT CONFIRMED** |
| Uber/Ola source changes | **NONE** |
| Code changes | Auto-accept: **NONE**. F1/F2 fare-less frame fix, Rapido only: `RapidoExitFramePolicy.kt`, `DetectionStore.kt`, `ShyBlackAccessibilityService.kt` + tests (`CODE_CHANGES.md`) |
| Tests (UNIT) | analyze clean; Flutter 302/302; Kotlin 443/443 after the fix (0 skipped) |
| Build | release 1.0.14+16, QA-signed, `apksigner` Verifies; with the fix: SHA-256 `2342ccea…93ea53`, installed 08:27:47 |

## Why nothing was "restored"
Restoring the 2026-12-11 behaviour means setting the gate back to `true`. That removes the authorization requirement this task
says not to remove ("if authorization is missing, stop and report the exact blocker"). The 2026-12-11 build also had defect
D1 (two physical taps for one offer at 22:21:54). D1 is fixed now, but the fix is UNIT-verified only.

## Exact blocker and how to clear it
1. **Authorization (owner + Rapido):** written Rapido permission for third-party automated acceptance. Then the owner may decide to set
   the gate for Rapido only, and a tier-3 live test (named device + platform) must confirm it.
2. **Officially supported today:** turn on Auto Accept inside Rapido Captain itself (if your account offers it) and keep ShyBlack for
   detection, filtering and alerts.

## Fare-less Rapido frames (owner request)
- **F1 closing frames: FIXED, REAL DEVICE PASS** (08:29–08:32: 4 frames with no fare/no pickup skipped, 0 rows persisted).
- **F2 opening frames: FIXED, UNIT PASS; live NOT OBSERVED yet** (no opening frame since the install).
- F3 (banner "CONFIRM" vs button "Accept"): OPEN, cosmetic.
