# Reliability Audit

## R1 — Failure reason, stage and tap method are dropped when the offer reaches Flutter late (P1, proven in code)

* **Files:** `android/.../database/DetectionStore.kt` `updatePendingAcceptanceState()` (writes the
  new state into the *pending offer JSON* **and** queues a state event with the detail);
  `lib/domain/entities/ride_offer.dart:92` `AcceptanceState.canAdvanceTo` (`this == next` → false);
  `lib/data/repositories/sqlite_ride_offer_repository.dart` `applyNativeState` (returns `ignored`
  and writes no detail when the transition is not allowed).
* **Mechanism:** if Flutter's 1 s poll picks up the pending offer *after* its state changed (e.g.
  ShyBlack UI in background, poll delayed, or a fast block/failure), the offer is inserted already
  in `acceptanceFailed`. The later state events for the same offer (`actionExecuted` with
  `action_method`, then `acceptanceFailed` with `outcome_stage`/`outcome_reason`) are equal or lower
  rank → ignored → their detail is never stored.
* **Observed symptom (REAL DEVICE, History screenshot `screens/detail_83*.png`, local):** ₹83 at
  07:05:06: Native state "Action failed", Outcome "Not accepted", no "What happened" row, Acceptance
  method "No automatic tap — notification for manual action". This combination is exactly what R1
  produces; a recorded safety block would read "Tap blocked by safety check" with a reason.
* **Consequence:** a real safety block, a click refusal and a lost race become indistinguishable
  in History ("Not accepted"), and "No automatic tap" is shown although a tap may have been sent.
  Violates "every failure must have a distinguishable reason".
* **Confirmation still to do:** open the ₹130 (07:14) History entry — it was tapped (`accept-dispatch
  … clicked=true`) and FAILED; if it also shows "No automatic tap", R1 is confirmed on device.
  Not done: the phone was in use (YouTube/ChatGPT) during the audit.
* **Fix:** in `applyNativeState`, when the state is unchanged (or the row is already terminal),
  still merge the detail columns that are currently null (never overwrite, never change state).
  Alternatively include `outcomeStage/outcomeReason/actionMethod` in the pending-offer bridge map.
* **Test:** Dart: insert offer already `acceptanceFailed` → apply `actionExecuted(method=node)` and
  `acceptanceFailed(stage=dispatch_blocked, reason=…)` → reason, stage, method stored; outcome =
  actionBlocked. Existing tests only start from `acceptanceAuthorized`.

## R2 — The 07:05 ₹83 offer: cause unresolved (P1, evidence lost)

* Approved for automatic tap (History "Auto-accept decision: Approved for automatic tap").
* Whether a tap was sent, blocked, or failed cannot be determined: R1 removed the stored reason
  and B7 removed the log. **No defect is claimed for the decision or dispatch logic.**

## R3 — Rapido loading screen after a tap ends verification as UNVERIFIED (P1, measured)

* ₹76 07:55:35: after the click Rapido showed full-screen windows with 11 characters of text
  (two windows), then a 42-character window; 9 verify attempts over 5.6 s → `UNVERIFIED`.
  Earlier "Tap delivered — result unknown" entries (₹68, ₹214 at 07:05/07:07) are the same class.
* **Root cause:** suspected — the verification window (`VerificationRetryPolicy`) ends before
  Rapido's allocation finishes on that screen, and the 11-character screen is neither a confirm nor
  a failure phrase. The text of that screen is unknown (logs carry no screen text by design).
* **Next step:** capture (locally) one post-tap Rapido screen; extend the late-poll window only if
  Rapido's own result appears after 5.6 s. Never mark UNVERIFIED as accepted.

## R4 — Rapido stacked card: fare unreadable for ~20 s with pickup inside the limit (P1, suspected missed offers)

* Window 9719 (overlay, 07:54:53–07:55:31). Rapido 5.104 shows a **stack** ("See 2 more orders",
  button "Accept"). One order in the stack: pickup 2.0 km (≤ 2.8 limit), **fare null** from
  accessibility *and* OCR on every pass (`rapido-fareless-frame-held`, `ocr-assist-fallback
  reason=no-fare`, `detect … farePaise=null … eligibility=rejected`). Other orders of the same
  stack were read correctly (₹34, ₹59, ₹64, ₹76 — the ₹76 was tapped).
* **Impact:** if that order's fare was ≥ ₹75 it was a missed eligible offer. Unknown.
* **Next step:** an automatic local screenshot is armed for the next fare-less Rapido card
  (`screens/fareless_auto_*.png`); with the layout known, extend `FareExtractor` / Rapido card
  parsing with a regression fixture. Fail-closed behaviour (no tap without a fare) must stay.

## R5 — On-device evidence retention (P2, measured) — see PERFORMANCE B7.

## R6 — History wording for verify FAILED vs unknown (P3)

* `OfferOutcome.notAccepted` covers "verification saw failure", "offer stayed" and "legacy row
  with no stage". With R1 fixed most rows gain a stage; the remaining ambiguity is cosmetic.

## Checked and found working (no finding)

| Area | Evidence |
|---|---|
| Duplicate protection | 0 double taps in all captures; duplicate frames recorded `duplicate=true`, `accept-single-flight-*` lines one per offer |
| Stale offers | fare-less and exit frames held, not tapped (`rapido-fareless-frame-held`, `rapido-exit-frame-skipped`) |
| Fare / pickup filters | All ignored/rejected offers in today's History match the ₹75 / 2.8 km settings (₹33, ₹34, ₹38, ₹40, ₹49 ignored; 2.9, 3.0, 3.1, 3.2 km rejected) |
| Platform identification | No cross-platform attribution seen; Uber overlay windows stay `platform=uber` |
| Lost-race classification | FAILED is set only on Rapido's own failure strings (verified present in Rapido 5.104 resources: "Sorry, this order was accepted by another captain", "Order is no longer available", "You missed the order") |
