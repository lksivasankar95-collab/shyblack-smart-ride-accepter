# Device preflight

Date: 2026-12-12 03:20 UTC. Evidence level: **REAL DEVICE** (read-only ADB; nothing installed in this run).

| Check | Result |
|---|---|
| ADB | **PASS**: `ZN5224DQ2V device`, moto g57 power, Android 17 / API 37 |
| Installed build | 1.0.14 (16), **DEBUG** (`pkgFlags DEBUGGABLE`), debug-signed, installed 08:36:59 (Phase 0 validation) |
| Install release APK | **NOT DONE**: there is no new release APK. Also, a release-signed APK cannot replace the debug-signed install in place: Android rejects a signature change. It would need an uninstall, which wipes the app's data and permissions and **requires the owner's explicit permission** |
