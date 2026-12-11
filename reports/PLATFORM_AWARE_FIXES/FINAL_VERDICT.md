# Platform-Aware Fixes 1–4 (1.0.10+12)

Approved by the driver 2026-12-11 ("yes, implement fixes 1–4"). This implements roadmap items 1–4 from `reports/INDUSTRY_BENCHMARK/IMPLEMENTATION_ROADMAP.md`.

## Changes

| Fix | What | Where |
|---|---|---|
| 1. Phone-call gate | No real click or gesture while `AudioManager.mode` ≠ NORMAL (ringing, cellular call, VoIP, screening/redirect). An unreadable mode also blocks. Checked at dispatch start **and** immediately before `performAction` / `dispatchGesture`. Reason `failed_phone_call_active`. No new permission. | `CallSafetyPolicy.kt` (new); `ShyBlackAccessibilityService.dispatchRealAccept`, `executeAcceptAction`, `executeAcceptGestureOnMain` |
| 2. Dispatch-time re-confirmation (gesture path) | After the settle read and indicator, one more raw screenshot of the label region. It must match the settle frame (mean-removed luma, tolerant of shade shifts), and the tap must go out ≤100 ms after those pixels were captured (`ScreenshotResult.timestamp`). Otherwise it is cancelled (`failed_target_changed_before_dispatch`, `failed_confirmation_stale:ageMs=…`, `failed_final_capture`). `accept-dispatch` now logs `confirmationAgeMs`. The node path already re-validates the live node (`refresh`, visible, enabled, label). | `DispatchFreshnessPolicy.kt` (new); `showTargetThenTap`, `captureLabelLuma`, `executeAcceptGestureOnMain` |
| 3. Per-platform mode | **Uber fixed to MANUAL** in code, so no taps are sent even with the switch on. Rapido and Ola are AUTO only when the confirmed Settings switch is on (default OFF, and forced OFF after every update). Dispatch authorization is per platform. `detect` lines log `mode=auto\|manual`. The Settings text and dialog now say Uber is manual. | `PlatformInteractionPolicy.kt` (new); service decision and `isDispatchAuthorized`; `lib/core/compliance.dart`; `lib/features/settings/settings_page.dart` |
| 4. Highlight + alert for every platform | When an offer passes every filter but nothing will be tapped, a green box is drawn on the real control: node bounds, or OCR label → measured button. A strip reads "SHYBLACK ✓ <platform> ₹fare pickup N km — TAP <label> YOURSELF". The box is removed when the offer window no longer covers the control (polled every 400 ms; at most 30 s). It is display-only and non-touchable. A later readable frame of an offer whose first frame had an unreadable pickup can claim a single highlight (`reevaluate … purpose=highlight`). The existing heads-up alert is unchanged. | `requestDriverHighlight`, `showDriverTarget`, `watchDriverTarget`, `measureButton`; `OfferReevaluationPolicy` use for MANUAL |

**Not changed:**
- `isAccessibilityTool`, notification actions, test mode, debug-only ADB controls;
- the one-tap-per-offer guard, the settle policy, verification;
- default-OFF auto-accept and the M6 update reset.

## Files changed

**New**
- `android/.../accessibility/CallSafetyPolicy.kt`
- `android/.../accessibility/DispatchFreshnessPolicy.kt`
- `android/.../accessibility/PlatformInteractionPolicy.kt`
- `android/app/src/test/.../accessibility/CallSafetyPolicyTest.kt` (6 tests)
- `android/app/src/test/.../accessibility/DispatchFreshnessPolicyTest.kt` (8 tests)
- `android/app/src/test/.../accessibility/PlatformInteractionPolicyTest.kt` (5 tests)

**Modified**
- `android/.../accessibility/ShyBlackAccessibilityService.kt`
- `lib/core/compliance.dart`
- `lib/features/settings/settings_page.dart`
- `pubspec.yaml` (1.0.10+12)
- `.claude/skills/project-audit/references/known-issues.md` (N4, N12, N14–N16)

## Test results
- **UNIT:** Kotlin suite passed, 0 failures (`logs/kotlin_test.txt`). **Correction:** I earlier reported this as 324/324. That log has no count line, and the source now holds 320 `@Test` methods including the 7 added in 1.0.11, so the 1.0.10 total was 313, not 324. The only app warning is the pre-existing `!!` in `clickableAncestor`.
- `flutter analyze`: no issues (`logs/analyze.txt`).
- `flutter test`: 134/134 (`logs/flutter_test.txt`).
- **Release build:**
  - APK SHA-256 `2ad1d6df1a62851d3f05355237643c26ad91434fd32330ae395bd6c0dedef45b`
  - signer cert `cbec7421…63a6`
  - apksigner: Verifies (`logs/apk_info.txt`)
- **REAL DEVICE install** at 21:55:56, in place (`adb install -r`):
  - the device file hash matches;
  - accessibility re-bound (capabilities 161);
  - both services running (`logs/install.txt`);
  - auto-accept is OFF after the update, by design, and was left OFF.

## Live verification: PENDING
Not yet observed on a genuine offer:
- the manual highlight on Uber;
- a `failed_phone_call_active` block;
- a fresh-confirmation tap on Rapido/Ola.

The watcher logs `detect`, `manual-target`, `reevaluate` and dispatch lines, and takes a screenshot only while an Uber card window exists (`shots/`, which contains rider addresses, so it must not be committed). No acceptance on any platform is claimed.

## 1.0.11+13: Rapido offers were missed (2026-12-11 22:00–22:12)

**What went wrong (REAL DEVICE):** genuine Rapido overlay cards appeared at 22:00, 22:03, 22:08 and 22:11. Two examples:
- 22:03: ₹50 + ₹25, pickup 1.4 km, trip 0.8 km.
- 22:11: ₹157 + ₹78, pickup 0.7 km, trip 6.1 km.

All four were logged as `farePaise=null pickupStatus=DISTANCE_NOT_VISIBLE eligibility=rejected`, so no tap was sent. Rapido showed "accepted by another captain" for the 22:08 offer.

**Cause (UNIT, reproduced with the card text):**
1. `FareExtractor` treated the base fare and the `+ ₹bonus` as two conflicting fares, so the fare came out ambiguous.
2. The card's two distances have no labels, and reading them by order (pickup row first) was only allowed for Uber.
3. The OCR assist only ran once the fare had already been read as eligible.

**Fix:**

| Change | File |
|---|---|
| An amount joined to the previous one by `+` is an add-on and is excluded. The base alone is compared with the minimum, so a bonus can never lift a fare over it. | `platform/FareExtractor.kt` |
| Pickup-then-trip order inference is enabled for Rapido; it still needs ≥2 unlabelled distances. Ola is unchanged and fails closed. | `accessibility/OfferEvaluator.kt` |
| An accept control with no readable fare gets one OCR read (Rapido/Ola, production on, not test mode, not expired, pickup not over limit). The OCR text goes through the same rules. | `accessibility/OcrAssistPolicy.kt`, `ShyBlackAccessibilityService.kt` (reason `no-fare`) |
| 7 regression tests on the live card layout | `test/.../accessibility/RapidoOfferCardTest.kt` (new) |
| Version 1.0.11+13 | `pubspec.yaml` |

During development a temporary probe test (`ZzRapidoProbeTest.kt`) was used and then deleted. It was never part of a reported run.

**Results:**
- **UNIT:**
  - Kotlin 320/320 passed: 0 failures, 0 errors, 0 skipped (`logs/kotlin_test_rapido.txt`).
  - In the first run, 2 of the new tests failed because their expectations were wrong: below the minimum is `IGNORED`, and a single distance is `EXTRACTION_FAILED`. Both still mean no acceptance. The tests were corrected; no code was weakened.
  - `flutter analyze`: no issues. `flutter test`: 134/134.
- **Release:** APK SHA-256 `812bf18f03815a7f241e06591250f1449ce5d0f63cfdc4451894cd8bb7154ae2`, same signer `cbec7421…63a6`, apksigner Verifies (`logs/apk_info_1011.txt`).
- **REAL DEVICE install** at 22:18:21 (`adb install -r`):
  - the device hash matches;
  - versionName 1.0.11 / versionCode 13;
  - accessibility bound (capabilities 161);
  - both services running (`logs/install_1011.txt`).
- **Auto-accept** re-enabled through the confirmed Settings dialog at 22:19:08 at the driver's request. Diagnostics shows PRODUCTION_ON / ALLOWED (`diagnostics_after_enable_1011.png`). Uber stays manual.

**Live Uber highlight (REAL DEVICE, 22:09, on 1.0.10):** a ₹75.53 offer, logged `mode=manual`. The box was drawn on Match from measured button bounds (66,2169–1014,2284), and the screenshot shows it aligned. No `accept-dispatch` line was logged. `manual-target-end reason=offer_closed` came after 14.3 s.

**Still pending:** the first Rapido offer on 1.0.11. The tap path itself (node click or gesture, re-check, verification) has not yet run live on Rapido. Acceptance is claimed only if Rapido itself confirms the ride.

## First Rapido tap on 1.0.11 (REAL DEVICE, 22:21): NOT ACCEPTED
- **22:21:07.820 detect:** ₹70, pickup 0.3 km (`pair_order`), eligible, `mode=auto`, `decision=true`, `gate=allowed`.
- **22:21:07.907 accept-dispatch:** `path=node`, `clicked=true` (ACTION_CLICK on Rapido's Accept node), 87 ms after detect.
- **22:21:08.747 verify attempt 0:** UNVERIFIED.
- **22:21:09.613 verify attempt 1:** `outcome=FAILED final=true` (a11y found a failure phrase).
- **Screenshot ~22:21:10** (`shots/rapido_22211089_a.png`): Rapido shows "You missed the order — Sorry, this order was accepted by another captain." The next frame is "Searching for orders…".
- **Result: FAILED.** Not accepted, and the verification classified it correctly.
- **Cause: not determined.** A node click does not pass through the input dispatcher, so `input_interaction` cannot show whether Rapido acted on it. The possibilities are:
  - (a) another captain was faster;
  - (b) Rapido ignores accessibility clicks, as Uber ignores gestures;
  - (c) the order was already taken when the card appeared.

  More live offers are needed to tell these apart.
- **Privacy:** a third screenshot (`_c`) captured the notification shade, which contained a third-party verification code. It was deleted unviewed beyond identifying it, and the watcher now skips captures when the shade is open.

## Second Rapido tap (REAL DEVICE, 22:21:54): ACCEPTED, confirmed by Rapido
- **22:21:54.109:** Rapido's `OrderAcceptanceActivity` resumed (the offer card).
- **22:21:54.282 detect:** ₹103, pickup 0.5 km (`pair_order`), eligible, `mode=auto`, `gate=allowed`.
- **22:21:54.330 accept-dispatch:** `path=node`, `clicked=true`, 48 ms after detect.
- **22:21:54.787:** the system created Rapido's `InOrderActivity`, 457 ms after the click, and resumed it at .875.
- **22:22:20 screenshot** (`shots/rapido_inorder_222220.png`; contains rider name and address, so not for git): Rapido shows "Go to pickup", "Customer Verified Location", the customer, "Message customer", and an **Arrived** button. This is an active order.
- **No human touch:** the `input_interaction` log has no entries between 22:21:45 and 22:22:09. The driver did not touch the screen, so the acceptance came from ShyBlack's accessibility click.
- **Verdict: SUCCESS (REAL DEVICE).** This is the first independently confirmed automatic acceptance. Evidence:
  - `logs/rapido_accept_222154_shyblack.txt`
  - `logs/rapido_accept_222154_events.txt`
  - the screenshot
- **Verification gap (OPEN):** ShyBlack's own verifier logged `UNVERIFIED final=true` (windows=0 after the transition). It does not recognise Rapido's in-order screen ("Go to pickup" / "Arrived") as a confirmation phrase. Fixing this needs a separate change.
- **For comparison, the 22:21:07 tap** also used `path=node`, so Rapido does act on accessibility clicks. That makes "another captain was faster" the most likely explanation for the first miss, though it remains unproven.

## 1.0.12+14: Rapido verification gap fixed
**Cause (REAL DEVICE, 22:21:54):** the phone was **locked**:
- `wm_set_keyguard_shown` at 22:21:50.
- Rapido's `OrderAcceptanceActivity` occluded the keyguard. Its `InOrderActivity` cannot show over it, so it was stopped at 22:21:55.39 and the keyguard returned.
- Every verify attempt after the first found 0 Rapido windows. The driver unlocked at 22:22:08, after the last attempt (+3.6 s).
- Separately, the in-order screen text contains only one of Rapido's listed phrases ("go to pickup"), and two are required.

**Fix:**

| Change | File |
|---|---|
| After the 10 fast checks: if the outcome is UNVERIFIED **with no platform window at all**, keep checking every 2 s until 60 s after the action. A visible platform window ends this phase, and its text decides the outcome under the unchanged rules. | `accessibility/VerificationRetryPolicy.kt` (new), `ShyBlackAccessibilityService.completeVerify` |
| Rapido phrases: added "arrived", "message customer" and "customer verified location". Two independent hits are still required. Failure phrases are still checked first. | `accessibility/AcceptanceConfirmationPolicy.kt` |
| 8 tests: the in-order screen confirms; one phrase alone does not; "missed/accepted by another captain" still fails; the offer card stays STILL_OFFERING; the fast phase is unchanged; late checks run only with no window and stop at 60 s. | `test/.../accessibility/RapidoVerificationTest.kt` (new) |

**Results:**
- **UNIT:** Kotlin 328/328 passed: 0 failures, 0 errors, 0 skipped (`logs/kotlin_test_verify.txt`). `flutter analyze`: no issues. `flutter test`: 134/134.
- **Release:** SHA-256 `948cc0e0a31c29e348f7c0524673062e8fc8caf5866a9c392039e25c1393086f`, same signer `cbec7421…63a6`, Verifies.
- **REAL DEVICE install** at 22:41:48:
  - the hash matches;
  - 1.0.12 / versionCode 14;
  - capabilities 161;
  - both services running (`logs/install_1012.txt`).
- **Auto-accept** is OFF after the update. It was not re-enabled because the driver was using the phone (an Ola touch at 22:41:54).
- **Live verification of the late phase: PENDING.** It needs the next accepted Rapido ride on a locked phone.

## Live Rapido tally on 1.0.11 (REAL DEVICE)

| Time | Offer | Tap | Rapido result | ShyBlack verify |
|---|---|---|---|---|
| 22:21:07 | ₹70, 0.3 km | node click +87 ms | "You missed the order — accepted by another captain" | FAILED ✓ |
| 22:21:54 | ₹103, 0.5 km | node click +48 ms | **Accepted** (in-order screen, no human touch) | UNVERIFIED ✗ (fixed in 1.0.12) |
| 22:32:56 | ₹150, 1.2 km | node click +36 ms | "Sorry, order is already accepted by another captain" | FAILED ✓ |
| 22:35:15 | ₹77, 0.2 km | node click +32 ms | not accepted (`FAILED final`) | FAILED ✓ |
- Auto-accept re-enabled on 1.0.12 via the confirmed Settings dialog at 22:43:30 (driver request; Diagnostics PRODUCTION_ON, `diagnostics_after_enable_1012.png`).

## Rapido tap 22:47:24 on 1.0.12 (REAL DEVICE): ACCEPTED, but ShyBlack verify still UNVERIFIED
- **22:47:24.441 detect:** ₹73, pickup 0.2 km, eligible. The phone was unlocked (no keyguard events).
- **22:47:24.469 accept-dispatch:** `path=node`, `clicked=true`, 28 ms after detect.
- **22:47:25.740:** Rapido's `InOrderActivity` was created, 1.27 s after the click.
- **Screenshots 22:47:29/32** (`shots/rapido_22472708_a/b.png`): the in-order map with "Pick up here", "Go to pickup" and "Customer Verified Location", covered by a bottom sheet Rapido opens itself: "Send message to customer — I am on my way to your pickup location".
- **No human touch** from 22:47:15 until 22:47:32.871. That touch was on the already-open in-order screen.
- **Verdict: ACCEPTED (REAL DEVICE).** This is the second confirmed automatic acceptance.
- **ShyBlack verify:** 10/10 attempts UNVERIFIED with `windows=1`, final at +4.7 s. The Rapido window was visible, but its accessibility text did not contain two listed phrases. Release builds do not log screen text, so the exact a11y text is unknown.
  - **Hypothesis:** the auto-opened message sheet hides the map controls from accessibility, and none of its phrases are listed.
- **1.0.12 late phase:** correctly not used. It applies only when no window is visible.
- **Proposed fix (not made):**
  - add "send message to customer", "on my way to your pickup" and "pick up here" to Rapido's phrases;
  - when the a11y result for Rapido/Ola is UNVERIFIED with a visible window, run the existing OCR verification on that platform window, as the Uber gesture path already does.

## 1.0.13+15: Rapido verification with a visible window
| Change | File |
|---|---|
| Rapido phrases: "send message to customer", "on my way to your pickup", "pick up here". Two hits are still required. | `AcceptanceConfirmationPolicy.kt` |
| Node path: an UNVERIFIED reading with a visible platform window is re-read with OCR of that platform's window on attempts 3, 6 and 9 (`shouldOcrVerify`), and classified by the same rules. The gesture path is unchanged. The OCR callback now passes the real `ocrVerify` value (it previously relied on a default of `true`, correct only for gestures). | `VerificationRetryPolicy.kt`, `ShyBlackAccessibilityService.verifyAcceptAction` |
| 3 tests | `RapidoVerificationTest.kt` |

**Results:**
- **UNIT:** Kotlin 331/331, 0 failures/errors/skipped (`logs/kotlin_test_verify2.txt`). `flutter analyze`: clean. `flutter test`: 134/134.
- **Release:** SHA-256 `d35c9f4c6b2fa3355b21284c00bea2095909ef7af51e92fa82853bb060f965f5`, signer `cbec7421…63a6`, Verifies.
- **REAL DEVICE install** at 22:54:24, after the phone had been idle for 180 s with no call and no offer: the hash matches, 1.0.13 / 15, capabilities 161, both services running (`logs/install_1013.txt`).
- **Auto-accept** re-enabled through the confirmed dialog at 22:55:08 at the driver's request (PRODUCTION_ON, `diagnostics_after_enable_1013.png`).
- **Live confirmation: PENDING** until the next accepted Rapido ride.
- **Also live:** an Uber offer at 22:50 (₹126.74, 2.0 km) was highlighted on Match in manual mode. No tap was sent, and the box closed with the offer after 7.4 s.

## Rapido tap 22:56:24 on 1.0.13 (REAL DEVICE): ACCEPTED and VERIFIED by ShyBlack
- **22:56:24.838 detect:** ₹211, pickup 1.3 km, eligible. The phone was locked; the card occluded the keyguard.
- **22:56:24.932 accept-dispatch:** `path=node`, `clicked=true`, 94 ms after detect.
- **Verify:** attempts 0–2 UNVERIFIED (a11y, windows 2/1/1). **Attempt 3 at +2758 ms: `outcome=CONFIRMED final=true source=ocr`**, the new node-path OCR verify.
- **Screenshot 22:56:30** (`shots/rapido_22562733_a.png`): Rapido's in-order map with "Pick up here" and the "Send message to customer" sheet.
- **No human touch** from 22:56:15 until 22:56:35.005, which was on the already-open `InOrderActivity`.
- **Verdict:** ACCEPTED (REAL DEVICE), and for the first time ShyBlack's own verifier agreed (CONFIRMED). This closes the verification gap (N18) on a live ride.
- Evidence: `logs/rapido_accept_225624_shyblack.txt`, `logs/rapido_accept_225624_events.txt`.

## Rapido tap 23:00:07 on 1.0.13 (REAL DEVICE): ACCEPTED and VERIFIED
- **22:59:38.681:** the 22:56 ride's `InOrderActivity` was destroyed (`clear-task-all`) and Rapido returned to `HomeActivity`. That trip had ended or been cancelled.
- **23:00:07.842 detect:** ₹51, pickup 0.7 km. **23:00:07.895 accept-dispatch:** `path=node`, 53 ms after detect.
- **23:00:09.154:** a **new** `InOrderActivity` (task id 17642118) was created, 1.26 s after the click.
- **Verify:** attempt 3 at +3014 ms gave `CONFIRMED source=ocr`.
- **No `input_interaction`** from 23:00:00 to 23:00:19.
- **Verdict: ACCEPTED (REAL DEVICE)**, and ShyBlack's verdict was correct.
- Evidence: `logs/rapido_accept_230007_*.txt`, `shots/rapido_23001060_a/b.png`.

**Risk found while checking (N20, OPEN):** if Rapido showed an offer while a previous ride's in-order screen was still open, verification could read that old screen's phrases ("go to pickup", …) and report CONFIRMED for a tap that did not win. That did not happen here: the old screen was destroyed 29 s before the offer. A possible mitigation is to require the confirming window to be new since the tap (a different window id from those present at dispatch). This is not implemented.

## Rapido tap 23:08:02 on 1.0.13 (REAL DEVICE): ACCEPTED and VERIFIED
- **23:02:21.972:** the 23:00 ride's `InOrderActivity` was destroyed, so that trip ended or was cancelled.
- **23:08:02.253 detect:** ₹50, pickup 1.4 km. **23:08:02.294 accept-dispatch:** `path=node`.
- **23:08:03.494:** a new `InOrderActivity` was created, 1.2 s after the click.
- **Verify:** attempt 3 (OCR) UNVERIFIED; **attempt 6 at +3621 ms CONFIRMED (`source=ocr`)**.
- **No `input_interaction`** until 23:08:16.489, which was the driver in Rapido's chat, after the order screen.
- **Verdict: ACCEPTED (REAL DEVICE)**, and ShyBlack's verdict was correct.
- Evidence: `logs/rapido_accept_230802_*.txt`, `shots/rapido_23080572_a/b.png`.

## 1.0.14+16: N20 fix (built, NOT installed yet)
| Change | File |
|---|---|
| `ConfirmationWindowPolicy.mayConfirm`: a window may confirm only if it is the offer's own window or was first seen at or after the action. Older windows still count for FAILED and STILL_OFFERING. | `accessibility/ConfirmationWindowPolicy.kt` (new) |
| `WindowFirstSeen`: first-seen time per ride-platform window id. It is noted on every inspection, kept when a window is hidden, and holds at most 512 ids. | same file |
| `classify(..., confirmableTexts)`: confirmation phrases are looked for only in permitted windows (a11y and OCR). The offer window id is passed from the node and gesture paths through every retry. | `AcceptanceConfirmationPolicy.kt`, `ShyBlackAccessibilityService.kt` |
| Cleanup: the redundant elvis and the unused `ACCEPTANCE_VERIFY_RETRY_MS` constant were removed. | `ShyBlackAccessibilityService.kt` |
| 8 tests, including the N20 scenario (an old in-order screen alone is UNVERIFIED, and a loss is still FAILED). | `ConfirmationWindowPolicyTest.kt` (new) |

**Results:**
- **UNIT:** Kotlin 339/339, 0 failures/errors/skipped (`logs/kotlin_test_n20.txt`). The only service warning left is the pre-existing `!!` in `clickableAncestor`. `flutter analyze`: clean. `flutter test`: 134/134.
- **Release:** SHA-256 `9162bc3109dc15e2ab5fe5db3908b1f2b7aa9e2feeac92b7953dfed11dab1cc3`, signer `cbec7421…63a6`, Verifies (`logs/apk_info_1014.txt`).

**Residual limitation:** if ShyBlack restarts in the middle of a ride (for example after an install), the open in-order window is first seen after the restart. It would count as "new" for the first tap after that.

**Install:** deferred. At 23:08:16–19 the driver was using the phone (Rapido chat), and installing turns auto-accept off.
- **1.0.14 installed (REAL DEVICE)** at 23:13:57 (`adb install -r`), at the driver's request:
  - the hash matches;
  - 1.0.14 / versionCode 16;
  - capabilities 161;
  - both services running (`logs/install_1014.txt`).
- At install time Rapido's `InOrderActivity` from the 23:08 ride was still open in the background, so the restart limitation above applies to the first lost tap during that ride. The impact is limited to the verification record.
- **Auto-accept** re-enabled through the confirmed dialog at 23:14:41 (PRODUCTION_ON, `diagnostics_after_enable_1014.png`).
