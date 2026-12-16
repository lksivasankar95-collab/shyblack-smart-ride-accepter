# Android Compatibility

## Android 17 (API 37), moto g57 power: **NOT VERIFIED. Graceful unavailable state implemented**

| Evidence | Finding | Label |
|---|---|---|
| Official Shizuku releases page | Latest v13.6.0 says "Support Android16 QPR1". Android 17 / API 37 is not mentioned | DOCS |
| Official API (Maven) | 13.1.5, 2023-09-21. Client library only; compatibility depends on the server app | DOCS |
| XDA thread title | "The official Shizuku app by RikkaApps is currently broken on Android 17" (page returned 403; title only) | COMMUNITY |
| Community forks (thedjchi, lmh-codes, RazGame) | Claim Android 17 fixes; not official; not used | COMMUNITY |
| Test phone | Not connected this session. Shizuku installation status unknown | NOT VERIFIED |

**Implementation:** `ShizukuStatusPolicy.MAX_UPSTREAM_SUPPORTED_SDK = 36`. On API 37 and above:
- The state is `COMPATIBILITY_UNVERIFIED`, shown as "Not supported yet".
- `pingBinder`, `isPreV11` and `getVersion` are still read, so the card can say whether Shizuku is installed and running.
- `checkSelfPermission`, `requestPermission`, `getUid` and the remote diagnostics are **not called** (`mayQueryPermission` returns false). This is unit-tested.
- The "Allow" and "Turn off" buttons are hidden (widget-tested).
- The standard-API "Background reliability" section works on every version, with or without Shizuku.

**On the owner's phone (Android 17) the Shizuku-specific features will therefore be inactive by design.** To enable them:
1. An official Shizuku release documents Android 17.
2. Raise the constant.
3. Rerun the device matrix in TEST_RESULTS.md.

## Other versions
| Android | API | Behaviour |
|---|---|---|
| 9 to 16 QPR1 | 28 to 36 | Full flow (upstream-documented; not verified on a device by ShyBlack) |
| 9 / 10 | 28 / 29 | Shizuku can only be started from a PC or root (no wireless debugging); handled as NOT_RUNNING until it is started |
| 11+ | 30+ | `getHistoricalProcessExitReasons` available; below 30 the exit list is empty |

## Behaviour that cannot be fixed by ShyBlack
- The Shizuku server stops at every reboot unless the device is rooted or (v13.6, Android 13+) on a trusted Wi-Fi network. ShyBlack shows `NOT_RUNNING`, and nothing else changes.
- Advanced Protection (Android 17) revokes ShyBlack's accessibility access. Shizuku cannot restore it, and this implementation does not try.
