# Device preflight: live Uber detection session (2026-12-14 03:51 IST)

All checks are read-only. No input was sent and no setting was changed.

| Check | Result | Evidence |
|---|---|---|
| ADB connected and authorized | PASS | `ZN5224DQ2V device model:moto_g57_power`, API 37 |
| ShyBlack package | 1.0.14 (16), **reinstalled 2026-12-14 03:35:26** (not by this session) | `dumpsys package` |
| Installed APK | SHA-256 `c07af92e94830e5dd3dd3cd46d6ac26599b6b7711c41d20829ff4107c74907c0`, signer `9a964a13…515239` (QA certificate, correct) | `apksigner verify` on the pulled base.apk |
| AccessibilityService enabled | PASS | `enabled_accessibility_services` = ShyBlack service; `accessibility_enabled=1`; ServiceRecord bound |
| ShyBlack running | PASS (pid 21074) | `pidof` |
| Monitoring | **Running**: `MonitoringForegroundService` isForeground=true | `dumpsys activity services` |
| **Auto-accept** | **ON per ShyBlack's own monitoring notification** | "ShyBlack • Monitoring — Min ₹30 • Auto-accept ON" / "…Auto-accept ON." |
| Uber Driver | 4.609.10002, process running (pid 4041); online status not checked | `dumpsys package`, `pidof` |
| Foreground | Chrome custom tab (phone in use); screen awake; no call | `dumpsys window/power/telephony` |

## Result: **STOPPED at Phase 1**
The task says: "If auto-accept is ON, stop and ask me to switch it OFF manually." The notification is written by native code, so it is the best available signal. Without `run-as` on a release build, the native setting cannot be read directly.

Note: the 03:35 build was installed by another session from uncommitted code. Its source is not the committed tree.

No live monitoring capture was started. No uiautomator dump was taken.

## Update 03:55 (after the owner asked to build and install the latest version)
- The release build from the working tree was **byte-identical** to the installed APK (`c07af92e…`, QA certificate `9a964a13…515239`, 1.0.14 (16)). It was installed with `adb install -r`; data was kept (firstInstallTime still 2026-12-13 08:56).
- `03:55:44 ShyBlackRestart: auto-accept-forced-off action=MY_PACKAGE_REPLACED`; notification "Auto-accept OFF". Monitoring restored itself (`service-created status=running restart=true`).
- **Between 03:56 and 03:58:46 ShyBlack's own screen was in the foreground, and afterwards the notification read "Auto-accept ON".** Native auto-accept turns on only through the Settings confirm dialog, so it was switched on from the app. This session did not change it. From then on, the session was no longer detection-only (see FAILURE_ANALYSIS.md).
