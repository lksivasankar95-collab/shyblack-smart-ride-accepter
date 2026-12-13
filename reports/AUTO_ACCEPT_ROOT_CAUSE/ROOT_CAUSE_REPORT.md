# Root Cause Report: Rapido ₹108 `blocked_duplicate_action` (AR1)

Date: 2026-12-13. Branch `platform-aware-fixes-1.0.14`. Labels: **UNIT**, **REAL DEVICE** (log evidence only, no taps).

## 1. Reported row (from the owner's History screen)

| Field | Value |
|---|---|
| Platform / fare | Rapido ₹108 (10800 paise) |
| Eligibility / minimum | Eligible / ₹75 |
| Pickup | 1.8 km |
| Auto-accept decision | Approved for automatic tap (`decisionCode=approved`) |
| What happened | `blocked_duplicate_action` (shown as a raw code) |
| Native state | Action failed (`acceptanceFailed`) |
| Acceptance method | "Notification + manual driver action" |
| Acceptance result | Accepted by driver (driver's own report) |
| Confidence | 70 % (`FareExtractor.kt:325`: fare found without a fare keyword) |

## 2. What the code proves about this row

1. The only emitter of `blocked_duplicate_action` is the single-flight refusal in
   `ShyBlackAccessibilityService.dispatchRealAccept` (`ShyBlackAccessibilityService.kt:2258-2272`).
   It calls `recordDispatchBlocked`, which wrote `acceptanceFailed` + stage `dispatch_blocked`
   (before the fix, `:3429`).
2. `dispatchRealAccept` runs only after every decision gate passed (`AutoAcceptPolicy.evaluate`
   approved, real actions authorized, entitlement valid, not test mode). Offer dedupe
   (`store.isDuplicateRecentOffer`, `:1668`) had classified the frame as **not a duplicate**.
   Otherwise there would be no dispatch for a new record.
3. A refusal means `ActionSingleFlightGuard.tryClaim` found a live claim for key
   `rapido|10800` (`ActionSingleFlightGuard.kt:64`). Key = platform + fare only (`:138`).
   A claim is live while `now - lastSeenAt < 60 s`, and every refusal extends `lastSeenAt`.
4. So **an earlier dispatch attempt for some Rapido ₹108 frame held the key within the
   previous 60 s (rolling)**. No tap was sent for this record. The driver accepted by hand.

## 3. Candidate causes, with evidence

| Case | Verdict | Evidence |
|---|---|---|
| A. Genuinely new offer wrongly classified as duplicate | **Possible; by design** | Record identity (fare + label + pickup ±0.3 km, 30 s reappear gap, `OfferDedupePolicy.kt:20,29`) is finer than action identity (fare only, 60 s). A different ₹108 Rapido offer, or a Rapido re-broadcast of the same ride, within 60 s of a previous ₹108 attempt is refused. This is the documented fail-closed cost of D1 (`reports/ENGINEERING_RECOVERY/DUPLICATE_ACTION_INVESTIGATION.md` §2). Not changed: see FIX_DETAILS §4. |
| B. Repeated frame of an already-processed offer | **Proven on the real device today (Uber, same guard)** | `run_20261213_0803/logs/live_logcat_part2.txt` lines 731/752, 852/876 and 899/921: the same card (same fare, pickup 0.0, CONFIRM) gets a second record 7.4 s, 8.1 s and 7.4 s later with `duplicate=false` (the Uber identity includes OCR'd addresses that vary between frames), and is refused with `blocked_duplicate_action` while the first tap is still being verified. The refusal is correct; the History row ("Action failed") was not. |
| C. Lock never released | **Proven defect (code)** | Claims are timed with `SystemClock.elapsedRealtime()` and persisted (`DetectionStore.kt:806`). After a reboot the clock restarts, so a pre-reboot claim stays "live" until uptime passes its timestamp, which can be days. Not this instance: device uptime was 8 days 11 h at 22:03. |
| D. Earlier failed attempt blocks a legitimate retry | **Proven defect (code + device)** | A granted claim was never released when the attempt stopped **before** any tap (`failed_stale_action_node`, `failed_action_label_stale`, `failed_offer_not_stable_or_gone`, `failed_confirmation_stale`, phone call, …). `markDispatched` was not wired, so the status stayed `CLAIMED`. Device: granted → pre-tap block at 10:36:17.370/.868, 11:03:38.112/.675 and 11:39:13.383/14.145 (`live_logcat_part2.txt` 132/136, 599/603, 1319/1325). Each left a 60 s+ lock with no tap sent. |
| E. Two detection sources competing | Covered by B | Node and OCR frames of one card map to one action key (by design). |
| F. Dispatched, verification failed | Not this row | No tap was dispatched for the refused record. |
| G. Platform rejected the action | Not this row | Same reason as F. |
| H. Reporting defects | **Proven (code)** | (1) The refusal was stored as `acceptanceFailed` ("Action failed") although nothing failed: a duplicate was suppressed. (2) The History sheet showed "Acceptance method: Notification + manual driver action" for **every** eligible row with a null stored method (`ride_history_page.dart:471-474`, before the fix). A delivered, unverified automatic tap was therefore labelled manual, and a verified one showed the raw `native-verified`. (3) `blocked_duplicate_action` had no text, so the raw code was shown. |

## 4. Exact root cause

The row was produced by the D1 single-flight guard doing what it was built to do: refusing a
second action for `rapido|10800` while an earlier claim was live. The defects that make
genuine offers lose their automatic tap are in the **claim lifecycle**:

- **D (primary, fixable):** an attempt that sent no tap kept its claim, so every later attempt
  at the same platform + fare was refused for at least 60 s, and longer while frames kept
  arriving.
- **C:** pre-reboot claims could hold a key for days.
- **H:** the refusal was reported as a failed action and the method was always "manual", so
  the History row could not show what really happened.

**Not proven for this specific row:** which earlier attempt held the ₹108 claim (B, D or A). The
logcat buffer for that time has rotated (it starts at 21:55:49 today), and the release build
cannot be read with `run-as`. To settle it, check History for another **Rapido ₹108** row in the
60 s before this one:
- That row shows "Tap sent"/"Tap delivered": case B or A (a tap was already made, and refusing a second one is correct).
- That row shows a "Blocked: …" reason: case D (fixed by this change).
- There is no such row: an earlier refused ₹108 sighting kept extending the hold (D or A).

## 5. Affected files

`android/.../accessibility/ActionSingleFlightGuard.kt`, `android/.../accessibility/ShyBlackAccessibilityService.kt`,
`android/.../database/DetectionStore.kt:806` (claim store, unchanged), `lib/domain/entities/offer_outcome.dart`,
`lib/features/ride_history/ride_history_page.dart`.
