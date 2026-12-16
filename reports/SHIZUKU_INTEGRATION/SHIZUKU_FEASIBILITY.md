# Phase 2: Shizuku Technical Feasibility

Date: 2026-12-16. Labels: **DOCS** means official documentation or AOSP source. **COMMUNITY** means forums, forks and third-party sites, which are lower confidence. **NOT VERIFIED** means not checked on the test phone (no device was connected).

## 1. What Shizuku is (DOCS)
Shizuku is a user-installed app. It starts a server process (`app_process`) with **shell identity (uid 2000)** when started over ADB or wireless debugging, or with **root identity (uid 0)** on rooted phones.

Client apps add `dev.rikka.shizuku:api` and `:provider`, then request permission through `Shizuku.requestPermission()`. They then do one of two things:
- **`ShizukuBinderWrapper`:** forwards Binder calls to a system service (IPackageManager, IActivityManager, IAppOpsService and others) so that they run as shell.
- **`Shizuku.bindUserService(UserServiceArgs, ServiceConnection)`:** runs the app's own Java/JNI code in a separate process as shell (API ≥ 10).

The app gains **only what the shell user already has**. Shizuku is a convenience layer over ADB, not a privilege escalation beyond ADB.

## 2. Service lifecycle (DOCS)
- **Wireless debugging start:** Android 11+. In the official setup guide's words: *"Due to system limitations, the startup steps need to be performed again after each reboot."* The same applies to starting it from a computer.
- **Root start:** this is the only way it starts on boot.
- **Shizuku v13.6.0** (latest official release, 25 May; the year is not shown on the releases page) adds *"auto start without root on Android13+ when connected to a trusted WiFi"*. Without that trusted Wi-Fi, the driver must start it manually after every reboot.
- When the server dies (reboot, wireless debugging switched off, or OEM kill), every Binder the client holds dies. The client must handle `OnBinderDeadListener` and fall back.

## 3. Wireless ADB start and authorization (DOCS)
1. The driver turns on Developer options and Wireless debugging (which needs Wi-Fi).
2. The driver pairs Shizuku with a pairing code once.
3. Shizuku starts its server.
4. ShyBlack calls `requestPermission`, and the driver approves.
5. The authorization persists per app until revoked. The **server** does not persist across reboots.

**Field reality for ShyBlack:** drivers spend the shift on mobile data. Wireless debugging requires a Wi-Fi network, so a mid-shift reboot leaves Shizuku dead until the driver reaches Wi-Fi.

## 4. Binder-based privileged operations (DOCS: AOSP `packages/Shell/AndroidManifest.xml`, main)
The shell package declares, among others: `INJECT_EVENTS`, `WRITE_SECURE_SETTINGS`, `READ_FRAME_BUFFER`, `DUMP`, `PACKAGE_USAGE_STATS`, `CHANGE_DEVICE_IDLE_TEMP_WHITELIST`, `MANAGE_ACTIVITY_TASKS`, `REAL_GET_TASKS`, `INTERACT_ACROSS_USERS`, `READ_LOGS`, `FORCE_STOP_PACKAGES`, `GRANT_RUNTIME_PERMISSIONS`, `MANAGE_APP_OPS_MODES`.

The shell package does **not** declare `CAPTURE_SECURE_VIDEO_OUTPUT`, so FLAG_SECURE layers stay black in shell captures.

## 5. Android permission limits
Shell is not system. Shizuku cannot obtain signature|privileged permissions that shell lacks. Those include:
- reading another app's private data or memory;
- capturing secure surfaces;
- changing SELinux;
- holding a `BIND_ACCESSIBILITY_SERVICE`-equivalent identity;
- being "an accessibility tool".

ANDROID_PERMISSION_MATRIX.md has the full matrix.

## 6. Android 17 compatibility (DOCS and COMMUNITY): **not officially supported**
- The official RikkaApps releases page lists v13.6.0 as Latest, with notes reaching only "Support Android16 QPR1". **There is no mention of Android 17 or API 37.**
- COMMUNITY: an XDA thread titled *"The official Shizuku app by RikkaApps is currently broken on Android 17"*. The fetch returned 403, so only the title and search snippet were read.
- COMMUNITY: a third-party guide says Shizuku "starts but cannot detect or manage other apps" on Android 17 Pixels.
- COMMUNITY: unofficial forks claim Android 17 fixes: thedjchi 13.7.0, lmh-codes 13.7.x, and RazGame 13.6.0 r1369. lmh-codes' own README says the build "has not yet completed full real-device verification on Android 17".
- **Consequence:** on the moto g57 power (Android 17, API 37), ShyBlack would depend on an **unofficial, sideloaded, shell-privileged fork**. That is a supply-chain risk this project should not take on.

## 7. Compatibility with the Motorola moto g57 power: **NOT VERIFIED**
- No device was connected this session. Shizuku is not known to be installed on it, and per instructions nothing was installed.
- Earlier REAL DEVICE facts about the phone: Android 17 / API 37; `uiautomator dump` suppresses ShyBlack's accessibility service for about 4 s (memory note, `known-issues.md` N3); and Advanced Protection was effectively off on 2026-12-11.
- Motorola-specific Shizuku behaviour (OEM process kills, wireless-debugging timeouts) is unknown.

## 8. Battery and background
- **Server process:** the Shizuku server is a long-lived process with its own memory cost (small). Wireless debugging must stay on, which keeps `adbd` listening on Wi-Fi.
- **Polling cost:** any feature that polls shell commands (`dumpsys`, `screencap`) costs more than ShyBlack's event-driven accessibility path. For example, `uiautomator dump` is a full UiAutomation connection, and on this phone it suppresses ShyBlack.
- **Doze exemption:** Shizuku could exempt ShyBlack from Doze (`cmd deviceidle whitelist +pkg`). That is the same result as the battery-optimization exemption the app already requests through the standard intent.

## 9. Security and privacy implications
Granting Shizuku to ShyBlack gives an app that already reads every ride app's screen these extra powers:
- inject input into any app, including UPI and banking apps;
- capture any non-secure screen;
- read system logs (other apps' log lines may include personal data);
- grant itself runtime permissions;
- force-stop apps;
- change app-ops and secure settings.

ShyBlack's `SecureAppPolicy` cannot restrain shell-level calls once a code path exists. SECURITY_AND_COMPLIANCE.md has the details.

## 10. Is there a legitimate advantage over the existing AccessibilityService?
**No material one.** RIDE_AUTOMATION_ANALYSIS.md compares capability by capability. In summary:

| Need | AccessibilityService today | Shizuku adds |
|---|---|---|
| Offer events, low latency | Push events, measured 68 ms | Nothing; Shizuku has no push UI events |
| Screen text | Node tree | `uiautomator dump`: slower, and it breaks ShyBlack's own service on this phone |
| Screenshots for OCR | `takeScreenshot`, about 333 ms minimum interval (ShyBlack self-limits to 1.5 s) | Shell capture. Not faster where it matters (ML Kit takes 220–1080 ms); FLAG_SECURE still black |
| Tap Accept | ACTION_CLICK or gesture, accepted by Rapido, ignored by Uber and Ola | **Only shell injection, which is forbidden** (a protection bypass) |
| Survive reboot | System re-binds the accessibility service | Dies on reboot; Wi-Fi needed to restart |

## Classification of operations

| Category | Examples |
|---|---|
| **Supported by Shizuku (shell)** | `dumpsys`; `cmd appops`; `cmd deviceidle whitelist`; `pm grant` of development/runtime permissions; `settings put secure`; `am force-stop`; `screencap` (non-secure); `input tap/swipe` (INJECT_EVENTS); `logcat` (READ_LOGS); usage stats |
| **Needs root** | Start-on-boot without trusted Wi-Fi (official build); reading `/data/data/<other app>`; ptrace or memory of other apps; changing SELinux |
| **Needs system privileges (platform signature or priv-app)** | `CAPTURE_SECURE_VIDEO_OUTPUT`; `BIND_*` system roles; being the default input-method or accessibility tool by signature; MediaProjection without a consent dialog |
| **Needs official platform authorization** | Accepting Uber, Ola or Rapido rides through a sanctioned API or integration (none exists for these driver apps; see `reports/UBER_THREE_APPROACH_INVESTIGATION/APPROACH_1_OFFICIAL_API.md`) |
| **Shizuku cannot do** | Bypass FLAG_SECURE; read data marked `accessibilityDataSensitive` through accessibility; get earlier offer events than accessibility; keep itself alive across reboots without root or trusted Wi-Fi; make an app treat accessibility input as a finger without injecting non-accessibility events |

## Sources
- Shizuku setup guide: https://shizuku.rikka.app/guide/setup/
- Shizuku releases (v13.6.0): https://github.com/RikkaApps/Shizuku/releases
- Shizuku API README: https://github.com/RikkaApps/Shizuku-API
- AOSP Shell manifest: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/packages/Shell/AndroidManifest.xml
- XDA, official Shizuku broken on Android 17 (title only, 403): https://xdaforums.com/t/the-official-shizuku-app-by-rikkaapps-is-currently-broken-on-android-17.4802680/
- Fork notes: https://github.com/lmh-codes/shizuku, https://github.com/RazGame/Shizuku/releases/tag/v13.6.0.r1369-razgame-rikka-beta
- Third-party compatibility guide (COMMUNITY): https://shizukudownload.com/compatibility/
- Android 17 Advanced Protection and accessibility: https://www.androidauthority.com/android-17-beta-2-advanced-protection-mode-accessibility-apps-3648860, https://heise.de/-11210703, https://www.malwarebytes.com/blog/mobile/2026/03/google-cracks-down-on-android-apps-abusing-accessibility
