# Live Verification — REAL DEVICE

Device: moto g57 power (ZN5224DQ2V), Android 17. Build 1.0.5+7 installed 07:46:28.
- Auto-accept was re-enabled through the Settings confirmation dialog at 07:47:19. Native Diagnostics showed: Production auto accept ON, Real platform actions ALLOWED, Safety gate allowed (`reports/UBER_MATCH_BUTTON_FIX/02_diagnostics_native_on.png`).
- Settings: minimum ₹50, max pickup 5.0 km (set by the driver), confidence 60%.
- Uber online. Rapido offline. Ola under review.
- The driver was present and had authorized automatic acceptance of eligible genuine offers.

## Genuine Uber offers handled by 1.0.5

| Time | Fare / pickup | Settle (prev → cur) | Single tap | Gesture completed | Verification (OCR of Uber window) | Stored state |
|---|---|---|---|---|---|---|
| 07:47:54 | ₹78.08 / 2 min (0 km) | (539,2225) → (539,2225) DISPATCH | 1 × (539,2225) | 141 ms | STILL_OFFERING ×10, final | acceptance_unverified |
| 07:49:38 | ₹78.08 / 3 min (0 km) | (539,2225) → (539,2225) DISPATCH | 1 × (539,2225) | 143 ms | STILL_OFFERING ×8 + 2 a11y-only UNVERIFIED, final UNVERIFIED | acceptance_unverified |
| 07:51:08 | ₹78.08 / 0 km | (541,2227) → (541,2226) DISPATCH | 1 × (541,2226) | 129 ms | STILL_OFFERING ×10, final | acceptance_unverified |
| 07:55:00 | ₹78.08 / 0 km | (539,2225) → (539,2225) DISPATCH | 1 × (539,2225) | 423 ms | STILL_OFFERING ×10, final | acceptance_unverified |

- All four were the same trip, re-offered by Uber about every 90 s. Each reappearance is a new offer instance under `OfferDedupePolicy` (reappear gap 30 s).
- Post-tap screenshots at +0.5/+1.5/+3 s show the Uber card unchanged with "Match", and Uber's countdown bar draining. At +5 s the card is gone (timed out).
- Screenshots: `reports/AUTO_ACCEPT_MISSION/shots/accept_074756_*`, `accept_074940_*`, `accept_075110_*`. They contain rider pickup and drop text, so they are local evidence only and must not be committed.
- Log excerpt: `reports/UBER_MATCH_BUTTON_FIX/logs/live_1.0.5_accept_lines.txt` (46 lines, no crashes).

## 07:54:04 — cancelled, no tap
Same trip. The settle check found the fare re-read not matching on 4 frames and cancelled (`failed_offer_not_stable_or_gone`). ShyBlack's own Settings screen was in the foreground at the time (operator interference). Fail-closed, as designed.

## Earlier taps (1.0.2/1.0.3, mid-animation coordinates)
06:53:03 ₹67.43, 06:54:23 ₹92.78 and 07:08:48 ₹76.88. All gestures completed; none were accepted (`reports/AUTO_ACCEPT_MISSION/`).

## Notification check
REAL DEVICE: the 1.0.5 alert shows actions "Open Uber" / "Details" (`reports/UBER_MATCH_BUTTON_FIX/03_notification_open_uber_label.png`).
ShyBlack posted its alert notifications during these offers (watcher `shyblack_alerts`). No notification action was triggered by ShyBlack: no code path sends a PendingIntent. The taps went to coordinates inside Uber's card window, which is far from the shade.

## Accepted ride state
**Not observed on any platform.** No Uber accepted-trip screen appeared after any tap. No Rapido or Ola offers arrived.
