# Mobile Installation Report

Label: **REAL DEVICE**. Device: moto g57 power (`ZN5224DQ2V`, Android 17 / SDK 37), over USB ADB.

| Step | Result | Evidence |
|---|---|---|
| Install method | `adb install -r` (in-place update, **no uninstall**) → `Success` | `logs/install.txt` |
| Version before → after | 1.0.1 (3) → **1.0.2 (4)**, lastUpdateTime 2026-12-11 06:44:42 | `logs/install.txt` |
| Installed APK hash | `sha256sum base.apk` on device = `67558ab9…2283204`, which matches the built APK | `logs/install.txt` |
| Data preserved | History still lists the 8 earlier offers (e.g. Uber ₹61.90 06:39, Rapido ₹70 06:34); settings kept (min ₹50, pickup 2.0 km, confidence 60%) | `01_history_after_update.png`, `02_settings_before_enable.png` |
| Accessibility after update | Still enabled and **bound**, capabilities=161 (retrieve-content 1 + gestures 32 + screenshot 128) | `logs/install.txt` |
| Monitoring restore | `restart-broadcast action=MY_PACKAGE_REPLACED status=running`, then `service-created restart=true`. The restore receiver forced auto-accept OFF, as designed (M6) | `logs/install.txt`, `02_settings_before_enable.png` (toggle off) |
| Foreground service | Diagnostics: Foreground service ALIVE, Monitoring intent RUNNING, starts/restarts 2/1, Last restore MY_PACKAGE_REPLACED OK | `05_diagnostics_runtime_config.png` |

## Later in-place updates
| Update | Result | Evidence |
|---|---|---|
| 1.0.2 → 1.0.3 (07:03:31) | Success; device hash `c5a913f5…20a9d9` matches; a11y bound cap 161; both services running | `logs/install_r2.txt` |
| 1.0.3 → **1.0.4** (07:18:32) | Success; device hash `ecbe8cd0…9723` matches; a11y bound cap 161; both services running; restore `MY_PACKAGE_REPLACED OK`; auto-accept stayed OFF until re-confirmed | `logs/install_r3.txt`, `06_…`–`09_…` |
No uninstall at any point; history kept (15 detections on the dashboard after the update).
