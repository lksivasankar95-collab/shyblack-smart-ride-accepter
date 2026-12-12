# Device Compatibility Audit

## 1. Tested surface

| Dimension | Declared support | Real-device evidence |
|---|---|---|
| Android | API 28 (9) → target | **API 37 only** (moto g57 power, Android 17) |
| Manufacturers | any | **Motorola only** |
| Screen / density | any | one phone |
| Rapido language | English + Tamil keywords | English UI only |
| External user | — | REPORTED failure; device make/model/OS **unknown** |

No compatibility claim beyond this phone is supportable.

## 2. Capability analysis

| Capability | Behaviour in code | Detectable programmatically | Needs real device |
|---|---|---|---|
| API level | OCR/screenshot paths require 30 (svc:576, 905, 1958, 2188); silently skipped below | Yes (`SDK_INT`) | effect on Rapido verify |
| Manufacturer | never read | Yes (`Build.MANUFACTURER/MODEL`) | OEM kill behaviour |
| Density / dimensions | coordinates from live node bounds/OCR boxes; `displayBounds()` clamps | Yes (`DisplayMetrics`, `WindowMetrics`) | layout-driven parse changes |
| Font scale | affects text wrapping → `pair_order` pickup inference | Yes (`Configuration.fontScale`) | yes |
| A11y implementation | standard API; OEM may unbind service after task removal / updates | bound/unbound observable | yes |
| Battery optimization | boolean exposed (`MainActivity.kt:111,533`) | Yes | OEM extra layers (MIUI "battery saver", ColorOS "auto-launch") not detectable via public API |
| Background restrictions | **not checked** | Yes: `ActivityManager.isBackgroundRestricted()` (28+), `UsageStatsManager.getAppStandbyBucket()` (28+) | — |
| Overlay permission | `Settings.canDrawOverlays` | Yes | MIUI background pop-up permission: not detectable |
| FGS lifecycle | specialUse, START_STICKY, 5 s heartbeat, boot/update restore | heartbeat age observable | OEM killers |
| Gesture support | `canPerformGestures` | Yes | whether target app honours it (Uber: no) |
| Notifications | POST_NOTIFICATIONS on 33+ | Yes | — |
| Audio mode (call gate) | `AudioManager.mode` must be NORMAL | Yes (log value) | OEM/Bluetooth SCO semantics vary: may block taps unexpectedly |

## 3. OEM risk register (public behaviour; **untested here**)

| OEM / skin | Expected risk |
|---|---|
| Xiaomi / Redmi / POCO (HyperOS, MIUI) | Autostart off; service killed on task swipe; background pop-up permission for overlays |
| Oppo ColorOS, Realme UI, OnePlus OxygenOS ≥12 | Background freezing; auto-launch permission; a11y disabled after app updates |
| Vivo Funtouch / OriginOS | High background-power management; autostart |
| Samsung One UI | Sleeping / deep-sleeping app lists |
| Motorola, Pixel | Near-AOSP (only Motorola tested) |

None can be fixed by code. The app can **detect symptoms** (unbind, stale heartbeat,
background restriction) and **guide** the user; it must not change settings silently.

## 4. Proposed multi-device validation matrix

Each cell records: detection success rate, parsing accuracy, eligibility accuracy, target
identification rate, dispatch success, verified acceptance rate, false acceptance count,
duplicate action count, detection latency p50/p95, recovery after kill/reboot. Every
value is labelled UNIT / EMULATOR / REAL DEVICE.

| Device class | Android | Priority | Status |
|---|---|---|---|
| Motorola (moto g57 power) | 17 / API 37 | baseline | REAL DEVICE: Rapido PARTIAL-PASS, Uber BLOCKED, Ola BLOCKED |
| External user's phone | unknown | **P0** | REPORTED FAIL; evidence pending |
| Xiaomi / Redmi | 13–15 | P1 | not tested |
| Samsung (A-series) | 13–15 | P1 | not tested |
| Vivo / Oppo / Realme | 12–14 | P1 | not tested |
| Any device on API 28–29 | 9–10 | P1 (degradation) | not tested |
| OnePlus | 13–15 | P2 | not tested |
| Pixel | 15–16 | P2 (AOSP reference) | not tested |
| Emulator API 28/30/34/36 | — | P2 (UI, permissions, lifecycle only; no ride apps) | not run |

Exit rule for "multi-device": REAL DEVICE PASS on ≥3 manufacturers, incl. one API 28–29 device
and one non-English Rapido build, each with ≥3 verified acceptances, 0 false acceptances,
0 duplicate taps. Platform competition losses ("accepted by another captain") are counted
separately and are not failures of the app.
