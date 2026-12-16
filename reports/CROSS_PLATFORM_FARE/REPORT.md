# Cross-platform fare arbitration (biggest fare wins)

Date: 2026-12-16. Status: UNIT / SIMULATED only. Not built, not installed, not seen on a real device.

## Request

When Uber, Ola and Rapido show orders at the same time, auto-accept only the order with the biggest fare.
Before this change there was no such logic. Each platform was decided on its own, so two apps could each get a tap.

## Change

`accessibility/CrossPlatformFareArbiter.kt` (new) runs at the dispatch boundary (`dispatchRealAccept`), after an offer
has passed every existing filter. It can only stop or delay a tap, never start one.

| Situation at tap time | Result | History text |
|---|---|---|
| Another app shows an eligible, higher fare (seen in the last 2.5 s) | Not tapped (`blocked_higher_fare_other_platform`) | "Not tapped: another app showed a higher fare at the same time" |
| Another app's order is being accepted (10 s lock) | Not tapped (`blocked_other_platform_accepting`) | "Not tapped: another app's order was being accepted" |
| Another app shows an order that has not been read yet | Wait once for 400 ms, then decide again | - |
| Otherwise (including equal fares: first one) | Tap as before | - |

- An ineligible higher fare (below minimum, pickup too far, expired) does not block a lower eligible one.
- The 10 s lock is released at once if the winner stops before any tap.
- Same-platform rules (single-flight guard, Rapido multi-card) are unchanged.
- Test mode / simulated dispatch is unchanged.
- Both new reasons are recorded as ACTION_BLOCKED (nothing tapped), not ACCEPTANCE_FAILED.
- Logcat `ShyBlackDiag` lines `fare-arbiter hold|outbid|locked|proceed-after-hold`, with numbers and platform names only.

## Known limits

- If a higher order appears after the lower one was already tapped, the lower one is kept (one ride at a time).
- If the other app's offer needs OCR and takes longer than 400 ms to read, the first offer proceeds.

## Files

- New: `CrossPlatformFareArbiter.kt`, `CrossPlatformFareArbiterTest.kt` (11 tests), `test/cross_platform_fare_reason_test.dart` (2 tests)
- Changed: `ShyBlackAccessibilityService.kt` (+75), `ActionClaimLifecyclePolicy.kt`, `lib/domain/entities/offer_outcome.dart` (+6)

## Tests (UNIT)

- Kotlin `:app:testDebugUnitTest`: 643/643, 64 suites, 0 failures, errors or skips.
- Flutter `flutter test`: 385/385. `flutter analyze`: no issues.
