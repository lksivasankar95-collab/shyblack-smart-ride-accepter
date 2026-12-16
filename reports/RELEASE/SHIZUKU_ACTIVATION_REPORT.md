# Shizuku Activation Report

Date 2026-12-16 · Device ZN5224DQ2V · Label **REAL DEVICE** (read-only `adb shell` queries; no install, no taps).

## Verdict: **NOT SUPPORTED. Shizuku stays inactive**

| Check | Result | Source |
|---|---|---|
| Device | motorola moto g57 power, Android **17**, API **37**, build `motorola/mumba_gp/mumba:17/A171WAAH.31-9-17/933d2-e0dc5d:user/release-keys` | `getprop` (REAL DEVICE) |
| Shizuku installed | **No.** `pm list packages` has no `moe.shizuku.*` / `rikka` package | REAL DEVICE |
| Shizuku service | Not running (no manager, no Sui) | REAL DEVICE |
| Developer options / wireless debugging | `development_settings_enabled=1`, `adb_wifi_enabled=1` (already on; not changed) | REAL DEVICE |
| Official compatibility | Latest official Shizuku is v13.6.0 ("Support Android16 QPR1"); no official release documents Android 17 / API 37 | DOCS (https://github.com/RikkaApps/Shizuku/releases, read 2026-12-16) |
| `MAX_UPSTREAM_SUPPORTED_SDK` | Kept at **36** | CODE |

## Actions taken
- None on the device. No Shizuku app (official or fork) was installed, wireless debugging was not touched, and no authorization was attempted.
- The authorization walkthrough was **not** given, because official support is missing (Phase 5 rule).

## Expected app behaviour on this phone (once 1.0.23 is installed)
The policy (UNIT-tested) resolves to `NOT_INSTALLED` ("Not installed"), because "not installed" is checked before the Android-version gate. The compatibility row reads "No official Shizuku support for Android 17 (API 37)".
- If an official Shizuku manager is later installed and started, the state becomes `COMPATIBILITY_UNVERIFIED` ("Not supported yet"). No permission request is possible, and no remote calls are made.
- The standard-API "Background reliability" section works regardless.

**This will be confirmed on screen during device testing, after you approve installation.**

## How to enable later
1. Wait for an official Shizuku release that documents Android 17.
2. Install it from the official source.
3. Raise `MAX_UPSTREAM_SUPPORTED_SDK` to 37 in a new build.
4. Run `reports/SHIZUKU_INTEGRATION/TEST_PLAN.md` §B.
