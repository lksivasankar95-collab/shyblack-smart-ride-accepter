# Permission report

Date: 2026-12-12 03:20 UTC. Evidence level: **REAL DEVICE**. Applies to the **installed debug build**, not a release build.

| Permission / state | Result |
|---|---|
| Accessibility service enabled | **PASS**: `enabled_accessibility_services` = ShyBlack service |
| Overlay | **PASS**: `SYSTEM_ALERT_WINDOW: allow` |
| Notifications | **PASS**: `POST_NOTIFICATIONS granted=true` |
| Battery / background | **PASS**: on the device-idle whitelist |
| Monitoring foreground service | **PASS**: `MonitoringForegroundService` records present |

The owner granted these after the Phase 0 report (they were missing at 08:38). A release install via uninstall would **reset all of them**.
