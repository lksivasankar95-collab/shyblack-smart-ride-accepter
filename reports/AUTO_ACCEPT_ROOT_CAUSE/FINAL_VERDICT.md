# Final Verdict: PARTIALLY FIXED

| Item | Status | Label |
|---|---|---|
| Mechanism that produced `blocked_duplicate_action` | Identified: single-flight claim `rapido|10800` live at dispatch | code |
| Which earlier attempt held the ₹108 claim | **Not proven** (logs rotated; release DB unreadable) | – |
| D: pre-tap failure kept the lock | FIXED | UNIT |
| C: pre-reboot claim lock | FIXED | UNIT |
| Dispatch status never recorded | FIXED (`markDispatched` wired) | compiled; device NOT VERIFIED |
| Refusal shown as "Action failed" / raw code | FIXED ("Action blocked" + text) | UNIT |
| Automatic tap labelled "Notification + manual driver action" | FIXED (`AcceptanceMethodText`) | UNIT |
| B: same card split into two records (Uber) | Refusal correct (unchanged). The second row is now labelled correctly; record-level split remains | REAL DEVICE evidence |
| A: different same-fare offer within 60 s after a delivered tap | NOT CHANGED (fail-closed D1 trade-off, owner decision) | – |
| Real-device behaviour of the fix | NOT VERIFIED (not installed, no authorized taps) | – |

Tests: Kotlin 499/0 failures, Flutter 345/0, analyze clean, signed release build OK.

## Remaining blockers / restrictions
- Installing the fix needs the owner's go-ahead. The working tree also contains another session's uncommitted subscription changes.
- Real acceptance testing needs per-session authorization. There is no documented Rapido/Uber/Ola authorization for automated acceptance (B2). Uber appears to ignore synthetic gestures (0/17 earlier).
- Case A cannot be fixed safely without accepting a D1 double-tap risk.
- The Uber identity includes OCR'd addresses, so one card splits into several records (case B). The guard prevents a second tap, but History still gets an extra (now correctly labelled) row.
