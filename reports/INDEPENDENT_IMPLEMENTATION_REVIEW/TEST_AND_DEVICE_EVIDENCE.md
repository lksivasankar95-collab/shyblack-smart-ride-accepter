# Test & Device Evidence

Four kinds of evidence, kept separate.

## 1. Unit tests (UNIT)

| Suite | Result | When / tree |
|---|---|---|
| Kotlin `:app:testDebugUnitTest` | 528 / 528 pass, 0 skipped | ≈ 08:00, tree = installed build (HEAD + L1–L3) |
| `flutter analyze` | No issues | ≈ 08:03 |
| `flutter test` | 354 / 354 pass | ≈ 08:05 |

Not re-run in this review: no source changed since. Relevant existing suites: duplicate taps
(`DuplicateTapIncidentTest`, `duplicate_tap_incident_test.dart`), OCR fare / ₹ glyph
(`FareExtractorTest`, `RupeeMisreadRecovery` via `OcrOfferPolicyTest`), Rapido card / fare-less
frame / verification (`RapidoOfferCardTest`, `RapidoFarelessFrameTest`, `RapidoVerificationTest`).
**Missing:** stacked-card fixture, Rapido loading-screen verification fixture, History
"record arrives terminal" test, concurrent same-fare offers, verification timeout with a visible
platform window.

## 2. Simulated integration

None exists (no instrumented/integration tests in the repo).

## 3. Real-device detection (REAL DEVICE, logs)

| Item | Evidence |
|---|---|
| Rapido offers detected 07:14–08:00 | `detect … platform=rapido duplicate=false`: every card on screen produced a decision line |
| Ignored/rejected per settings | ₹33/34/38/40/49 below ₹75; 2.9/3.0/3.1/3.2 km above 2.8 km |
| Duplicate handling | repeated frames `duplicate=true`; one `accept-dispatch` per offer |
| Stacked card | window 9719: 5 orders read; one (2.0 km) with fare null ~20 s → not tapped (fail closed) |
| OCR fare parsing | `ocr-assist-*` ran 115× in 10 min; no fare recovered for the stacked order |
| Concurrent offers | none observed during a verification window |
| Confirmation timeout | ₹76 UNVERIFIED after 10 attempts with a visible 11-char window (R3) |
| History correctness | ₹83 row lacks all detail (R1); ₹130 confirmation pending (phone in use) |

## 4. Platform acceptance (REAL DEVICE, ShyBlack verifier)

| Fare | Time | ShyBlack verdict | Source |
|---|---|---|---|
| ₹154 | 07:17:48 | CONFIRMED | OCR |
| ₹188 | 07:26:05 | CONFIRMED | OCR |
| ₹75 | 07:26:54 | CONFIRMED | OCR |
| ₹101 | 07:53:57 | CONFIRMED | OCR |
| ₹130 | 07:14:58 | FAILED | a11y |
| ₹89 | 07:24:59 | FAILED | a11y |
| ₹76 | 07:55:35 | UNVERIFIED | — |

"CONFIRMED" is ShyBlack's own classification of Rapido's screen (two Rapido in-order phrases or a
common acceptance phrase). No independent screenshot of Rapido's in-order screen was taken for these
(screenshots are taken only when they cannot disturb the driver). Dispatched taps are **not**
counted as acceptances.
