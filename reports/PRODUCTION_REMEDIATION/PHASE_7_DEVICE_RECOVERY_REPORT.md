# Phase 7: Device Recovery, Signing Audit and Safe APK Upgrade

Date: 2026-12-10 · Evidence: `evidence/phase7/`

**Verdict: PARTIAL.**
- Signing was audited and is compatible.
- A signed release APK was built and verified.
- The in-place upgrade and all device validation are **BLOCKED** by an unstable USB ADB connection.
- Nothing was installed, uninstalled or cleared on the phone.

## 1. Device connection (REAL DEVICE observations)

| Time (IST) | Observation | Evidence |
|---|---|---|
| 21:31:26 | `ZN5224DQ2V device … transport_id:102`. A transport id this high means about 100 reconnects since the server started. | `adb_initial.txt` |
| 21:31 | 1 listing, then `error: closed`, then `device not found` ×4 | `adb_diag.txt` |
| 21:31:52 | ADB server restarted (`kill-server` then `start-server`, both platform-tools 37.0.0 and 37.0.1 tried). The device list was empty, and 10/10 probes returned "not found". | `adb_recovery.txt` |
| 21:32 | Windows PnP shows only `MTP USB Device` (`VID_22B8&PID_2E76&MI_00`) and **no ADB interface** | (command output in this session) |
| 21:34:04 | mDNS: `adb-unidentified _adb._tcp 192.168.1.14:5555`. **Not connected**: nothing identifies the device as this phone. | `adb_after_recovery.txt` |
| 21:44:48 | USB reappears (`transport_id:15`). The first `shell echo` returns `ok1`, then 7/7 "not found". | `adb_after_recovery.txt`, this report |

**Diagnosis:** the USB link is physically unstable (cable, port or connector), or the phone keeps renegotiating USB mode. This can't be fixed from the PC.

There is only one ADB server process. The two platform-tools installs (WinGet 37.0.1 and SDK 37.0.0) were not running at the same time.

## 2. Existing app inspection (Step 2)

**NOT VERIFIED in Phase 7.** The device never held a connection long enough for `dumpsys package`.

The last successful inspection is the baseline at 20:44 IST (`evidence/baseline/device.txt`):
- `com.shyblack.shyblack_smart_ride_accepter`, versionName 1.0.0, versionCode 2.
- Installed `base.apk` SHA-256 `2b950efa…9c24`.
- Accessibility service **disabled**; no ShyBlack foreground service running.

## 3. Signing audit (Step 3)

- **Build configuration.** `android/app/build.gradle.kts` reads `SHYBLACK_KEYSTORE_PATH`, `SHYBLACK_KEY_ALIAS`, `SHYBLACK_KEYSTORE_PASSWORD` and `SHYBLACK_KEY_PASSWORD` from the environment. `packageRelease` and `bundleRelease` fail if any is missing. There is no `android/key.properties`.
- **Keystore.** `evidence/usb_e2e_20261204_200917/shyblack_e2e_release.jks` (alias `shyblack-e2e`) has a companion `signing-credentials.txt` holding the four variables.
  - The values were loaded into the build process environment only, never printed, and never written to any file. `grep -ci password build_release.txt` returns 0.
- **Certificate comparison:**

| Source | Subject | Certificate SHA-256 |
|---|---|---|
| Keystore `shyblack-e2e` (`keystore_certificate.txt`) | CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN | `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` |
| Installed app (base.apk hash = local baseline APK, `baseline_apk_certificate.txt`) | same | `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` |
| New Phase 7 APK (`release_apk_info.txt`) | same | `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6` |

**Result:** all three match, so an in-place `adb install -r` is signature-compatible. Android would keep the app data.

### Security finding (action recommended; not changed)

- The keystore and its plain-text passwords sit inside the project tree, under `evidence/`.
- Neither file is in `origin/main`. However, `signing-credentials.txt` is contained in local commit `d0f5d8b`, which is reachable only from `refs/agents/97de404d…/checkpoints/*`.
- **Recommendations:**
  - Move both files to a secured location outside the repository.
  - Delete those checkpoint refs locally, or purge the file from them.
  - Never push them.
  - Note: this key is a QA ("E2E") key, not a Play upload key.
- Nothing was moved or deleted, per the "never delete evidence" and "never overwrite keys" rules.

## 4. Build (Step 4)

| Step | Result | Evidence |
|---|---|---|
| `flutter analyze` | No issues, exit 0 | `flutter_analyze.txt` |
| `flutter test` | **134 passed**, 0 failed | `flutter_test.txt` |
| `gradlew :app:testDebugUnitTest --rerun-tasks` | **236 passed**, 0 failed, 0 skipped | `gradle_test.txt`, `kotlin-test-results/` |
| `flutter build apk --release` (signed) | Success; `assembleRelease` 343.8 s | `build_release.txt` |
| `apksigner verify` | **Verifies** (v2 scheme); signer CN=ShyBlack E2E, cert `cbec7421…63a6` | `release_apk_info.txt` |
| Package / version | `com.shyblack.shyblack_smart_ride_accepter`, **versionName 1.0.1, versionCode 3** (installed: 1.0.0 / 2), compileSdk 36 | `release_apk_info.txt` |
| APK | `build/app/outputs/flutter-apk/app-release.apk`, **86,517,085 bytes**, SHA-256 `d8ca591f2887d06048c0c42b9d7fd1ebdf1a535a4a8464cdfe4a2e979117527f`, built 21:44:26 | `release_apk_info.txt` |
| Safety: accessibility capabilities in the built APK | `canRetrieveWindowContent=true`, `canTakeScreenshot=true`, **no `canPerformGestures`** | `release_capabilities.txt` |

**Change made in this phase:** `pubspec.yaml` version `1.0.0+2` → `1.0.1+3`. No other source changes.

## 5. Safe upgrade (Step 5): BLOCKED

Not attempted. The device was never connected for more than about one second, and an 82.5 MB transfer cannot complete over that link. No `uninstall`, `pm clear` or reset command was run at any point.

Planned command, once the link is stable:

```
adb -s ZN5224DQ2V install -r build/app/outputs/flutter-apk/app-release.apk
```

Then verify:
- `dumpsys package` shows versionCode 3, with the same `firstInstallTime` and a new `lastUpdateTime`;
- the DB row count is unchanged;
- settings are unchanged;
- the snapshot shows `productionAutoAcceptEnabled=false` and `complianceAuthorized=false`.

## 6. Device validation (Step 6): NOT VERIFIED

App launch, offer detection, OCR fallback, fare extraction, notifications, SQLite persistence, background, WhatsApp-foreground and home-screen detection, monitoring restart and reboot recovery: **none were tested**. No real ride was accepted, and no tap was made in any ride or payment app.

## 7. Remaining blockers and what is needed

1. **Stable ADB link.** Use one of:
   - **USB:** a different cable or port (data-capable, ideally a direct port rather than a hub), USB mode "File transfer", Developer options → USB debugging on, then accept the RSA prompt.
   - **Wireless:** Developer options → Wireless debugging → pair with a code, then confirm the phone's IP. The `192.168.1.14:5555` service will be used only after the user confirms it is this phone.
2. Then run Step 5 and the Step 6 checklist. The accessibility service must be enabled manually on the phone.
3. Compliance block (B2) is unchanged: real acceptance stays disabled.
