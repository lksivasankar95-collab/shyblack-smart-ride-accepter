# Dashboard Counter Audit (REAL DEVICE DB + native prefs, read-only; `logs/counter_audit.txt`)

**Finding: the counters are historical (today's Flutter SQLite rows), not session-based and not duplicated. They exclude every offer decided while test mode is on.**

| Card | Value | Source rows (offers table, all 5 rows) |
|---|---|---|
| DETECTED 5 | 08:48:23 unreadable, 08:48:39 ₹43, 08:49:34 ₹31, 08:50:32 ₹94, 08:58:41 ₹33 | all **before** test mode (08:59:23) |
| ELIGIBLE 1 | `2e4712d9` ₹94 | — |
| TAP SENT 1 | `2e4712d9` | native evidence shows **2** physical taps (second record `d56e844b` hidden by history dedupe: duplicate-tap incident) |
| ACCEPTED 1 | `2e4712d9` acceptedConfirmed (OCR) | not independently confirmed with Rapido |

- The ₹223 (`f4f0f130`, 09:27:57) and ₹32 (`4b03d42f`, 09:28:04) offers are among **86 native auto-accept test results** (09:00:22–09:40:05 at audit time). Test mode records via `addAutoAcceptTestResult` and never calls `addPending`, so these never reach history (known issue O1).
- `diag_auto_accept_dispatch_count=39` counts blocked results; it is not a tap count. `diag_detection_count=94`.
- Repeated frames create repeated test results (₹118 ×3, ₹103.10 ×3): the same identity root cause as the incident.

No records were altered.
