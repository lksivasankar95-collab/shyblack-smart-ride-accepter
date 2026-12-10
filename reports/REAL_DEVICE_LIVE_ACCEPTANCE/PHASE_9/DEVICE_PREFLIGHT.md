# Phase 9 — Device Preflight

Date: 2026-12-09, ~21:09–21:20 IST
Device: `ZN5224DQ2V` — moto g57 power (`mumba_gp`), Android 17 (SDK 37)
Package: `com.shyblack.shyblack_smart_ride_accepter` v1.0.0 (versionCode 1)

## Connection

- ADB initially showed no device although the phone was physically connected
  (USB Composite `VID_22B8&PID_2E84`, "ADB Interface" present and healthy).
  Restarting the ADB server restored the link: `ZN5224DQ2V device`, transport 1.
- Transport: USB (`sys.usb.state=mtp,adb`, `persist.sys.usb.config=adb`).
- Battery: 78%, `USB powered: true`, status charging, temp ~35 °C.
- A Wi-Fi mDNS `_adb._tcp` endpoint at `192.168.1.14:5555` was an Android TV,
  not this phone; it was disconnected immediately and not used.

## Safety state at start (important)

The device was **NOT armed** from the previous session:

- `settings get secure enabled_accessibility_services` → empty
- `settings get secure accessibility_enabled` → `0`
- `dumpsys accessibility` → `Enabled services:{}`, `Bound services:{}`
- No ShyBlack process; no `MonitoringForegroundService`
- App UI: **STOPPED**, "Monitoring stopped. No offers will be processed."

This was a clean, safe starting point.

## App / permissions

| Item | Value |
| --- | --- |
| versionName / versionCode | 1.0.0 / 1 |
| lastUpdateTime | 2026-12-08 08:12:29 |
| debuggable | No (`flags=0x0`) |
| POST_NOTIFICATIONS | granted |
| SYSTEM_ALERT_WINDOW (dumpsys) | granted=false (overlay still rendered later) |
| Accessibility | OFF at start |

## Configuration (read via in-app UI, read-only)

| Setting | Value |
| --- | --- |
| Production auto accept | **ON** |
| Test mode | **OFF** |
| Test decision flag | **OFF** |
| Real platform actions | **ALLOWED** |
| Auto Accept outcome | `PRODUCTION_ON` |
| Minimum fare | ₹30 |
| Pickup distance | 3 km |
| Platforms | Rapido, Uber, Ola |
| Fail-closed detection | ON (60% confidence) |

## Driver apps

- Uber Driver `com.ubercab.driver` — installed, launched, **online** ("You're online").
- Ola `com.olacabs.oladriver` — installed (not used; operator chose Uber-only).
- Rapido Captain `com.rapido.captain` — **NOT INSTALLED**; only `com.rapido.rider`
  is present. Per operator decision, this session is **Uber-only** and Rapido is
  reported as blocked (not installed).

## Build validity check — FAILED (root blocker)

- Installed APK `lastUpdateTime` = **2026-12-08 08:12:29**.
- Latest source commit `b588f3a` = **2026-12-08 09:54:52**
  ("Resolve core acceptance blockers and lock detection contracts").
- The current source logs `pickupStatus=` and `pickupSource=` in the `detect`
  line (`ShyBlackAccessibilityService.kt:1221-1222`), but the **running app's**
  `detect` line does **not** contain those fields.
- `b588f3a` introduced status-aware pickup extraction
  (`PickupDistanceStatus` = KNOWN_DISTANCE / DISTANCE_NOT_VISIBLE /
  EXTRACTION_FAILED / INVALID_DISTANCE) and made automatic acceptance require a
  valid distance.

Conclusion: the installed APK **predates** the pickup-distance/acceptance fix.
The live test therefore does not exercise the current code. See `FINAL_VERDICT.md`.

## Preflight conclusion

Everything required to run the pipeline was available (ADB, accessibility after
authorization, foreground service, Uber online, production config). The one
failed precondition is that the installed APK is **stale** relative to the
current acceptance/pickup fix.
