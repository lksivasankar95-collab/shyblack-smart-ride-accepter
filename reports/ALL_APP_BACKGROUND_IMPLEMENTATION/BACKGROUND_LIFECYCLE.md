# Background Lifecycle (Phase 3)

## Audit

| Concern | Behaviour | Label |
|---|---|---|
| FGS startup | `startForegroundService` → `startForeground(specialUse)` (API 34 branch) | CODE; REAL DEVICE: `isForeground=true types=0x40000000` (snapshot 03:42Z) |
| Persistent notification | channel `shyblack_monitoring`, ONGOING, NO_CLEAR | REAL DEVICE (same snapshot) |
| Service binding | a11y bound by the OS when enabled; `instance` set in `onServiceConnected` | REAL DEVICE: bound |
| Process death | FGS `START_STICKY`; a11y service rebinds automatically after process death; a11y service heals the FGS when its heartbeat is stale | CODE; restart path not observed this session |
| Force-stop | Android cancels everything and **unbinds the a11y service**; nothing restarts until the user opens the app (platform rule) | CODE / Android documentation; NOT VERIFIED |
| Reboot | `MonitoringRestartReceiver` on BOOT_COMPLETED restores the FGS if the intent was running | Earlier REAL DEVICE evidence on the same phone; not re-run |
| Battery optimization | exemption requested by user action; REAL DEVICE: on idle whitelist, `RUN_ANY_IN_BACKGROUND allow`, standby bucket 5 | REAL DEVICE |
| Background restrictions | `isBackgroundRestricted` reported | CODE |
| Heartbeat during sleep | main-looper Handler, pauses in deep sleep → stale after 90 s → effective status STOPPED although the a11y service may still deliver events | CODE |
| OEM battery managers | not detectable through public APIs (Xiaomi autostart, Oppo/Vivo freezing, Samsung sleeping apps) | Not testable on this phone |

## Explicit monitoring states (implemented)

`service/MonitoringCapabilityPolicy.kt` (pure) resolves one state plus a reason and the full issue list. Precedence, most severe first:

| State | Raised when (reason) |
|---|---|
| MONITORING_ERROR | effective status error (`monitoring_start_failed`) |
| SERVICE_STOPPED | user stopped (`monitoring_stopped_by_user`), or intent running and FGS heartbeat stale **with the screen on** (`foreground_service_not_running`) |
| MONITORING_PAUSED | user paused, or UPI/payment protection active |
| ACCESSIBILITY_DISABLED | not enabled in Android Settings |
| PROCESS_RESTARTING | enabled but **no live service instance in the process** (`accessibility_enabled_not_bound`), or status starting |
| SCREEN_OFF | `PowerManager.isInteractive == false` (also absorbs the stale-heartbeat-in-sleep case) |
| SCREEN_LOCKED | keyguard locked, screen on |
| PERMISSION_MISSING | notifications blocked |
| CAPABILITY_RESTRICTED | background restricted, battery optimization active, OCR unavailable (API < 30), no platform enabled |
| MONITORING_ACTIVE | none of the above |

**Wiring:**
- `MainActivity.getMonitoringSnapshot` and `getDeviceReport` return `monitoringState`, `monitoringStateReason` and `monitoringIssues`.
- Binding is checked with `ShyBlackAccessibilityService.isBound()`, a live instance in the same process, rather than the Settings string.
- Flutter `StatusPill` and the dashboard show "Monitoring" (green) only when the status is running **and** the native state is `MONITORING_ACTIVE`. Otherwise they show the real state in amber, and the controller message explains it.
- An older native build that does not send the field keeps the previous behaviour (`unknown`).

**Behaviour change (intentional):** the status pill and message can now say "Reconnecting", "Screen locked", "Limited", "Permission missing" or "Service stopped" where they used to say "Monitoring". Detection, eligibility and action logic are unchanged.

**Not verified on a real device:** this build was compiled (`app-debug.apk`, SHA-256 `f598e768…dccc53`) but **not installed**. The states are UNIT-tested only.
