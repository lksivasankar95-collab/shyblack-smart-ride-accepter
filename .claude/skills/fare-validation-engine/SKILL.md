---
name: fare-validation-engine
description: Work on ShyBlack fare extraction and eligibility, covering currency parsing (₹/Rs/INR/Tamil), OCR rupee-glyph misread recovery, the Uber fare selector, promo/per-km exclusion, pickup-distance extraction and limits, minimum-fare configuration in paise, ambiguity and confidence rules, and false-positive prevention. Use when a fare is wrong, an offer is wrongly eligible/ignored/rejected, or the decision rules change.
---

# Fare Validation Engine

## Objective
Each detected offer gets the correct fare (in paise) or none, the correct pickup distance or an explicit
unknown, and a deterministic, fail-closed eligibility decision.

## When to use
- Wrong/missing fare, promo or per-km amount chosen as fare, misread "7" for ₹.
- Pickup distance wrong (trip distance used, per-km rate parsed, labels misassigned).
- Changes to minimum fare / max pickup distance rules, confidence threshold, ambiguity handling.

## Authoritative code (production)
| Concern | Kotlin file |
|---|---|
| Generic fare (Rapido/Ola) | `platform/FareExtractor.kt` (`extract`, `looksLikeOffer`, `decide`, `hasExpiredSignal`) |
| Uber fare | `accessibility/UberOrderDetectionEngine.kt` (`selectFare`, `toFareReading`, `extract`) |
| ₹ misread | `platform/RupeeMisreadRecovery.kt` |
| Pickup | `accessibility/PickupDistancePolicy.kt` (`resolveResult`, `exceedsLimit`) |
| Decision assembly | `ShyBlackAccessibilityService.evaluateAndRecord` |
| Settings bounds | `DetectionStore` (default ₹50 = 5000 paise; pickup 2 km, max 50 km) |

Dart mirrors (`lib/features/fare_detection/*`, `lib/domain/usecases/*`) are UI/Detection-Lab only and
currently diverge (no Uber engine, no misread recovery). Do not treat Dart test passes as proof of
production behavior. If you change a rule, decide explicitly whether the Dart mirror must follow, and
state the choice.

## Decision contract (keep fail-closed)
- `decide`: min ≤ 0 → REJECTED; fare null/≤0 → REJECTED; ambiguous or confidence < 0.6 → REJECTED;
  fare < min → IGNORED; else ELIGIBLE. Expired or pickup over limit → REJECTED.
- Auto-accept additionally requires a known, positive pickup distance within the limit (`AutoAcceptPolicy`).
- All comparisons in paise (`Long`), never floating rupees.

## Required inspection steps
1. Get the exact offending text (logcat `detect … decisionReason=`, `pickupRawText=`, `ocr-candidate`,
   or a UI dump). Redact addresses before putting it in a test.
2. Read the relevant extractor and its tests (`FareExtractorTest`, `UberOrderDetectionEngineTest`,
   `PickupDistancePolicyTest`, `FareLatencyTest`, Dart `fare_parser_test.dart`, `pickup_distance_test.dart`).
3. Check known issues M2 and M5 in `project-audit/references/known-issues.md`.

## Workflow
1. Write a failing JVM unit test with the real (redacted) text and the expected fare, pickup and eligibility.
2. Fix with the narrowest rule change. Prefer context-scoped exclusions (same line, label proximity)
   over global keyword lists.
3. Run the **whole** fare and pickup test suites. A fix for one platform's layout must not regress
   another's (Uber, Rapido English/Tamil, Ola fixtures).
4. Add at least one adversarial negative per change: promo/cashback, per-km rate, surge/toll, bonus,
   address numbers ("7 100 Feet Road"), rating, ETA minutes, distance decimals, own panel "₹50 MIN".
5. If the Dart mirror is kept in sync, update and run `flutter test` too.

## Safety restrictions
- Never resolve ambiguity by picking the higher or lower amount. Ambiguity must reject.
- Never coerce missing pickup distance to 0 or reuse the trip distance as pickup.
- Never lower the 0.6 confidence threshold or disable `hasExpiredSignal` to make a test pass.
- Never change default minimum fare or pickup limit without user instruction.

## Validation checklist
- [ ] New regression test fails before and passes after the fix.
- [ ] `./gradlew :app:testDebugUnitTest` all green (report count); `flutter test` if Dart touched.
- [ ] Negative/adversarial cases added.
- [ ] Decision table for the changed scenario stated (fare, min, pickup, max, expected eligibility, autoAccept).
- [ ] `FareLatencyTest` still within its bound.

## Expected deliverables
Root cause, changed files, test list (added/changed), decision table, explicit Dart-parity statement.

## Failure handling
- Two real layouts need contradictory rules: stop, present both fixtures, and ask for a decision.
  Do not ship a heuristic that silently favors one.
- Only OCR text available and it's corrupted: fix in `RupeeMisreadRecovery` with corroboration, or
  leave the offer as REJECTED/manual review. Never guess.

## Example triggers
- "A ₹45 offer was marked eligible with minimum ₹50."
- "Uber shows ₹14.76/km and that became the fare."
- "Pickup 0.6 km offer was rejected for exceeding 2 km."
- "Make minimum fare configurable per platform."
