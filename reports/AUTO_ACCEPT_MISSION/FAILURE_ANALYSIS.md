# Failure Analysis

Labels: per item.

| # | Issue | Evidence | Root cause | Status |
|---|---|---|---|---|
| F1 | Earlier live tests never attempted acceptance | Code audit (see IMPLEMENTATION report) | Compliance gate off, gestures capability removed, no Settings switch, Rapido had no a11y target or pickup, label-only target capture, 250 ms batching, disk writes before the tap | **Fixed** (SOURCE + UNIT; REAL DEVICE: 3 real dispatches) |
| F2 | Uber "2 min (0 km)" pickup treated as missing, so an eligible ₹76.60 offer was not tapped | 06:47 screenshot; Diagnostics `not_reached` | `toPositiveKm` rejected 0 | **Fixed in 1.0.3**: 0 km is accepted only when the same row shows an ETA ≤ 3 min right before it (e.g. "2 min (0 km)"). A bare or misread zero stays invalid. 6 UNIT tests; REAL DEVICE 07:08:48 `pickupKm=0.0 KNOWN_DISTANCE` → dispatched |
| F3 | Release builds had no decision trail for non-dispatches | Empty logcat at 06:47 | `detect` line was `Log.d` (ProGuard strips it) | **Fixed in 1.0.3**: promoted to `Log.i`; contains numbers, flags and enums only, no screen text |
| F4 | **Safety regression (M6):** after an app update, opening ShyBlack silently re-enabled auto-accept | REAL DEVICE 07:03 (1.0.3): native Diagnostics ON right after `MY_PACKAGE_REPLACED` | Introduced this mission. Dart now persists the opt-in, and the startup settings sync pushed the stored ON over native's forced OFF | **Fixed in 1.0.4**: native accepts OFF→ON only within 60 s of the confirmation dialog arming it (`AutoAcceptEnablePolicy`, 5 UNIT tests). REAL DEVICE 07:18: after the update the UI and native stayed OFF (`06_…`, `07_…`); re-enabled through the dialog (`08_…`, `09_…`) |
| F5 | **Uber ignores ShyBlack's accept taps** | 3/3 real gestures delivered (`logs/input_dump_0655.txt`), on target, not obscured; card unchanged | Uber's offer card is an overlay with no accessibility text or actions, and the app does not act on accessibility-injected touches | **External / platform. BLOCKED.** Not bypassed, by instruction |
| F6 | Rapido untested | No Rapido offer seen; Captain service gone by 07:20 | Driver app probably offline | **Open (needs the driver to go online)** |
| F7 | Ola untested | Mission 1 | Account under document review | **External. BLOCKED** |
| F8 | Logcat capture and one build killed | Harness notice | Host machine low on memory | Restarted on request; gap 06:56–06:58:51 noted in the event log |
| F9 | 1 ms latency target | LATENCY report | OCR capture ~300–400 ms is required because Uber exposes no a11y text | **Not achievable**; local decision path is 0–3 ms |
| F10 | Watcher captured the driver's personal screens (Photos) | `live/offer_watch.log` 06:57–06:58 | Mission-1 watcher screenshots on every focus change | 4 captures deleted unviewed; watcher v2 screenshots only ride apps and ShyBlack alerts |

Observation (not a defect): the pickup limit changed from 2.0 km to **5.0 km** on the device between 06:56 and 07:07. It was not changed by Claude; it was presumably set by the driver in Settings. It is visible in `detect` lines (`maxPickupKm=5.0`) and `08_reenabled_settings_pickup_5km.png`.
