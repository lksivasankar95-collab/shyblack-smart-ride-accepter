# Three-Platform Acceptance Audit — ROOT CAUSE

Date: 2026-12-11 · Build audited: **1.0.5+7** (installed on device, SHA-256 `4d779d79…8338423`) · Auditor: Claude Code
Evidence labels: **CODE** (traced in source), **UNIT** (JVM test), **REAL DEVICE** (moto g57 power, ZN5224DQ2V, Android 17).

> Disclosure on ordering. The request to audit before changing code arrived while the previous task
> ("Uber actual Match button fix") was already being built. Three changes made for that task are therefore
> already in 1.0.5: the gesture settle check (`GestureSettlePolicy`), OCR-based acceptance verification,
> and the notification label rename. No code was changed after this audit request arrived. This report
> audits 1.0.5 as installed, and states, for each finding, whether it was present in 1.0.4.

## 0. Shared execution path (all three platforms) — CODE

All paths below are under `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/`.

| Stage | Function (file:line) | What it does |
|---|---|---|
| Offer detected | `onAccessibilityEvent` → `handleAccessibilityEvent` (`accessibility/ShyBlackAccessibilityService.kt:190,199`), plus the 800 ms tick | An event from a ride-app package, or the tick, triggers `captureScreen` (:448) |
| Offer screen identified | `inspectRelevantWindows` (:1964) | Enumerates a11y windows. A window is attributed to a platform only by its package (`RidePlatform.fromPackage`). ShyBlack's own windows and protected payment apps are excluded |
| Text source A: node tree | `collectText` (:2822) | Collects the platform window's text. A Match/Confirm/Accept control is captured as an `AccessibilityNodeInfo` only if it is visible, enabled and clickable (or has such an ancestor that contains the label, `clickableAncestor` :2796) |
| Text source B: OCR | `tryOcrFallback` (:875) → `OcrTargetSelector.select` (`accessibility/WindowSelectionPolicy.kt:79`) | Screenshot cropped to the **platform's own window bounds**, with ShyBlack windows masked, then ML Kit OCR |
| Offer parsed | `OfferEvaluator.evaluate`; Uber also uses `UberOrderDetectionEngine.extract` | Fare (paise), pickup distance, action label |
| Eligibility | `AutoAcceptPolicy` + `PickupDistancePolicy` + minimum fare | Fails closed on missing pickup or an ambiguous fare |
| Button identified | Node: the captured clickable node. OCR: `findOcrActionTarget` (:1059) | OCR matches whole **lines** against the strict allowlist (`ActionLabelPolicy.labelFor`). More than one qualifying line means ambiguous, so no target |
| Click dispatched | `dispatchRealAccept` (:1718) → node `executeAcceptAction` (:2388, `performAction(ACTION_CLICK)` :2459) **or** gesture `settleAndDispatchGesture` (:1850) → `executeAcceptGestureOnMain` (:2568, `dispatchGesture` :2624) | One of two mutually exclusive call sites per record (:1500 early, :1630 late; `earlyDispatch -> Unit`) |
| Acceptance verified | `verifyAcceptAction` (:2709) → `completeVerify` (:2751) → `AcceptanceConfirmationPolicy.classify` | Text from the platform's own window only (M4). Result is CONFIRMED / STILL_OFFERING / FAILED / UNVERIFIED. Only CONFIRMED maps to `ACCEPTED_CONFIRMED` (`AcceptanceLifecycle.kt:113`) |

### Notification actions — CODE, applies to all platforms

`service/NotificationHelper.kt`:
- The eligible-offer notification (`showEligibleOffer` :127) has two actions:
  - :162 `rideAppIntent` (:174), which is `packageManager.getLaunchIntentForPackage(...)` wrapped in `PendingIntent.getActivity`. It **only opens the ride app**.
  - :163 "Details", which opens ShyBlack (`openAppIntent` :198).
- The status notification actions (:106–:119) are Pause, Resume and Stop, sent to ShyBlack's own service (`MonitoringActions`).
- A repository-wide search for `PendingIntent.send` or `.send()` outside NotificationHelper finds **no matches**. No code sends, clicks or reads ShyBlack's notification actions.
- `inspectRelevantWindows` excludes ShyBlack's own windows, and the shade is not a ride-app package, so a notification can never become a click target.
- **Defect (present in ≤1.0.4, corrected in 1.0.5):** the launch action was labelled **"Match in Rapido/Uber/Ola"**. That is visible in the REAL DEVICE screenshot `reports/FINAL_RELEASE_LIVE_TEST/live/shots/060834.png`. The label implied the action accepts the ride. It never did; it only launched the app. 1.0.5 labels it "Open <platform>".

### Fixed or stale coordinates — CODE

- There are no hard-coded tap coordinates. The only coordinate source is the OCR line bounding box plus the crop offset (`findOcrActionTarget` :1059).
- **Defect (≤1.0.4, corrected in 1.0.5):** the OCR coordinates came from the single detection frame and were tapped about 25–45 ms later with no re-check. If that frame was captured while Uber's card was still sliding in, the tap used **stale coordinates**. REAL DEVICE evidence: for the ₹92.78 offer, OCR placed Match at y=2267; the settled button is at y≈2225.
- 1.0.5: `settleAndDispatchGesture` re-screenshots the same crop and requires the following (`GestureSettlePolicy.decide`):
  - the same single label;
  - the same position within 8 px;
  - the same fare.
  It re-checks up to 4 times, and cancels if the offer is gone, changed or never settles. It dispatches with the **fresh** coordinates.

## 1. Uber Driver (`com.ubercab.driver`)

| # | Item | Finding |
|---|---|---|
| 1 | Offer detection | Uber's incoming-offer card is a separate overlay window that exposes **no** accessibility text, so detection always uses the OCR path. REAL DEVICE: `detect … platform=uber ocr=true` on every offer today (06:53, 06:54, 07:08, 07:47, 07:49, 07:51, 07:54, 07:55) |
| 2 | Offer screen identification | By package of the window (`ocrCandidates`, `WindowInspectionPolicy.kt:64`). The crop is that window's bounds (card frame [0,1447][1080,2350]) |
| 3 | Button identification | OCR line exactly "Match" inside Uber's own window crop; exactly one such line required (`findOcrActionTarget`). 1.0.5 adds the settle re-check before the tap |
| 4 | Notification action can trigger acceptance? | **No** (see §0). The label defect is fixed |
| 5 | Fixed / stale coordinates | No fixed coordinates. Stale mid-animation coordinates were used in ≤1.0.4; 1.0.5 re-validates them. REAL DEVICE: `accept-settle … decision=DISPATCH` with prev/cur y = 2225/2225 (07:47:54), 2225/2225 (07:49:38), 2227/2226 (07:51:08), 2225/2225 (07:55:00) |
| 6 | Dispatch method | `AccessibilityService.dispatchGesture`: one 100 ms tap stroke (`executeAcceptGestureOnMain` :2568). There is no node click, because no node exists |
| 7 | Does the click reach Uber's screen? | **The tap is injected and completes** (`accept-gesture-completed` 141, 143, 129 and 423 ms). In 1.0.4, `dumpsys input` showed the MotionEvent pairs. **Uber does not act on it**: the card stays, "Match" stays, and Uber's timer bar keeps draining in screenshots at +0.5/+1.5/+3 s; the card is gone at +5 s. No InputDispatcher drop, untrusted-touch or obscured-touch message was logged, and ShyBlack's panel does not overlap the card. **7 of 7 taps were ignored, including 4 of 4 on the verified settled position.** Why Uber does not act on an accessibility-injected tap happens inside Uber's app and cannot be observed from outside. It is not bypassed |
| 8 | Independent verification | ≤1.0.4: a11y text only, which is blind to Uber's card, so always UNVERIFIED. 1.0.5: when a11y is UNVERIFIED after a gesture, the Uber window region is OCR'd and classified. REAL DEVICE: `accept-verify … outcome=STILL_OFFERING source=ocr` on every OCR check after each of the four 1.0.5 taps (10/10 at 07:47, 8/10 at 07:49 with 2 a11y-only fallbacks, 10/10 at 07:51, 10/10 at 07:55). This correctly shows that Uber did **not** accept. It is stored as `acceptance_unverified` (= UNKNOWN), never as confirmed |
| 9 | Files / functions | `ShyBlackAccessibilityService.kt`: `tryOcrFallback`, `findOcrActionTarget`, `dispatchRealAccept`, `settleAndDispatchGesture`, `executeAcceptGestureOnMain`, `verifyAcceptAction`, `completeVerify`. Also `GestureSettlePolicy.kt`, `UberOrderDetectionEngine.kt`, `AcceptanceConfirmationPolicy.kt` |
| 10 | Verdict | Detection **PASS** (REAL DEVICE). Button identification **PASS** (REAL DEVICE). Notification exclusion **PASS** (CODE). Click dispatch **PASS as dispatch**: correct target, single tap, completed. Accepted-ride confirmation **BLOCKED**: Uber does not act on the accessibility tap |

## 2. Rapido Captain (`com.rapido.rider`)

| # | Item | Finding |
|---|---|---|
| 1 | Offer detection | Node-tree text first, OCR fallback. REAL DEVICE: one genuine ₹152 offer (06:08:29) was detected from **accessibility window text, OCR not used**, while the phone was on the home screen (`reports/FINAL_RELEASE_LIVE_TEST/LIVE_OFFER_DETECTION_REPORT.md`) |
| 2 | Offer screen identification | By package of the window (same as §0) |
| 3 | Button identification | Generic, with no Rapido-specific layout assumption: a clickable node whose own text or description is an allowlisted label ("Match", "Accept", "Accept ride", "Confirm", …), or the OCR single-line rule. **Not observed on a real offer**: at 06:08 auto-accept was off and the release build strips debug logs, so whether Rapido exposed a clickable Accept node is unknown. Rapido has been offline since then |
| 4 | Notification action can trigger acceptance? | **No** (see §0). This was the screen where the misleading "Match in Rapido" label was seen; it is fixed in 1.0.5 |
| 5 | Fixed / stale coordinates | Node path: no coordinates; `actionNode.refresh()` rejects a stale node. OCR path: the same settle check as Uber |
| 6 | Dispatch method | Node: `performAction(ACTION_CLICK)` after re-checking authorization, foreground conflict, `refresh()`, package, visibility/enabled/clickable and label. Fallback: OCR gesture |
| 7 | Does the click reach Rapido's screen? | **Not observed** (no live Rapido offer while auto-accept was on) |
| 8 | Independent verification | Rapido window text (node tree), and OCR if UNVERIFIED after a gesture. Phrase list (`AcceptanceConfirmationPolicy`): "reached pickup", "go to pickup", "start ride", "otp" (2 hits needed) or common phrases. **These phrases are not validated against a real Rapido accepted screen** |
| 9 | Files / functions | As §0. `RidePlatform.RAPIDO` (`platform/RidePlatform.kt:10`) |
| 10 | Verdict | Detection **PASS** (REAL DEVICE, n=1). Button identification **BLOCKED** (code path exists, never observed live). Notification exclusion **PASS** (CODE). Click dispatch **BLOCKED** (no live offer). Confirmation **BLOCKED** |

## 3. Ola Driver (`com.olacabs.oladriver`)

| # | Item | Finding |
|---|---|---|
| 1 | Offer detection | The same generic node/OCR pipeline. **No Ola offer has ever been observed**: the driver account is under review |
| 2–3 | Screen / button identification | Same generic method as Rapido, with no Uber layout assumption. The allowlist includes "Accept", "Confirm" and the Tamil accept word. Unverified on a real Ola screen |
| 4 | Notification action | **No** (see §0) |
| 5–6 | Coordinates / dispatch | Same as Rapido |
| 7 | Reaches Ola screen? | Not observed |
| 8 | Verification | Phrases "arrived", "start trip", "enter otp", "go to pickup" (2 hits) or common phrases. Unvalidated |
| 9 | Files / functions | As §0. `RidePlatform.OLA` (`platform/RidePlatform.kt:108`) |
| 10 | Verdict | All five items **BLOCKED** (account under review), except notification exclusion **PASS** (CODE) |

## 4. What previous live results prove

| Run | Platform | Proves |
|---|---|---|
| Mission 1 (06:08, 1.0.2) | Rapido ₹152 | **Detection only** (auto-accept off) |
| Mission 2 (06:53, 06:54, 07:08; 1.0.2/1.0.3) | Uber ×3 | **Detection + click dispatch** (gesture completed; MotionEvents in `dumpsys input`). No acceptance; taps were on mid-animation coordinates |
| This audit (07:47, 07:49, 07:51, 07:55; 1.0.5; 07:54 cancelled pre-tap) | Uber ×4 taps | **Detection + validated single click on the settled Match button + independent OCR verification that Uber did not accept** |
| Any run | Any | **No confirmed platform acceptance has ever been observed.** |

## 5. Root causes, ranked

1. **Uber does not act on accessibility-dispatched taps on its offer card** (REAL DEVICE, 7/7 ignored, 4/4 at a verified settled position). This is an **external blocker inside the platform**. Not bypassed: no touch spoofing, no `input tap`, no root/instrumentation injection.
2. Stale coordinates: taps during the card's entrance animation (≤1.0.4). Corrected in 1.0.5 and verified on device.
3. Verification was blind to Uber's card (≤1.0.4). Corrected in 1.0.5 and verified on device.
4. The notification action label "Match in <platform>" was misleading. It never accepted anything. Corrected in 1.0.5.
5. Rapido/Ola button identification and confirmation phrases are generic and never validated on real offer screens (no live offers available).
