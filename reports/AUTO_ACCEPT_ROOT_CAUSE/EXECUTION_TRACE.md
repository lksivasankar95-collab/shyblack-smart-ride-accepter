# Execution Trace

## 1. Static path for one Rapido offer (line numbers after the fix)

| # | Stage | Code | Gate / effect |
|---|---|---|---|
| 1 | Frame → text/OCR | `ShyBlackAccessibilityService` event + 800 ms tick | Rapido action node or OCR gesture target |
| 2 | Signature dedupe | `evaluateAndRecord` (`signatureDedupe.isDuplicate`) | identical text in 20 s dropped |
| 3 | Fare / pickup | `OfferEvaluator.evaluate`; `FareExtractor.kt:322-326` | ₹108, conf 0.70; pickup 1.8 km |
| 4 | Record identity | `OfferIdentity.forDetection` (`:1652`) | Rapido: platform + fare + action label |
| 5 | Offer dedupe | `store.isDuplicateRecentOffer` (`:1668`) → `OfferDedupePolicy.findMatch` | same key, pickup within 0.3 km, seen within 30 s |
| 6 | Decision | `AutoAcceptPolicy.evaluate` | ELIGIBLE, pickup ≤ max, enabled, authorized, entitlement → approved |
| 7 | Early dispatch | `earlyDispatch` (`:1877`) → `dispatchRealAccept` (`:2244`) | |
| 8 | **Single-flight** | `actionGuard.tryClaim(rapido|10800)` (`:2258`) | live claim → **Refused** → `recordDispatchBlocked(blocked_duplicate_action)` |
| 9 | Dispatch (node) | `executeAcceptAction` | compliance, authorization, call, foreground, refresh, package, actionable, label → `ACTION_CLICK` |
| 9' | Dispatch (gesture) | `settleAndDispatchGesture` → `confirmLabelThenTap` → `executeAcceptGestureOnMain` | settle, window, freshness → `dispatchGesture` |
| 10 | Verify | `verifyAcceptAction` / `completeVerify` | CONFIRMED / FAILED / STILL_OFFERING / UNVERIFIED |
| 11 | Records | `updatePendingAcceptanceState` → state events → Flutter `offers_controller` | History row |
| 12 | History labels | `OfferOutcomeX.of`, `OutcomeReasonText.describe`, Acceptance method row | |

For the ₹108 row the path ended at step 8.

## 2. Timestamped REAL DEVICE traces (2026-12-13, Uber, same guard)

Source: `reports/USB_E2E_LIVE_20261213/run_20261213_0803/logs/live_logcat_part2.txt` (gitignored, local).

### Case B: the same card split into two records

```
11:24:37.671 accept-single-flight-granted offerId=a5dd1967 platform=uber farePaise=13294
11:24:37.701 detect offerId=a5dd1967 pickupKm=0.0 duplicate=false decision=true dispatch=real_action_dispatched
11:24:39.646 accept-dispatch offerId=a5dd1967 action=CONFIRM path=gesture dispatched=true
11:24:39.595-42.653 reevaluate … claimed=false   (frames matched as duplicates)
11:24:45.757 accept-single-flight-refused offerId=b33ccdd8 farePaise=13294 heldBy=6ca03d3f heldStatus=CLAIMED
11:24:45.762 accept-dispatch-blocked offerId=b33ccdd8 reason=blocked_duplicate_action
11:24:45.767 detect offerId=b33ccdd8 pickupKm=0.0 duplicate=false        (new record, same card)
11:24:47.847 accept-verify offerId=a5dd1967 outcome=UNVERIFIED final=true
```
The same pattern appears at 11:11:33→11:11:40 (₹131.07) and 11:28:27→11:28:34 (₹132.94).
`heldStatus=CLAIMED` after a delivered tap shows `markDispatched` was not wired.

### Case D: claim kept after a pre-tap block (no tap sent)

```
10:36:17.370 accept-single-flight-granted offerId=5d253b9f farePaise=20432
10:36:17.868 accept-dispatch-blocked offerId=5d253b9f reason=failed_confirmation_stale:ageMs=479363558
11:03:38.112 accept-single-flight-granted offerId=27b3ab90 farePaise=13038
11:03:38.675 accept-dispatch-blocked offerId=27b3ab90 reason=failed_confirmation_stale:ageMs=135
11:39:13.383 accept-single-flight-granted offerId=d5004556 farePaise=13286
11:39:14.145 accept-dispatch-blocked offerId=d5004556 reason=failed_offer_not_stable_or_gone
```
Before the fix, each of these left `uber|<fare>` locked for ≥ 60 s, although nothing was tapped.

### The ₹108 Rapido event itself

**No log evidence.** The device buffer starts at 21:55:49. No local capture contains a Rapido
`farePaise=10800` decision with `minimumPaise=7500`. The only Rapido ₹108 line found
(07:57:28, `reports/USB_E2E_LIVE_20261213/logs/live_logcat.txt:337`) is a different offer
(minimum ₹42, pickup 1.3 km, manual mode). A live capture was started for this session:
`reports/AUTO_ACCEPT_ROOT_CAUSE/logs/live_logcat_session.txt` (gitignored). It recorded
0 ShyBlack lines during the session.

## 3. Trace after the fix (UNIT, `AutoAcceptRootCauseTest`)

```
t=0      tryClaim(rapido|10800)              → Granted(e1)
t=0.5s   recordDispatchBlocked(failed_stale_action_node)
         → ActionClaimLifecyclePolicy.releaseAfterBlock = true → release(e1) → claim removed
t=2s     tryClaim(rapido|10800) (next record) → Granted(e2)   [before fix: Refused heldBy=e1]
t=2.4s   click delivered → markDispatched(e2, true) → status DISPATCHED
t=3s     tryClaim(rapido|10800)              → Refused heldBy=e2 heldStatus=DISPATCHED
verify FAILED   → release(e2);  verify UNVERIFIED/STILL_OFFERING/CONFIRMED → claim kept
```
New log lines on the device: `accept-single-flight-released offerId=… key=… released=… why=…`.
