# Safety Gate Verification (REAL DEVICE, ADB/runtime evidence)

Every step was preceded by `safety.sh`, which reads native prefs and counts real-dispatch log lines. Full log: `logs/safety_checks.txt`.

| Check | Result across all checks (04:05Z → 12:26Z) |
|---|---|
| `auto_accept_test_mode` | true (every check) |
| `real_platform_actions_allowed` | false (every check) |
| Production auto-accept (`automatic_acceptance_enabled`) | **false** from 04:05Z (switched off by the user before this run) |
| `accept-dispatch offerId` lines (real node/gesture dispatch) | **0** in 6 613 captured log lines (09:27–09:56 IST) |
| Eligible offers during the run | every one `gate=blocked dispatch=blocked_by_safety_gate state=actionBlocked` |

Code basis: test mode is persisted and can be cleared only by an explicit debug intent extra (`MainActivity.applyControlIntent`); no Flutter caller exists. It survived the process kill in V3, force-stop and relaunch in V8, and the 8-hour interruption.

No taps, swipes or text input were sent to the phone. Only ADB `settings`, `pm`, `am` and the SLEEP/WAKEUP key events were used.

**Verdict: PASS.** No dispatch could reach Uber, Rapido or Ola during the run.
