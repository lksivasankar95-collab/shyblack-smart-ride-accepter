# Detection Root Cause

Date: 2026-12-12. Device: moto g57 power, Android 17 (API 37). Evidence sources:
- REAL DEVICE logcat: `reports/ALL_APP_BACKGROUND_IMPLEMENTATION/logs/device_run_raw.txt` (09:27–09:57) and `reports/DEBUG_LIVE_VALIDATION/logs/logcat_live_raw.txt` (08:55–09:08);
- this session's capture: `logs/live_capture_redacted.txt`;
- source code at `6102402` plus the uncommitted working tree.

## 1. "not-visible-ride-window": what it actually is

**Classification: CONFIRMED (REAL DEVICE logs + code). It is not a detection failure.**

`ShyBlackAccessibilityService.captureScreen` logged `not-visible-ride-window` whenever
`WindowInspectionPolicy.shouldInspect` returned false. `shouldInspect` returns false for seven
different conditions (no package, non-ride package, disabled platform, package mismatch,
no bounds, too small, off-screen), and all seven were reported under the one label.

Tally of every `not-visible-ride-window` line in the two earlier device logs:

| Window (package, bounds) | Size | Text length | Lines | What it is |
|---|---|---|---|---|
| `com.ubercab.driver` Rect(949,365–1080,496) | 131×131 | 0 | 1,815 | Uber floating bubble |
| `com.rapido.rider` Rect(833,115–1043,325) | 210×210 | 0 | 1,712 | Rapido floating bubble |
| `com.ubercab.driver` Rect(0,386–131,517) | 131×131 | 0 | 1,911 | Uber bubble (other side) |
| `com.rapido.rider` Rect(870,344–1080,554) | 210×210 | 0 | 1,640 | Rapido bubble (other position) |
| `com.rapido.rider` **bounds=null**, 512 and 108 chars | — | 512 / 108 | **2** | see §2 |

- 7,078 of 7,080 lines (99.97 %) are idle floating bubbles, below the 300×120 px minimum, with **no text**. Ignoring them is correct: there is nothing to read.
- This session's capture (pre-fix build, 18:11–18:18): 2,431 such lines in 7 minutes, alongside 6 correctly detected natural Rapido offers. The label was noise, not a symptom.
- Non-ride apps (Chrome, WhatsApp, launcher…) never reach this check with a `platform`. They are filtered earlier in `inspectRelevantWindows` (`platform == null → continue`) and never produce this line.

**Why it looked like a failure:** one label covered "tiny empty bubble" and "real ride window without bounds", and it was emitted 5–6 times per second while any ride app ran.

## 2. The real (rare) defect hidden under the label: active-window race

**Classification: CONFIRMED mechanism (code + 2 REAL DEVICE lines); impact on offers: none observed.**

- `inspectRelevantWindows` reads `getWindows()`, then separately reads `rootInActiveWindow`.
- If the active window is not in the first list (it appeared between the two calls), it was added with `bounds = null`.
- `shouldInspect` could then pass it only through `activePackage` or `eventPackage`, both re-read later. On a `periodic` tick, after the active window changed again, the window was dropped.

Device evidence:
- 09:46:18.553: `win=5751 pkg=com.rapido.rider len=512 bounds=null`.
- 08:58:10.527: `win=5547 len=108 bounds=null`.
- In both cases every later frame of the same window id is Rapido's full-screen activity (type 1, 1080×2400) and classifies `not-offer`. **No offer was lost in the evidence.** A ride card hitting the same race would lose one frame, recovered on the next event or tick.

## 3. Stage-by-stage trace (REAL DEVICE, natural offers, pre-fix build)

The trace uses offer `6cafb1e8` (Rapido ₹179, 18:13:13, this session) and the earlier V4 runs.

| # | Stage | Evidence | Result |
|---|---|---|---|
| 1 | Accessibility event received | `ride_event` counters; `eventToIdentifiedMs` 81–190 ms | PASS |
| 2 | Platform package identified | `pkg=com.rapido.rider platform=rapido` (package-derived) | PASS |
| 3 | Relevant window identified | ride windows inspected; bubbles rejected (§1) | PASS |
| 4 | Window root accessible | `root=true`, node text length > 0 | PASS (Rapido) / Uber card has no a11y text → OCR |
| 5 | Offer candidate identified | `looksLikeOffer` → `detect` line | PASS |
| 6 | OCR fallback | Uber ₹36 via OCR with WhatsApp/YouTube in front (V4) | PASS (Uber); Rapido did not need it |
| 7 | Fare extracted | `farePaise=17900` | PASS |
| 8 | Pickup distance extracted | `pickupKm=1.6 pickupSource=pair_order` | PASS |
| 9 | Offer parsed | `confidence=0.7` | PASS |
| 10 | Eligibility evaluated | `eligibility=eligible` (₹179 ≥ ₹50, 1.6 ≤ 2.0 km) | PASS |
| 11 | Decision persisted | **test mode: test-results log only; NOT in the history queue (O1)** | **FAIL (pre-fix)** |
| 12 | Flutter receives the event | **not in test mode (O1)** | **FAIL (pre-fix)** |

## 4. Confirmed detection-side defects (all fixed in this recovery, see DETECTION_RECOVERY.md)

| ID | Defect | Evidence | Impact |
|---|---|---|---|
| DR1 | One skip label for seven different reasons | §1 | Misdiagnosis; log noise |
| DR2 | Active-window race leaves bounds null | §2 | Rare lost frame (0 offers lost in evidence) |
| DR3 (= D1a) | Native Rapido/Ola identity key is `""`, so dedupe falls back to the text fingerprint | REAL DEVICE: ₹33 / 0.5 km recorded twice at 09:46:39 and 09:46:41, both `duplicate=false`; ₹94 records A and B at 08:50 | Duplicate offer records, and the duplicate-tap incident |
| DR4 (= O1) | Test-mode decisions never reach history | §3 stages 11–12 | Pipeline cannot be validated under the safety lock |
| DR5 | Flutter dedupe merges different offers that share a fare | Dart key = platform + fare + label; device 09:46:39 (0.5 km) vs 09:46:52 (1.1 km), both ₹33 | A genuine offer is hidden from history |

## 5. What was NOT found

- No evidence that offers are missed because another app (Chrome, WhatsApp, YouTube, Dialer) is in front. V4 detected natural offers in each case (REAL DEVICE).
- No evidence of package misattribution (attribution is package-only by design).
- The Uber offer card exposes no accessibility text, so Uber relies on OCR. This is known and by design (N4).
