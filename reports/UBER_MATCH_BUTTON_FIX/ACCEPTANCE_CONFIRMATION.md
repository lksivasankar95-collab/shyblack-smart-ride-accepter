# Acceptance Confirmation

**No Uber acceptance was confirmed.**

| Offer | Tap dispatched | Gesture completed | Uber accepted-trip screen | Recorded outcome |
|---|---|---|---|---|
| 07:47:54 ₹78.08 | yes (1) | yes | **no**: card still showing at +0.5/+1.5/+3 s, gone at +5 s | UNKNOWN (`acceptance_unverified`) |
| 07:49:38 ₹78.08 | yes (1) | yes | **no** | UNKNOWN |
| 07:51:08 ₹78.08 | yes (1) | yes | **no** | UNKNOWN |
| 07:55:00 ₹78.08 | yes (1) | yes | **no** | UNKNOWN |

How confirmation works (1.0.5):
- After the tap, Uber's window region is OCR'd every ~300–600 ms, 10 times.
- Only a strong post-acceptance phrase classifies as CONFIRMED (`AcceptanceConfirmationPolicy`). A completed gesture, a dispatched tap or a ShyBlack notification never counts.
- The OCR verification correctly reported STILL_OFFERING (the Match card was still on screen). That is the independent evidence that Uber did not accept.
- Each final result is written to the pending record via `updatePendingAcceptanceState(acceptance_unverified)` (CODE path; the release logs show the final `accept-verify` lines). **The History screen was not inspected in the UI.** An attempt to open it at 07:53–07:54 landed on Settings instead, and was abandoned so as not to interfere with live offers (see below). No confirmed-acceptance row can exist, because no CONFIRMED outcome was logged.

## 07:54:04 offer — cancelled before tap (test-procedure interference)
- ₹78.08, same trip, detected and eligible.
- The settle re-check found Match stable at (539–541, 2224–2227), but the re-read fare never matched the decision fare on 4 frames. Result: `decision=CANCEL`, `accept-dispatch-blocked reason=failed_offer_not_stable_or_gone`. **No tap.**
- At that moment ShyBlack's own Settings screen was in the foreground, because I had opened it, and Uber's card was drawn over it.
- This is the intended fail-closed behaviour. It was caused by my UI interaction, not by the driver. The cause of the fare mismatch is not proven: the re-read frames are not logged, and fare mismatch and unreadable fare share one log flag.
- The screenshot `03_notification_open_uber_label.png` (cropped to the notification, rider addresses removed) shows the 1.0.5 notification actions **"Open Uber" / "Details"** on the device.
