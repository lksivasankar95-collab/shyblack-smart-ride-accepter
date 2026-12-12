# OCR Reliability Audit

Native ML Kit Text Recognition (Latin, bundled `16.0.1`). The Dart `ocr_service.dart` is
Detection-Lab-only.

## 1. Where OCR is used

| Use | Code | When | API |
|---|---|---|---|
| Fallback detection (no a11y offer text) | svc `tryOcrFallback` :888 | ride window visible, no a11y offer | ≥30 |
| OCR assist (a11y text lacks target or pickup) | `OcrAssistPolicy`, svc `runOcrAssist` :739 | auto-accept ON, eligible, target or pickup missing | ≥30 |
| Gesture settle + freshness | svc :2045-2235 | gesture path | ≥30 |
| Verification | svc `verifyAcceptAction` :3290 | gesture: every attempt; node: attempts 3, 6, 9 | ≥30 |

## 2. Findings (mission §6B)

| Topic | Finding | Evidence | Status |
|---|---|---|---|
| Accuracy | No measured accuracy figure exists. Live Uber OCR reads were correct enough to find Match (17 taps), and Rapido verify read in-order phrases (3 CONFIRMED). No labelled OCR corpus. | REAL DEVICE logs | **MISSING measurement** |
| Fare extraction | `FareExtractor` + `UberOrderDetectionEngine`; promo/per-km exclusion; `+₹bonus` excluded for Rapido | `FareExtractorTest`, `UberOrderDetectionEngineTest` | OK (UNIT) |
| Currency symbol | "₹" misread as "7" recovered only on OCR text, only with context (M2) | `RupeeMisreadRecovery.kt` | OK (UNIT) |
| Confidence calibration | **Not calibrated.** Fixed constants 0.70 / 0.82 / 0.93 (+0.03), 0.32 for ambiguity (`FareExtractor.kt:289-302`); Uber 0.9. ML Kit element confidence unused. Threshold fixed 0.6 natively; the Flutter "confidence" setting is never sent. Effect: the threshold only rejects ambiguous reads; "60 %" in Settings has no production effect. | CODE | **FIX** (truthful UI or real calibration) |
| Text association | Labels associated to boxes via `MatchButtonBounds` (height ratio ≤8×, N13); fare and pickup associated by line order (`pair_order`) | UNIT; REAL DEVICE Uber | Fragile to layout change |
| Duplicates | `OcrIdleGate` (same window/crop/text), signature dedupe, in-flight guard | `DetectionSchedulingTest` | OK |
| Stale screenshots | Gesture path re-captures (settle) and requires a raw re-capture ≤100 ms before tap (N8, N16) | `GestureSettlePolicyTest`, `DispatchFreshnessPolicyTest` | OK (strict) |
| Fallback decisions | `OcrAssistPolicy` is narrow and fail-closed; OCR output passes through the same evaluator | **`OcrAssistPolicy` has no unit test** | FIX (test) |
| Scripts | Latin recognizer only; Devanagari/other recognizers excluded (`proguard-rules.pro` dontwarn) | CODE | Hindi/Telugu/Kannada Rapido builds unreadable by OCR; Tamil script also not supported by ML Kit Latin |
| Masks / self-exclusion | ShyBlack's own windows masked; target box exempted so OCR still reads "Match" (N12) | CODE | OK |
| Cost | N19: ~11 real assist OCRs per shift; idle gate effective | REAL DEVICE | OK |

## 3. Required work

1. Build a small **labelled OCR fixture set** (ML Kit JSON output, not images, to avoid PII),
   per platform and language, and report extraction precision/recall from it.
2. Either calibrate confidence against that set or **remove the user-facing confidence
   setting**, which today does nothing.
3. Add `OcrAssistPolicyTest`.
4. Record per offer whether text came from a11y or OCR (column exists: `source`) and the
   verification source.
