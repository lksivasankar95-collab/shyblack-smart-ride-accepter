# Failure analysis

## 1. The detection-only condition was broken
- **Observed:** auto-accept was forced OFF by the update at 03:55:44, then was ON from about 03:58 (ShyBlack's screen was open 03:56–03:58:46). The notification read "Auto-accept ON".
- **Effect:** ShyBlack sent 3 real Match gesture taps (03:59:02, 04:01:22, 04:03:22). Its own guards blocked 4 more: 2 as duplicates, 1 stale confirmation, 1 target changed.
- **Not caused by this session:** no setting was changed and no input was sent by Claude. The owner was told at 03:59 and 04:02 and asked to switch it OFF.
- **Consequence:** these taps are reported as observations, not as an authorized acceptance test.

## 2. Uber did not act on the taps
- 0 of 3 confirmed; 1 final STILL_OFFERING. This is consistent with all earlier evidence (0 of 9 confirmed).
- The card stayed and Uber re-presented the same fare. Whether the owner accepted any trip by hand is not in the logs.

## 3. Match not accessible to ShyBlack
See ACCESSIBILITY_NODE_CAPTURE.md: the overlay card window has no root, or only 18 characters of tree text.

## 4. uiautomator test design was wrong for this phone
- Attempt 1 failed on a path conversion (session tooling).
- Attempt 2 showed that `uiautomator dump` only reads the focused window, so it cannot see Uber's non-focusable overlay card. The hypothesis test proposed in ROOT_CAUSE_ANALYSIS.md does not work here.

## 5. Capture shorter than planned
The owner stopped it at about 04:07 (11 minutes of the planned 30).
