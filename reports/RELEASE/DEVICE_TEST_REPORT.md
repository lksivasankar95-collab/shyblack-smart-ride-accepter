# Device Test Report: 1.0.23+25 on moto g57 power (ZN5224DQ2V)

Date 2026-12-16 · Label **REAL DEVICE** unless stated otherwise · No taps were sent to any app; no ride acceptance.

## Pre-install safety (07:17)
- `mCallState=0` (no call). Foreground: `org.videolan.vlc` VideoPlayerActivity, landscape.
- The only visible Uber window was a 131×131 `APPLICATION_OVERLAY` (Uber's idle bubble), not an offer card.
- Installed before: 1.0.22 (24), QA certificate `9a964a13…515239`, `firstInstallTime=2026-12-13 08:56:00`.

## Installation (owner-approved: "yes, install it with adb install -r")
- `adb install -r build/app/outputs/flutter-apk/app-release.apk` at 07:18:04 → **Success** at 07:18:10.
- After: `versionName=1.0.23`, `versionCode=25`, `lastUpdateTime=2026-12-16 07:18:09`.
- `firstInstallTime=2026-12-13 08:56:00` (**unchanged**: updated in place, not reinstalled).
- Signatures were unchanged (`495debf1`).
- No uninstall and no data clear.
- Play Protect: VerifyApps verdict `VERIFICATION_ALLOW`, scan verdict 0.

## Results

| # | Test | Result | Evidence |
|---|---|---|---|
| 6 | AccessibilityService remains enabled | **PASS** | `enabled_accessibility_services` lists ShyBlack; `dumpsys accessibility` shows it under Bound services |
| — | Monitoring restored after update | **PASS** | `ShyBlackRestart restart-broadcast action=MY_PACKAGE_REPLACED status=running platforms=3`; `ShyBlackService service-created status=running restart=true`; FGS `isForeground=true foregroundId=1001` |
| — | Auto-accept safety reset after update (M6) | **PASS (as designed)** | `ShyBlackRestart auto-accept-forced-off action=MY_PACKAGE_REPLACED notified=true`. The driver must re-enable it through the confirmed Settings dialog if wanted |
| — | No crash after update | **PASS** (07:18:09 to the check) | No `AndroidRuntime` / `FATAL` lines for the package; process 19165 running |
| — | Shizuku provider registered | **PASS** | `dumpsys package`: `rikka.shizuku.ShizukuProvider` present |
| 10 | ComplianceGate remains enabled | **PASS (CODE)** | `PLATFORM_ACCEPTANCE_AUTHORIZED = true` in the built source; unchanged by this release |
| 9 | Database records intact | **NOT YET VERIFIED** | Release build: no `run-as`, `adb backup` excluded. `diskstats` is a cached snapshot (identical before/after even for app size), so it is **not** evidence. Needs the History screen |
| 1 | App launches | **PASS** | 07:21:43 `mCurrentFocus=…shyblack…/MainActivity`; screen rendered; no `AndroidRuntime`/`FATAL` since 07:19 |
| 2 | Shizuku settings page opens | **PASS** | Screenshot 07:21 (scratchpad `release_logs/shizuku_page_2.png`, kept local): "Shizuku (optional)", safety banner, status card, Background reliability |
| 3 | Shizuku status accurate | **PASS** | Card: NOT INSTALLED · Installed No · Service running No · Authorized No · Last connection "No connection event yet". Matches `pm list packages` (no Shizuku). No Allow/Turn-off buttons (only Refresh), as designed for this state |
| 4 | Android 17 handled | **PASS** | "Android 17 (API 37)", "Compatibility: No official Shizuku support for Android 17 (API 37)" |
| 5 | Background reliability diagnostics | **PASS, with 1 finding** | Battery optimization "On (may delay detection)" = `dumpsys deviceidle whitelist` has no ShyBlack entry ✔. Standby bucket "active" = `am get-standby-bucket` 10 ✔. Recent exits "other, package_updated, user_requested, other, user_requested" = `dumpsys activity exit-info` order ✔ (package_updated 07:18:09.493 is this install). **Finding F1:** the warning "Android stopped ShyBlack 2 time(s) recently (memory or system)" over-counts. One "other" is the isolated WebView sandbox process (`ISOLATED NOT NEEDED`, 07:18:09.510), and the other is an idle cached-process cleanup (`TOO MANY EMPTY PROCS`, 12-15 22:57). Neither is a monitoring kill. Fix: count only the main process and exclude those subreasons. Not fixed in this installed build |
| — | Settings carried over | **PASS** | Floating panel after the update: "SHYBLACK ● RUNNING ₹30 MIN" (screenshots 07:19 and 07:21) |
| 7 | OCR functional | PENDING | No ride app on screen since install, so no OCR has run (`win-added` ×3, `periodic-cadence phase=quiet` only) |
| 8 | Offer detection functional | PENDING | Needs a ride app in view / a genuine offer |
