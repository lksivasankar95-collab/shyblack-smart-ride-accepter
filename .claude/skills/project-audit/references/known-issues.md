# Known Issues Register (audit 2026-12-10)

Status legend: OPEN / FIXED (commit) / WONTFIX (reason). Update this file when status changes;
never delete entries. Line numbers are as of commit `14f6310` and may drift. Re-locate by symbol.

Paths abbreviated: `svc` = `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`,
`store` = `.../database/DetectionStore.kt`.

## Blockers (policy / disclosure)

| ID | Status | Issue | Evidence |
|---|---|---|---|
| B1 | FIXED 2026-12-10 (disclosures rewritten; canPerformGestures removed) | Disclosures contradict behavior: accessibility description says "does not take screenshots… or accept rides automatically"; monitoring notification says "Automatic acceptance is not performed"; FGS subtype says only "filtering". | `res/values/strings.xml:4`, `xml/accessibility_service_config.xml` (`canTakeScreenshot`, `canPerformGestures`), `service/NotificationHelper.kt:83`, `AndroidManifest.xml` FGS property |
| B2 | BLOCKED-COMPLIANCE (ComplianceGate=false; real taps impossible) | Automated acceptance inside third-party driver apps; repo's own `ACCEPTANCE_INTEGRATION_REPORT.md` §7–8 states it requires an authorised integration. Needs legal/platform sign-off. | `executeAcceptAction`, `executeAcceptGesture` in `svc` |
| B3 | NOT VERIFIED (no authorization; must not be produced) | No real-device evidence of any `accept-dispatch` / `accept-verify` log line in `evidence/`. Final session: 134 OCR runs, 0 detections. | `evidence/live_final_20261210_185953/live_logcat.txt` |

## High

| ID | Status | Issue | Evidence |
|---|---|---|---|
| H1 | FIXED (UNIT) WindowPackageRegistry | Null-root OCR branch unreachable: `platform` derives from `root?.packageName`, so `root == null && platform != null` is never true. | `svc` ~1438, 1488–1507 |
| H2 | FIXED (UNIT) adaptive cadence/OcrIdleGate/timeout; device OCR/min NOT VERIFIED | Continuous OCR (~1 per 1.5–1.8 s) while any non-offer ride window is visible; periodic tick runs for 1 h after last ride event (`RIDE_CONTEXT_TTL_MS`). | `svc` ~2215; logcat 31–34 `ocr-start`/min |
| H3 | FIXED (UNIT) AcceptanceLifecycle; notify independent of action | `realPlatformActionPerformed` computed before dispatch suppresses the eligible-offer notification even when dispatch is later blocked/fails; record stored as `acceptanceUnverified` before any tap. | `AutoAcceptPolicy.kt:79`, `svc` ~1185, ~1355–1363 |
| H4 | FIXED (UNIT) durable pending_state_events + ack after commit | Native acceptance-state updates only patch the pending queue, which Flutter drains every 1 s; verification runs 0.8–2.2 s later → states lost. | `store` `updatePendingAcceptanceState`; `lib/features/monitoring/monitoring_controller.dart:146–152` |
| H5 | FIXED singleton DetectionStore, volatile fields, main-thread gesture | Cross-instance races: multiple `DetectionStore` instances; `@Synchronized` is per-instance; read-modify-write of pending JSON in worker vs MainActivity; unsynchronized `securePackage`/`ocrInFlight`; gesture dispatch off main thread. | `store` `addPending`/`removePending`; `svc` fields |
| H6 | FIXED (UNIT) DiagnosticsBatcher/WriteThrottle/settings cache | SharedPreferences write on every accessibility event (all apps); `DIAG_EVENT_THROTTLE_MS` unused; whole prefs file (incl. JSON blobs) rewritten each time; tree traversal on main thread. | `store.recordAccessibilityEvent`; `svc` ~2206 |

## Medium

| ID | Status | Issue | Evidence |
|---|---|---|---|
| M1 | FIXED protection follows monitoring intent | Secure-app entry gated on heartbeat-based `effectiveStatus()`, detection on `isMonitoringActive()`; stale heartbeat disables UPI guard while detection continues. Default protected list only GPay/PhonePe/Paytm. | `svc` ~207 vs ~236; `store` ~640–655 |
| M2 | FIXED (UNIT) OCR-only recovery + context rules | Fare false positives: spaced "7 NNN" accepted uncorroborated (e.g. "7 100 Feet Road" → ₹100), also on accessibility text; Uber engine drops amounts sharing a line with "min"; bare decimals ≥10.00 become candidates. | `RupeeMisreadRecovery.kt:41,67–73`; `UberOrderDetectionEngine.kt:93,179` |
| M3 | FIXED (UNIT) strict allowlist + ambiguity | Any ≤24-char clickable with match/confirm/accept qualifies (e.g. "Confirm cancel"); last node in traversal wins; OCR picks lowest label. | `ActionLabelPolicy.kt:31–34`; `svc` collectText callback |
| M4 | FIXED (logic) classify(); runtime NOT VERIFIED | Acceptance-confirmation heuristics weak ("call"/"message"+"rider"); scans all ride windows; "still visible" needs bike/parcel/request tokens. | `AcceptanceConfirmationPolicy.kt` |
| M5 | FIXED (UNIT) word boundaries + 2-distance inference | Pickup inference may treat trip distance as pickup; `dropLabelRegex` matches "trip" without word boundary. | `PickupDistancePolicy.kt:68–71, 357–360` |
| M6 | FIXED surfaced errors; restore forces off | Kill switch relies on Flutter→native sync whose errors are swallowed; auto-accept resumes after reboot/update automatically. | `native_bridge.dart:226–233`; `MonitoringRestartReceiver.kt` |
| M7 | FIXED (UNIT) lastSeen + 30 s reappear gap | 10-min stable-key dedupe drops genuinely re-dispatched identical offers; single-slot `SignatureDedupe`. | `store` `PROCESSED_OFFER_TTL_MS` |
| M8 | FIXED (UNIT) MonitoringStatusPolicy | Status can stick at `STARTING` (refresh path never sets RUNNING). | `MainActivity.kt` `startMonitoringInternal` |

## Privacy

| ID | Status | Issue |
|---|---|---|
| P1 | FIXED log PII removed; Log.d stripped in release; dump debug-only | `Log.d` emits pickup raw text and dedupe keys containing addresses; release builds do not strip `Log`. `dumpAutoAcceptState` callable via MethodChannel in release. |
| P2 | FIXED 30-day retention, 7-day address redaction | Addresses stored indefinitely in prefs and SQLite; `deleteOlderThan` never called; `offers_backup_v3` retained. Committed evidence logcats may contain addresses. |

## Dead / incomplete

Status 2026-12-10: EventChannel/publishDetection, isInterestingSnapshot, logWindowSnapshot, DIAG_EVENT_THROTTLE_MS, lastDiagEventAt removed; active root no longer traversed twice; Detection Lab now shows the production OfferEvaluator result. canProcess/resetOcr kept (used by tests). See reports/PRODUCTION_REMEDIATION/.


- EventChannel `publishDetection` has no Dart consumer.
- Unused: `isInterestingSnapshot`, `logWindowSnapshot`, `DIAG_EVENT_THROTTLE_MS`, `lastDiagEventAt`, `OfferIntakeGuard.canProcess`, `DetectionCadence.resetOcr`.
- Active root traversed twice per capture; `identityHashCode` dedupe ineffective.
- Dart confidence threshold not synced to native (fixed 0.6).
- Dart `FareParser` diverges from Kotlin (no Uber engine, no ₹-misread recovery): Detection Lab is not representative. Test-screen assets ship in release.
- No tests for `ShyBlackAccessibilityService` dispatch/verification paths.
- Release APK 82.5 MB (ML Kit bundled via both plugin and native dependency).
- 20+ root-level reports contradict each other and the code.

## Found 2026-12-11 (reports/FINAL_RELEASE_LIVE_TEST/)

| ID | Status | Issue | Evidence |
|---|---|---|---|
| N1 | FIXED in source 2026-12-11 (not yet in an installed APK) | Diagnostics "Persisted" time wrong: `recordPersisted(SystemClock.elapsedRealtime())` rendered by Dart as epoch millis (showed 01:33:58 for a 06:08:29 offer). `lastExtractedAt`/`lastDecidedAt` also store elapsed time but are not displayed. | `svc` ~1316; `FAILURE_ANALYSIS.md` F1 |
| N2 | OPEN (observability) | Pickup distance not visible anywhere in release builds (History/Diagnostics omit it, Log.d stripped, no run-as), so pickup filtering cannot be validated on a release device. | `LIVE_OFFER_DETECTION_REPORT.md` |
| N3 | NOTE (test procedure) | `adb shell uiautomator dump` suppresses ShyBlack's accessibility service while it runs; do not use during live offer windows. | `FAILURE_ANALYSIS.md` F2 |

B3 update 2026-12-11: first REAL DEVICE genuine-offer detection on a release build (Rapido ₹152, background/home screen, 68 ms). Acceptance still not attempted; user decided to keep ComplianceGate off.

## Auto-accept mission (2026-12-11), see `reports/AUTO_ACCEPT_MISSION/`
- **N4: Uber ignores automated accept taps (OPEN, external).** Uber's offer card is an `APPLICATION_OVERLAY` window with no accessibility text or actions, even with the Uber activity in front. 3/3 real `dispatchGesture` taps on Match were delivered (dumpsys input) and ignored. Do not try to bypass it (touch spoofing, etc.).
- **N5: zero-km pickup (RESOLVED 1.0.3).** "2 min (0 km)" used to be treated as a missing pickup. It is now accepted only with a same-row ETA ≤ 3 min (`PickupDistancePolicy.ZERO_KM_MAX_ETA_MIN`).
- **N6: M6 regression (RESOLVED 1.0.4).** With the gate on, Flutter's stored opt-in re-enabled auto-accept after an update. Native now accepts OFF→ON only within 60 s of the dialog arming it (`AutoAcceptEnablePolicy`).
- **N7: release decision trail (RESOLVED 1.0.3).** The `detect` line is now `Log.i` (no screen text).
- ComplianceGate is now **enabled** (owner decision 2026-12-11).

## Uber Match fix / three-platform audit (2026-12-11, 1.0.5+7), see `reports/UBER_MATCH_BUTTON_FIX/`, `reports/THREE_PLATFORM_ACCEPTANCE_AUDIT/`
- **N4 update (still OPEN, external).** 1.0.5 taps only after a settle re-check (same label, position within 8 px, same fare). 4/4 settled taps on Uber's Match (07:47, 07:49, 07:51, 07:55) completed, and Uber still ignored them. OCR verification saw the card still offering until it timed out. Total: 7/7 ignored. Not bypassed.
- **N8: stale OCR tap coordinates (RESOLVED 1.0.5).** The tap used detection-frame coordinates captured mid-animation (y=2267 vs settled 2225). `GestureSettlePolicy` + `settleAndDispatchGesture` re-capture the crop before the tap.
- **N9: Uber verification blind (RESOLVED 1.0.5).** a11y-only verification always returned UNVERIFIED for Uber. After a gesture, the platform window is now OCR'd (`verifyAcceptAction(ocrVerify=true)`).
- **N10: misleading notification action (RESOLVED 1.0.5).** "Match in <platform>" only launched the app. It is now "Open <platform>". No code ever sends a notification PendingIntent.
- **N11: Rapido/Ola accept button and confirmation phrases unvalidated (OPEN).** No live Rapido offer since auto-accept was enabled; Ola account under review.

## Uber visual Match target (2026-12-11, 1.0.6/1.0.7), see `reports/UBER_VISUAL_MATCH_ACCEPTANCE/`
- **N4 update (OPEN, external).** The 08:22 probe of a genuine offer shows Uber's card window (`APPLICATION_OVERLAY`) has input flags `NOT_FOCUSABLE | WATCH_OUTSIDE_TOUCH`: no `SENSITIVE_FOR_PRIVACY`, not obscured. Android delivers the gesture. Uber discards it inside its own views. Retrying would not change that; not bypassed.
- **N12: green target indicator (ADDED 1.0.6).** `TargetIndicatorOverlay` + `MatchButtonBounds`, Uber only. The box window is exempt from self-masking so OCR still reads "Match". Not yet observed live.
- **N13: button height ratio (RESOLVED 1.0.7).** The real Uber Match bar is 5.2× the tight text height. The limit was raised from 5× to 8×.

## Re-evaluation, input investigation, platform-aware fixes (2026-12-11, 1.0.8–1.0.10), see `reports/UBER_INPUT_INVESTIGATION/`, `reports/INDUSTRY_BENCHMARK/`, `reports/PLATFORM_AWARE_FIXES/`
- **N4 update (CLOSED as external, by design 1.0.10).**
  - `input_interaction` shows Android delivering ShyBlack's taps to Uber's window (08:52, 09:20, 09:28). Uber ignores them: 0/11.
  - Most likely cause: Android 16+ `accessibilityDataSensitive` or an equivalent app check against non-`isAccessibilityTool` services. Unconfirmed.
  - Uber is now fixed to MANUAL (`PlatformInteractionPolicy`). No bypass is attempted.
- **N12 update.** The green indicator was observed live (08:39–09:28). 1.0.9 removes the box once the card is gone. 1.0.10 shows it for all platforms, including MANUAL highlights.
- **N14: first-frame unreadable pickup suppressed later frames (RESOLVED 1.0.8; extended 1.0.10).**
  - `OfferReevaluationPolicy` gives one claim within 20 s.
  - In 1.0.10 a manual-mode platform may claim it for the driver highlight.
- **N15: no phone-call gate (RESOLVED 1.0.10, live verification pending).**
  - 09:36:00 REAL DEVICE: a tap was dispatched during a call; it reached no app window.
  - `CallSafetyPolicy`: `AudioManager.mode` must be NORMAL; checked at dispatch start and immediately before the click or gesture.
    Since 1.0.48 (owner decision 2026-12-22) this applies to Multi-clicker and auto reject only; automatic acceptance continues during a call (`blocksAutoAccept` = false, logged as `accept-during-call-allowed`).
- **N16: dispatch-time freshness (RESOLVED 1.0.10, gesture path; live verification pending).**
  - The settle frame was about 290 ms old at dispatch.
  - `DispatchFreshnessPolicy`: a raw re-capture of the label pixels must match and be ≤100 ms old at `dispatchGesture`.
  - The node path already re-validates the live node.
- **N11 (OPEN).** Rapido and Ola: accept control, tap vs swipe, and confirmation phrases are still not validated live.
- **N17: Rapido offers rejected as unreadable (RESOLVED 1.0.11, live tap pending).**
  - The live overlay card shows `₹base + ₹bonus` and two unlabelled distances (pickup first).
  - 1.0.11: the `+` add-on is excluded (base only), order inference is on for Rapido, and an accept control with no fare gets one OCR read.
  - Ola is unchanged.
- **N18: Rapido acceptance unverified (RESOLVED 1.0.13, live-confirmed 22:56:24: verify CONFIRMED via node-path OCR at +2.8 s).**
  - Rapido's offer shows over the keyguard; its in-order screen does not.
  - Verification now keeps checking (every 2 s, up to 60 s) while no platform window is visible.
  - Rapido in-order phrases were added.
  - First confirmed automatic acceptance: Rapido 22:21:54 (REAL DEVICE).
- **N19: OCR assist re-runs on Rapido in-ride screens (OPEN, minor).** A screen showing a fare with no usable pickup triggers repeated `ocr-assist-fallback` lines. There is no tap risk, only battery.
- **N19 update (measured, deferred).** Across all in-ride periods, OCR assist actually ran 11 times. The 79 other `ocr-assist-fallback` lines were idle-gate skips with no OCR. The cost is negligible. A planned skip when a11y text already shows in-ride phrases is deferred until the driver is off shift, because installing resets auto-accept.
- **N20: verification could be fooled by a previous ride's in-order screen (FIXED in 1.0.14, installed 23:13:57; not observed live).** Only the offer window or a window first seen after the action may confirm.

## Universal compatibility audit (2026-12-12), see `reports/UNIVERSAL_COMPATIBILITY/`
Other user's phone: Rapido 2 detected / 2 eligible / 0 accepted, rows "Awaiting driver". Cause on that phone NOT determined (no device evidence yet). Candidates in `RAPIDO_EXECUTION_ROOT_CAUSE.md` §5.
- **U1 (FIXED 2026-12-12, UNIT; see `reports/PHASE_0_3_REMEDIATION/`):** status line now shows `OfferOutcome`; pending report reads "No report from you". Was: "Awaiting driver" = `DriverConfirmation.pending`, written only by the manual sheet; even a verified native accept shows it. `ride_offer.dart:9`.
- **U2 (FIXED 2026-12-12, UNIT):** canonical `OfferOutcome` keeps these distinct in the UI (`resolvedAcceptanceState` itself unchanged). Was: `resolvedAcceptanceState()` collapses acceptanceAuthorized/driverActionRequired/actionBlocked/actionSimulated/actionExecuted to "Action pending".
- **U3 (FIXED 2026-12-12, UNIT; labelling only):** captions say "Passed fare checks — not acceptance"; `decisionCode` shows why no tap (e.g. pickup_unreadable). Was: Dashboard "Eligible" is fare-only; an unreadable pickup stays ELIGIBLE but never auto-accepts (correct fail-closed).
- **U4 (OPEN, needs UNIT test):** accept label is checked on `text + " " + contentDescription`; a node with both set ("Accept"/"Accept") is not allowlisted. svc `collectText`, `executeAcceptAction` label recheck.
- **U5 (OPEN):** accept labels / confirmation phrases are English (+1 Tamil token) only.
- **U6 (FIXED 2026-12-12, UNIT; not run on device):** `getDeviceReport` + redacted export on the Diagnostics screen. Was: no device identity (`Build.MANUFACTURER/MODEL/SDK_INT`) in any diagnostic; no export.
- **U7 (NOTE):** Rapido has only ever been dispatched via `path=node` (9/9 unique) and verified via OCR (3/3 CONFIRMED). The Rapido gesture path is unexercised; on API 28–29 there is no OCR assist or OCR verify at all.

## Master engineering audit (2026-12-12), see `reports/MASTER_ENGINEERING_AUDIT/`
- **S1 (FIXED 2026-12-12, UNIT):** `updateDriverConfirmation` keeps native states with rank > 30; the sheet hides confirm after a verified accept. Was: the History manual sheet (`canConfirm`, `ride_history_page.dart:312`) ignores the native state, and `updateDriverConfirmation` overwrites `acceptance_state`. A verified accept can be downgraded to `acceptanceUnverified` (Accepted counter −1) or `dismissed`.
- **S2 (PARTIAL 2026-12-12):** Dart outcome shows stale authorized as OFFER_EXPIRED and stale delivered as VERIFICATION_UNKNOWN; native still has no EXPIRED. Was: no native EXPIRED/timeout. Records left in `acceptanceAuthorized`/`actionAttempted` show "Action pending" forever.
- **S3 (OPEN):** verification FAILED scans all platform windows (CONFIRMED is restricted by N20). A stale "missed the order" text can mark a new success FAILED (terminal).
- **L7 (FIXED 2026-12-12, UNIT, guarded by a test scanning lib/):** Was: dashboard Accepted caption is hard-coded "Verified by Uber" (`dashboard_page.dart:408`).
- **L3 (FIXED 2026-12-12, UNIT):** events carry stage/reason/actionMethod/verification*; schema v6 stores them (L1/L2/L4 also propagated). Was: state events carry `{recordId, state, at}` only; every block/failure reason is lost at the bridge.
- **Evidence (de-duplicated):** Rapido 9 taps → 5 accepted by Rapido, 3 software-verified, 0 false CONFIRMED. Uber 0/17. Ola 0 observations. Only device: moto g57 power, Android 17.
- **External:** Google Play prohibits autonomous Accessibility actions by non-accessibility tools; Android 16+ `accessibilityDataSensitive` can deny non-tool services (likely Uber's mechanism; unproven).

## D1 — Duplicate physical tap per offer (OPEN, CRITICAL, 2026-12-12)
Native `OfferIdentity` key is "" for Rapido/Ola (only uberDetails fields are passed,
svc ~1442), so dedupe falls back to the text fingerprint; a re-rendered frame becomes a new
record and the node dispatch path has no per-offer single-flight guard. Dart recomputes the key
with `actionLabel`, so history hides the second record and its action events.
Proposed fix (unwired): `accessibility/ActionSingleFlightGuard.kt`. Evidence and tests:
`reports/DUPLICATE_TAP_INCIDENT/`. Auto-accept must stay disabled until fixed.

## O1 — Test-mode decisions are not in Flutter history (OPEN, 2026-12-12)
With `auto_accept_test_mode=true` (the current safety lock), `evaluateAndRecord` sets
`accepted = true` without `addPending`, so offers appear only in auto-accept test results and
logcat. Real-device validation under the lock cannot use the History screen. Evidence:
`reports/ALL_APP_BACKGROUND_IMPLEMENTATION/CURRENT_ARCHITECTURE.md`.

## Engineering recovery (2026-12-12 evening), see `reports/ENGINEERING_RECOVERY/`
- **D1 update: FIXED (UNIT; installed 18:29:46 debug `ed137d41…`; real-tap refusal NOT VERIFIED, no taps authorized).**
  - `ActionSingleFlightGuard` is wired into `dispatchRealAccept`: key platform + fare, claims committed to prefs `action_single_flight_claims`, 60 s hold. A refusal records `blocked_duplicate_action`.
  - Native identity is `OfferIdentity.forDetection` (Rapido/Ola use the action label, as Dart does).
  - Dedupe needs a compatible pickup (unknown, or ≤ 0.3 km) natively and in Flutter `insertIfNew`.
  - `markDispatched` is not wired (status informational only).
- **O1: FIXED.** Test-mode non-duplicates are `addPending`'d with their real gate state (`actionBlocked`).
- **DR1: FIXED.** `not-visible-ride-window` was 99.97 % Uber/Rapido floating bubbles (131/210 px, no text). `WindowInspectionPolicy.decide` now gives precise reasons (`small-ride-window`, `no-bounds`, …).
- **DR2: FIXED.** An active root missing from `getWindows()` (race) now uses its own node bounds instead of null.
- **DR5: FIXED.** Flutter merged distinct same-fare offers (key = fare + label) within 30 s.
- **U4: FIXED (UNIT).** `ActionLabelPolicy.labelForNode`.
- **S3: still OPEN, deliberately.** A change was tried and reverted: the existing test `oldScreenStillReportsFailure` encodes the intended behaviour, and the device instance is unproven.
- **Platform authorization:** no evidence of Rapido/Uber/Ola permission for automated acceptance. Classified BLOCKED in the matrix. `ComplianceGate` is still true (owner decision of 2026-12-11); changing it is the owner's call.
- **Settings change observed 18:19 (not by Claude):** someone turned on production auto-accept and set the minimum to ₹42 on the phone. The update at 18:29 forced auto-accept OFF (M6), with the owner's approval. The ₹42 minimum was kept.


## Compliance gate OFF (2026-12-12, owner decision)

- `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` / `kPlatformAcceptanceAuthorized = false`: no platform authorization. `PlatformInteractionPolicy` ANDs with the gate (all platforms MANUAL); the Settings switch is disabled. Guarded by `ComplianceHardBlockTest` and `test/compliance_gate_test.dart` (Dart↔Kotlin sync check). Do not re-enable without documented platform authorization.
- OPEN: the device minimum fare is still ₹42 (an unconfirmed change at ~18:19). The owner wants ₹50. Set it through ShyBlack → Fare settings (Flutter SQLite is authoritative and pushes to native). Do not drive the UI while ride apps are online.

## Notifications (2026-12-12, FIXED)

- ROOT CAUSE: `AutoAcceptPolicy.shouldNotifyEligible` returned false while test mode was ON (ON since ~09:00), so no eligible-offer notification was sent after 08:50:33 (31 eligible offers missed). Fixed by `OfferNotificationPolicy`: notify unique persisted offers whatever the test mode, stable id per offer, per-offer `notificationStatus` (schema v7 `notification_status`). REAL DEVICE: Rapido ₹74 → 1 notification posted while backgrounded.
- OPEN: the notification-tap → History and "Open <Platform> to accept" paths are not device-verified. The status is lost to history if Flutter drains the record within ms of posting (UI open); diagnostics still count it.

## Rapido acceptance fix (2026-12-12)
- Rapido has its own limits (`RapidoConfig`: ₹50, 2.0 km, auto-accept OFF). Uber and Ola still use the global limits. **Open:** no Flutter UI for the Rapido values (debug intent only); the Fare settings screen shows only the global minimum.
- FIXED R1: Rapido fare-less exit frames are no longer saved as new rejected offers (`RapidoExitFramePolicy`). Device: NOT VERIFIED yet.
- FIXED R2: Rapido "₹⏎1.4 km" is no longer read as ₹1.40 (`FareExtractor`, Rapido only).
- REAL DEVICE: the Rapido Accept target is a clickable `View` with empty text and desc (label from its child), found uniquely. Real dispatch stays BLOCKED (ComplianceGate). No official Rapido acceptance interface exists; Rapido Captain has a native Auto Accept setting.
- Release APK BLOCKED: signing env vars absent; stale `app-release.apk` (2026-12-11 23:11) in build/ is not current.

## Auto-accept configuration (2026-12-12)
- FIXED: the single original flag `automatic_acceptance_enabled` (Settings → Automatic acceptance) is editable and persists again. Its stored choice is no longer ANDed with the gate. Native execution still receives false while ComplianceGate is off; the UI shows "Execution BLOCKED".
- Per-platform auto-accept flags (00824f2, and Rapido's from 9db2d1c) were REMOVED at the owner's request. Do not reintroduce them; exactly one auto-accept setting exists.
- Open: on-device UI toggle/restart check (owner action); release signing unconfigured.

## Live release test + Rapido investigation (2026-12-13), see `reports/USB_E2E_LIVE_20261213/`, `reports/RAPIDO_AUTO_ACCEPT_FIX/`
- Device now runs the RELEASE 1.0.14+16 build signed with the owner's QA key (`E:\Shy Black\signing\shyblack_smart_ride_qa.jks`), APK `274ecf53…`. Not debuggable: no `run-as`.
- Rapido Captain's package is `com.rapido.rider` (label "Rapido Captain" 5.103.0); there is no `com.rapido.captain` on this phone.
- "Rapido auto-accept stopped" = `8e4115e` gate OFF (owner decision), not a code regression. Last confirmed accepts: `669640d`, 12-11 22:56/23:00/23:08. BLOCKED pending authorization.
- **F1 (FIXED 2026-12-13, REAL DEVICE 08:29–08:32; APK `2342ccea…`):** 8 s no-pickup exit window in `RapidoExitFramePolicy`. Was: Rapido closing frames with no fare AND no pickup (OCR) are saved as "rejected" offers; R1 needs a pickup to match, and `RapidoAcceptanceFixTest` asserts `exit(null,null)==false` by design. Owner decision.
- **F2 (FIXED 2026-12-13, UNIT; live not yet observed):** fare-less Rapido frames held 3 s (`ENTRY_HOLD_MS`) and dropped if their card's fare appears. Was: opening frames before the fare is drawn (pickup known) are saved as "rejected" (08:09:11/12).
- **F3 (OPEN, cosmetic):** highlight banner says "TAP CONFIRM" while Rapido's button reads "Accept".
- REAL DEVICE 07:51–08:14: 11 genuine Rapido offers (10 eligible, all notified + highlighted, 1 below ₹42), 0 dispatches, no acceptance observed.

## AR1 — `blocked_duplicate_action` on a genuine Rapido ₹108 offer (2026-12-13), see `reports/AUTO_ACCEPT_ROOT_CAUSE/`
- FIXED (UNIT): a single-flight claim is released when its attempt stopped before any tap (`ActionClaimLifecyclePolicy.releaseAfterBlock`) or verification returned FAILED. Pre-reboot claims (elapsedRealtime reset) are discarded. `markDispatched` is wired (DISPATCHED / DISPATCH_FAILED, still held).
- FIXED (UNIT): the refusal is stored as `actionBlocked`, not `acceptanceFailed`, and has text. The History "Acceptance method" comes from evidence (`AcceptanceMethodText`); it used to say "Notification + manual driver action" for every eligible row, automatic taps included.
- OPEN (by design): the action key is still platform + fare. A different same-fare offer within 60 s after a delivered tap is refused (D1 trade-off, owner's call).
- OPEN: Uber identity includes OCR'd addresses, so one card splits into several records ~7 s apart (device 11:11/11:24/11:28). The guard correctly refuses them.
- Device: installed 2026-12-13 22:58 (release APK `2079fce4…`, QA cert, data kept; the update forced auto-accept OFF per M6). Live acceptance NOT VERIFIED. The ₹108 predecessor claim is unproven (logcat rotated).

## 2026-12-13/14 — NT1, UC1, Ola status

- **NT1 (fixed, UNIT):** eligible-offer alerts and the monitoring notification claimed a tap was coming while auto accept was forced OFF by update/reboot (REAL DEVICE 23:15:01, Rapido ₹109). Wording now states the real state; a notice is posted when M6 forces auto accept OFF. Text only.
- **UC1 (new, UNIT):** Uber ignores accessibility gestures (0/9 confirmed, 5 STILL_OFFERING, U8 overlay fix already installed; no Match node exists). After 3 STILL_OFFERING Uber taps further Uber taps are withheld (`blocked_platform_ignored_taps`); reset on Uber versionCode change or Settings re-confirm. Previously: do not "fix" with Shizuku/ADB injection (platform-restriction bypass). **Superseded by the owner 2026-12-23**, after the account-block risk was explained: fast tap methods are explicit Settings switches, off by default. See FT1.
- **Ola:** no genuine Ola offer captured yet (0 `platform=ola` log lines). Ola path is the shared one, unverified.
- Reports: `reports/UBER_OLA_AUTOMATION_RESEARCH/`. APK `a8a54263…` installed 2026-12-14 03:14 (adb install -r).
- **SB1 (fixed 2026-12-14, UNIT + REAL DEVICE):** dashboard showed "Automatic acceptance is switched ON" after an update forced native OFF (launch sync ran before settings loaded; no resync while monitoring stopped). Banner now derives from stored AND native (`autoAcceptDisplay`, fail closed); controller syncs after every settings push and on resume. APK `c07af92e…` installed 03:35. Report: `reports/AUTO_ACCEPT_STATUS_BANNER_FIX/REPORT.md`.

## Multi-platform engine (2026-12-19), see `reports/MULTI_PLATFORM_ENGINE/REPORT.md`
- **N30 (OPEN, by design):** reference APK "auto ride acceter v7.1" (`com.devtools.screenguard`) taps via hidden-API `IInputManager.injectInputEvent` (Shizuku), shell `input tap`, and a shell-uid daemon on TCP 55778; plus `AntiDetection` and an exported permission-less TEST_TAP receiver. Not reproduced. Privileged provider is probe-only. Shizuku itself was removed 2026-12-23 (owner: one app only). See FT1.
- **FT1 (OPEN, 2026-12-23):** `fasttap/` adds two Premium switches (Settings, Fast tap): `builtInHelper` (`TapHelperServer`, started once over the phone's own Wireless debugging, 127.0.0.1 + random token) and `wirelessAdb` (one `input` command per tap; ADB stays connected). Pairing code goes through a notification. All dispatch gates and the 3-ignored-taps Uber limit still apply; both switches may be on; each offer gets one tap by the first connected method (helper, then ADB, then accessibility); the Uber streak is per method; auto-reject and multi-clicker still use accessibility. NOT VERIFIED: Gradle/R8 build, dependency download, `flutter analyze`/`flutter test`, any device. Check on the phone: helper survives Wi-Fi/Wireless debugging off, hidden API on Android 17, mDNS under Android 17 local-network permission, tap latency. 1.0.50: Gradle/R8 build and tests pass (UNIT). REAL DEVICE 2026-12-23 21:52 (g57 power): `link method=wirelessAdb status=ready` logged, but the Fast tap page showed no Connected/Paired state (it read the status once, before the background connect finished). 1.0.51: page re-reads every 2 s while open; a `paired` flag is kept after a successful pairing/connection (step 3 done, "Paired, not connected"). Fast tap acceptance on a real offer still NOT VERIFIED. Same 1.0.51 (owner 2026-12-23): Settings shows Fast tap and Auto reject as direct switches (like Automatic acceptance); Action providers merged into "Tap method & Fast tap"; pickup input 0–10 km (0 km is now a real limit in `PickupDistancePolicy.exceedsLimit`, which used to treat <=0 as "no limit"; stored values up to 50 km still load); minimum fare input ₹30–5,000. Known limit: Wireless debugging works only on Wi-Fi, so on mobile data fast tap disconnects and Uber falls back to accessibility (UC1 may then withhold the tap). Uber 22:00 non-accepts NOT diagnosed from logs (phone disconnected).
- **N31 (OPEN):** Jugnoo, RedTaxi, Bharat Taxi not installed on the test phone → NOT_VERIFIED in `PlatformSupportRegistry`, no package. Reference APK package IDs are guesses (its Porter IDs were wrong).
- **N32 (FIXED 1.0.41, UNIT):** `RideAcceptanceVerifier.finalVerdict` now decides the final state in `finalizeOnWorker` (same lifecycle; adds EXPIRED/PLATFORM_IGNORED/UNKNOWN; log `accept-verdict`). Uber ignored-taps state now makes offers MANUAL at decision time (highlight) instead of blocked at dispatch. Instrumented tests in `src/androidTest` are BUILD-only (emulator only; never on the live phone). See `reports/UBER_OLA_ACCEPTANCE/`.
- Schema v9: `acceptance_events`, `action_attempts`, `action_provider_diagnostics` (append-only). Opening the DB rewrites no row; only native evidence can write `acceptedConfirmed`.
- Manual only (Settings → Action providers) makes offers MANUAL at decision time (`ActionProviderSelector.permitsAutomaticDecision`); dispatch check is the second guard.

## 2026-12-24 (1.0.52+54): live Uber test follow-ups

- **RT1 re-tap after accept (FIXED in code, UNIT):** live 06:38:02 Uber ₹74.63 accepted via builtInHelper; at 06:40:56 the trip screen showed the same fare with a "Confirm" label and was tapped again (the 60 s single-flight hold had expired). A claim whose tap was delivered now holds for 30 min after the claim (`ActionSingleFlightGuard.DISPATCHED_HOLD_MS`). Gap: the key is platform+exact fare, so a misread fare (06:38:08 OCR read "4.63") would not be blocked.
- **IND1 green indicator removed:** `TargetIndicatorOverlay` draws nothing (box and top-left strip gone, manual-mode highlight gone); it only keeps the "acting" state the multi-clicker pauses on.
- **AD1 accept delay removed:** setting, bridge methods, tile and `AcceptDelayPolicy` deleted; tap is never delayed; old `accept_delay_ms` pref is deleted on service connect.
- **SC1 accessibility scope:** `packageNames` = supported ride driver apps only (XML + `applyServiceInfo`, `AccessibilityScopePolicy`). Payment-app protection now runs from the periodic tick (`secureTick`) because payment-app events no longer arrive. Risks to verify on device: window retrieval of non-ride apps (expected unaffected), and null-package TYPE_WINDOWS_CHANGED events are dropped by Android's filter, so detection of a new overlay may wait for an Uber content event or the 800–1000 ms tick. Whether GPay/PhonePe stop blocking is UNVERIFIED (they likely check for any enabled service).
- **SP1 speed (not solved):** live timeline offer cab854d1: event→identified 405 ms (OCR), settle screenshot 262 ms, confirm screenshot stale (104 ms vs 100 ms limit) + reconfirm ≈ 670 ms, 300 ms Uber press; event→tap 1357 ms, tap complete ≈ 1.7 s. Screenshots are spaced ≥350 ms by Android. Further cuts need owner decisions: 100 ms press on fast tap (U9 risk), relaxing the 100 ms freshness limit, or dropping the settle re-read of the fare.
- **RT2 re-posted order refused (FIXED in code, UNIT; 1.0.53+55):** live 07:29:58 Uber ₹77.25 accepted (window 587, wirelessAdb); rider cancelled; Uber re-posted the same fare at 07:30:32 (window 594) and 07:31:02 (window 596), both `accept-single-flight-refused heldStatus=DISPATCHED`. A delivered claim is now released for a different window that is an Uber bottom card (top ≥ 40 % of screen, `RepostPolicy`); the 06:40 trip screen (top 115 px) stays refused; the same window is never re-tapped. Claims store the window id (codec reads old 5-field lines).
- **PR1 fast tap press 50 ms (owner request, 1.0.53+55):** fast tap paths press 50 ms (was 300 ms on Uber); accessibility gestures keep 300 ms on Uber (U9). Untested on a live offer.
- **FT2 Fast tap ON after update (FIXED):** `FastTap.forceOff` runs in `MonitoringRestartReceiver` on update/reboot like auto accept, auto reject and the multi-clicker (pairing kept).
- **FP1 fixed port (owner request, 1.0.54+56):** after the first Wireless-debugging connection ShyBlack sends `tcpip:5555` and reconnects on 127.0.0.1:5555, so Fast tap works with Wi-Fi off until a reboot (`LocalAdb.openFixedPort`). Turning Fast tap off (or the update/reboot force-off) sends `usb:` to close it. Exposure: adbd listens on all interfaces, so other devices on the same Wi-Fi/hotspot can reach port 5555; ADB RSA key authorization still applies (unknown hosts get the "Allow debugging?" prompt). Not yet verified on a real device.
- **FP2 fixed port rework (1.0.55+57):** owner reported 2026-12-24 ~14:14 that accept stopped with the hotspot off. REAL DEVICE 18:32 (g57 power, Android 17, 1.0.54, Wi-Fi not connected): the port had NOT closed; adbd and `shyblack_tap` had run since ~12:51:54 through the 13:05 and 18:30 Wi-Fi changes, with live sockets to 5555 and the helper. History + usagestats (REAL DEVICE): no offer was detected after 12:52; monitoring service stopped 12:53:51 (by whom unknown) and Uber was last open 12:53:56, so there was nothing to accept at 14:14. The only offer while Wi-Fi was off (12:46:06-12:51:48) was 12:49:43 Rs 81.53, refused by the driver's own pickup limit (4.10 km > 2.80 km), not by Fast tap. So the owner's report is NOT evidence of a port or tap failure. The entitlement gap below is a possible weakness found in code, never observed: a tap needs the 60 s token, and one stalled refresh (30 s delay plus timeouts up to 26 s) during a network change could let it expire. Changes: failed refresh retried after 3/5/10 s and at once on a new network, over the current network (`RefreshBackoff`; the 60 s token rule is unchanged); Fast tap reconnects 3 s after Wi-Fi joins and checks 1 s after it leaves; the screen stops saying "works without Wi-Fi" when the port does not answer or USB debugging is off; turning the last method off warns first; journal gains `accept-entitlement`, `fasttap-link`, `fasttap-port`, `fasttap-touch-failed`. That USB debugging off stops adbd when Wi-Fi goes off is from Android's design, NOT VERIFIED on a device. Real-offer acceptance on mobile data NOT VERIFIED.
- **PT1 approved Uber offers given up before the tap (FIXED in code, UNIT; 1.0.55+57):** REAL DEVICE 2026-12-24, 1.0.54, Wi-Fi off, both fast tap methods connected: Rs 127.09 at 19:34:07 (MATCH) blocked `failed_stale_action_node`, at 19:34:22 (CONFIRM) blocked `failed_stale_offer_window`; no tap was sent. Not Wi-Fi or port. First: the U10 node probe found a node that was already replaced and had no fallback, though Uber's card window stayed until 19:34:12.8. Second: probably correct, an incoming call was opening its full screen (19:34:23.46). Second attempts existed only for an unreadable pickup. Fix: `PreTapRetryPolicy` (node unusable -> screenshot-checked tap; covered card or failed capture -> at most 2 fresh looks in the same window, all gates repeated; changed pixels, authorization refusals and sent taps final). Late first read (6.7 s) of the 19:34:00 card: `UnattributedOverlayPolicy` treated a root-less, package-less overlay as Uber only within 30 min of the last Uber event; Uber was last in front at 19:02:20, the 19:31:55 card (29.6 min) was read at once, the 19:34:00 card (31.7 min) only after touches at 19:34:06. Strongly supported by timing, not directly logged. Limit is now 12 h. A stale window cache is unlikely (AOSP main/master sends null-package TYPE_WINDOWS_CHANGED for cache consistency; client side not read). `win-large` lines are now journaled (skip reason, uberEventAgoMs). OPEN: after a service restart no Uber overlay without a package is read until Uber sends one event.
- **IC1 Implementation charges (owner request 2026-12-24, 1.0.55+57; UNIT only):** separate one-time payment of Rs 100 (`functions/src/core/implementation.ts`, callable `createImplementationOrder`; admin TEST, normal user LIVE). Never touches the 24 h pass. Paid: Telegram channel + User guide (`guideVisibleProvider`). The User guide is hidden for unpaid accounts once the server offers the payment; until the functions are DEPLOYED the app shows neither the payment nor the lock. Guide pictures: `flutter test tool/guide_screens_test.dart` (sample data). NOT VERIFIED: a real Razorpay payment.
- **MC1 offer card over another ride app never tapped (FIXED in code, UNIT; 1.0.56+58):** REAL DEVICE 2026-12-25 (moto g45, Android 15, 1.0.55, 45 eligible offers read from History + usagestats): 7 blocked `failed_foreground_platform_conflict` while the card floated over another ride app that had been open 4 s to 8 min. Now `DispatchAuthorizationPolicy.offerCardOnTop`: allowed only when the offer's own window id is topmost at the button and the app behind shows no known trip screen (Rapido `InOrderActivity`, Ola `BookingBaseActivity`; unknown Rapido/Ola screen = blocked). Uber uses one activity for everything, so an Uber trip cannot be told apart. Auto reject unchanged. 2 of the 7 had such a screen in front and stay blocked.
- **SE1 ended pass not announced (FIXED in code, UNIT; 1.0.56+58):** same day: pass ended 06:36, renewed 09:46; 9 offers blocked (plus 1 expired) as "safety gate". The gate was right; now reason `blocked_pass_ended`, one alert (`DriverAlertPolicy`), and the permanent notification follows the real state every 5 s (it was only redrawn on start/pause/refresh).
- **FT3 Fast tap not connected (OPEN on device; alerts/connection fixes UNIT, 1.0.56+58):** same day all 21 accept taps went by accessibility: Rapido confirmed, Ola 0 of 7 confirmed. Added dashboard warning + alert, pass proof refreshed while the app is open with accessibility off (Fast tap could not connect during setup; banner said "Blocked" beside an active pass). Also ANR 2026-12-24 22:28 in `FastTapPairingReceiver` (broadcast held open while connecting): released within 7 s.
- **DS1 dashboard mixed auto reject taps into "Tap sent"/"Result unknown" (FIXED, UNIT; 1.0.56+58).**
- **OPEN (same day):** 6 Rapido taps delivered but no in-ride screen opened (lost to another captain or ignored: not known). 4 Ola taps were followed within 1-3 s by `BookingBaseActivity`: maybe real acceptances the verifier missed; needs the driver's Ola trip list. Monitoring was stopped 13 times through the explicit Stop path, source not recorded; `monitoring-stop source=` is now journaled.
