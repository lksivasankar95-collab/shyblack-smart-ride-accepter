# Green Target Indicator (Uber only, from 1.0.6)

## Files
- `android/.../accessibility/TargetIndicatorOverlay.kt` (new): the two overlay windows.
- `android/.../accessibility/MatchButtonBounds.kt` (new): button bounds and indicator geometry.
- `android/.../accessibility/ShyBlackAccessibilityService.kt`: `showTargetThenTap`, `reportTargetOutcome`, the `ocrRegion` bitmap hand-off, `GestureTarget.labelBox`, the confidence pass-through, the mask exemption, and verification lines on the strip.
- `android/app/src/test/.../MatchButtonBoundsTest.kt` (new, 10 tests).

## Sequence (CODE)
1. The settle check decides DISPATCH. If platform ≠ UBER, the previous path runs unchanged (Rapido and Ola are untouched).
2. `MatchButtonBounds.detect` runs on the settle frame's pixels.
3. `TargetIndicatorOverlay.show` adds two windows:
   - **Box:** translucent neon-green fill (alpha 0x38, `#3BFF8F`) with a 3 dp `#3BFF8F` border, sized to the detected button bounds plus half the stroke. Tick marks on the border point at the tap x/y. Nothing is drawn over the label text, so "Match" stays readable to the driver and to OCR.
   - **Diagnostics strip** at y=130 px (outside the card):
     - `SHYBLACK TAP ATTEMPT #1  offer <id8>  conf <n>%`
     - `target (x,y)  button|label WxH [l,t,r,b]`
     - `screenshot HH:mm:ss.SSS`
4. After the box has been on screen for two frames (capped at 120 ms), the single tap is dispatched (`executeAcceptGesture`). All existing re-validation still runs.
5. The strip gains `tap HH:mm:ss.SSS  gesture_dispatched`, or `NOT TAPPED: <reason>` if a safety check blocked it. It then gains one `verify #n +Xms: <outcome> (ocr|a11y)` line per verification check, ending in `FINAL`. Each update keeps the overlay visible for another 2.5 s, then it is removed.
6. A full release-log record: `accept-target offerId=… attempt=1 tapX tapY boundsSource left top right bottom w h labelW labelH screenshotWall conf indicator=shown|failed dispatchWall outcome`.

## Touch safety
- Both windows are `TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`, so they can never receive the tap.
- Accessibility overlays are trusted overlays, so they do not make Uber's window "obscured".

## OCR safety
- ShyBlack normally masks its own windows in OCR. The **box** window is exempt (`TargetIndicatorGeometry.isIndicatorWindow`), so verification still reads the tinted "Match" under it.
- The strip stays masked, and it lies outside the card crop anyway.

## Status
| Item | Status |
|---|---|
| Builds; 294/294 Kotlin, 134/134 Dart tests, analyze clean | UNIT |
| Box geometry on a real Uber frame | OFFLINE: exact match (see `MATCH_TARGET_DETECTION.md`) |
| Box drawn live over a genuine offer | **Not yet observed**. Needs production auto-accept re-enabled and a genuine Uber offer |
| Attempt number | Always #1: the retry engine was not built (see `ROOT_CAUSE.md`) |
