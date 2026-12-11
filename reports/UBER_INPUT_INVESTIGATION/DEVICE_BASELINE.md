# Device Baseline (Phase 1)

Captured 2026-12-11 09:39:08 IST. Read-only; no settings were changed. Label: **REAL DEVICE**.
Raw output: `logs/device_baseline.txt`, `logs/dumpsys_input_idle.txt`, `logs/dumpsys_a11y_idle.txt`.

| Item | Value |
|---|---|
| Device | motorola moto g57 power (`mumba`) |
| Android | 17, API 37, security patch 2026-10-01 |
| Build fingerprint | `motorola/mumba_gp/mumba:17/A171WAAH.31-9-17/933d2-e0dc5d:user/release-keys` (user build, not rooted) |
| Display | 1080 × 2400 physical; density 390 physical, **330 override** |
| Orientation | `ROTATION_0`; auto-rotate ON (`accelerometer_rotation=1`). The phone switched to `ROTATION_90` during the session at 09:09. |
| ShyBlack | 1.0.9 (versionCode 11), targetSdk 36, updated 09:08:45 |
| Uber Driver | `com.ubercab.driver` 4.608.10001 (versionCode 327177), targetSdk 36, updated 2026-12-03 |
| AccessibilityService | enabled; bound; `capabilities=161` (retrieve window content + perform gestures + take screenshot) |
| A11y config | `flagIncludeNotImportantViews \| flagReportViewIds \| flagRetrieveInteractiveWindows`; `canPerformGestures=true`; **no `isAccessibilityTool`** |
| Overlay permission | `SYSTEM_ALERT_WINDOW: allow` (running) |
| Auto-accept setting | **ON**, last enabled through the confirmed Settings dialog at 09:10:08. It cannot be read from outside a release build; the evidence is the 09:36:00 `gate=allowed dispatch=real_action_dispatched` log line. Not changed by this investigation (see LIVE_OBSERVATION.md). |
| Foreground app at baseline | `com.android.chrome/…CustomTabActivity` |
| Telephony | `mCallState=2`: a call was in progress (from 09:35:17) |
| InputDispatcher | `InputFilterEnabled: true`, the accessibility input filter is installed |
| Processes | ShyBlack pid 31720; Uber pid 17665 |

The touchscreen is `/dev/input/event8`, the `chipone-tddi` controller. It reports `ABS_MT_POSITION_X` up to 4320, four times the 1080 px display width. Only physical touches appear on this device node.
