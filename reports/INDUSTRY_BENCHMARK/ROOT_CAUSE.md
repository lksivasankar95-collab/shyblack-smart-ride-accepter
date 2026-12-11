# Root Cause: why ShyBlack cannot auto-accept Uber, and what that means for all three platforms

Labels: **REAL DEVICE**, **CODE**, *(docs)*. Detailed evidence is in `reports/UBER_INPUT_INVESTIGATION/`.

## Uber

**Confirmed (REAL DEVICE):**
- ShyBlack's tap lands on the real Match button.
- Android delivers the tap to Uber's window: `input_interaction` shows `com.ubercab.driver` receiving it 2–8 ms after each of the 08:52, 09:20 and 09:28 dispatches.
- Uber does not act on it: 0 accepted out of 11 settled taps.
- No window flag, overlay or coordinate problem exists.

**Most likely mechanism (documented, not verified inside Uber):**
- Android 16 added `accessibilityDataSensitive`. Views marked with it, or views using `filterTouchesWhenObscured`, "only allow interactions from AccessibilityServices with isAccessibilityTool() set to true" *(docs)*.
- The same flag hides the views' content from non-tool services. This matches what we see: Uber's card exposes **no text** to ShyBlack, but its pixels are visible.
- An equivalent check in Uber's own code would produce the same result.
- A finger touch is not accessibility input, so it works.

**Why this is final:** the only routes around it are bypasses.
- Declaring `isAccessibilityTool` falsely is rejected by Play and blocked by Play Protect *(docs)*.
- Faking hardware touches, root, or shell injection are all bypasses.
- So are gesture-shape tricks like the competitor "1 ms" stroke.
- On Android 17, turning on Advanced Protection would revoke ShyBlack's accessibility access completely *(press)*.

## Rapido and Ola
- **Rapido:** its main window exposes accessibility text to ShyBlack (REAL DEVICE, 12-10 19:48), so `ACTION_CLICK` or a gesture *may* be accepted. Not tested live: no Rapido offer has arrived while auto-accept was on.
- **Ola:** no offers so far (account under review). Its behaviour is unknown.

## Separate safety root causes (ShyBlack's own)
1. **No call-state gate.** At 09:36 a tap was dispatched during an active call. It reached no app window, but the gate is missing.
2. **Dispatch freshness.** The last pixel confirmation can be about 290 ms old when the tap is sent.

## Competitors
- None of them demonstrates verifiable Uber auto-acceptance.
- RideClicker's Uber claim rests on testimonials it labels "Sample feedback … Real reviews to be added".
- The only readable code (Jeeny) targets an app that exposes nodes, and it uses an evasion trick that is out of bounds for ShyBlack.
