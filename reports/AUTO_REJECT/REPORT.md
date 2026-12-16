# Auto reject (Premium only)

Date: 2026-12-16. Status: UNIT / WIDGET only. Not built, not installed, not seen on a real device.

## Request

Add an auto-reject switch, like auto accept. Only Premium members may turn it on. Offers that are not eligible are rejected automatically.

## Behaviour

- Settings has a new entry, "Auto reject (Premium)". The page has a switch and a confirm dialog.
- It is off by default. Only a verified paid subscription (`EntitlementGate.isValid`) can turn it on; this is checked in Flutter and again natively.
- It can always be turned off. It is forced off after a reboot or app update, like auto accept and the Multi-clicker.
- When monitoring is running and an offer **clearly** fails the filters, ShyBlack taps the ride app's own Reject / Decline / Skip / Ignore / Pass / Close button once (`ACTION_CLICK` on its node).
  - "Clearly fails" means the fare was read from the app's text and is below the minimum (IGNORED), or the pickup was read and is over the limit.
- It is never used for:
  - eligible offers, or offers with an unreadable or ambiguous fare (MANUAL_REVIEW);
  - a missing pickup, an expired offer, or OCR-only readings (an OCR misread must not throw away a good ride);
  - test mode, a phone call, a payment app, monitoring stopped, ComplianceGate off, or another ride app in front;
  - duplicates.
- The button must be one distinct, visible, enabled control whose whole label is a reject word ("Don't skip" or "Close to pickup" never match).
  - With two or more such buttons, for example a Rapido multi-order screen, it does nothing.
  - With none, it retries 3 times, 300 ms apart, then does nothing.
- The gates are checked again right before the tap. The logcat `ShyBlackDiag` lines are `auto-reject skip|offerId=… result=tapped|no_button|ambiguous_n|blocked_*` (enums only).
- Storage: own prefs file `shyblack_autoreject` (switch, count, last result). The DB schema is unchanged. History rows keep their Ignored / Rejected decision.

## Unverified

The real Reject labels on the owner's Rapido, Uber and Ola cards are unknown; there is no real dump with a decline control.
Uber often hides its card controls from accessibility, so it may log `no_button`. The first real offers will tell (look for `auto-reject … result=` lines).

## Files

- New: `reject/AutoRejectPolicy.kt`, `reject/AutoRejectStore.kt`, `reject/AutoRejectChannel.kt`, `test/.../reject/AutoRejectPolicyTest.kt` (7), `lib/features/auto_reject/auto_reject.dart`, `lib/features/auto_reject/auto_reject_page.dart`, `test/auto_reject_test.dart` (5)
- Changed: `ShyBlackAccessibilityService.kt` (hook + button finder), `MainActivity.kt` (channel), `service/MonitoringRestartReceiver.kt` (forced off), `lib/features/settings/settings_page.dart` (tile)

## Tests (UNIT)

Kotlin 654/654 (65 suites, 0 failures, errors or skips). Flutter 390/390. `flutter analyze`: no issues.

## Addendum 2026-12-16 22:45: live test on 1.0.27 (REAL DEVICE logs, read only)

| Time | Offer | What happened |
|---|---|---|
| 22:37:27 | Rapido ₹34 (min ₹250), node text, ignored | Auto reject ran: `result=no_button` after 3 tries. Rapido has no labelled Reject button; its Accept is a text-less View at 174,554–1038,653. |
| 22:41:42 | Uber ₹39, OCR only, ignored | `skip reason=ocr_only`. The Uber card's reject is an **X icon** (top right, no text), and Uber hides its controls from accessibility. |

Fix in 1.0.28 (UNIT tested, 2 new tests):

- **Rapido:** when no labelled button exists, tap the one icon-sized, text-less control on the same row as Accept and left of it (`AutoRejectPolicy.iconBesideAccept`).
  - With none, or more than one, it fails closed.
  - The result code says which strategy was used (`tapped_label`, `tapped_icon_beside_accept`).
- **Diagnostics:** when no button is found, `auto-reject-controls` logs the card's tappable controls (class, bounds, text yes/no, short icon description), without screen text.
- **Uber:** still not rejected. The X is reachable only by a screen gesture at a guessed position, the fare is read only by OCR, and Uber has ignored automatic taps on this phone before. Not changed.

## Multi-clicker (1.0.28)

- Taps only while an offer card of the app under the point is on screen (`Reason.NO_OFFER`, from the cross-platform sighting within 1.5 s).
- Premium only: checked when turning it on (channel), on every tick (cached 30 s), and the green rings hide too.

## History (1.0.28)

- The default view is **"ShyBlack actions"**: Auto accepted, Auto rejected, and "Accepted with Multi-clicker (tap sent)".
- "All detected" shows everything, as before. Nothing is deleted, because the dashboard and dedupe use the full list.
- Auto rejected and Multi-clicker rows are labelled through the native state event (`actionMethod=auto_reject|multiclicker`).
