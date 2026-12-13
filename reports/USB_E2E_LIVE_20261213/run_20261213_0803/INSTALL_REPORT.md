# Install Report: run 2026-12-13 08:03 (REAL DEVICE)

## Device
ZN5224DQ2V, moto g57 power (`mumba`), Android 17 / SDK 37. USB `device` state (authorized). 64 GB free on /data.
Ride apps: Uber Driver `com.ubercab.driver` 4.609.10002, **Rapido Captain `com.rapido.rider` 5.103.0** (application label "Rapido Captain", verified with `aapt2`), Ola Driver `com.olacabs.oladriver` 9.9.2.7.2.

> Correction to the 07:11 preflight: it said Rapido Captain was not installed because it looked for `com.rapido.captain`. The Captain app ships as `com.rapido.rider`, which ShyBlack already maps to Rapido (`RidePlatform.kt`).

## Signing compatibility (`logs/installed_before.txt`)
| | Installed (07:47:17) | New APK |
|---|---|---|
| Version | 1.0.14 (16) | 1.0.14 (16) |
| Cert SHA-256 | `9a964a13…bf515239` | `9a964a13…bf515239` |
| APK SHA-256 | `274ecf53…30645e` | `274ecf53…30645e` |

Same signing identity. **No conflict, no uninstall, no data cleared.**

## Data preservation
The build is non-debuggable and `allowBackup=false`, so neither `run-as` nor `adb backup` can export the database. Preservation was done with an in-place upgrade (`adb install -r`, which keeps app data). It was verified through the UI counters:
- Before (08:08, `screens/01_dashboard_before_install.png`): Detected **15**, Eligible **6** (6 notified), 1 below minimum, 8 rejected, Tap sent 0, Accepted 0. This matches the 15 `detect` lines of session 1 (`../logs/live_logcat.txt`).
- After: the app restarted with its settings intact (₹42 minimum, 2.50 km pickup, monitoring RUNNING, `screens/02_dashboard_after_install.png`). The counters screen was covered by a live offer at that moment, so the after-count is taken from logcat continuity: firstInstallTime remains 07:47:17, and no clear-data or uninstall occurred.

## Install (`logs/install.txt`)
`adb install -r` → **Success** (08:08:49–08:08:54). lastUpdateTime 08:08:53. The APK on the device has SHA-256 `274ecf53…30645e`, which equals the build.

## Post-install verification (`logs/postinstall_state.txt`, `logs/live_logcat.txt`), read from the device
| Check | Result |
|---|---|
| Restore after update | `ShyBlackRestart restart-broadcast action=MY_PACKAGE_REPLACED status=running platforms=3` at 08:08:54.802; `service-created status=running restart=true` |
| AccessibilityService | enabled (`enabled_accessibility_services`) and **bound** (`dumpsys accessibility` Bound services: ShyBlack) |
| Foreground service | `MonitoringForegroundService` present; process pid 6849 |
| Overlay (`SYSTEM_ALERT_WINDOW`) | `allow` (appops, 08:00) |
| Notifications | `POST_NOTIFICATIONS` granted; notifications observed posting (`notify-eligible status=posted`) |
| Monitoring state | RUNNING (dashboard + floating panel); platforms Rapido, Uber, Ola |
| Launch | `am start` Status ok. No `AndroidRuntime` crash in either capture |
| Settings in effect | minimum ₹42.00 (`minimumPaise=4200`), max pickup 2.5 km, automatic-acceptance switch ON but **execution BLOCKED** (ComplianceGate). Settings were saved by the owner; not changed by Claude |

Permissions were granted by the owner on the phone. Claude made no screen taps.

**Installation: PASS. Accessibility and monitoring: PASS.**
