# Root Cause Analysis: Rapido automatic acceptance stopped (2026-12-13)

## Finding
Rapido automatic acceptance stopped because of **commit `8e4115e` (2026-12-12 18:59)**, which set
`ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` (and the Dart mirror). The commit records it as an **owner decision: "no ride
platform has provided verified authorization for automated acceptance."** It is deliberate. It is not a code defect, a stale flag or a
misconfiguration. No other change since the last working commit `669640d` disables Rapido dispatch (`GIT_REGRESSION_COMPARISON.md`).

## Pipeline trace (current HEAD `3b82a0d`, installed 1.0.14+16 release; REAL DEVICE logs 2026-12-13)

| # | Stage | Source | Works now? | Evidence |
|---|---|---|---|---|
| 1 | Rapido package | `RidePlatform.fromPackage`: `com.rapido.rider` = Rapido Captain 5.103.0 | **YES** | all live lines `platform=rapido` |
| 2 | Window / overlay identification | `inspectRelevantWindows`, `WindowInspectionPolicy` | **YES**: background, over other apps and over ShyBlack itself | detections while ChatGPT/ShyBlack were in front (08:09) |
| 3 | Accessibility nodes | `collectText`, `logRapidoTarget` | **YES**: Accept = clickable `View`, no text/desc, label from child, bounds 174,554–1038,653 | `rapido-target result=selected … label=CONFIRM` |
| 4 | Text / OCR extraction | `FareExtractor.extract` (Rapido: `+` add-on excluded, R2) | **YES** on node text (`ocr=false`) | ₹33, ₹58, ₹67, ₹71, ₹108, ₹113, ₹115, ₹139 |
| 5 | Pickup distance | `PickupDistancePolicy` (pair order) | **YES** | 0.5–2.0 km, `pickupStatus=KNOWN_DISTANCE` |
| 6 | Identity / duplicates | `OfferIdentity.forDetection`, `isDuplicateRecentOffer` | **YES** | ₹139: 3 later frames `duplicate=true`, 1 record, 1 notification |
| 7 | Eligibility | `OfferEvaluator.evaluate` (min ₹42.00, max 2.5 km: owner's saved settings) | **YES** | ₹33 → `ignored`; ≥₹58 within 2.5 km → `eligible` |
| 8 | **Authorization** | `PlatformInteractionPolicy.productionEnabledFor` → `autoSupported` = `ComplianceGate(false) && …` | **BLOCKED by design** | every eligible line: `mode=manual decision=false gate=not_reached dispatch=not_reached` |
| 9 | Dispatch | `dispatchRealAccept` → `executeAcceptAction` (returns at line 3155 while gate false) | **NOT REACHED** | no `accept-dispatch` line |
| 10 | Rapido confirmation | `verifyAcceptAction` | **NOT REACHED** | no `accept-verify` line |
| 11 | Manual handoff | `requestDriverHighlight`, `NotificationHelper` | **YES** | `manual-target … indicator=shown` + `notify-eligible status=posted` for all 7 eligible offers; screenshot shows the green box on Rapido's Accept |
| 12 | History | `addPending` → Flutter SQLite | **YES** | dashboard 15 records = 15 `detect` lines (session 1) |

## Items checked from the brief
- **"Rapido minimum ₹50 previously":** that was a hidden Rapido-only override (`RapidoConfig`, commit `9db2d1c`) that silently replaced the saved ₹42 for Rapido. The owner had it removed in `3b82a0d`. The value in effect now is the **saved** minimum, ₹42.00 (`minimumPaise=4200`), for every platform. Setting ₹50 is a Settings change for the owner, not a code fix.
- **Uber-specific dependency:** none in the Rapido path. Uber's `MANUAL_ONLY` entry does not touch Rapido.
- **Stale flags:** `automatic_acceptance_enabled` is ON on the device (dashboard: "switched ON, but execution is BLOCKED"). It is correctly overridden by the gate.
- **Official Rapido Auto Accept:** Rapido Captain has its own in-app Auto Accept setting (see `known-issues.md`, Rapido acceptance fix section). That is the officially supported route, and it runs inside Rapido, independent of ShyBlack. Claude did not open or operate the Rapido app (no taps in ride apps). The owner must check that setting.

## Separate Rapido defects found live (history accuracy, no tap risk; not fixed)
- **F1, fare-less exit frames:** 2–5 s after an offer card closes, OCR frames with no fare and no pickup are saved as "rejected" offers (7 rows in session 1). `RapidoExitFramePolicy` needs a pickup distance to match. The existing unit test asserts that a no-fare/no-pickup frame is **not** an exit frame ("nothing to match on"), because it could be a genuinely unreadable new offer. Changing that is a design decision for the owner.
- **F2, fare-less entry frames:** at 08:09:11 and 08:09:12, two frames of the ₹139 card arrived before its fare was drawn (pickup 2.0 km known) and were saved as "rejected". A fix needs look-ahead or delayed persistence, which is a behaviour change.
- **F3, label:** the banner says "TAP CONFIRM" while Rapido's button reads "Accept". Cosmetic.

## What would restore Rapido automatic acceptance
Only setting the gate back to `true`. Per the owner's own rule (memory/known-issues) and this task's constraints ("do not remove authorization requirements"; "if authorization is missing, stop and report"), that requires **documented Rapido authorization for third-party automated acceptance, which does not exist in the repository and was not provided.** **BLOCKED.**
