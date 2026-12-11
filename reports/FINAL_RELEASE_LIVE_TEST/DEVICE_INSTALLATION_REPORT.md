# Device Installation Report (REAL DEVICE)

## Device (command evidence, 2026-12-11 05:46 +0530)
```
$ adb devices -l
ZN5224DQ2V  device product:mumba_gp model:moto_g57_power device:mumba transport_id:1
$ adb shell getprop ro.product.model          -> moto g57 power
$ adb shell getprop ro.build.version.release  -> 17
$ adb shell getprop ro.build.version.sdk      -> 37
fingerprint: motorola/mumba_gp/mumba:17/A171WAAH.31-9-17/933d2-e0dc5d:user/release-keys
```
- Exactly one device, state `device` (ADB authorized), USB-powered, battery 51 %.
- Storage: `/data` 108 G total, 65 G available (41 % used).
- ADB connection was stable for the whole session (no disconnect events from the watcher).

## Pre-install state
- `pm path com.shyblack.shyblack_smart_ride_accepter` → empty; `appops` → "No UID … in user 0".
  **ShyBlack was not installed**, so there was no database or offer history to preserve and no signing-compatibility
  constraint. No uninstall was performed.
- Ride apps present: `com.ubercab.driver`, `com.rapido.rider` (Rapido Captain), `com.olacabs.oladriver`.
  Also present: `com.whatsapp`, `com.android.chrome`; protected payment apps `com.google.android.apps.nbu.paisa.user`, `net.one97.paytm`.

## Install (`logs/install.txt`)
```
2026-12-11 05:55:32 +0530
adb install -r build/app/outputs/flutter-apk/app-release.apk
Performing Streamed Install
Success
versionCode=3 minSdk=28 targetSdk=36 · versionName=1.0.1
firstInstallTime=2026-12-11 05:55:35 · lastUpdateTime=2026-12-11 05:55:35
installed base.apk sha256 = d8ca591f2887d06048c0c42b9d7fd1ebdf1a535a4a8464cdfe4a2e979117527f  (matches build)
```

## Launch
- `monkey -p <pkg> -c LAUNCHER 1` → process `25255`, `topResumedActivity=…/.MainActivity`.
- `adb logcat -d -b crash` after launch: **empty** (no crash).
- UI rendered the dashboard (`02_monitoring_started.png`). The same PID 25255 stayed alive for the whole session.

Result: **PASS**: installed, identity and hash verified, app starts without crashing.
