# Rapido multi-order fix + History route cards

Date: 2026-12-16. Owner report: when Rapido shows several orders at the same time,
detection/acceptance does not work. Owner request: History must store pickup and drop
locations and show card-style entries like the Rapido/Uber history.

## Root cause (from code; UNIT-reproduced)
A multi-order screen puts several fares and several Accept buttons in one window.
- `FareExtractor.extract` sees two equally scored fares -> "Multiple conflicting fare
  amounts", `ambiguous = true` -> REJECTED (`FareExtractor.kt`, competing check).
- `ActionTargetSelector.select` sees two distinct Accept controls -> `Ambiguous(n)`, so
  no target.
Both are correct fail-closed rules for one card; together they meant no card on a
multi-order screen could ever be accepted. Reproduced in
`RapidoMultiCardTest."whole window is ambiguous, which is why nothing was accepted"`.

No real multi-order capture exists yet: the phone dropped off adb while I was
reading its log (`adb devices` empty), so the real layout is **not yet confirmed**.

## Fix
`accessibility/RapidoMultiCardPolicy.kt` (pure), used only for Rapido when the
window has 2-6 distinct Accept buttons:
1. Each button's card = its largest ancestor (max 12 levels) that contains no other
   button.
2. Cards must not overlap and must contain their own button; each visible text node
   goes to the single card that contains it; text outside all cards is ignored.
3. Each card is judged by the normal `OfferEvaluator` (fare, minimum fare, pickup
   distance).
4. One card per window is chosen: highest eligible fare, then nearer pickup, then
   higher on screen. Only that card's text and button go down the normal pipeline
   (dedupe, dispatch authorization, freshness, verification all unchanged).
5. Anything that does not fit -> `null` -> the old ambiguous behaviour (nothing tapped).

Diagnostics (no screen text): `ShyBlackDiag rapido-multi-card result=split|split-failed
cards=N chosen=i verdicts=[i:eligibility,...]`.

Single-card screens are unchanged: the split runs only on `Ambiguous` targets.

## Addresses
`platform/OfferAddressExtractor.kt` (pure): the line after each distance row is the
pickup, then the drop address (Rapido and Ola card layouts). Uber keeps
`UberOrderDetectionEngine` addresses and falls back to this. Display only: not used for
dedupe, eligibility or dispatch; never logged. Stored in the existing
`offers.pickup_address` / `drop_address` columns and redacted after 7 days by the
existing `OffersController.addressRetention` (unchanged).

## History UI
`ride_history_page.dart`: each card shows a route block (green Pickup, with the
"x km away" pickup distance, then red Drop) when an address was read; the details
sheet shows Pickup and Drop rows. Cards without addresses keep the old layout.

## Tests (UNIT / SIMULATED)
- Kotlin: 632/632, 63 suites, 0 failed/skipped (7 new in `RapidoMultiCardTest`).
- Flutter: 383/383 (2 new in `test/history_route_card_test.dart`); `flutter analyze` clean.

## Not verified
- REAL DEVICE: a genuine Rapido multi-order screen. Next real one should log
  `rapido-multi-card`; `split-failed` would mean Rapido's layout differs and needs a
  capture.
- Addresses on a real Uber/Ola/Rapido card after install.

## Addendum 2026-12-16: History addresses were empty on the phone (fixed)

- **Owner report:** History still showed no pickup or drop after 1.0.26/1.0.27.
- **Root cause:** the decision path receives `TextNormalizer.normalize` output, which joins every line into one. The first `OfferAddressExtractor` split the text on line breaks, so on the phone it never found an address. The unit tests passed multi-line text directly, which hid the bug.
- **Fix:** the extractor now reads the single line. A leg's address is the text between its distance and the next distance, fare or button word. A regression test feeds `TextNormalizer.normalize` output.
- **Added:** the drop (trip) distance, the card's second leg km, is stored. It goes native `DetectionRecord.dropDistanceKm` → bridge key `dropDistanceKm` → SQLite schema **v8** column `drop_distance_km` (additive, nullable; old rows read as "not read").
- **History:** the route section now shows "Pickup · x km away" and "Drop · y km trip". It appears whenever any address or distance was read. The details sheet adds "Drop distance".
- **Old rows:** offers recorded before this build keep no address; they were never read.
- **Tests (UNIT/WIDGET):** Kotlin 655/655, Flutter 391/391, analyze clean. Not yet seen on a real card.
