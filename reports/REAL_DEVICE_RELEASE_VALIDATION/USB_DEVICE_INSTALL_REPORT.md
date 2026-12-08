# USB Device Install Report

Date: 2026-12-08 (Asia/Kolkata)
Device model: moto g57 power (Motorola)
Android: 17 / API 37
Connection: USB, ADB authorized

## Result: PASS

## Connection preflight

```text
$ adb devices -l
List of devices attached
<serial-redacted>    device product:mumba_gp model:moto_g57_power device:mumba

$ adb get-state
device
```

- Device was temporarily absent earlier in the session, then reconnected and authorized.
- Battery: 87%, USB powered.
- `/data` free space: approximately 70 GB.
- Screen: awake.
- No reboot, no device settings reset, no permission reset.

## Installed app before replacement

| Field | Value |
|---|---|
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| Version code | `1` |
| Version name | `1.0.0` |
| First install | `2026-12-04 21:05:53` |
| Last update | `2026-12-05 09:18:04` |
| Installed APK size | 86,466,829 bytes |
| Installed certificate SHA-256 | `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` |

The installed APK certificate matches the newly built release APK certificate exactly. This confirms signature compatibility before replacement.

## Install command and result

```text
$ adb install -r build\app\outputs\flutter-apk\app-release.apk
Performing Streamed Install
Success
Exit code: 0
```

- `-r` was used, so the existing app was replaced in place.
- The app was **not** uninstalled.
- App data and history were **not** cleared.
- Permissions and unrelated device settings were **not** changed.
- No real platform actions were performed.

## Installed app after replacement

| Field | Value |
|---|---|
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| Version code | `1` |
| Version name | `1.0.0` |
| First install | `2026-12-04 21:05:53` (preserved) |
| Last update | `2026-12-08 05:41:05` |
| Signature scheme | APK Signature Scheme v2 |
| Signature identity | `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN` |

## Launch check

```text
$ adb shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity
Starting: Intent { cmp=com.shyblack.shyblack_smart_ride_accepter/.MainActivity }
```

- Foreground activity: `com.shyblack.shyblack_smart_ride_accepter/.MainActivity`
- Dashboard rendered successfully.
- Bottom navigation, Fare settings, Platform selection, Pickup distance, Detection lab, Diagnostics, and Settings were reachable.

## Evidence

- Install log: `E:\Shy Black\device-install-release.log`
- Device preflight and install details are reproduced above.
- No device data was removed.
