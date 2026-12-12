# V8: Recents Removal and Force-Stop (`logs/V8_force_stop.txt`)

| Step | Time (UTC) | Observation | Evidence |
|---|---|---|---|
| Recents removal (ADB equivalent of swipe: `am stack remove` root task 1645; not a literal gesture) | 04:20:02 | task gone from recents; **process 19431, FGS, a11y binding and heartbeat all survived** over 3 × 10 s samples | ADB |
| `am force-stop` | 04:20:42 | process gone, FGS 0, a11y unbound; heartbeat aged to 94 s over 70 s; package `stopped=true` | ADB |
| Automatic recovery | 04:20:42–04:22:11 | **none**: Android does not restart a force-stopped app | ADB |
| **Side effect** | — | **Android removed ShyBlack from enabled accessibility services** (`a11y_setting_still_enabled=0`, `accessibility_enabled=0`) | ADB |
| Operator relaunch (`am start`, recorded) | 04:22:14 | new PID 28702, FGS 1, **a11y still unbound** | ADB |
| UI after relaunch | 04:23:50 | pill **"ACCESSIBILITY OFF" (amber)**: truthful. The pre-project UI would have shown "MONITORING" | REAL-DEVICE UI (`ui/V8_pill_after_relaunch.png`) |
| Operator restore of the a11y setting (exact original) | 04:23:59 | bound; pill **"MONITORING"** at 04:25:02 | ADB + UI (`ui/V8_pill_after_restore.png`) |

**Verdict: PASS** for truthful state reporting.

Recovery after force-stop needs **two user actions**: open the app, **and re-enable the accessibility service in Android Settings**. Neither can happen automatically.
