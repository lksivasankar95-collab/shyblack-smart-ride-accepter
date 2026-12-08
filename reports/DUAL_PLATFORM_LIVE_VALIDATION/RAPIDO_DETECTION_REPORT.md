# Rapido Detection Report

- Window: 2026-12-08 08:26:36 → 08:58:03 IST
- Package: `com.rapido.rider` 5.102.1 (combined rider/captain app) — **ON DUTY**
- Evidence: `evidence/dual_platform_20261208_081958/live_logcat.txt`,
  `rapido_foreground2.xml`, `history_final.xml`

## Original blocker
The installed production build mapped Rapido only to `com.rapido.captain`, which is **not installed**.
`RidePlatform.fromPackage("com.rapido.rider")` returned `null`, so every Rapido window was discarded
by `WindowInspectionPolicy` and `recordOcrDetection`. Rapido detection was structurally impossible.

## Fix applied for this validation
- `RidePlatform.RAPIDO.packageNames` → `{ "com.rapido.captain", "com.rapido.rider" }`
- `AndroidManifest.xml` `<queries>` → added `com.rapido.rider`
- Dart `RidePlatform.rapido.knownPackages` → added `com.rapido.rider`
- Updated `FareExtractorTest` and `platform_adapters_test.dart` accordingly.
- Rebuilt, signed with the same E2E certificate, and reinstalled in place.

## Detection results (window)
- Detection events: **25**
- Unique offer fingerprints: **16**
- Duplicate notifications suppressed: **8**
- Fare range: **Rs 50 – Rs 250**
- Action target resolved: **0 / 25** (`actionTarget=false`, `action=null`)
- Pickup distance available: **0 / 25** (`pickupKm=null`)

### Sample offers
| Time | Fare | Action target | Pickup | Decision | Dispatch |
|---|---|---|---|---|---|
| 08:34:59 | Rs 97 | no | null | false | not_reached |
| 08:35:48 | Rs 145 | no | null | false | not_reached |
| 08:36:14 | Rs 175 | no | null | false | not_reached |
| 08:43:48 | Rs 209 | no | null | false | not_reached |
| 08:55:14 | Rs 250 | no | null | false | not_reached |

Pre-window Rapido offers were also detected immediately after the patch (08:21 Rs 50, 08:21 Rs 119,
08:23 Rs 143), confirming the mapping change works end-to-end.

## Risks / notes
- `com.rapido.rider` also serves the passenger (booking) experience. Because it is now monitored,
  a rider-mode screen containing fare/pickup keywords could be misclassified. The fail-closed
  keywords and `isGenuineCandidate` checks reduce this, but it is a residual risk to review before
  shipping this mapping in production.
- The Rapido accept-button target was never resolved (`actionTarget=false`), and pickup distance was
  always null. Rapido acceptance therefore cannot be dispatched from this build even if enabled.
- The Kotlin `strongOfferKeywords` / `indicatorKeywords` for Rapido (and other platforms) contain
  corrupted non-English (Indic) strings (mojibake). Detection currently relies on English keywords;
  this should be fixed.

## Verdict
**PASS for detection** (real Rapido Captain offers detected after the patch), **PARTIAL overall**
for any future acceptance work because action target and pickup distance are not resolved.
