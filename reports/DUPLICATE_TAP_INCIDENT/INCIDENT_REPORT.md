# Incident Report: Rapido duplicate CONFIRM tap (2026-12-12)

**Build:** DEBUG BUILD — NOT RELEASE (app process 29679, debuggable).
**Labels:** device facts are **REAL DEVICE**; reproduction is **UNIT**.

## What happened (REAL DEVICE)

| Time (IST) | Event | Source |
|---|---|---|
| 08:50:32.616 | Rapido ₹94 offer detected, pickup 1.7 km, eligible → record **A** `2e4712d9…` | Flutter DB row + native recent-offer entry |
| ~08:50:32.6 | Node click on CONFIRM for A (early dispatch) | DB `dispatch_result=real_action_dispatched` (logcat line lost) |
| 08:50:33.876 | Same card re-read with **different text** → new record **B** `d56e844b…` | native recent-offer entry (different fingerprint) |
| 08:50:33.969 | B `actionAttempted` (`dispatch/click_started`, method `node`) | native `pending_state_events` |
| 08:50:33.987 | B `actionExecuted` (`dispatch/click_executed`): **second physical tap** | native `pending_state_events` |
| 08:50:36 | A `acceptedConfirmed` (OCR, attempt 3, 3075 ms) | Flutter DB |
| 08:50:37.233 | B `acceptedConfirmed` (OCR, attempt 3, 2704 ms) | native `pending_state_events` |

- History shows **one** row, A. B was dropped by Flutter's `insertIfNew` as a duplicate. B's three state events remain unacknowledged in the native queue and will expire after 24 h.
- Dashboard "Tap sent" = 1, but the native evidence shows **2 click_executed records**.
- `diag_auto_accept_dispatch_count` is not a tap counter. It increments for any dispatch result other than `not_reached`, including test-mode blocks, so it read 2, then 3 after the kill switch.

## Containment (REAL DEVICE)

- At 08:59:23 (logcat; prefs written 03:29:24Z), debug test mode was enabled through the debug-only intent: `auto_accept_test_mode=true`, `real_platform_actions_allowed=false`. See `logs/kill_switch.txt`.
- Re-checked at the end of this investigation: still `true` / `false`.
- After the kill switch: 4 eligible offers (₹87, ₹106, ₹126, ₹126) were all `blocked_by_safety_gate` / `actionBlocked`. There were **0** `accept-dispatch` lines (`logs/after_kill_switch.txt`).
- The user's production toggle `automatic_acceptance_enabled=true` was not changed.

## Not known

- **Whether Rapido assigned the ride**, and whether the second tap had any effect, has not been independently confirmed. The app's OCR "confirmed" on both records only means a post-tap screen was seen. This is not an acceptance claim.
- The native logcat for 08:50 is **lost**: the buffer started at 08:53:48. The exact text difference between the two frames cannot be recovered. Only hashes were persisted.
