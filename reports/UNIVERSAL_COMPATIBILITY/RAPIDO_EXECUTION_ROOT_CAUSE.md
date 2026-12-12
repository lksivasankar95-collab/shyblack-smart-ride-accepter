# Rapido Execution Root Cause: "2 detected, 2 eligible, 0 accepted"

Date: 2026-12-12. Branch `platform-aware-fixes-1.0.14`, commit `6102402`. Phase 2 of the
Universal Device Compatibility mission. **No production code was changed for this report.**

Result labels used below: **CODE** (read from source), **UNIT** (JVM/Dart test),
**REAL DEVICE** (logcat/screenshot from a physical phone), **REPORTED** (described by the
user, no artifact available to this analysis).

## 1. Observed symptom (REPORTED)

| Item | Developer phone (Motorola, `com.motorola.launcher3`) | Other user's phone |
|---|---|---|
| Rapido detection | Works (REAL DEVICE) | Works (REPORTED) |
| Automatic acceptance | 3 verified CONFIRMED of 9 taps (REAL DEVICE, 2026-12-11 22:21–23:08) | Never completes (REPORTED) |
| Dashboard | n/a | 2 detected, 2 eligible, 0 accepted |
| Offer rows | n/a | Both "Awaiting driver" |
| Settings | Min ₹30, pickup 5 km | Min ₹30, pickup **2 km**, confidence 60 %, auto accept ON |

The two screenshots of the other user's phone were **not available** to this analysis: they
are not in the repository and were not attached. Everything about that phone below comes
from the description above. That alone is a finding: the app has no way for a remote user
to send a diagnostic record (see §6).

## 2. Finding A: the screenshots cannot identify the failed stage (CODE, confirmed)

The two screenshots show only labels that are computed independently of the native pipeline:

1. **"Awaiting driver" is not a pipeline state.** It is `DriverConfirmation.pending`
   (`lib/domain/entities/ride_offer.dart:9`). The only writer is the manual
   "I accepted in app" sheet (`sqlite_ride_offer_repository.dart:updateDriverConfirmation`).
   `applyNativeState` writes only `acceptance_state`. **A natively verified acceptance
   also shows "Awaiting driver"** (CODE; follows from the two writers above, not yet
   observed on a screenshot).
2. **"Eligible" means only "fare ≥ minimum", not "auto-accept approved".**
   `OfferEvaluator.kt:56` sets REJECTED only for expired or pickup-over-limit. An
   **unreadable** pickup leaves the offer `ELIGIBLE` and counted under "Eligible"
   (`dashboard_stats.dart:38`), while `AutoAcceptPolicy.kt:80` fails closed on it
   (correct and required by the safety invariant).
3. **The detail sheet collapses intermediate states.** `resolvedAcceptanceState()`
   (`ride_offer.dart:211`) has no branch for `acceptanceAuthorized`, `driverActionRequired`
   (eligible-manual), `actionBlocked`, `actionSimulated` or `actionExecuted`. All of them
   render as **"Action pending"** (or "Expired" for the first two after the driver window).
   "Never dispatched because there was no target" and "tap delivered, not verified" look
   identical. (`acceptanceFailed` and `acceptanceUnverified` do survive.)

Only "Accepted 0" is trustworthy: it requires `acceptedConfirmed`
(`dashboard_stats.dart:46`), which only native verification writes. So the other phone
never reached **verified** acceptance. Which earlier stage stopped is not visible in any
screenshot the app can produce.

**The "missing execution stage" in the screenshots is therefore everything after
fare eligibility:** auto-accept decision → target identification → dispatch → verification.
None of it is shown on the Dashboard or History list.

## 3. Pipeline trace and where each stage can fail (CODE)

| # | Stage | Code | Structured output today | Can differ per device? |
|---|---|---|---|---|
| 1 | Event / window capture | `captureScreen` svc:454, `inspectRelevantWindows` svc:2493 | `recordWindowInspection`, `logNodeSkip` (Log.d, stripped in release) | Yes: OEM overlay/window types, keyguard |
| 2 | Text extraction | `collectText` svc:3445 (depth ≤48, ≤6 000 chars) | none per offer | Yes: Rapido build, font scale |
| 3 | Offer parsing | `FareExtractor.looksLikeOffer`, `OfferEvaluator.evaluate` | `recordFareExtracted` | Yes: language |
| 4 | Confidence | `FareExtractor.decide` | in record | Low |
| 5 | Fare eligibility | `OfferEvaluator.kt:53-58` | `eligibility` | Low |
| 6 | Pickup resolution | `PickupDistancePolicy.resolveResult` (`pair_order` inference for Rapido) | `pickupStatus` in `detect` line only | **Yes**: layout, language, units |
| 7 | Auto-accept decision | `AutoAcceptPolicy.evaluate` :80 | `decision=` in `detect` line | Follows 6 |
| 8 | Safety / authorization | `realActionsAuthorized`, `DispatchAuthorizationPolicy` | `gate=` | Native ON/OFF state |
| 9 | Target identification | node: `collectText` + `ActionLabelPolicy.labelFor`; OCR: `OcrAssistPolicy` → `findOcrActionTarget` (API ≥30 only) | `actionTarget=` | **Yes**: Rapido build, language, API level |
| 10 | Dispatch | node: `executeAcceptAction` svc:2936; gesture: `settleAndDispatchGesture` svc:2045 | `accept-dispatch` / `accept-dispatch-blocked reason=` | **Yes**: timing, foreground app, audio mode |
| 11 | Verification | `verifyAcceptAction` svc:3290, `AcceptanceConfirmationPolicy` | `accept-verify outcome= source=` | **Yes**: language, API level, keyguard |

Stages 6–11 all emit structured `Log.i` lines that survive release builds
(`proguard-rules.pro:28` strips only `d`/`v`). The `detect` line alone identifies the
failing stage for each offer. That evidence exists only in logcat on the user's phone.

## 4. What the developer's success actually proves (REAL DEVICE)

From `reports/PLATFORM_AWARE_FIXES/logs/*` and all other reports (counted by grep):

- 9 unique Rapido `accept-dispatch` lines (14 counting copies across report files), **all `path=node`** (accessibility ACTION_CLICK on a
  clickable node labelled CONFIRM). **Zero Rapido dispatches via the OCR gesture path.**
- 3 unique final CONFIRMED verifications, **all `source=ocr`** (4 FAILED: taken by another captain; 2 UNVERIFIED on pre-1.0.13 builds, both actually accepted per screenshots). Every accessibility-only verify
  attempt on Rapido returned UNVERIFIED: Rapido's in-order screen exposes no useful text.
- Pickup came from `pickupSource=pair_order` (two unlabelled distances, first = pickup).
- Active window was the Motorola launcher (offer floating over home/keyguard).

So the verified path depends on four device- and build-specific conditions:
(1) Rapido exposes Accept as an accessible clickable node with an English/Tamil allowlisted
label; (2) the card shows exactly the two-distance layout; (3) screenshots are available
(API ≥ 30) for verification; (4) the in-order screen is in English.
**None of these is guaranteed on another phone.**

## 5. Ranked root-cause hypotheses for the other phone

Each one produces exactly the reported symptom. The right column is the evidence that
discriminates them. Ranking reflects how directly the user's settings and the code point at it.

| Rank | Hypothesis | Mechanism (CODE) | Shows in History detail | Discriminating evidence |
|---|---|---|---|---|
| **1** | **Pickup unreadable → fail closed** | Pickup row not parsed (different Rapido layout, 3 distances, non-English units, font scale wraps the row). Offer stays ELIGIBLE (fare-only), `AutoAcceptPolicy` decision = false. With API ≥30, OCR assist runs once and also fails. | "Action pending" / "Expired" | `detect … pickupStatus=UNKNOWN… decision=false dispatch=not_reached mode=auto` |
| 2 | Pickup readable but **> 2 km** | User's limit is 2 km (developer's 5 km). Typical Rapido pickups seen live were 1.3–1.4 km, so this is plausible. | Would be REJECTED, so **inconsistent with "2 eligible"**. Ranked low. | `pickupExceeds`, eligibility=rejected |
| **3** | **No action target** | Accept not exposed as a node, or label outside the allowlist (Hindi/Telugu/Kannada/Malayalam text, a longer label, or `text`+`contentDescription` both set, which `collectText` svc:3457 concatenates into e.g. "accept accept", rejected by `labelFor` :50). API < 30: no OCR fallback at all. API ≥ 30: OCR gesture path, **never exercised on Rapido** (§4). | "Action pending" (`actionBlocked`) or "Action failed" | `actionTarget=false dispatch=no_action_target`, or `accept-dispatch-blocked reason=failed_offer_not_stable_or_gone / failed_confirmation_stale / failed_target_changed_before_dispatch` |
| **4** | **Dispatch blocked by re-validation** | (a) another ride app in the foreground: Uber/Ola driver app open while the Rapido card floats → `failed_foreground_platform_conflict` (`DispatchAuthorizationPolicy.kt:66`). Common for multi-app drivers; the developer always had the launcher in front. (b) `AudioManager.mode ≠ NORMAL` (Bluetooth SCO headset, VoIP app, call) → `failed_phone_call_active`. (c) slower device: node no longer live → `failed_stale_action_node`. | "Action failed" | `accept-dispatch-blocked reason=…`; Diagnostics "Acceptance verification" shows the reason |
| **5** | **Tap delivered, not verified** | Rapido in another language: confirmation phrases are English only (`AcceptanceConfirmationPolicy.kt`). API < 30: no OCR verify, and a11y verify never confirmed Rapido even on the developer phone. Swipe-to-accept control: a click is delivered and ignored. | "Acceptance unverified" | `accept-dispatch … clicked=true` followed by `accept-verify … final=true outcome=UNVERIFIED`. **In this case the rides may actually have been accepted in Rapido.** Ask the driver. |
| 6 | Native auto-accept actually OFF | `AutoAcceptEnablePolicy` forces OFF after update/reboot; the dashboard banner reads the Flutter setting. Mitigated: `_reconcileAutoAccept` (`monitoring_controller.dart:245`) flips Flutter OFF on the next 1 s sync while monitoring runs, so a persistent "ON" banner makes this unlikely. | "Action pending" | Diagnostics "Production auto accept: OFF"; `detect … mode=manual` |

**Conclusion.** The defect class is proven at CODE level. The pipeline depends on four
unverified device- or build-specific conditions, and the UI hides which stage failed.
The specific cause on the other phone **cannot be determined from the available evidence**.
I am not going to guess one. Hypotheses 1, 3, 4 and 5 are each consistent with the report.

## 6. Evidence needed to close this (in order of cost)

1. From the other user, no tools: in History, tap each of the two offers and screenshot the
   sheet (**Acceptance state**, **Acceptance method**). Open **Diagnostics** and screenshot
   **Production auto accept**, **Last dispatch result**, **Safety gate result**,
   **Auto Accept outcome**, **Acceptance verification**. Also: phone make/model, Android
   version, Rapido app language, and whether another ride app was open at the time.
   Ask the driver whether Rapido actually assigned those two rides (hypothesis 5).
2. With USB access: `adb logcat -s ShyBlackDiag:I ShyBlackTiming:I ShyBlackTiming:W` during
   one offer. The `detect` line names the stage.
3. Permanent fix for remote cases: the diagnostics export in `IMPLEMENTATION_PLAN.md`
   (Phase 4). It produces one PII-free record per offer with every stage outcome.

## 7. Latent defects found during the trace (CODE; confirm with UNIT tests before fixing)

| ID | Defect | Location | Effect |
|---|---|---|---|
| U1 | "Awaiting driver" label is independent of native state | `ride_offer.dart:9`, `ride_history_page.dart:275`, `monitoring_page.dart:313` | Misleads driver and developer |
| U2 | Intermediate lifecycle states collapsed to "Action pending" | `ride_offer.dart:211-244` | Stage invisible |
| U3 | "Eligible" counter is fare-only; no "auto-accept approved" count | `dashboard_stats.dart:37-44` | "2 eligible" over-reads |
| U4 | Accept label check uses `text + " " + contentDescription` | svc:3457, svc:3002-3005 | A node with both set (e.g. "Accept"/"Accept") yields "accept accept", which is not allowlisted, so no target |
| U5 | Confirmation phrases and accept labels English (+1 Tamil token) only | `AcceptanceConfirmationPolicy.kt`, `ActionLabelPolicy.kt` | Non-English Rapido builds: no target / no verification |
| U6 | No device identity in any diagnostic | no `Build.MANUFACTURER/MODEL` use in `android/` | Cannot correlate failures to devices |
| U7 | Gesture-path freshness bound is a fixed 100 ms | `DispatchFreshnessPolicy.kt` | A slow screenshot pipeline may always fail closed (safe, but silent to the user) |

U4 and U5 are **hypotheses about the other phone**, but real code-level gaps either way.
Fixing them must not widen the label allowlist beyond exact, non-negative accept labels
(M3 invariant).


**Erratum (2026-12-12, same day):** the first version of this file counted duplicated log copies (14 dispatches, 6 CONFIRMED). The de-duplicated counts are 9 dispatches and 3 CONFIRMED. See `reports/MASTER_ENGINEERING_AUDIT/`.
