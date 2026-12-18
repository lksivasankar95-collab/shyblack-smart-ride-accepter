# Speed optimization fix — 1.0.38+40 — 2026-12-18

Labels: **UNIT** (JVM tests), **BUILD**, **CODE**. **Nothing here is REAL DEVICE verified.**
APK not installed, not staged, not published (owner instruction).

## Files changed

| File | Change |
|---|---|
| `android/.../accessibility/OcrSchedulingPolicy.kt` | `AdaptiveInspectionCadence`: while monitoring, warm/idle/quiet intervals 2 s / 5 s / 3 s → **1 s** (active stays 0.8 s); monitoring OFF → 5 s heal-only beat (`monitoring` parameter) |
| `android/.../accessibility/GestureSettlePolicy.kt` | Bounded fare vote `fareVerdict` (CONFIRMED / PENDING / AMBIGUOUS); `decide` takes all settle-frame readings; `canSkipSettle` for Uber screenshot sequencing |
| `android/.../accessibility/OfferStageTimeline.kt` (new) | Per-offer stage timestamps → one `offer-timeline` log line |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | Passes monitoring state to the cadence; accumulates fare readings across settle rechecks; remembers Uber detection frames (fare, label pixels, measured button) and skips the settle screenshot only when a ≤1 s older frame agrees; final confirmation screenshot unchanged; timeline hooks (start, safety, attempt, result) |
| `android/app/src/test/.../DetectionSchedulingTest.kt` | Cadence tests updated (intentional behaviour change) + monitoring-off test |
| `android/app/src/test/.../GestureSettlePolicyTest.kt` | "different fare cancels" → now RECHECK once; new tests: two conflicts cancel, misread then majority dispatches, bounded vote, skip rules |
| `android/app/src/test/.../CrossPlatformFareArbiterTest.kt` | +2 simultaneous-offer tests |
| `android/app/src/test/.../OfferStageTimelineTest.kt` (new) | 3 tests |
| `lib/features/diagnostics/diagnostics_page.dart` | (earlier request) Export button hidden in release builds |
| `pubspec.yaml` | 1.0.37+39 → **1.0.38+40** |

## Rules implemented

**1. Cadence.** Monitoring ON: every phase ≤ 1 s. Monitoring OFF: 5 s, no inspection (as before:
the tick inspects only when `isMonitoringActive`). OCR is not made more frequent: OCR keeps its
own gates (`OcrIdleGate` 10 s recheck of unchanged screens, 1.5 s OCR minimum). Uses only
existing `postDelayed`; no new permissions, no wake locks.

**2. Uber screenshots.** Sequence was always: detect → settle → confirm → tap. The settle
screenshot is now skipped only if the previous detection frame of the same window, ≤ 1000 ms
older, has the same label, same position (±8 px) and the same readable fare. The final
confirmation screenshot (label pixels must match, ≤ 100 ms old at the tap) is **never** skipped.

**3. Fare vote.** Detection fare = expected. Settle-frame readings vote:
- tap only when ≥ 1 independent reading agrees **and** agreeing > disagreeing;
- 2 disagreeing readings → **AMBIGUOUS → cancel**;
- unreadable frames count nothing; budget 4 frames, then cancel;
- unknown expected fare → cancel.
Change: one different reading used to cancel at once; now it asks for another frame.

**4. Timeline log** (`ShyBlackTiming`, numbers only):
`offer-timeline offerId=… platform=… appearedToDetectedMs detectedToOcrMs detectedToFareReadMs
fareReadToValidatedMs validatedToSafetyMs safetyToAttemptMs attemptToResultMs appearedToAttemptMs
appearedToResultMs result=<CONFIRMED|…:reason | blocked:reason>`.
"Appeared" = event time minus Android's delivery delay (equals detection when unknown).

## Safety (unchanged)

No change to: ComplianceGate, `automaticAcceptanceEnabled` default (OFF), per-platform
interaction modes, dispatch authorization, freshness/stale checks, single-flight duplicate
claims, call block, UPI/payment-app block, minimum fare, max pickup distance, Ola countdown
handling, Razorpay/Firebase/payment mode/backend, permissions. No Shizuku.
Note: the brief says "preserve the manual-only restriction". The code is not manual-only
(the owner re-enabled ComplianceGate on 2026-12-13; auto accept stays OFF by default and is
turned on only through the confirmed Settings dialog). That state was preserved, not changed.

## Tests

| Suite | Result |
|---|---|
| Kotlin JVM `:app:testDebugUnitTest` | **695 / 695 pass**, 0 failures, 0 skipped (incl. GestureSettlePolicy 14, DetectionScheduling 17, CrossPlatformFareArbiter 15, OfferStageTimeline 3, ComplianceHardBlock 10) |
| Flutter `flutter test` | **424 / 424 pass** |
| `flutter analyze` | No issues |

## Latency, before → after (CODE / UNIT; not measured on a device)

| Case | Before | After |
|---|---|---|
| Offer drawn with no accessibility event, 15 s–2 min after ride activity | wait ≤ 2 s | ≤ 1 s |
| same, 2–10 min | ≤ 5 s | ≤ 1 s |
| same, > 10 min / after restart | ≤ 3 s | ≤ 1 s |
| Uber, settle skipped (prior frame agrees) | detect + settle + confirm ≈ 1.0–1.5 s | one ~350 ms screenshot step less |
| Uber, one misread fare in settle | cancelled → **offer lost** | 1 more frame (~0.35–0.4 s), then tap if majority agrees |
| Rapido node path when an event arrives | ~0.16 s (REAL DEVICE, n=22) | unchanged |

How often the Uber skip applies on real offers is **unknown** (needs two detection frames before
dispatch). Real numbers will come from the new `offer-timeline` lines.

## CPU / battery

**Not measured on a device.** Computed: monitoring ticks per idle hour ≈ 3,600 (was ≈ 1,170).
A tick without a large ride window lists windows only (REAL DEVICE logs: p50 40–45 ms), so
worst case ≈ 3,600 × 45 ms ≈ 2.7 min of one CPU core per hour of monitoring (was ≈ 0.9 min).
OCR frequency unchanged by design. Measure with `adb shell dumpsys batterystats` on the phone.

## APK (BUILD)

| | |
|---|---|
| Version | 1.0.38 (versionCode 40) |
| File | `build/app/outputs/flutter-apk/app-release.apk` |
| Size | 92,326,535 bytes (88.0 MB) |
| APK SHA-256 | `1a24ee9bc51ace135cfde3bc9eca317ff0e7aa2d00a4ba143910c22b83368477` |
| Signing | v2, 1 signer, CN=SIVA OU=SHYBLACK, cert SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (QA/release key), not debuggable |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| Secrets in APK | 0 of 5 Razorpay secret values; entitlement public key present (len 124) |

## Remaining issues

1. No real-device evidence for any of this; install on the phone needs owner approval.
2. CPU/battery not measured.
3. Uber settle frames where the fare is *unreadable* in every frame still cancel (by design:
   never tap on an uncertain fare). The 12-11 07:54 / 21:40 cases were of this kind — this fix
   helps only when readings disagree, not when they are missing.
4. The ₹600 Rapido miss on the g45 is still undiagnosed (logs gone).
5. Public download still serves 1.0.37 (untouched, as instructed).
6. Not committed.
