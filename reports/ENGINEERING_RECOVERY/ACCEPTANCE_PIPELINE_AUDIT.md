# Acceptance Pipeline Audit

Scope: offer detected → eligibility → safety authorization → dispatch → execution → platform
response → independent verification → persistence → Flutter. Code at `6102402` + working tree.
No real taps were sent during this task (test mode ON, real actions OFF, production auto-accept OFF).

## 1. Pipeline map (code-verified)

| Stage | Where | Notes |
|---|---|---|
| Eligibility | `OfferEvaluator.evaluate` | fare ≥ minimum (paise), pickup ≤ max; missing pickup or ambiguous fare never auto-accepts (fail closed) |
| Decision | `AutoAcceptPolicy.evaluate` | needs decisionEnabled, not duplicate, not expired, action target present, real actions authorized |
| Safety authorization | `AutoAcceptPolicy.realActionsAuthorized`, `ComplianceGate`, `PlatformInteractionPolicy` (Uber fixed MANUAL) | test mode forces real actions false |
| **Single-flight claim (NEW)** | `dispatchRealAccept` → `ActionSingleFlightGuard.tryClaim` | one claim per platform + fare; durable; refusals recorded |
| Dispatch re-validation | `executeAcceptAction` / `settleAndDispatchGesture` | monitoring, secure/UPI, phone call, foreground platform, node refresh, node package, visible/enabled/clickable, label recheck; gesture: settle + ≤100 ms freshness |
| Execution | `performAction(ACTION_CLICK)` (node) or `dispatchGesture` (OCR target) | logs `accept-dispatch … path=node|gesture` |
| Verification | `verifyAcceptAction` → `AcceptanceConfirmationPolicy.classify` | a11y text, OCR fallback; CONFIRMED only from the offer window or a window first seen after the tap (N20); retries up to 60 s |
| Persistence | `DetectionStore.updatePendingAcceptanceState` (durable state events, stage/reason/method/verification fields) | Flutter acks after commit (H4) |
| Flutter | `NativeDetection` → `insertIfNew`, `applyNativeState`; `OfferOutcome.of`; `DashboardStats` | "Tap sent" counts only dispatched states; "Accepted" only `acceptedConfirmed` |

## 2. Outcome vocabulary (requirement → existing state)

| Required | Native state / Dart outcome | Counted as tap? | Counted as accepted? |
|---|---|---|---|
| TAP_SENT | `actionAttempted`/`actionExecuted` → `actionDispatched` / `platformResponsePending` | yes | no |
| PLATFORM_CONFIRMED | `acceptedConfirmed` (native verification only) → `acceptedConfirmed` | yes | **yes (only this)** |
| PLATFORM_REJECTED | `acceptanceFailed` + stage `verification` → `notAccepted` | yes | no |
| TIMED_OUT | `actionExecuted` past the response window, or `acceptanceUnverified` → `verificationUnknown` | yes | no |
| UNKNOWN | `verificationUnknown` | yes | no |
| Blocked (incl. NEW duplicate refusal) | `acceptanceFailed` + stage `dispatch_blocked` → `actionBlocked` | **no** | no |

- ShyBlack's own windows are excluded from inspection (`isSelfPackage`/`isSelfWindowTitle`), so its own screen can never be read as confirmation.
- An attempted action is never counted as accepted (`OfferOutcomeX.isPlatformVerified`).
- "Independent" means the platform's own UI, read by ShyBlack. It is **not** server-side confirmation from Rapido, Uber or Ola; no such API is available. Reports must say "software-verified", not "platform-confirmed by server".

## 3. Why earlier attempts did not reliably produce confirmed acceptance (evidence-based)

| Platform | Finding | Evidence | Status |
|---|---|---|---|
| Uber | Android delivers the taps (`input_interaction`); Uber ignores them, 0/17 | `UBER_INPUT_INVESTIGATION/`, known issue N4 | External; Uber fixed to MANUAL. **Not bypassed and must not be** |
| Rapido | 9 node taps → 5 accepted by Rapido, 3 software-verified, 0 false CONFIRMED; one offer got **two** taps (D1) | `MASTER_ENGINEERING_AUDIT/`, `DUPLICATE_TAP_INCIDENT/` | D1 fixed in this recovery (UNIT); verification gaps below |
| Ola | 0 observations (account under review) | N11 | NOT VERIFIED |

Remaining verification weaknesses (not changed here):
- **S3 (OPEN, deliberately not changed):** FAILED is read from every platform window. An existing test (`ConfirmationWindowPolicyTest.oldScreenStillReportsFailure`) encodes this as intended: an old-screen failure counts. A change was tried and **reverted** because it broke that intended behaviour and the S3 device instance is unproven. Neither choice can over-claim acceptance.
- **F2 (OPEN):** `action_method` can be missing for a record whose detection is ingested with an already-advanced state.
- **U5 (OPEN):** confirmation phrases are English plus one Tamil token only.

## 4. Changes in this recovery affecting the action path

1. `ActionSingleFlightGuard` wired (D1, see `DUPLICATE_ACTION_INVESTIGATION.md`).
2. Native identity for Rapido/Ola unified with Dart; dedupe adds a pickup-compatibility rule.
3. U4: `ActionLabelPolicy.labelForNode`. A node labelled "Accept" in both text and description is now recognised (it was rejected as "accept accept"). This can **add** an action target where there was none. The strict allowlist and the negative-word rule are unchanged (UNIT: `nodeLabelStaysStrict`).
4. O1: test-mode decisions reach history with their real gate result (`actionBlocked`). Not counted as taps.

## 5. Platform authorization (Phase 3 requirement)

- No official authorization from Rapido, Uber or Ola for automated acceptance was found in the repository or provided.
- `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true` reflects the **owner's own decision of 2026-12-11**, not platform permission.
- Google Play policy restricts autonomous Accessibility actions by apps that are not accessibility tools (`MASTER_ENGINEERING_AUDIT/`).

Per this task's rules, automated acceptance is therefore classified **BLOCKED (no platform authorization)** for all three platforms in `PLATFORM_COMPATIBILITY_MATRIX.md`. The legitimate user-confirmation workflow already exists:
- MANUAL mode: detect and filter, then a green highlight on the real accept control;
- the eligible-offer notification with an "Open <platform>" action;
- the driver taps the control themself.

Whether to set the build-level gate back to `false` is an **owner decision**. It was not changed silently; it is listed in `FINAL_VERDICT.md`.
