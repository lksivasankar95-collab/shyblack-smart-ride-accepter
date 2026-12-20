# State model: canonical offer outcome (Phase 1)

Date: 2026-12-12. Evidence level: **UNIT**. Nothing here was run on a device.

## 1. Two layers, one source

| Layer | Where | Who writes it | Meaning |
|---|---|---|---|
| Native lifecycle state | `offers.acceptance_state` (`AcceptanceState`) | Kotlin `AcceptanceLifecycle` via durable state events | What native code did. Forward-only. Unchanged by this work |
| Canonical outcome | `OfferOutcome` (`lib/domain/entities/offer_outcome.dart`) | Derived only, never stored | What the user is told. Computed by `OfferOutcomeX.of(offer, now)` |

Every user-facing count and label calls `OfferOutcomeX.of`, so none of them can disagree. That covers dashboard cards (`DashboardStats.fromOffers`), history rows, the detail sheet, the monitoring "recent" list and the diagnostics export.

The driver's own report (`driver_confirmation`) is shown on its own as **"Your report"**. It no longer fills the status line. That status line used to read "Awaiting driver" for every untouched row; this was defect U1.

## 2. Outcomes

The mission states are required by the brief. The extras are documented additions the brief allows.

| Outcome (code) | Kind | Label shown | Derived from | `tapSent` |
|---|---|---|---|---|
| DETECTED | mission | Detected | idle/offerDetected/unknown with no fare | no |
| PARSED | mission | Fare read | fareExtracted/fareValidated, or offerDetected/unknown with a fare | no |
| ELIGIBLE | mission | Eligible — no tap sent | eligible, driverActionRequired/acceptancePending/eligible, within 2 min, no driver report | no |
| INELIGIBLE | mission | Not eligible | rejected/ineligible, or eligibility ≠ eligible | no |
| ACTION_AUTHORIZED | extra | Approved — tap not yet sent | acceptanceAuthorized, ≤ 2 min | no |
| ACTION_BLOCKED | mission | Tap blocked by safety check | actionBlocked, **or** acceptanceFailed with stage `dispatch_blocked` | no |
| ACTION_SIMULATED | extra | Simulated — no tap sent | actionSimulated (test mode) | no |
| ACTION_DISPATCHED | mission | Tap sent | actionAttempted, ≤ 2 min since attempt | **yes** |
| ACTION_FAILED | extra | Tap could not be delivered | acceptanceFailed with stage `dispatch` (click returned false, gesture cancelled or not dispatched, exception) | no |
| PLATFORM_RESPONSE_PENDING | mission | Tap delivered — awaiting app | actionExecuted, ≤ 2 min since attempt | **yes** |
| ACCEPTED_CONFIRMED | mission | Accepted (app confirmed) | acceptedConfirmed (written only by native verification) | **yes** |
| NOT_ACCEPTED | mission | Not accepted | acceptanceFailed with stage `verification`, or a legacy failed row with no stage | no |
| OFFER_EXPIRED | mission | Offer expired | expired; eligible pending past 2 min; authorized never dispatched past 2 min | no |
| VERIFICATION_UNKNOWN | mission | Tap delivered — result unknown | acceptanceUnverified from native verification; actionExecuted/actionAttempted past 2 min | **yes** |
| DUPLICATE | extra | Duplicate | duplicate | no |
| DRIVER_REPORTED_ACCEPTED | extra | You reported accepting | driver said "I accepted", no native evidence | no |
| DRIVER_DISMISSED | extra | You dismissed | driver said "Not this one" | no |

The 2-minute window is `RideOffer.driverActionWindow`, the existing value. It is measured from `acceptance_attempted_at`, or from `detected_at` when that is absent.

Rules this model enforces (each one is tested in `test/offer_outcome_test.dart` or `test/outcome_persistence_test.dart`):

1. **"Eligible" never means accepted or tapped.** ELIGIBLE has `tapSent == false`. The dashboard caption is "Passed fare checks — not acceptance". The detail sheet says "Eligible (fare checks passed — not an acceptance)".
2. **A dispatched tap is never acceptance.** actionAttempted and actionExecuted map to ACTION_DISPATCHED, PLATFORM_RESPONSE_PENDING or VERIFICATION_UNKNOWN, never ACCEPTED_CONFIRMED, at any clock time.
3. **Only native verification yields ACCEPTED_CONFIRMED.** A driver report yields DRIVER_REPORTED_ACCEPTED, which counts neither as Accepted nor as Tap sent.
4. **Five things no longer collapse into "Action pending".** Authorized, blocked, dispatched, delivered and verification-unknown each have their own outcome and label (L5/U2).
5. **No label names a platform as verifier.** The "Verified by Uber" caption was removed (L7), and a test scans `lib/` so it cannot return.
6. **Reasons are never invented.** A failed row with no recorded stage shows "Not accepted" with no reason line. Unknown reason codes are shown verbatim.

## 3. Native lifecycle transitions (unchanged; now pinned by a shared table)

`test/fixtures/lifecycle_transitions.json` lists all 31 allowed pairs out of the 10×10 matrix. Two tests read it:

- `ContractFixtureTest.everyLifecycleTransitionMatchesTheSharedTable` (Kotlin, 100 pairs against `AcceptanceLifecycle.canTransition`)
- `test/lifecycle_contract_test.dart` (Dart, 100 pairs against `AcceptanceStateX.canAdvanceTo`)

Rules: moves go forward only, by rank. Terminal states (actionBlocked, actionSimulated, acceptanceFailed, acceptedConfirmed) are never left. acceptedConfirmed is reachable only from actionExecuted or acceptanceUnverified.

**Amendment 2026-12-19 (driver-accept confirmation):** a new terminal state `driverAcceptedConfirmed` (rank 80) records that the DRIVER accepted by hand and the platform's own screen confirmed it (native `ManualAcceptancePolicy`). It is reachable only from driverActionRequired, actionBlocked, actionSimulated, actionExecuted or acceptanceUnverified. actionBlocked and actionSimulated stay terminal for ShyBlack's own action; their only exit is this driver state. It never follows or replaces acceptedConfirmed or acceptanceFailed, and acceptedConfirmed still requires ShyBlack's delivered action. Fixture: `test/fixtures/lifecycle_transitions.json` (11 states).

| Rank | State |
|---|---|
| 10 | driverActionRequired |
| 20 | acceptanceAuthorized |
| 30 | acceptancePending |
| 40 | actionAttempted |
| 50 | actionBlocked\*, actionSimulated\*, actionExecuted |
| 60 | acceptanceUnverified |
| 70 | acceptanceFailed\* |
| 80 | acceptedConfirmed\* |

\* terminal

## 4. Driver report vs native state (S1 fix)

`SqliteRideOfferRepository.updateDriverConfirmation` now reads the current state in a transaction:

- **Rank ≤ 30** (nothing native has happened yet): previous behaviour. The state becomes acceptanceUnverified (accepted) or dismissed, with method `driver-reported`.
- **Rank > 30** (native attempted, delivered, blocked, failed, unverified or verified): only `driver_confirmation` and `acceptance_result` are written. `acceptance_state`, `acceptance_method` and `confirmation_at` stay as native left them. A verified acceptance stays verified, and a delivered tap can still be confirmed by a later native verification event.

The detail sheet also hides "I accepted in app" when the outcome is ACCEPTED_CONFIRMED.

## 5. Behaviour changes (intentional, stated)

| Change | Before | After |
|---|---|---|
| History / monitoring status line | `driverConfirmation.label` ("Awaiting driver") | `OfferOutcome.label` |
| `DriverConfirmation.pending` label | "Awaiting driver" | "No report from you" |
| Dashboard 3rd card | "Ignored" | "Tap sent". The ignored count moved into the Detected caption |
| Dashboard Accepted caption | "Verified by Uber" | "Confirmed by the ride app" |
| Dashboard Eligible caption | "At or above minimum" | "Passed fare checks — not acceptance" |
| Detail sheet | "Acceptance state" (collapsed) | "Outcome", "What happened", "Auto-accept decision", "Pickup distance", "Tap method", "Verification", "Native state", "Your report" |
| Driver report on a native-owned row | overwrote native state (S1) | recorded beside native state |

`resolvedAcceptanceState()` is unchanged; existing tests still rely on it. The UI no longer uses it for labels.
