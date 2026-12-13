# Implementation plan

## Done in this task
| Change | Type | Files |
|---|---|---|
| 12 Phase 5 fixture tests (UNIT, synthetic text) | test only | `android/app/src/test/.../accessibility/UberReferenceArchitectureTest.kt` (new) |
| Read-only capture and structure-only summary tools for Phase 6 | tooling | `reports/UBER_REFERENCE_ARCHITECTURE/scripts/` (3 files) |

No production code was changed. This was deliberate:
- The SnapCopilot comparison produced no evidence-backed detection improvement; ShyBlack already has, or exceeds, every item in Phase 3 A–F.
- Another session has uncommitted work in `ShyBlackAccessibilityService.kt`, `DetectionStore.kt` and related files. Editing them in parallel would mix two changes.

## Phase 3 checklist against ShyBlack (already present)
- A, event-driven: events plus an 800 ms tick, worker executor, frame dedupe.
- B, complete inspection: all windows, recursion, text/desc/id/clickable/bounds, `refresh()`, recycle.
- C, deterministic classification: action + fare + context; a lone X/close never qualifies. Weak brand cue: see P1.
- D, parsing: independent fare and pickup, explicit pickup status, no zero coercion, ambiguity fails closed.
- E, lifecycle: stable key, reappear gap, pickup tolerance, single-flight.
- F, diagnostics: `detect`, `win-large`, `uber-ocr-gated` (numbers and flags only, no addresses).

## Proposed next changes (need owner approval; none change taps)
| ID | Change | Why | Risk |
|---|---|---|---|
| **P0** | Run REAL_DEVICE_DETECTION_REPORT.md steps 1–4 for at least 5 genuine Uber offers | Settles H1 and gives fresh detection numbers | None (read-only) |
| **P1** | Log which context cue made an Uber card genuine: `cues=route,category,request,pickupDrop,brand` (booleans). After ≥ 20 real offers, if real cards always carry a cue other than `brand`, stop counting the bare word "uber" as context | Removes the "Uber + ₹ + Confirm" false-positive class (UNIT probe) | Logging: none. The rule change: real cards could be missed; hence evidence first |
| P2 | Map the 9 Phase 4 states onto the existing records: OFFER_DETECTED (`detect`), OFFER_PARSED (fare + pickup status), OFFER_ELIGIBLE (`eligibility`), ACTION_CONTROL_ACCESSIBLE (node target; Uber: always false), ACTION_AVAILABLE (`actionTarget`), ACTION_DISPATCHED, PLATFORM_ACCEPTANCE_CONFIRMED / UNCONFIRMED / REJECTED_OR_IGNORED (= CONFIRMED / UNVERIFIED / STILL_OFFERING) | One vocabulary for reports and the UI | Low (naming only) |
| P3 | If H1 is confirmed: keep Uber in **detect-and-notify** mode permanently (show fare and pickup, the driver taps Match) | Honest product behaviour | None |

## Rejected
- SnapCopilot's "largest bottom button" fallback and broad accept keywords ("go", "ok", "start"): they can tap the wrong control.
- "price + accept = offer": weaker than ShyBlack's rule.
- "tap = accepted": ShyBlack must keep platform-visible confirmation.
- `isAccessibilityTool=true`, Shizuku/ADB/root injection: these bypass a platform protection.
