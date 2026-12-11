# Uber Match — Human tap accepts, ShyBlack tap ignored: ROOT CAUSE

Date: 2026-12-11. Device: moto g57 power (ZN5224DQ2V), Android API 37. Labels: CODE / UNIT / REAL DEVICE / OFFLINE (analysis of a real saved frame).

## Path A vs path B

| Step | A: driver's finger | B: ShyBlack (1.0.5+) | Evidence |
|---|---|---|---|
| Target | Match button on Uber's card | Same button. OCR line "Match" inside Uber's card window; tap at the label centre after the settle re-check | REAL DEVICE `accept-settle` logs: (539,2225), (541,2226) |
| Coordinates vs screen | n/a | Screenshot pixels = display pixels = gesture coordinates. 1080×2400 portrait in all offer frames; tap centre lies inside the button (66,2169)–(1014,2284) | OFFLINE: real frame `accept_074756_+0.5s.png`; see `MATCH_TARGET_DETECTION.md` |
| Density / orientation / scaling | n/a | No scaling between screenshot and gesture space. Frames were portrait (rotation 0) when the offers arrived | REAL DEVICE screenshots |
| Timing vs animation | human taps a settled card | ≤1.0.4 tapped mid-slide (y=2267). 1.0.5 taps only after the position repeats within 8 px | REAL DEVICE; UNIT `GestureSettlePolicyTest` |
| Input source | Touchscreen hardware event | `AccessibilityService.dispatchGesture`: one 100 ms stroke, injected by the system on behalf of an accessibility service | CODE `executeAcceptGestureOnMain` |
| Delivered by Android? | yes | Yes. The gesture completes (129–423 ms); in 1.0.4, `dumpsys input` RecentQueue showed the DOWN/UP pair; no drop, untrusted-touch or obscured log | REAL DEVICE |
| Window-level blocking? | — | **None.** The card window is `8f1801f com.ubercab.driver`, `ty=APPLICATION_OVERLAY`, frame [0,1393][1080,2350]. Input flags: `NOT_FOCUSABLE \| WATCH_OUTSIDE_TOUCH`. **No `SENSITIVE_FOR_PRIVACY`**, `touchOcclusionMode=USE_OPACITY`, `mObscured=false` | REAL DEVICE probe `logs/card_probe_082245.txt`, `card_probe_082255.txt` (two genuine offers, 08:22) |
| Uber's reaction | Accepts (driver report) | Card unchanged; timer keeps draining; times out at ~5 s. 7/7 taps, 4/4 on the settled button | REAL DEVICE screenshots + OCR verification |

## Conclusion
- Android delivers ShyBlack's gesture to Uber's card window. No window flag, occluding window or OS input policy blocks it.
- The window has no accessibility text at all, even though its pixels are capturable. **The difference between paths A and B is therefore decided inside Uber's process, at the view level, after delivery.**
- Android marks gesture-injected MotionEvents as coming from an accessibility service.
- From outside, it cannot be determined whether Uber's views are flagged accessibility-data-sensitive (Android then filters such events in the view) or whether Uber's own code checks that marker. Uber hides its view hierarchy from accessibility, so the distinction is unobservable here.
- Either way, it is a deliberate property of how the event reaches Uber's views, not a coordinate, timing, scaling or window problem in ShyBlack.

## What would and would not change this
- Retrying the same gesture sends the same marked event again. Nothing in the evidence suggests a retry would be treated differently. The retry engine (Phase 3) was therefore not built; see `FINAL_VERDICT.md`.
- The routes that would make Uber accept are out of bounds, because each would defeat the protection:
  - falsely declaring ShyBlack an `isAccessibilityTool`;
  - spoofing hardware touches (`input tap`, root, instrumentation).
- Superseded hypothesis: before the probe, I suspected the window carried `SENSITIVE_FOR_PRIVACY`. The 08:22 probe shows it does not.

## Code paths (for reference)
`accessibility/ShyBlackAccessibilityService.kt`:
- `tryOcrFallback` → `findOcrActionTarget` → `dispatchRealAccept` → `settleAndDispatchGesture` → (Uber, 1.0.6+) `showTargetThenTap` → `executeAcceptGesture` → `executeAcceptGestureOnMain` (`dispatchGesture`)
- → `verifyAcceptAction` / `completeVerify` (OCR of Uber's window; only CONFIRMED counts).
