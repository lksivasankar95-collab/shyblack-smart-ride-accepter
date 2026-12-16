# Phase 3: Ride Automation Feasibility with Shizuku

Labels:
- **REAL DEVICE (earlier):** taken from committed reports and logs; not re-measured.
- **CODE:** the ShyBlack source.
- **DOCS:** official documentation.
- **ANALYSIS:** reasoning, not measured.

No real ride acceptance was attempted. No device was connected this session.

## 1. Ride-offer detection latency
- **Today:** accessibility events are pushed by the system with `notificationTimeout=0`. The first offer was detected in 68 ms (REAL DEVICE, Rapido, release, 2026-12-11).
- **Shizuku:** has no push channel for UI changes. Its options are polling (`uiautomator dump` takes hundreds of ms to seconds and suppresses ShyBlack's service on this phone) or `screencap` plus OCR (≥ 220 ms recognition).
- **Verdict:** no improvement. Polling is slower than push.

## 2. Background detection reliability
Today's stack (CODE):
- The system binds the accessibility service and rebinds it after reboot.
- A `specialUse` foreground service runs with a heartbeat and a self-heal every 30 s.
- A boot/update receiver restores monitoring.
- The battery-optimization exemption is requested.

Shizuku would add a dependency that:
- (a) dies on every reboot (official docs);
- (b) needs Wi-Fi to restart, with auto-start only on a trusted Wi-Fi in v13.6;
- (c) is not officially supported on Android 17.

Its one relevant lever, the Doze whitelist, equals the existing exemption.

**Verdict:** negative. It adds a failure mode.

## 3. OCR performance
OCR cost is ML Kit recognition (220–1080 ms, mean ≈ 430 ms, REAL DEVICE), not capture. ShyBlack self-limits OCR to once per 1.5 s, which is well above the roughly 333 ms `takeScreenshot` floor, so the platform throttle is not the limit. Shell capture cannot see FLAG_SECURE windows either.

**Verdict:** no measurable improvement expected (ANALYSIS). Not benchmarked.

## 4. App lifecycle monitoring
Accessibility `TYPE_WINDOWS_CHANGED` plus `ScreenContextTracker` already give the foreground ride app. If process-level data is ever needed, `UsageStatsManager` (user grant) and `ActivityManager.getHistoricalProcessExitReasons` (own app, API 30+) are standard.

**Verdict:** unnecessary.

## 5. Notification handling
Ride offers on these platforms arrive as overlay or activity UI, which accessibility already sees. Reading other apps' notifications has a standard, consented API (`NotificationListenerService`); a shell `dumpsys notification` would be a less transparent duplicate.

**Verdict:** unnecessary. If notification-based detection is ever wanted, use NotificationListenerService, not Shizuku.

## 6. Permission diagnostics
This is the only area with a small, legitimate gain. A debug-only, read-only `dumpsys accessibility` / `deviceidle` / `appops` view inside the app would help field support. However:
- the developer already gets the same data over USB ADB;
- the driver-facing checks (`permissionMap`) use standard APIs;
- the cost is the whole Shizuku setup.

**Verdict:** a nice-to-have. It does not justify the dependency.

## 7. UI automation reliability: actual accept-button behaviour

| Platform | Accept control (REAL DEVICE, earlier) | Accessibility result | Would Shizuku help legitimately? |
|---|---|---|---|
| **Rapido** | Node exposed; ACTION_CLICK; confirmation through in-order phrases | **Works.** First confirmed automatic acceptance 22:21:54; verify CONFIRMED 22:56:24 (N18) | No; already works |
| **Uber** | No accessibility node; the card is one `UberComposeView` in an `APPLICATION_OVERLAY` window; text only through OCR | Gesture delivered to Uber's window (`input_interaction`, 2–8 ms) and **ignored**: 17/17, then 9 more, 0 confirmed; a finger tap works (`reports/UBER_INPUT_INVESTIGATION/FINAL_VERDICT.md`, `UberInteractionCapabilityPolicy.kt`) | **Only by injecting non-accessibility touch events (`INJECT_EVENTS`).** That is exactly the bypass this task, CLAUDE.md and earlier reports forbid. Refused |
| **Ola** | "ACCEPT IN n" node, `enabled=false` for about 5–6 s; often withdrawn about 2.6 s in | Once enabled, all five accessibility methods were delivered and **ignored** (2026-12-15) | Same: only through injection, refused. Withdrawn cards cannot be accepted by any method |

**Mechanism** (from earlier research, medium–high confidence, unconfirmed): accessibility-injected events carry an accessibility marker. Uber's and Ola's views reject input from non-`isAccessibilityTool` services, through Android 16+ `accessibilityDataSensitive` or their own checks. Shell-injected events lack that marker. That is precisely why third-party projects such as "Rider" (`reports/UBER_OLA_AUTOMATION_RESEARCH/EXTERNAL_PROJECT_AUDIT.md`) use Shizuku. **It works by disguising automation as a human touch.**

## Conclusion
In every area, Shizuku either matches what ShyBlack already does with standard APIs or makes it worse (latency, reboot durability, Android 17 support). The **only** capability where it would change outcomes is accept-tap injection for Uber and Ola, and that is a prohibited bypass.

**No legitimate, measurable automation improvement was identified.**
