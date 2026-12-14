# Prioritized Fix Plan (awaiting approval — nothing below is implemented)

Order = expected benefit to "no eligible offer missed" per unit of risk.
Each item: one change, its own regression test, Kotlin + Flutter suites, release build with the
QA certificate, install as update (auto-accept is forced OFF by the install and must be re-enabled
by the owner), then REAL DEVICE comparison against the numbers in END_TO_END_LATENCY_AUDIT.md.

| # | Pri | Finding | Change | Files | Risk | Test |
|---|---|---|---|---|---|---|
| 1 | P1 | R1 reason/method lost | `applyNativeState`: when state is unchanged/terminal, fill only NULL detail columns (no state change, no overwrite) | `lib/data/repositories/sqlite_ride_offer_repository.dart` | Low | Dart: record inserted as `acceptanceFailed`, then dispatch + blocked events → reason/stage/method stored, outcome = actionBlocked |
| 2 | P1 | B1 slow window reads | Subtree prefetch on API 33+ (patch `proposed_patches/P1_node_prefetch.diff`) | `ShyBlackAccessibilityService.kt` | Low | Device: `slow-inspection` P50/P95 and `eventToIdentifiedMs` before/after; Kotlin suite |
| 3 | P1 | R4 stacked-card fare unreadable | After a local screenshot shows the layout: extend Rapido card parsing; keep fail-closed | `FareExtractor` / Rapido card parsing | Medium | Kotlin fixture from the anonymised text structure (no addresses) |
| 4 | P1 | B2 post-tap stalls | Skip periodic full pass while verifying the same platform; move verify OCR handling off main | `ShyBlackAccessibilityService.kt`, cadence policy | Medium | JVM cadence-policy test; device event-late during verification |
| 5 | P1 | R3 UNVERIFIED after Rapido loading screen | Capture the post-tap screen; extend late verification only if Rapido's result appears later | `VerificationRetryPolicy`, `AcceptanceConfirmationPolicy` | Low | Kotlin fixture |
| 6 | P2 | B7 log volume | Log `rapido-target` on change only; aggregate L2 per second | `ShyBlackAccessibilityService.kt` | Low | none (log only) |
| 7 | P2 | B5 entitlement #2 | Reuse decision-time result for notification wording only | `ShyBlackAccessibilityService.kt` | Low — touches no authorising check, but is subscription code: **needs explicit approval** | Kotlin: status text unchanged |
| 8 | P2 | B4 repeated OCR | Back-off per window signature after N no-fare results | OCR assist scheduling | Low | Kotlin scheduling test |
| 9 | P2 | B6 extra active-window reads | One `rootInActiveWindow` per pass | `ShyBlackAccessibilityService.kt` | Low | Kotlin suite + device |
| 10 | P3 | B8/B9 polling, per-event writes, God class | EventChannel push; rate-limit bookkeeping; split service | several | Medium–High | Contract tests |

## Measurements still needed (instrumentation, no behaviour change)

* Manual vs ShyBlack: the driver accepts a few offers by hand while L1 is active; compare
  window-added → first input with ShyBlack's window-added → click.
* `EntitlementGate.isValid` duration (one timing line) before any change to #7 / B5(b).
* Main-thread lock wait on `DetectionStore` (time spent entering synchronized getters).

## Platform limitations (not solvable in app code)

* Rapido allocates an order on its server after the tap; "Sorry, this order was accepted by another
  captain" is Rapido's decision. ShyBlack already taps 82–288 ms after the card is first seen.
* Android delivers accessibility events asynchronously; the visual paint time of a card is not
  observable to an accessibility service. `win-added` is the closest available stamp.
* Uber taps are not honoured (UC1, earlier investigations) — unchanged by this plan.
