# Auto-Accept Execution Report

Label: **REAL DEVICE**. Genuine offers only; no synthetic or replayed offers.

## Summary
- **3 real accept taps were dispatched** by production auto-accept on 3 genuine, eligible Uber offers (₹67.43, ₹92.78, ₹76.88; pickups 0.2, 0.2 and 0 km; minimum ₹50).
- **0 were accepted by Uber.** All 3 offer cards stayed on screen with the countdown running. ShyBlack's verifier correctly recorded **UNVERIFIED** (never CONFIRMED) each time.
- 0 ineligible offers were tapped. Fail-closed refusals: 1 offer with "0 km" before the fix, 1 frame with a pickup read failure. 15 duplicate frames were never re-tapped.

## Dispatch path
Uber now presents offers in a separate `APPLICATION_OVERLAY` window (`ty=APPLICATION_OVERLAY`, `fl=NOT_FOCUSABLE|WATCH_OUTSIDE_TOUCH`, frame [0,1447][1080,2350]; `logs/window_dump_0654.txt`). That window's text is **not exposed in the accessibility tree**: every detection was `ocr=true`, even with Uber's own activity in the foreground at 07:09. So the node `ACTION_CLICK` path could not be used. ShyBlack used the OCR-located gesture (`dispatchGesture`, 60 ms tap) on the Match button centre.

## Why the taps did not accept (platform behavior)
1. **The touch reached the system.** `dumpsys input` RecentQueue holds MotionEvent down/up pairs 60 ms apart, aged 123 s and 43 s, which match the 06:53:03 and 06:54:23 dispatches (`logs/input_dump_0655.txt`).
2. **The target was correct.** The tap coordinates are inside the Match button (y ≈ 2170–2284) in the screenshots taken right after the tap.
3. **No ShyBlack obstruction.** Uber's card window is **above** ShyBlack's floating panel, and the panel (top-left, y 309–545) does not overlap the card.
4. **Uber took no action.** The card persisted and the countdown continued.

Conclusion: the Uber Driver app ignores accessibility-injected touches on its offer card and exposes no accessibility action for it. Whether this is deliberate anti-automation or a side effect cannot be confirmed without Uber's code. Either way it is a **platform restriction**. As instructed, it was **not bypassed** (no touch spoofing, no alternative input injection, no repeated retries).
