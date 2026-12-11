# Auto-Click Implementation (1.0.5+7)

Flow (CODE, `ShyBlackAccessibilityService.kt`):
detect → extract fare/pickup → `AutoAcceptPolicy` eligibility → OCR Match target → `dispatchRealAccept` → `settleAndDispatchGesture` (re-capture, `GestureSettlePolicy`) → `executeAcceptGestureOnMain` → `verifyAcceptAction(ocrVerify=true)`.

`executeAcceptGestureOnMain` performs these steps in order:
1. Re-checks authorization: monitoring, secure/UPI state, auto-accept and real-actions flags.
2. Checks the foreground conflict.
3. Applies the **one tap per offerId** guard (`gestureDispatchedOffers`).
4. Checks that Uber's window is still present and contains the point (`DispatchAuthorizationPolicy.gestureWindowStillPresent`).
5. Dispatches one 100 ms tap stroke via `dispatchGesture` (the supported accessibility API).

Never:
- repeated taps;
- re-clicks after an UNVERIFIED result;
- notification actions;
- `input tap` or other injection.

The dispatch time is logged (`accept-dispatch`) and recorded as an acceptance attempt. Verification: see `ACCEPTANCE_CONFIRMATION.md`.

Files changed: see `../THREE_PLATFORM_ACCEPTANCE_AUDIT/IMPLEMENTATION_CHANGES.md`.
