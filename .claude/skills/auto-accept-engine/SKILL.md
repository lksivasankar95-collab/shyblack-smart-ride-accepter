---
name: auto-accept-engine
description: Analyze, implement and test ShyBlack's authorized ride-acceptance workflow end to end, covering the decision gate, dispatch authorization, node-click and OCR-gesture targets, stale-offer and duplicate prevention, latency measurement, attempt/outcome recording and independent acceptance verification. Use for any question or change involving auto accept, Match/Accept/Confirm taps, test mode, or acceptance verification.
---

# Auto-Accept Engine

## Objective
The detection → decision → action → verification pipeline is correct and measurable. It never acts
without authorization, never taps a stale or wrong target, records every attempt and outcome, and
never reports an acceptance without independent evidence.

## When to use
- Any analysis, change or test of auto accept, test mode, dispatch, or acceptance verification.
- Investigating `failed_*` dispatch reasons, wrong-target taps, double acceptance, or acceptance latency.
- Detection misses belong to `ride-detection-engine`, and fare/eligibility errors to `fare-validation-engine`.

## Required inspection steps
1. Read `AutoAcceptPolicy.kt`, `DispatchAuthorizationPolicy.kt`, `AcceptanceConfirmationPolicy.kt`,
   `ActionLabelPolicy.kt`, and in `ShyBlackAccessibilityService.kt` the functions `evaluateAndRecord`,
   `executeAcceptAction`, `executeAcceptGesture`, `verifyAcceptAction`, `collectText`, `findOcrActionTarget`.
2. Read the current mode flags (Diagnostics `autoAcceptStatus`, or `dump_auto_accept_state` in debug).
3. Check H3, H4, H5, M3, M4, M6 and M7 status in `project-audit/references/known-issues.md`.

## Preconditions (check first and state them in the output)
1. **Authorization to act**: real taps on a live platform require explicit per-session approval from the
   user naming the device and platform. Without it, work only in unit tests or test mode
   (`realPlatformActionsAllowed` forced false).
2. **Platform/policy clearance**: automated acceptance inside third-party driver apps may violate their
   terms (known issue B2) and current disclosures are inaccurate (B1). Flag this whenever enabling
   production behavior. Do not treat it as resolved unless the user confirms clearance.
3. Production enablement is a user action through the confirmed Settings dialog. Never set
   `automatic_acceptance_enabled` via prefs, intents or code defaults.

## Pipeline map (`accessibility/`)
| Stage | Code | Gate / record |
|---|---|---|
| Decision | `AutoAcceptPolicy.evaluate` | ELIGIBLE + valid fare + known pickup ≤ max + not expired + decision enabled + not duplicate |
| Modes | `AutoAcceptPolicy.decisionEnabled / realActionsAuthorized` | test: `autoAcceptDecisionEnabled` / `realPlatformActionsAllowed`; prod: `automaticAcceptanceEnabled` |
| Duplicates | `SignatureDedupe`, `OfferIntakeGuard`, `DetectionStore.isDuplicateRecentOffer`/`addPending`, `OfferIdentity` | `recordDuplicatePrevented` |
| Freshness | `OfferIntakeGuard.isExpired` (2.5 s, tree path only), `FareExtractor.hasExpiredSignal` | rejected |
| Dispatch (node) | `executeAcceptAction` (main looper) | `DispatchAuthorizationPolicy.isAuthorized`, `foregroundConflicts`, `refresh()`, `nodeMatchesPlatform`, visible/enabled/clickable, label re-check |
| Dispatch (OCR) | `executeAcceptGesture` (runs on worker today) | same auth + `gestureWindowStillPresent` (topmost window at point must be same platform) |
| Verify | `verifyAcceptAction` (0.8 s, up to 3 × 0.7 s) | `AcceptanceConfirmationPolicy` → `acceptedConfirmed` / `acceptancePending` / `acceptanceUnverified` |
| Records | `recordAcceptanceAttempt`, `updatePendingAcceptanceState`, `recordAutoAcceptDispatch`, `addAutoAcceptTestResult` | Diagnostics + `ShyBlackTiming` `accept-dispatch*`, `accept-verify` |

Known defects that affect correctness here: H3 (notification suppressed and state pre-set before tap),
H4 (verification state lost after Flutter drains the queue), H5 (thread inconsistency), M3 (target choice),
M4 (weak confirmation heuristics), M6 (kill switch / reboot), M7 (dedupe window). Check current status first.

## Workflow
1. **Static trace**: walk one ELIGIBLE offer through every stage and list each gate with file:line.
2. **Unit level** (always allowed): extend `AutoAcceptPolicyTest`, `DispatchAuthorizationPolicyTest`,
   `AcceptanceConfirmationPolicyTest`, `ActionLabelPolicyTest`, `OfferDedupePolicyTest`. Cover:
   duplicate within/after TTL, stale node, foreground conflict, covering window, ambiguous labels,
   expired offer, missing pickup, test-mode block, production-off block, UPI/secure-app block.
3. **Test mode on device** (no real taps): debug build only, with
   `adb shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity --ez auto_accept_test_mode true --es auto_accept_test_scenario <name>`;
   read results via `--ez dump_auto_accept_state true` → logcat `ShyBlackAutoAcceptTest`. Expect
   `gate=blocked`, `dispatch=blocked_by_safety_gate`, `realPlatformActionPerformed=false`.
   Label the results SIMULATED.
4. **Real action** (only with preconditions 1–2 met): see `real-device-testing` §Authorized acceptance.
   Capture screen recording or screenshots before and after, plus the logcat lines
   `detect offerId=…`, `accept-dispatch offerId=…`, `accept-verify offerId=… state=…`.
5. **Latency**: report event→identified, identified→extracted, extracted→decided, decided→persisted
   (`ShyBlackTiming platform=…`), and detect→dispatch and dispatch→verify from log timestamps.
   Give p50/p95 over ≥ 10 samples when available, otherwise list raw samples.
6. **Outcome classification** per attempt: `blocked_by_safety_gate`, `no_action_target`,
   `failed_*` (reason), `gesture_cancelled`, `accepted_confirmed`, `pending_or_not_verified`,
   `action_disappeared_verification_needed`.

## Safety restrictions
- Never bypass Android security: no root, no `input tap` injection into ride apps, no disabling of
  platform anti-automation, no accessibility abuse beyond the declared service.
- Never relax `DispatchAuthorizationPolicy`, the stale-node/window checks, or protected-app checks to
  increase the success rate.
- Never merge test-mode and production code paths in ways that let a test flag cause a real tap.
- Never claim "accepted" from a tap result, a disappearing button, or driver self-report. Only
  independent platform evidence counts: the platform's trip/navigation screen in a screenshot, or a
  `acceptedConfirmed` state backed by that screenshot.
- Never act in payment/UPI apps or when `isUpiProtectionActive()`.

## Validation checklist
- [ ] Preconditions stated (authorization yes/no, policy clearance yes/no).
- [ ] Every attempt listed with outcome and evidence reference.
- [ ] Duplicate and stale-offer scenarios tested (unit at minimum).
- [ ] Target correctness shown: node text/label and bounds, or OCR point and owning window.
- [ ] Latency table with sample count.
- [ ] Results labeled UNIT / SIMULATED / REAL DEVICE.

## Expected deliverables
Pipeline trace, test results, attempt log table, latency metrics, verdict:
`NOT VERIFIED`, `VERIFIED IN TEST MODE ONLY`, or `VERIFIED ON REAL DEVICE (n attempts, m confirmed)`.

## Failure handling
- No genuine offer available: stop at test mode and report `NOT VERIFIED ON REAL DEVICE`.
- Dispatch blocked: report the exact `failed_*` reason. Do not loosen the gate. Diagnose with `debugging-root-cause`.
- Verification inconclusive: record `acceptanceUnverified` and do not upgrade it.

## Example triggers
- "Test whether auto accept works end to end."
- "Measure how fast we tap Match after an Uber offer appears."
- "Auto accept tapped the wrong button."
- "Make sure we never accept the same offer twice."
