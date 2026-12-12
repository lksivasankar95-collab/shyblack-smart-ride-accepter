# APK install report

Date: 2026-12-12. Evidence level: **REAL DEVICE**. Raw output is in `logs/install.txt`.

## 1. Results

| Step | Result | Evidence |
|---|---|---|
| Identify APK | **PASS** | `build/app/outputs/flutter-apk/app-debug.apk`, 206,106,752 bytes, version 1.0.14+16, Phase 1–3 code |
| SHA-256 | **PASS** | `2ecb0663659488aa3dddca25b0de744d1f1575b06fb59b95f7ca7dd463d7e48b` |
| Record installed version | **PASS** | 1.0.14 (16), release-signed, non-debuggable |
| Back up local test data | **FAIL** | `run-as: package not debuggable`. A release build's private data cannot be read over ADB. No backup exists |
| Install | **PASS** | `adb install` → `Success` at 08:36:59 phone time, onto an empty package slot (see §2) |
| Installed file = built file | **PASS** | The base.apk pulled back from the device has the same SHA-256 `2ecb0663…d463d7e48b` |
| Launch | **PASS** | `am start` gave a process (pid 29679); no `FATAL`/`AndroidRuntime` in logcat |
| Version | **PASS** | 1.0.14 (16), `pkgFlags=[ DEBUGGABLE … ]` |
| Database migration | **PASS** | The on-device DB has `user_version 6`, 42 offer columns including `decision_code`, `outcome_reason`, `verification_evidence`, `pickup_distance_km`; 0 offers (fresh) |

## 2. Unexpected uninstall (recorded as found)

At **08:36:10–08:36:12 phone time** the previously installed release build was **uninstalled through the phone's own uninstall screen**. Logcat shows:

- `com.google.android.packageinstaller/…UninstallLaunch` opened
- `ACTION_UNINSTALL_COMMIT status 0`
- `PACKAGE_FULLY_REMOVED`, `replacing=false`

ADB issued no uninstall command; the only ADB commands in that window were `run-as`, `pm path` and `dumpsys`. The old build's history and settings were deleted with it. They could not have been backed up first, because release builds block `run-as`.

**Consequences:**
- All prior on-device history is gone. Earlier evidence pulled into `evidence/` and `reports/` is unaffected.
- The new debug build could be installed without a signature conflict. A debug build cannot upgrade a release-signed one in place; that would have needed an authorized uninstall.
