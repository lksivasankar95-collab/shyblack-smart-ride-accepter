# Uber Match Button — ROOT CAUSE

Labels: CODE / UNIT / REAL DEVICE. The full three-platform trace is in `../THREE_PLATFORM_ACCEPTANCE_AUDIT/ROOT_CAUSE.md`.

## Audit questions
| Question | Answer |
|---|---|
| Does the click target Uber's actual offer screen? | **Yes.** The target comes from OCR of the crop of Uber's own window (package `com.ubercab.driver`, card frame [0,1447][1080,2350]). It must be exactly one line reading "Match" (CODE `findOcrActionTarget`; REAL DEVICE) |
| Is a ShyBlack notification action used? | **No.** No code sends any PendingIntent. The notification's ride-app action only launches Uber. Its label was "Match in Uber" (misleading) and is now "Open Uber" |
| Do the OCR coordinates identify the real Match button? | **≤1.0.4: not reliably.** The frame was captured while the card slid up (₹92.78: y=2267 vs settled 2225). **1.0.5: yes.** Re-captured and settled before the tap (2225/2225, 2225/2225, 2227/2226) |
| Are gestures delivered to the correct window? | The tap point lies inside Uber's card window, and no other window overlaps it. ShyBlack's panel is at the top-left and does not overlap. `dispatchGesture` completes (129–143 ms). In 1.0.4, `dumpsys input` showed the MotionEvent pairs. No drop or obscured-touch log appeared |
| Why did the earlier 3 taps fail? | (a) mid-animation coordinates, **and** (b) Uber does not act on accessibility-dispatched taps. (b) is proven by 1.0.5: 4/4 taps on the verified settled position were also ignored |

## Root causes
1. **External (OPEN): Uber ignores accessibility-injected taps on its offer card.** REAL DEVICE 7/7. The mechanism is inside Uber and cannot be observed from outside. Not bypassed.
2. Stale coordinates (RESOLVED 1.0.5): `GestureSettlePolicy`.
3. Verification blind to Uber's card (RESOLVED 1.0.5): OCR verification of the Uber window.
4. Misleading notification label (RESOLVED 1.0.5).
