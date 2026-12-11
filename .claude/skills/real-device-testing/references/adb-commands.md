# ADB command reference (ShyBlack)

`PKG=com.shyblack.shyblack_smart_ride_accepter`, `S=<serial>` (from `adb devices -l`).
`SVC=$PKG/$PKG.accessibility.ShyBlackAccessibilityService`.
On Windows Git Bash prefix `MSYS_NO_PATHCONV=1` for commands containing `/data/...` or `/sdcard/...`.

## Connectivity & device facts
```bash
adb devices -l
adb -s $S shell getprop ro.build.version.release
adb -s $S shell getprop ro.build.version.sdk
adb -s $S shell getprop ro.product.manufacturer
```

## Install / upgrade (mutating: needs user approval)
```bash
adb -s $S install -r build/app/outputs/flutter-apk/app-debug.apk     # upgrade keeps data
adb -s $S shell pm path $PKG
adb -s $S shell dumpsys package $PKG | grep -E "versionCode|versionName|lastUpdateTime"
adb -s $S shell pm path $PKG | sed 's/package://' | xargs -I{} adb -s $S shell sha256sum {}
```

## Permissions & services (read-only)
```bash
adb -s $S shell settings get secure enabled_accessibility_services
adb -s $S shell dumpsys accessibility | grep -A3 ShyBlack
adb -s $S shell dumpsys activity services $PKG/.service.MonitoringForegroundService
adb -s $S shell appops get $PKG SYSTEM_ALERT_WINDOW
adb -s $S shell dumpsys deviceidle whitelist | grep $PKG
adb -s $S shell dumpsys notification | grep -A2 shyblack
adb -s $S shell pidof $PKG
```
Note (observed on device ZN5224DQ2V): `am force-stop` clears the accessibility enablement.

## Logs
```bash
adb -s $S logcat -c
adb -s $S logcat -v threadtime -s ShyBlackTiming ShyBlackDiag ShyBlackAutoAcceptTest ShyBlackService ShyBlackRestart > evidence/<dir>/logcat.txt
adb -s $S logcat --pid=$(adb -s $S shell pidof $PKG) -v threadtime
```

## UI evidence
```bash
adb -s $S exec-out screencap -p > evidence/<dir>/<name>.png
adb -s $S shell uiautomator dump /sdcard/ui.xml && adb -s $S pull /sdcard/ui.xml evidence/<dir>/<name>.xml
adb -s $S shell screenrecord --time-limit 30 /sdcard/rec.mp4   # pull afterwards
adb -s $S shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp"
```

## Power / lifecycle (mutating device state: needs approval)
```bash
adb -s $S shell input keyevent KEYCODE_POWER         # screen toggle
adb -s $S shell dumpsys deviceidle force-idle        # Doze; undo: dumpsys deviceidle unforce
adb -s $S reboot
```

## App data (debug builds only, read-only)
```bash
adb -s $S exec-out run-as $PKG cat shared_prefs/shyblack_detection_store.xml
adb -s $S exec-out run-as $PKG cat databases/shyblack_smart_ride.db > evidence/<dir>/app.db
sqlite3 evidence/<dir>/app.db "SELECT platform, fare, eligibility, acceptance_state, datetime(detected_at/1000,'unixepoch','localtime') FROM offers ORDER BY detected_at DESC LIMIT 20;"
```

## Debug-only operator controls (MainActivity extras; ignored in release)
```bash
adb -s $S shell am start -n $PKG/.MainActivity --ez auto_accept_test_mode true --es auto_accept_test_scenario s1
adb -s $S shell am start -n $PKG/.MainActivity --ez dump_auto_accept_state true
adb -s $S shell am start -n $PKG/.MainActivity --ez start_monitoring true
adb -s $S shell am start -n $PKG/.MainActivity --ez stop_monitoring true
adb -s $S shell am start -n $PKG/.MainActivity --ez auto_accept_test_mode false
```
