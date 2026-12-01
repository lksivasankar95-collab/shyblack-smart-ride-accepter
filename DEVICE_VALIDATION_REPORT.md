# Device Validation Report

Date: 2026-12-01
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
Package: `com.shyblack.shyblack_smart_ride_accepter`
Build installed: debug APK
App version: `1.0.0` (`versionCode=1`)

## 1. Device

| Field | Value |
|---|---|
| ADB serial | `ZN5224DQ2V` |
| Model | `moto g57 power` |
| Android release | 17 |
| API level | 37 |
| Display | 1080 x 2400 |
| Connection | USB / ADB, device state `device` |

## 2. Device Results

| Check | Result | Evidence |
|---|---|---|
| Debug APK install | PASS | `adb install -r` reported `Success` |
| App launch | PASS | MainActivity opened, dashboard rendered |
| Package version | PASS | `versionName=1.0.0`, `versionCode=1` |
| Accessibility service enablement | PASS | Service component present in secure setting |
| Accessibility service binding | PASS | `dumpsys accessibility` shows bound `ShyBlack Smart Ride Accepter` |
| Notification permission | PASS from prior state | Foreground notification rendered |
| Overlay | PASS | Floating panel visible |
| Minimum fare shown | PASS | Dashboard showed ₹35 before change, ₹80 after change |
| Change minimum on device | PASS | Fare form changed ₹35 to ₹80 |
| Decision Rules update | PASS | Rules changed from ₹4.99/₹34.99/₹35 to ₹35/₹49.99/₹79.99 and new boundaries |
| Save confirmation | PASS | Snackbar: `Minimum fare saved: ₹80. New detections use it immediately.` |
| SQLite persistence | PASS | `minimum_fare_paise=8000`, `minimum_fare=80.00` |
| Native preference sync | PASS | `minimum_fare_paise=8000`, `minimum_fare=80.0` |
| Database version | PASS | `user_version=3` |
| Restart persistence | PASS | After force-stop and relaunch, dashboard showed ₹80 |
| Start monitoring | PASS | Dashboard `MONITORING`; service started |
| Foreground service | PASS | `isForeground=true`, channel `shyblack_monitoring` |
| Floating overlay state | PASS | `RUNNING`, PAUSE, STOP |
| Diagnostics page | PASS | Service enabled, monitoring, active minimum ₹80, UPI inactive |
| Last accessibility event | PASS | `com.ubercab.driver`, `Window content changed`, 3 events observed |
| UPI protection activate | PASS | Page changed to active, overlay hidden |
| UPI protection resume | PASS | Snackbar `UPI protection cleared. Monitoring resumed.`, overlay returned |
| Live Rapido offer | NOT TESTED | No offer available |
| Live Uber offer | NOT TESTED | No offer available |
| Live Ola offer | NOT TESTED | No offer available |
| Background offer capture | NOT TESTED | No offer available |
| Automatic acceptance | NOT AVAILABLE | No permitted platform integration |
| Screen-lock survival | NOT RETESTED | V1.1 observed service survival |

## 3. Device UI Evidence

Screens inspected during validation:

- Dashboard: monitoring card, active ₹35, Start monitoring, Rapido/Uber/Ola chips.
- Dashboard after change: active ₹80, Monitoring enabled.
- Fare settings: active minimum ₹35, dynamic Decision Rules.
- Fare settings after save: active ₹80, preset ₹80 selected, dynamic rules updated.
- Dashboard after restart: active ₹80 persisted.
- Diagnostics: service enabled, monitoring, active minimum ₹80, last accessibility event and pipeline.
- Settings: `Automatic acceptance — Unavailable — platform policies do not authorise it`.
- UPI and banking safety: protected apps, manual activation, resume.

## 4. Commands Used

```text
adb devices -l
adb -s ZN5224DQ2V shell getprop ro.build.version.release
adb -s ZN5224DQ2V shell getprop ro.build.version.sdk
adb -s ZN5224DQ2V install -r build\app\outputs\flutter-apk\app-debug.apk
adb -s ZN5224DQ2V shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity
adb -s ZN5224DQ2V shell settings put secure enabled_accessibility_services \
  com.shyblack.shyblack_smart_ride_accepter/com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService
adb -s ZN5224DQ2V shell settings put secure accessibility_enabled 1
adb -s ZN5224DQ2V shell dumpsys accessibility
adb -s ZN5224DQ2V shell dumpsys activity services \
  com.shyblack.shyblack_smart_ride_accepter
adb -s ZN5224DQ2V exec-out run-as com.shyblack.shyblack_smart_ride_accepter \
  cat shared_prefs/shyblack_detection_store.xml
adb -s ZN5224DQ2V exec-out run-as com.shyblack.shyblack_smart_ride_accepter \
  cat databases/shyblack_smart_ride.db
```

## 5. Important Device Behaviour

- `adb shell am force-stop` clears the accessibility-service enablement on this device.
- After force-stop, accessibility had to be re-enabled before monitoring could start.
- The saved minimum fare survived force-stop and relaunch.
- The monitoring foreground service was foreground after relaunch.
- No crash was observed during the validation steps.

## 6. What Was Not Proven

- A real Rapido, Uber, or Ola offer flowing through the full pipeline.
- A live eligible notification action opening the ride app.
- A live background offer while ShyBlack is minimised.
- A live manual acceptance confirmation from a real ride app.
- Automatic acceptance.
- Google Pay compatibility after the earlier safety warning.
