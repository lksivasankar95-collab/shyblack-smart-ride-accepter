# Final verdict: Uber reference architecture

## **PARTIAL**
- **Detection works:** genuine Uber offers are detected and fares parsed on this device (REAL DEVICE, 24 offers, fare 73/73, pickup known 65/73), via OCR.
- **Required controls are unavailable:** Uber's Match control is not exposed as an accessibility node, and Uber does not act on accessibility gestures (0 of 9 confirmed). Auto-accept on Uber is therefore not achievable within platform rules; manual acceptance is the fallback (UC1).
- **Fresh validation pending:** the Phase 6 detect-only run could not be done this session, because no genuine offers were available. The figures above are from saved 2026-12-11 logs.

## SnapCopilot
- The source was read: 14 files, plus a single US Uber dump.
- Its node-only Uber approach relies on a readable tree, which this phone's Uber does not provide.
- It has no tests, no outcome verification, and weaker offer and button rules.
- Nothing from it was adopted.

## SmartDrivo
Not inspectable (HTTP 404).

## Changes
- **New:** `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/UberReferenceArchitectureTest.kt`, 12 tests (12/12).
- **New:** `reports/UBER_REFERENCE_ARCHITECTURE/` (7 reports + `scripts/`).
- **No production code changed.**
- **Kotlin:** 527/527 in the working tree with a 13th test, which was dropped from the commit because it depends on uncommitted code.
- Nothing committed or pushed. App not uninstalled, data not cleared, no taps sent.

## Untouched
Firebase auth, entitlement, subscription, ComplianceGate, platform authorization, fare and pickup limits, duplicate-tap safety, the confirmation dialog, signing and fingerprints.

## Open items
1. **Phase 6 detect-only run (P0).** Steps are in REAL_DEVICE_DETECTION_REPORT.md.
2. **H1 (accessibility-data-sensitive card).** Prove or refute it with one uiautomator comparison.
3. **"uber" brand cue (P1).** Collect cue data, then decide whether to tighten the rule.
