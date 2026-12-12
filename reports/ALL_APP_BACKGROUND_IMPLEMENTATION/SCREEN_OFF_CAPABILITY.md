# Screen-Off and Lock Capability (Phase 4)

Screen-off and locked are evaluated separately. **Nothing below is claimed as PASS.**

| Question | Screen ON + LOCKED (keyguard) | Screen OFF | Basis |
|---|---|---|---|
| Do a11y events continue? | Expected for windows drawn over the keyguard. Ride apps must use show-when-locked/turn-screen-on to be visible | Android stops most rendering; events are rare. Ride apps that wake the screen turn this into the ON case | Android behaviour; **NOT MEASURED** |
| Is ride-app UI accessible? | Only if the ride app draws over the keyguard | No rendered UI → nothing to read | NOT MEASURED |
| Is OCR possible? | `takeScreenshot` captures what is drawn (keyguard + any show-when-locked window) | No: a screenshot of an off display has no offer content | NOT MEASURED |
| Screenshot authorization | No authorization session exists: a11y `takeScreenshot` needs no MediaProjection consent, so nothing expires | same | CODE |
| Does the ride app suspend? | Platform-dependent | Platform-dependent (Doze, app standby) | NOT MEASURED |
| OEM restrictions | Motorola is close to AOSP; others unknown | same | — |
| Service heartbeat | continues | **pauses while the CPU sleeps** (Handler-based) | CODE |

**Prior REAL DEVICE evidence** (`reports/FINAL_RELEASE_LIVE_TEST/DEVICE_PERMISSION_REPORT.md`): screen off for about **8 s** only. The service process, FGS and a11y binding survived; no offer arrived during that time. Result **PARTIAL**: it proves the service stays alive, **not** that offers can be read with the screen off.

Ride apps also wake the screen when an offer arrives. In that case "screen-off detection" is really screen-on detection after the ride app woke the display, and must be reported as such.

## Instrumentation added (so the next device run produces evidence, not assumptions)

`accessibility/ScreenContextTracker.kt` plus a dynamic receiver in the a11y service (`SCREEN_OFF`, `SCREEN_ON`, `USER_PRESENT`):
- records screen transitions (on / locked / off, last 20, persisted across process restarts);
- counts, **per screen state**: ride-app a11y events, node-text detections, OCR detections, and OCR screenshot failures;
- adds `screen=on|locked|off` to the `detect offerId=…` log line, and logs `screen-state screen=… trigger=…`;
- reported in `getDeviceReport.screenContext` and in the diagnostics export (allow-listed keys only, minute-rounded times);
- holds no text and no package names.

**How to read it:**

| Counter | Meaning |
|---|---|
| `off.ride_event` > 0 | ride-app events arrived while off |
| `off.detection_node` / `off.detection_ocr` > 0 | an offer was actually read while the screen was reported off |
| `off.ocr_capture_failed` | screenshots failed while off |

If only service-alive signals exist and there are no `off.detection_*` counts, screen-off reading is **not** supported on that device.

Receiver changes no detection or action behaviour. UNIT-tested only; not installed.
