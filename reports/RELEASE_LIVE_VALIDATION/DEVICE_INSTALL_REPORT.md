# Device Install Report

| Item | Result |
|---|---|
| Device | ZN5224DQ2V, moto g57 power (`mumba`), USB, `device` state |
| Installed now | 1.0.14 (16), **debug-signed**, DEBUGGABLE, installed 2026-12-12 20:34:55 = build of commit `00824f2` (SHA-256 `e0a472fc…`) |
| Release install | **BLOCKED**: no release APK (signing). Even with one, the certificate differs from the installed debug certificate, so `-r` is impossible. Per instructions, nothing was uninstalled |
| Backup | `adb exec-out run-as … cat databases/shyblack_smart_ride.db` copies were taken, then integrity-checked and stored **outside the repo** in `C:\Users\acer\shyblack-backups\2026-12-12\` (contain private ride data; never committed) |

## History incident (found during preflight)
- 20:35:05 (after my install): **93** offers (08:48–20:01), integrity ok.
- 21:02:43: **22** offers, all detected after 20:44:28. The 71 older rows are gone.
- Not caused by the install (93 rows were verified after it) nor by retention (30 days). The only app path that deletes same-day rows is **Settings → Clear ride history** (confirmation dialog, `OffersController.clearHistory` → `repository.clear()`). Settings were also changed in that window (pickup 2.0 → 3.0 km; the old build's per-platform switches ON). Logcat no longer covers 20:40–20:44, so who triggered it is **NOT VERIFIED**.
- Recovery is possible: `shyblack_smart_ride_93rows_20261212_2035.db` holds all 93 rows. Restoring would need an owner decision, because the clear may have been intentional. No restore was performed.

## Options for installing the release (owner decision)
1. **Recommended:** validate the release on the second phone first (fresh install, no data at stake). Keep the debug build on this phone.
2. Export or keep the DB backup, uninstall the debug app on this phone, install the release, and accept that History starts empty (or restore the DB via a supported import; none exists today).
3. Keep debug builds on this phone until a release process exists.
