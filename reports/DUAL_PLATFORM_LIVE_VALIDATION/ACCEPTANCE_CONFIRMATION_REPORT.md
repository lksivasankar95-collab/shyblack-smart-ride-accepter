# Acceptance Confirmation Report

- Window: 2026-12-08 08:26:36 → 08:58:03 IST
- Result: **NOT ATTEMPTED / NOT TESTED** (by design and by fail-safe)

## What was observed
- Every detected offer in the window was recorded as `state=acceptancePending` in the native log
  and shown as **"Awaiting driver"** in the app History.
- Dashboard "ACCEPTED" count remained **0**.
- Diagnostics: `Last dispatch result = not_reached`, `Safety gate result = not_reached`,
  `Auto Accept outcome = PRODUCTION_OFF`.
- Native detection log for all 42 window detections:
  `decision=false gate=not_reached dispatch=not_reached`.

## Why acceptance never occurred
1. **Production auto accept was OFF** (intentional), so `decisionEnabled=false`.
2. Independently, **pickup distance was unavailable for every detection**:
   - `pickupKm=null` on **42 / 42** window detections (Uber 17/17, Rapido 25/25).
   - `AutoAcceptPolicy.evaluate` requires `pickupDistanceAvailable && pickupWithinLimit`, so the
     decision is false even if production were ON.
3. Rapido additionally never resolved an accept-button target (`actionTarget=false`, 0/25), so even a
   true decision could not have produced a gesture (`no_action_target`).

## Confirmation status
- No real platform tap, gesture, or API call was dispatched.
- No offer state transitioned to "Accepted" or "Confirmed".
- The `Acceptance verification = blocked_by_safety_gate` string is an aggregate/last-attempt field;
  the authoritative per-offer evidence (`dispatch=not_reached`, `decision=false`) shows no attempt.

## Verdict
**BLOCKED / NOT TESTED** — acceptance confirmation could not be validated in this build because the
auto-accept decision is unreachable (pickup distance always null) and Rapido has no resolved action
target. Claiming a confirmed acceptance would be false. No acceptance was attempted.
