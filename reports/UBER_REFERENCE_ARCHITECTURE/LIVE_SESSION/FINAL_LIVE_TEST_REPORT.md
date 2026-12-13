# Final live test report: Uber detection (2026-12-14)

## Verdict: **PARTIAL**
Genuine Uber offers were detected, and fares were parsed, on every sighting (REAL DEVICE). The pickup was known on 27/30 sightings and the 3 failures failed closed. The required accessibility node, Match, is missing, so Uber can only be read and targeted through OCR.

## Answers
1. **Did ShyBlack detect genuine Uber offers?** Yes. 30 detections, 9 new-offer records, 2 fare values, all via OCR, with duplicates suppressed (21).
2. **Fare and pickup parsed correctly?**
   - **Fare:** yes, consistently (₹86.30, ₹86.35).
   - **Pickup:** 0.0 km (shown by Uber as "<1 min (0 km)") or 0.3 km; EXTRACTION_FAILED on 3 sightings, which blocked eligibility.
   - **Cross-check:** a screenshot comparison was not made (no screenshots taken), so "correct" means internally consistent across sightings, not checked against the screen.
3. **Was Match exposed to ShyBlack's AccessibilityService?** **No.** The card overlay window had no root, or 18 characters of tree text; all targets came from OCR.
4. **Was Match visible in the uiautomator dump?** No. The dump saw only Chrome, because `uiautomator dump` reads only the focused window and Uber's card is a non-focusable overlay. The result is uninformative.
5. **Evidence for the accessibilityDataSensitive hypothesis?**
   - **Consistent:** the card window exists and is reachable, yet its tree carries about 18 characters, and Uber ignored 3 more taps.
   - **Not proven:** the same symptoms fit a card drawn without accessibility semantics. Nothing seen today distinguishes the two.
6. **Next evidence-backed step.** Add a privacy-safe structural log for Uber overlay windows: node count, depth, class names, and counts of nodes with text, description, clickable or `isVisibleToUser` (no text values).
   - It is a diagnostic only and changes no gates.
   - **If the window holds Compose nodes whose text is empty:** the content is hidden from ShyBlack, which points to data-sensitivity.
   - **If it holds a single bare view:** the card is drawn without semantics.
   - Either way the outcome is the same: Uber stays detect-and-notify, and the driver accepts by hand.

## Not tested
Uber acceptance. No acceptance test was authorized; the 3 taps happened only because auto-accept was ON. **This report does not claim Uber auto-accept works.**
