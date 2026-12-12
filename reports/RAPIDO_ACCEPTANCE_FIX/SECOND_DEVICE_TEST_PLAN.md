# Second Physical Device: Installation and Validation Checklist (Rapido)

**Status: NOT STARTED.** Second-device compatibility is **NOT VERIFIED** until every PASS below is recorded on a different physical phone. Record every result as PASS / FAIL / BLOCKED / NOT VERIFIED, with evidence (command output, logcat excerpt, screenshot).

## 0. Build and prerequisites
- [ ] APK: the release-signed APK from the authorized build machine (see `RELEASE_BUILD_REPORT.md`) **or**, for testing only, the debug APK (SHA-256 `2d722c4a…b206`). Record which one, and its SHA-256 (`sha256sum`).
- [ ] Phone: Android version (`adb shell getprop ro.build.version.release`, `ro.build.version.sdk`). The app supports minSdk 28 (Android 9) to targetSdk 36. Record make and model.
- [ ] Rapido Captain installed (`adb shell pm list packages | grep rapido`). Expected `com.rapido.rider` (or the legacy `com.rapido.captain`). Record the Rapido version: `adb shell dumpsys package com.rapido.rider | grep versionName`.
- [ ] Driver is logged in to Rapido and willing to go online. No ShyBlack taps will be sent.

## 1. Fresh installation
- [ ] `adb install <apk>` → `Success`. For a fresh phone there is no data to preserve. If an older ShyBlack exists with a different signature, export its history first.
- [ ] `adb shell dumpsys package com.shyblack.shyblack_smart_ride_accepter | grep -E "versionName|versionCode|pkgFlags"`: record the values. A release build must **not** show `DEBUGGABLE`.
- [ ] Launch ShyBlack; complete onboarding.

## 2. Permissions
- [ ] Notifications: allow when asked (Android 13+). Check: `adb shell dumpsys package com.shyblack.shyblack_smart_ride_accepter | grep POST_NOTIFICATIONS` → `granted=true`.
- [ ] Display over other apps (if requested by onboarding): `adb shell appops get com.shyblack.shyblack_smart_ride_accepter SYSTEM_ALERT_WINDOW`.
- [ ] Battery: set ShyBlack to "Unrestricted". Check `dumpsys deviceidle whitelist`, or the app's Permissions screen.

## 3. Accessibility setup
- [ ] Settings → Accessibility → ShyBlack → On; read and accept the disclosure.
- [ ] `adb shell settings get secure enabled_accessibility_services` contains `ShyBlackAccessibilityService`.
- [ ] Some OEMs (Xiaomi, Oppo, Vivo) need "Restricted settings" allowed first (App info → ⋮ → Allow restricted settings). Record if needed.

## 4. Notification setup
- [ ] `adb shell dumpsys notification | grep shyblack_eligible` → channel exists, `mImportance=4`.
- [ ] Settings → Eligible offer alerts: ON.

## 5. Rapido configuration
- [ ] Platform selection: Rapido ON. (Uber and Ola are not tested in this plan.)
- [ ] The Rapido defaults apply automatically: minimum ₹50, pickup ≤ 2.0 km, auto-accept OFF, duplicate protection ON, confirmation required. Debug builds can confirm with `adb shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity --ez dump_auto_accept_state true`, then `adb logcat -d -s ShyBlackAutoAcceptTest`.
- [ ] Test mode ON (debug only): `adb shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity --ez auto_accept_test_mode true --es auto_accept_test_scenario second_device_rapido`.
- [ ] Start monitoring in ShyBlack. The status notification "ShyBlack monitoring" is visible.

## 6. Offer detection (genuine Rapido offers; the driver must NOT be accepting through ShyBlack)
Capture: `adb logcat -s ShyBlackDiag:I ShyBlackTiming:I ShyBlackAutoAcceptTest:I > second_device.txt`
- [ ] Each genuine Rapido offer card → one `detect … platform=rapido … duplicate=false` line with a correct fare and pickup km (compare with the screen).
- [ ] Each offer card → one `rapido-target result=selected … label=CONFIRM clickable=true …` line, i.e. the Accept control is found in the accessibility tree. Record any `none` or `ambiguous:N`.
- [ ] Eligibility matches Rapido limits: ₹50.00 eligible; ₹49.99 ignored; pickup 2.0 km eligible, 2.1 km rejected.
- [ ] Exit frames: after an offer disappears, `rapido-exit-frame-skipped` lines appear, and **no** fare-less "rejected" rows are added to History.
- [ ] Eligible offers: one notification each, with an "Open Rapido to accept" button.
- [ ] Every eligible offer logs `accept-simulated … reason=simulated_not_executed:blocked_by_compliance_gate`. **Zero** `accept-dispatch` lines: `grep -c accept-dispatch second_device.txt` → 0.

## 7. History persistence
- [ ] Open ShyBlack → History: offers listed with platform, fare, eligibility, "Notification sent", and "Auto-accept unavailable — authorization required" for eligible ones.
- [ ] Force-stop ShyBlack, reopen: the same rows are still present (`adb shell am force-stop …`, then relaunch; re-enable accessibility if Android disabled it).
- [ ] Reboot the phone, unlock, and reopen: rows still present.

## 8. Authorized acceptance capability
- [ ] **NOT AVAILABLE in this build.** `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false`. No documented Rapido authorization exists. Expected result: BLOCKED (by design). Do not attempt real taps.
- [ ] Optional manual check: the driver taps Accept themself in Rapido. ShyBlack must **not** count it as "Accepted (app confirmed)" unless its own verification ran after a ShyBlack action. Record what History shows.

## Exit criteria
Compatible = sections 1–7 all PASS on the second phone, with evidence. Section 8 remains BLOCKED until documented Rapido authorization exists.
