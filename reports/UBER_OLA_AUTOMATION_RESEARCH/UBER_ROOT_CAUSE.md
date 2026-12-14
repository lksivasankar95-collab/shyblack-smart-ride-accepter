# Uber Root Cause — why automatic Match/Confirm taps never take effect

Device: Motorola ZN5224DQ2V, API level 37 (`ro.build.version.sdk`), `com.ubercab.driver` **4.608.10001 → 4.609.10002**.
All evidence below is **REAL DEVICE** logcat already saved under `reports/` and `evidence/` (12-08 … 12-13).

## Flow (Uber)

1. **Detection.** The event or 800 ms tick sees the `com.ubercab.driver` window. The tree text is blind (the card text is absent), so the OCR fallback runs: `OcrIdleGate` re-checks text-blind Uber windows every 1.5 s (U1), and `OcrTargetSelector` crops the card (U2).
2. **Parse.** `UberOrderDetectionEngine` plus `FareExtractor` (Uber fare selector, `RupeeMisreadRecovery`), with pickup from `UberPickupTokens`.
3. **Eligibility.** `AutoAcceptPolicy`: minimum fare, max pickup km, test mode, switch, entitlement and ComplianceGate.
4. **Target.** There is no node, so a **gesture target** comes from the OCR bounds of "Match"/"Confirm" (`MatchButtonBounds`), then `GestureSettlePolicy` and a label re-check (`confirmLabelThenTap`).
5. **Dispatch.** `DispatchAuthorizationPolicy` re-validates, the single-flight claim is taken, the floating panel is hidden (U8), then `dispatchGesture`.
6. **Verify.** `AcceptanceConfirmationPolicy` makes up to 10 passes (a11y plus OCR) and reports CONFIRMED / STILL_OFFERING / FAILED / UNVERIFIED.

## Where it fails: answers to the seven questions

| # | Question | Finding | Evidence |
|---|---|---|---|
| 1 | Accessible clickable node? | **No.** The screen is one `com.uber.rib.core.compose.root.UberComposeView`. Card text is not exposed (detection needs OCR), and no Match/Confirm node exists | `evidence/dual_platform_20261208_081958/uber_foreground.xml` (98 Uber nodes, 3 with text, none for Match/fare/km); FINAL_VERDICT 2026-12-13 §U1 ("Uber's card text is not in the tree") |
| 2 | Custom-drawn control? | **Consistent with yes.** A Compose surface whose semantics are not exposed to accessibility services. The exact mechanism (no semantics vs `accessibilityDataSensitive`) is **not proven** | same dump |
| 3 | Metadata changes between states? | **Not measurable.** No node exists in any state | — |
| 4 | ACTION_CLICK "succeeds" without acceptance? | **Not applicable.** No node, so ACTION_CLICK is never used on Uber. Every Uber attempt is `path=gesture` | all 9 dispatched Uber taps are `path=gesture` |
| 5 | Different window or interaction model? | The gesture lands in Uber's own window (`accept-gesture-completed`). Coordinates come from OCR of the visible "Match"/"Confirm" label, re-checked just before the tap. The **ShyBlack overlay as cause is ruled out**: U8 (panel hidden during taps) was installed 11:21, and the 12:14:09 tap still ended STILL_OFFERING | `install_u8.txt` 11:21:48; trace 12-13 12:14:08–16 below |
| 6 | Documented Uber restriction? | No Uber driver-terms text naming accessibility or auto-accept tools was found. Press reports say Uber considers third-party auto-accept apps a violation of its terms and community guidelines (The Hustle, citing Business Insider). The Rider project's author reports Uber "block[s] synthetic clicks" | sources below |
| 7 | App-version specific? | Same result on 4.608.10001 (12-08) and 4.609.10002 (12-13). Older versions not tested | logs |

### Outcome of every Uber tap claim on record

17 single-flight grants:

| Result | Count |
|---|---|
| Gesture dispatched and completed → final **STILL_OFFERING** (card still on screen after 10 verify passes) | 5 |
| Gesture dispatched and completed → final **UNVERIFIED** | 4 |
| **CONFIRMED** | **0** |
| Stopped before the tap by safety checks (`failed_target_changed_before_dispatch` 3, `failed_final_capture` 2, `failed_confirmation_stale` 2, `failed_offer_not_stable_or_gone` 1) | 8 |

Earlier sessions: 17/17 ignored (N4). The driver's own finger tap on the same cards worked.

Example trace (12-13, build U12):

```
12:14:08.344 accept-single-flight-granted
12:14:09.929 accept-dispatch path=gesture dispatched=true
12:14:10.298 accept-gesture-completed
12:14:11.185 … 12:14:14.041 accept-verify outcome=STILL_OFFERING attempts 0–5 (OCR)
12:14:16.897 accept-verify outcome=UNVERIFIED final=true attempt=9
```

## Root cause

**PROVEN (REAL DEVICE):** Uber Driver receives ShyBlack's accessibility gestures at the Match/Confirm position but does not act on them. A human touch on the same card does work.

**NOT PROVEN:** how Uber tells the two apart. Android marks accessibility-injected input differently from hardware touches, and Uber exposes no accessibility semantics for the card, but Uber's code is not visible to us.

**Not a ShyBlack bug.** Detection, targeting, authorization and delivery all completed.

## What can and cannot be done

- **Cannot (refused):** Shizuku, ADB or root input injection, disguising gestures as hardware touches, or any other way around Uber ignoring the input. These defeat a platform restriction (the task's Phase 3 and 6, and `CLAUDE.md` rules 6 and 7).
- **No official route found:** Uber publishes no driver-side auto-accept API or setting for third-party apps.
- **Done (UC1):** after 3 Uber taps that Uber left on screen, ShyBlack stops sending Uber taps and tells the driver to accept by hand, instead of tapping every offer forever. See IMPLEMENTATION_DETAILS.md.

## Sources

- [The third-party apps Uber and Lyft are trying to kill — The Hustle](https://thehustle.co/news/the-third-party-apps-uber-and-lyft-are-trying-to-kill)
- [Uber developer terms of use](https://developer.uber.com/docs/drivers/terms-of-use) (API terms; not driver terms)
- Rider repository, `app/java/com/ride/accepter/engine/TapActuator.java` (author comment)
