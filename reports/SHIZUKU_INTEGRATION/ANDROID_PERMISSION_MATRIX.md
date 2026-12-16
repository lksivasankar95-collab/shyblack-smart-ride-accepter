# Android Permission Matrix: ShyBlack today versus Shizuku (shell) versus beyond

Labels:
- **CODE:** the ShyBlack manifest and source.
- **DOCS:** the AOSP Shell manifest, the Shizuku docs, or the Android reference.
- **NV:** not verified on the moto g57 power.

"Allowed for ShyBlack?" applies the project rules (CLAUDE.md rules 6–7, the Phase 5 restrictions in this task, and the earlier refusals in `reports/UBER_OLA_AUTOMATION_RESEARCH/`).

| Capability | How ShyBlack gets it today (CODE) | Via Shizuku shell (DOCS) | Needs root / system | Allowed for ShyBlack? | Real value to ShyBlack |
|---|---|---|---|---|---|
| Read on-screen text of ride apps | AccessibilityService node tree | `uiautomator dump` (UiAutomation) | — | Already have it | None. Slower, and on this phone it suppresses ShyBlack's own accessibility service for about 4 s (REAL DEVICE, earlier) |
| Event-driven UI change notification | Accessibility events, `notificationTimeout=0` | No equivalent push channel | — | Already have it | None |
| Screenshot (non-secure) | `takeScreenshot` (API 30+) | `READ_FRAME_BUFFER` / `screencap` | — | Yes, but unnecessary | Marginal. Not the bottleneck (OCR takes 220–1080 ms) |
| Screenshot of FLAG_SECURE windows | Black | Black (shell lacks `CAPTURE_SECURE_VIDEO_OUTPUT`) | System signature | **No** | Impossible, and a bypass |
| Tap through accessibility (node click or gesture) | `ACTION_CLICK`, `dispatchGesture` | — | — | Yes, under the existing gates | Works on Rapido; Uber and Ola ignore it |
| Inject raw touch events (`input tap`, `InputManager.injectInputEvent`) | Not used | `INJECT_EVENTS` | — | **NO: forbidden** (fake human interaction, protection bypass) | Would be the only "gain" for Uber and Ola, and it is refused |
| Exempt from Doze / battery optimization | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent (user consents) | `cmd deviceidle whitelist +pkg` | — | Yes, but already covered | None. Same end state |
| Background-run app-op | Default allow | `cmd appops set … RUN_ANY_IN_BACKGROUND allow` | — | Yes | Low. A foreground service is already exempt |
| Standby bucket | Can read its own bucket (`UsageStatsManager.getAppStandbyBucket`) | `am set-standby-bucket` | — | Yes | Low |
| Foreground app / task info | Accessibility windows plus `ScreenContextTracker` | `REAL_GET_TASKS`, `dumpsys activity` | — | Yes | None (accessibility already knows the foreground window) |
| Usage stats | Not used | `PACKAGE_USAGE_STATS` (also user-grantable in Settings without Shizuku) | — | Yes | Low. Standard API without Shizuku |
| Notifications of ride apps | Not used | `dumpsys notification` | — | Possible | Low. `NotificationListenerService` is the standard, user-consented API, if wanted |
| Re-enable ShyBlack's accessibility service | Driver toggles it in Settings | `WRITE_SECURE_SETTINGS`, `settings put secure enabled_accessibility_services` | — | **Caution:** re-enabling a service the user or OS turned off overrides consent | Also obtainable once through `adb shell pm grant … WRITE_SECURE_SETTINGS` (persists, and needs no Shizuku running) |
| Diagnostics (`dumpsys accessibility`, `deviceidle`, `appops`) | Done over USB ADB by the developer | `DUMP` | — | Yes, debug only | Small. Already available to the developer over ADB |
| Read system logs | Not used | `READ_LOGS` | — | **Not recommended** (other apps' personal data) | None |
| Force-stop or restart ride apps | Not used | `FORCE_STOP_PACKAGES` | — | **No** (interferes with third-party apps) | None |
| Grant itself runtime permissions | User prompts | `GRANT_RUNTIME_PERMISSIONS` / `pm grant` | — | Only with explicit user consent | Low |
| Read other apps' private data, tokens or memory | — | No | Root | **NO: forbidden** | — |
| Mark ShyBlack as an accessibility tool / survive Advanced Protection | — | No | Google verification plus a genuine assistive purpose | **NO** (false `isAccessibilityTool` is a bypass) | — |
| Start on boot without user action | BOOT_COMPLETED receiver (app) plus system rebind (accessibility) | Shizuku server: no (official), except v13.6 "trusted Wi-Fi" auto-start on Android 13+ | Root | — | Shizuku is *less* durable than the existing stack |
| Accept rides through an authorized API | — | No | Platform partnership | Only with written authorization | None exists |

## Notes
1. Every "Via Shizuku" capability other than input injection either has a standard, user-consented Android API ShyBlack already uses, or adds nothing to ride-offer handling.
2. The ADB-only capabilities ShyBlack might want, such as `WRITE_SECURE_SETTINGS`, can be granted **once** with `adb shell pm grant`. That grant persists across reboots without a running Shizuku server. Shizuku is not needed even there.
3. NV: the actual shell permission set on the g57's Android 17 build, and Motorola OEM changes to it.
