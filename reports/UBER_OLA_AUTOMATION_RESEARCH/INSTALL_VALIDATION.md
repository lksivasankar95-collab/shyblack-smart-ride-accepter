# Install Validation — UC1 + NT1 release (REAL DEVICE, 2026-12-14 03:14)

Device: `ZN5224DQ2V` (moto_g57_power, `mumba_gp`), USB.
Logs: `logs/preinstall_state.txt`, `logs/install.txt`, `logs/postinstall_state.txt`.
Screens: `screens/` (local, gitignored).

## APK

| | Value |
|---|---|
| File | `build/app/outputs/flutter-apk/app-release.apk` (91,604,263 bytes, built 2026-12-14 00:04:01) |
| SHA-256 (build) | `a8a54263fedb8673224801e5201c3c38f89a3c3e2828f54295aca1756dcd0d0c` |
| SHA-256 (pulled back from the phone after install) | `a8a54263fedb8673224801e5201c3c38f89a3c3e2828f54295aca1756dcd0d0c` — **match** |
| Signer (new) | `CN=SIVA, OU=SHYBLACK…`, SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| Signer (previously installed `2079fce4…`) | same DN, same SHA-256: **match** |
| Previous APK | `2079fce4485517cbaf87e083493c9a8ade7ef1d7a5f6c009cd356f0a01f1a04c` |
| Install command | `adb install -r` → `Success` (03:14:48). No uninstall, no data clear |

## Data preservation

| Evidence | Before | After |
|---|---|---|
| `firstInstallTime` | 2026-12-13 08:56:00 | 2026-12-13 08:56:00 (unchanged) |
| `lastUpdateTime` | 2026-12-13 23:08:30 | 2026-12-14 03:14:54 |
| uid | 10507 | 10507 |
| dataDir | `/data/user/0/com.shyblack.shyblack_smart_ride_accepter` | same |
| App data size (diskstats, cached) | 630,784 B | — |
| History | — | **65 offers (7 days)** shown, including 13 Dec ₹109 (23:17) and ₹143 (23:31, "Accepted (app confirmed)") |
| Login / Firebase session | — | the app opened straight to the dashboard with no sign-in prompt (session kept) |
| Settings | min fare ₹75 (`minimumPaise=7500` in the 23:15 logs) | dashboard shows **₹75**, Rapido/Uber/Ola enabled; `restart-broadcast … platforms=3` |
| AccessibilityService | enabled and bound | **enabled and bound** (`Bound services: ShyBlack…`, ServiceRecord present) |

## Checklist

| # | Item | Result |
|---|---|---|
| 1 | Full SHA-256 | **PASS** |
| 2 | Signer matches installed app | **PASS** |
| 3 | `adb devices -l` | **PASS** (one device, `ZN5224DQ2V`) |
| 4 | Pre-install state recorded | **PASS** (versionName 1.0.14, versionCode 16) |
| 5 | `adb install -r` only | **PASS** |
| 6 | No uninstall or data clear | **PASS** |
| 7 | Installed hash | **PASS** |
| 8 | Launch / login / History / Firebase session | **PASS**. Subscription: the dashboard shows "Blocked — subscription verification required" (see note B) |
| 9 | AccessibilityService enabled and running | **PASS** |
| 10 | Auto-accept OFF after update | **PASS (native)**: `12-14 03:14:55.550 ShyBlackRestart: auto-accept-forced-off action=MY_PACKAGE_REPLACED notified=true`. The dashboard text is stale (note A) |
| 11 | New notifications | **NT1 forced-OFF notice: PASS (live)**: id 1002, channel `shyblack_status`, title "Automatic acceptance turned OFF". **UC1 Uber "ignored taps" line: NOT VERIFIABLE now**: it appears only after 3 real Uber taps are rejected on this build (count starts at 0) and an eligible Uber offer arrives. UNIT-tested only |
| 12 | Rapido settings unchanged | **PASS (visible fields)**: min fare ₹75 and platforms. Max pickup km and other prefs could not be read (release build, no `run-as`) |
| 13 | No real acceptance taps | **PASS**: no input was sent. Monitoring is stopped and auto-accept is OFF |
| 14 | No commit or push | **PASS** |

## Notes

**A — Dashboard still says "Automatic acceptance is switched ON" (existing gap, not from this change).**

- The banner reads Flutter's stored switch, while native is OFF (log above).
- `MonitoringController.build()` runs `syncNow` once at launch. Its `_reconcileAutoAccept` returns early if `settingsProvider` has not finished loading, and with monitoring stopped no periodic sync follows. So the stored value stays ON on screen.
- **Safety is unaffected**: native will not turn ON without the Settings confirm dialog (M6 arm window). Only the text is wrong.
- Suggested fix: re-run the reconcile when settings finish loading. Not done in this task.

**B — Subscription shows "verification required".** At 23:31:30 native auto-accept dispatched (gate allowed), so the entitlement was valid then. Whether it is valid now could not be read without `run-as`. To be re-checked in the app (Subscription screen).

**C — REAL DEVICE confirmed acceptance on the previous build.** Rapido ₹143:
- `23:31:30.042 accept-single-flight-granted`, `detect decision=true mode=auto`
- `23:31:34.181 accept-verify outcome=CONFIRMED source=a11y`

The History card says "Accepted (app confirmed)". It happened after the owner re-enabled auto-accept on APK `2079fce4…`. It is not evidence for this install.

**D — Background logcat capture.** It was stopped at 23:49 by Claude Code's low-memory guard (402 lines kept). It was not restarted.

## Phone state left

- APK `a8a54263…` installed.
- Monitoring **stopped**, auto-accept **OFF** (native).
- AccessibilityService bound.
- The forced-OFF notice is in the shade.
