# Root Cause Analysis: Uber accepts a finger but ignores ShyBlack's gesture

Label: **REAL DEVICE** (logs, window dumps) plus **CODE** review. Items taken from AOSP knowledge and not verified on this device are marked [AOSP, unverified].

## Established facts (evidence-backed)

| # | Fact | Evidence |
|---|---|---|
| F1 | ShyBlack targets the actual Match button: the box is built from the screenshot, and the tap is at the button centre in display pixels. | `accept-target` lines (e.g. button [66,2169][1014,2284], tap 539,2224); screencap of the green box on the button (`../UBER_VISUAL_MATCH_ACCEPTANCE/04_live_green_target_083929.png`, 08:52, 09:20, 09:28 captures) |
| F2 | Screenshot, gesture and display share one coordinate space (1080×2400, ROTATION_0). The density override does not apply. | CODE `displayBounds()`; the overlay drawn with the same numbers lands on the button |
| F3 | Android delivers the injected tap to Uber's window. | `input_interaction` 08:52:29.030, 09:20:04.307, 09:28:09.235 → `com.ubercab.driver` window, 2–8 ms after each dispatch |
| F4 | The gesture completes and is not cancelled. | `accept-gesture-completed` after 134–246 ms; no `accept-gesture-cancelled` |
| F5 | Uber does not act on it. The card stays until its own timeout. | 11 settled taps 07:47–09:28, every one `STILL_OFFERING` until the end; card still visible in screenshots up to +6 s |
| F6 | No window-level or dispatch-level block exists. | No `SENSITIVE_FOR_PRIVACY`, `DROP_INPUT` or `NOT_TOUCHABLE`; no untrusted occluder (WINDOW_FLAGS_ANALYSIS.md) |
| F7 | The card exposes no accessibility text to ShyBlack (a non-tool service), even though the window is listed. | the OCR-only path; `windows=2` in verify with no text found |
| F8 | ShyBlack is not an `isAccessibilityTool` service and must not claim to be. | `accessibility_service_config.xml` |

## Hypotheses

| Hypothesis | For | Against | Confidence | Status |
|---|---|---|---|---|
| Wrong coordinate space | — | F1, F2, F3: the delivered window is Uber's, and the box is drawn on the button | very low | **ruled out** |
| Wrong target bounds | — | the tap is in the button centre, ≥ 55 px from every edge; the bounds come from pixels | very low | **ruled out** |
| Gesture path or duration (a one-point, 100 ms stroke) | a stroke with no movement is unusual, and some custom touch handlers need MOVE events | standard Android clickables accept a DOWN/UP tap of this length; changing the stroke would be guessing, and Phase 6 forbids changing the mechanism before the cause is known | low | unconfirmed |
| Gesture timing (card animating, button not yet enabled) | Uber's card slides in | the settle check waits for two identical reads; taps at +0.6–1.1 s and up to ~5 s into the card all fail the same way | low | unconfirmed, unlikely |
| ShyBlack overlay interference (obscured flags) | — | the panel doesn't overlap the card; the indicator is a trusted, non-touchable a11y overlay; the 1.0.5 taps had no indicator and failed; finger taps work with the same panel | very low | **ruled out** |
| Android dispatch restriction (window-level) | — | F3, F6 | very low | **ruled out** |
| Protected/sensitive window (`SENSITIVE_FOR_PRIVACY`) | earlier suspicion | F6: the flag is absent | very low | **ruled out** (08:22 probe) |
| **Accessibility-data-sensitive views in Uber's card.** The framework drops touches injected by non-tool accessibility services in `View.onFilterTouchEventForSecurity` [AOSP, unverified]. | fits F3 + F5 (delivered, then dropped inside the view); fits F7 (the same API hides the views' content from non-tool services); a finger tap carries no a11y flag, so it is unaffected | not directly observable from outside on a user build; F7 has another possible explanation | **medium–high** | **unconfirmed** |
| **Uber's own code rejects accessibility-injected or synthetic events** (reads the event's accessibility flag, device id, or pressure/size pattern) | fits F3 + F5; the same outcome as the row above | no direct evidence; can't be told apart from the row above without inspecting Uber's code, which is not done here | medium | **unconfirmed** |
| AccessibilityService limitation in general | — | ShyBlack's gestures are delivered (F3); a11y gestures work on ordinary apps | low | not the cause by itself |

## Conclusion
- **Confirmed:** the failure is not in ShyBlack's coordinates, targeting, timing or dispatch. Android delivers the tap to Uber's offer window, and the rejection happens **inside Uber's process**, after delivery.
- **Most likely (unconfirmed):** the touch is rejected *because it comes from an accessibility service that is not an accessibility tool*. That would be either Android's data-sensitive-view filter or an equivalent check in Uber's code. Both are deliberate protections against this kind of automation.
- **Remaining unknown:** which of the two mechanisms is in play. Separating them would need one of these:
  - instrumentation inside Uber, which is not possible;
  - reverse-engineering Uber's APK, which is not done here (third-party proprietary code);
  - a controlled experiment on our **own** test views. That would show whether Android 17 on this device drops non-tool a11y gestures on a data-sensitive view. It needs code changes, so it awaits approval.

## Separate safety gap found (not the Uber root cause)
At 09:36:00 ShyBlack dispatched a tap while a phone call was active, **after the offer had disappeared**. The settle screenshot was at 09:36:00.25 and the tap at 09:36:00.54. The `input_interaction` log shows the tap reached **no app window**, so the call screen did not receive it.

ShyBlack's pre-dispatch check uses the accessibility window list, which can lag behind InputDispatcher. ShyBlack has no "no active call" gate. Both should be fixed, but only after approval (Phase 6).
