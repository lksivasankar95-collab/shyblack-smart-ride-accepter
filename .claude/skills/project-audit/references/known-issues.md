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
