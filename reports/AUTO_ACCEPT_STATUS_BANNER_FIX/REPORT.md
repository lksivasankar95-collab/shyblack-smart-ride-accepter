# SB1 — Stale auto-accept banner after update: fix and validation (2026-12-14)

**Verdict: FIXED. Verified UNIT and REAL DEVICE.**
No safety gate, signing check or data-preservation check failed.

## Problem

REAL DEVICE, 03:15, after installing `a8a54263…`:

- Native forced auto-accept OFF (`auto-accept-forced-off action=MY_PACKAGE_REPLACED`).
- The dashboard still said "Automatic acceptance is switched ON".

## Root cause

1. **The banner showed only Flutter's stored switch.** `DashboardPage` displayed it whenever `settings.automaticAcceptanceEnabled == true`, the stored driver choice in SQLite. It never consulted native `productionAutoAcceptEnabled`, which is the value that actually runs. That value was already mirrored into `MonitoringState.nativeAutoAcceptEnabled`.
2. **The repair could run too early, and only once.**
   - The stored value is corrected by `MonitoringController._reconcileAutoAccept` inside `syncNow`.
   - At launch `syncNow` runs once, from `build()`. If settings have not finished loading, the reconcile returns early (`current == null`).
   - The settings listener then pushes settings to native, but never reads native back.
   - With monitoring stopped there is no 1 s timer, so nothing synced again and the stale ON stayed on screen.

**Safety was never affected.** Native refuses OFF→ON without the Settings arm (M6), so only the text was wrong.

## Fix

Sources of truth are unchanged: the stored switch is the driver's choice, and the native flag is what executes. No new state store was added.

| File | Change |
|---|---|
| `lib/features/subscription/auto_accept_state.dart` | New pure `autoAcceptDisplay(storedOn, nativeSynced, nativeOn)`, fail closed: loading or stored OFF → **off**; stored ON with no native read yet → **checking**; native OFF → **off**; ON only when both say ON. Adds `autoAcceptCheckingMessage` |
| `lib/features/dashboard/dashboard_page.dart` | Banner uses the display rule. "Checking…" while native is unknown. Without platform authorization the existing "execution BLOCKED" banner is kept |
| `lib/features/monitoring/monitoring_controller.dart` | After each settings push, `syncNow()`. That covers settings finishing loading (the reconcile now runs and mirrors a native forced-OFF) and the Settings confirm flow. A sync requested during a running sync re-runs once afterwards (`_resyncRequested`) instead of being dropped. No polling added |
| `lib/features/dashboard/home_shell.dart` | `syncNow()` on app resume |
| `test/auto_accept_status_banner_test.dart` (new) | 8 tests |

**Not changed:**

- ComplianceGate
- entitlement and subscription checks
- platform authorization
- the fare and distance filters
- duplicate protection
- tap execution
- the Settings confirm dialog
- all Kotlin code

The fix can only turn the stored switch OFF (the existing reconcile). It never turns it ON.

## Tests (UNIT)

`test/auto_accept_status_banner_test.dart` drives the real `MonitoringController` and `SettingsController` (SQLite via ffi in memory, delayed settings loading). The fake native side follows M6: ON only after an arm.

| Test | Result |
|---|---|
| Display rule: loading or stored OFF never ON | PASS |
| Display rule: stored ON needs a native read; native must agree | PASS |
| Persisted OFF + delayed settings load → never ON | PASS |
| Persisted ON + native ON → ON only after the native read | PASS |
| Native forced OFF + late settings load (the device race) → OFF, stored switch mirrored OFF, native never re-enabled | PASS |
| Settings confirmation succeeds → ON, with monitoring stopped | PASS |
| Settings confirmation cancelled → unchanged | PASS |
| Monitoring stopped → accurate, no snapshot reads over 2.5 s | PASS |

**Regression proof.** With the controller change removed, 3 tests fail: forced-OFF race, confirm, and monitoring stopped. With it restored, all 8 pass.

| Suite | Result |
|---|---|
| `flutter analyze` | No issues found |
| `flutter test` | **354 passed**, 0 failed (was 346, plus 8 new) |
| Kotlin `:app:testDebugUnitTest --rerun` | **514 passed**, 0 failed, 0 skipped (fresh run, 22:00:58–22:01:04Z) |

## Build and install

| | Value |
|---|---|
| APK | `build/app/outputs/flutter-apk/app-release.apk`, 91,604,263 B, 2026-12-14 03:34:33 |
| SHA-256 (build) | `c07af92e94830e5dd3dd3cd46d6ac26599b6b7711c41d20829ff4107c74907c0` |
| SHA-256 (pulled from the phone after install) | `c07af92e94830e5dd3dd3cd46d6ac26599b6b7711c41d20829ff4107c74907c0` — **match** |
| Signer (new) | `CN=SIVA, OU=SHYBLACK, O=SHYBLACK, L=CHENNAI…`, SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| Signer (installed `a8a54263…`) | same SHA-256 — **match** |
| Entitlement public key | embedded (`classes.dex`) |
| Install | `adb install -r` → **Success**, 03:35:21. No uninstall or data clear |
| Firebase fingerprints | unchanged (same certificate) |

## Data preservation (REAL DEVICE)

| Evidence | Before (03:34) | After (03:35) |
|---|---|---|
| `firstInstallTime` | 2026-12-13 08:56:00 | 2026-12-13 08:56:00 |
| `lastUpdateTime` | 2026-12-14 03:14:54 | 2026-12-14 03:35:26 |
| uid | 10507 | 10507 |
| dataDir | `/data/user/0/com.shyblack.shyblack_smart_ride_accepter` | same |
| Login session | — | dashboard opened with no sign-in prompt |
| History / stats | 65 offers (7 days) at 03:16 | dashboard "Today" stats kept (2 detected / 2 eligible / 1 tap sent, from before the install) |
| Settings | — | Rapido/Uber/Ola enabled; minimum fare ₹30 (changed by the owner between 03:15 and 03:35, not by this work) |
| AccessibilityService | enabled, bound | **enabled, bound** |
| Monitoring | running (started by the owner) | **restored**: `restart-broadcast status=running`, `service-created status=running restart=true` |

The 65-offer History list was not reopened after this install: the phone was in use, and that needs a tap. The DB, uid, dataDir and first-install time are unchanged, and the dashboard's own SQLite-backed stats are present.

## Real-device result

- `03:35:27.141 ShyBlackRestart: auto-accept-forced-off action=MY_PACKAGE_REPLACED notified=true`. Auto-accept had been switched ON by the owner before this install, which is exactly the stale-banner scenario.
- `screens/02_launch_6s.png` (6.5 s after launch): **no "switched ON" banner**. The dashboard shows auto-accept as OFF. At 1.5 s the app was still on its splash screen.
- **No automatic tap since the install**: the only ShyBlack log line after 03:35 is the forced-OFF event. No `accept-dispatch`.
- **Subscription screen: not opened.** It needs taps on the phone while the owner was using it. Its status is not reported. Last observed, 03:15: "Blocked — subscription verification required".

Not done: nothing was committed or pushed, and no real platform tap was sent.

Logs: `logs/preinstall_state.txt`, `logs/install.txt`, `logs/postinstall_state.txt`. Screens: `screens/` (gitignored).
