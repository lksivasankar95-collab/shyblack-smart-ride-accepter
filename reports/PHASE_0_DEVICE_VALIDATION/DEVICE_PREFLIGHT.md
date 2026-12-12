# Device preflight

Date: 2026-12-12. Evidence level: **REAL DEVICE** (ADB). Raw output is in `logs/preflight.txt`, with other apps' window titles and the package list removed for privacy.

History: two earlier attempts were BLOCKED because the phone exposed only its file-transfer USB profile (`logs/adb_devices.txt`). After the owner replugged and allowed debugging, ADB connected.

## Before install (03:05 UTC, previously installed build)

| Check | Result | Evidence |
|---|---|---|
| ADB connection and authorization | **PASS** | `ZN5224DQ2V device product:mumba_gp model:moto_g57_power` |
| Manufacturer / model / Android / API | **PASS** | motorola, moto g57 power, Android 17, API 37, build `A171WAAH.31-9-17` |
| Installed package and version | **PASS** (recorded) | `com.shyblack.shyblack_smart_ride_accepter` 1.0.14 (16), **release build** (not debuggable), updated 2026-12-12 07:04 |
| Accessibility service | **PASS** | Enabled and **bound** (`Bound services: ShyBlack Smart Ride Accepter`) |
| Notifications permission | **PASS** | `POST_NOTIFICATIONS granted=true` |
| Overlay | **PASS** | appop `SYSTEM_ALERT_WINDOW: allow` |
| Battery | **PASS** | On the device-idle whitelist; `RUN_ANY_IN_BACKGROUND allow`; standby bucket 5 (exempted) |
| Foreground service | Not running (monitoring was stopped) | Only the accessibility `ServiceRecord` was present |
| Ride apps | Recorded | Rapido `com.rapido.rider` 5.103.0; Uber Driver 4.608.10001; Ola Driver 9.9.2.7.2 |

## After install of the new build (state the live test must start from)

| Check | Result |
|---|---|
| Accessibility | **NOT ENABLED.** The uninstall (APK_INSTALL_REPORT.md §2) cleared it (`enabled_accessibility_services = null`). The owner must re-enable it in Settings; it is not set over ADB, to avoid bypassing the consent flow |
| Overlay, notifications, battery exemption | Must be re-granted by the owner in the app's Permissions screen |
| Production auto-accept | OFF (fresh install default) |
