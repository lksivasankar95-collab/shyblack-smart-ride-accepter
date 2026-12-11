# Window Flags Analysis

Label: **REAL DEVICE**.

Sources:
- `../UBER_VISUAL_MATCH_ACCEPTANCE/logs/card_probe_082245.txt` and `card_probe_082255.txt`: `dumpsys input` and `dumpsys window` taken while a live offer card was on screen, 08:22.
- `logs/dumpsys_input_idle.txt` and `logs/dumpsys_a11y_idle.txt`: taken with no offer showing, 09:39.
- `obs/<time>/`: captures from live offers during this investigation, if any arrived (see LIVE_OBSERVATION.md).

## Uber offer card window (08:22 probe)
```
name=8f1801f com.ubercab.driver  inputConfig=NOT_FOCUSABLE | WATCH_OUTSIDE_TOUCH  alpha=1
frame=[0,1393][1080,2350]  touchableRegion=[0,1393][1080,2350]
ownerPid=17665 ownerUid=10418  touchOcclusionMode=USE_OPACITY
Window{8f1801f u0 com.ubercab.driver}: appop=SYSTEM_ALERT_WINDOW   (ty=APPLICATION_OVERLAY)
```

| Flag / property | Present? | Meaning for an injected tap |
|---|---|---|
| `NOT_TOUCHABLE` | no | the window accepts touches |
| `SENSITIVE_FOR_PRIVACY` (window-level a11y data privacy) | **no** | the window is not hidden from accessibility at window level |
| `SPY`, `TRUSTED_OVERLAY` | no | — |
| `DROP_INPUT`, `DROP_INPUT_IF_OBSCURED` | no | the system does not drop input to this window |
| `touchOcclusionMode` | `USE_OPACITY` | affects only touches passing *through* untrusted overlays; none sit above the card at the Match button |
| Window type | `APPLICATION_OVERLAY` (Uber holds the SYSTEM_ALERT_WINDOW permission) | the card floats over other apps, which is why it shows over the home screen |

Uber's other windows:
- The floating "Uber →" bubble: `[949,134][1080,265]`, `NOT_FOCUSABLE`.
- The main `CarbonActivity`.

## ShyBlack windows near the card
- **Floating status panel:** about `[40,310][465,545]`, type `APPLICATION_OVERLAY`. It does not overlap the card frame, so it cannot set the `FLAG_WINDOW_IS_(PARTIALLY_)OBSCURED` flags on events delivered to the card. The driver's own taps succeed with this panel showing.
- **Green target indicator** (1.0.6 and later): type `TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_TOUCHABLE`. Accessibility overlays are trusted windows, which do not occlude. The 1.0.5 taps, made before the indicator existed, failed the same way.

## What the accessibility layer sees
- ShyBlack's window list contains the card window. Verify lines report `windows=2` for Uber while the card is up.
- **The card exposes no readable text to ShyBlack.** That is why detection and targeting use OCR. The window exists to accessibility, but its view content is not exposed to a non-tool service.

Two explanations fit this, and nothing gathered so far separates them:
1. Uber marks the views as accessibility-data-sensitive. This hides them from services that do not declare `isAccessibilityTool`, and makes the framework reject such services' injected touches.
2. The card is drawn in a way that publishes no accessibility nodes, for example a custom-drawn or Compose surface without semantics.

## Conclusion
Nothing at the window or input-dispatch level blocks the injected tap. The device log shows InputDispatcher delivering it to the Uber window. Whatever rejects it sits inside Uber's process, at view or app level. The flags visible from outside cannot say which mechanism it is.
