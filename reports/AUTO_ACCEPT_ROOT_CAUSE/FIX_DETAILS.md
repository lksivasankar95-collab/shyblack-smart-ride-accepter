# Fix Details (AR1)

## 1. Files changed

| File | Change |
|---|---|
| `android/.../accessibility/ActionSingleFlightGuard.kt` | `release(key, actionEventId)` (`:103`): removes only the caller's own claim. `isLive` (`:112`): a claim dated more than `holdMs` in the future (from before a reboot) is discarded. A few ms of cross-thread skew is still treated as live. KDoc updated. |
| `android/.../accessibility/ActionClaimLifecyclePolicy.kt` (new) | Pure rules: `releaseAfterBlock(reason)`, `releaseAfterVerification(outcome)`, `blockedState(reason)`, `REFUSED_REASON`. |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | `heldActionClaims` (recordId → key, actionEventId) (`:78`). Set on grant (`:2276`). `recordDispatchBlocked` (`:3429`): the refusal state comes from `blockedState`; the claim is released when `releaseAfterBlock`. `releaseActionClaim` / `markActionClaim` (`:3454`, `:3465`). `markDispatched` is now wired: node click (`:3648`), node exception (`:3688`), gesture cancelled (`:3883`), gesture dispatched (`:3915`). Final verification (`:4077`): release only on FAILED. `SINGLE_FLIGHT_REFUSED_REASON` now aliases the policy constant. |
| `lib/domain/entities/offer_outcome.dart` | Text for `blocked_duplicate_action` (`:207`). New `AcceptanceMethodText.of` (`:269`), which classifies the method from native evidence plus the driver's report. |
| `lib/features/ride_history/ride_history_page.dart` | "Acceptance method" row uses `AcceptanceMethodText.of` (`:470`). |
| `android/app/src/test/.../AutoAcceptRootCauseTest.kt` (new) | 13 Kotlin regression tests. |
| `test/acceptance_method_classification_test.dart` (new) | 9 Dart regression tests. |

Not touched: `functions/*`, `lib/features/subscription/*` and `test/subscription_flow_test.dart`.
Those files carry another session's uncommitted changes.

## 2. Behaviour before → after

| Situation | Before | After |
|---|---|---|
| Granted attempt stopped before any tap (stale node, label changed, call, offer moved, stale confirmation, foreground conflict, not authorized, compliance gate) | Claim kept 60 s+ (rolling): the next new record for the same platform + fare was refused with `blocked_duplicate_action` | Claim released. A later record that passes **every** gate may claim once. |
| Tap delivered (click true / gesture dispatched) | Claim `CLAIMED` (status never updated) | Claim `DISPATCHED`, still held. A second tap is impossible while it is held. |
| Click returned false, exception, gesture cancelled | `CLAIMED` | `DISPATCH_FAILED`, still held (unknown whether a touch landed, so fail closed, no retry) |
| Verification final FAILED (explicit platform failure text) | Held | Released: the platform showed the tap did not take |
| Verification CONFIRMED / STILL_OFFERING / UNVERIFIED | Held | Held (the tap may still be accepted, so it is never repeated) |
| Claim from before a reboot | Held until uptime passed its timestamp (possibly days) | Discarded |
| Refused duplicate in History | Native state "Action failed", raw `blocked_duplicate_action` | Native state "Action blocked". Text: "Not tapped: this offer (same app and fare) already had a tap attempt" |
| Acceptance method | Stored value, or "Notification + manual driver action" for any eligible row (wrong for automatic taps) | From evidence: automatic verified / automatic unverified / automatic not accepted / manual (driver report) / tap + driver report / notification only / none |

## 3. Safety invariants (unchanged, verified by reading the code)

- The action identity is still platform + fare. Pickup and label are still excluded (D1 fail-closed).
- No new tap path. No retry loop. A release only lets a **later frame** go through the full
  `evaluateAndRecord` → `AutoAcceptPolicy` → `dispatchRealAccept` → `executeAcceptAction`/gesture
  re-validation chain. At most one delivered tap per live claim.
- `ComplianceGate`, `automaticAcceptanceEnabled`, test mode forcing `realPlatformActionsAllowed=false`,
  `DispatchAuthorizationPolicy`, entitlement, the call block, stale-node/window/freshness checks,
  the fare/pickup/confidence filters and fail-closed on missing pickup are all untouched.
- `release` cannot remove another attempt's claim (it checks `actionEventId`). The refusal reasons
  `blocked_duplicate_action` and `failed_duplicate_dispatch_suppressed`, plus unknown or empty
  reasons, never release.
- A driver report is never shown as an automatic acceptance. An approved decision is never shown
  as a tap (Dart tests 11/12).

## 4. Deliberately NOT changed

**Case A (two different offers, same platform and fare, within 60 s after a delivered tap)** is still
refused. Making the action key pickup-aware would reopen D1: one card read as two pickups by
node and OCR could get a second physical tap. That trade-off belongs to the owner, and no device
evidence was available to settle it. Such offers are still detected, recorded, notified and
highlighted.

## 5. Intentional behaviour changes (CLAUDE.md rule 10)

1. A pre-tap failure or a verified FAILED no longer locks the platform + fare for 60 s.
2. The native state for a single-flight refusal is `actionBlocked`, not `acceptanceFailed`.
   Both are terminal. Dart maps both with stage `dispatch_blocked` to `OfferOutcome.actionBlocked`.
3. The History "Acceptance method" text is now derived from evidence.
