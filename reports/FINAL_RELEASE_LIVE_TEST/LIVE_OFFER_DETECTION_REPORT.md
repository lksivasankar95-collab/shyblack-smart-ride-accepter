# Live Offer Detection Report (REAL DEVICE, ZN5224DQ2V)

Session: monitoring started **2026-12-11 05:56:50 +0530**, evidence collection ended **06:13:09** (≈16 min live window).
Build: release `1.0.1+3`, APK SHA-256 `d8ca591f…527f` (installed hash verified).

## Platform availability
| Platform | Package | State during session | Evidence |
|---|---|---|---|
| Uber | `com.ubercab.driver` | Online ("You're online", "You are currently online.") | `03_fg_com.ubercab.driver.png`, `01_app_launch.png` |
| Rapido | `com.rapido.rider` (Rapido Captain) | Online ("Rapido Service · Waiting for orders…") | `01_app_launch.png` |
| Ola | `com.olacabs.oladriver` | **BLOCKED**: account shows "Documents under review"; cannot receive offers | `03_fg_com.olacabs.oladriver.png` |

## Evidence sources and their limits
- Release builds strip `Log.d`/`Log.v` (ProGuard, privacy fix P1). Per-offer `detect` log lines therefore do **not**
  appear in release logcat; `logs/live_logcat.txt` contains only `service-created`.
- `run-as` is unavailable on a non-debuggable build, so the SQLite DB cannot be pulled. Persistence evidence comes from the
  app's own History and Diagnostics screens (rendered from SQLite / native DetectionStore) plus Android's
  `dumpsys notification`.
- A read-only watcher (`logs/offer_watch.sh`, log `live/offer_watch.log`, screenshots `live/shots/`) recorded focus changes,
  ShyBlack alert notifications and service liveness every ~2–5 s. It never taps.

## Genuine offers detected

### Offer 1: Rapido, ₹152 (genuine, not synthetic)
| Field | Value | Source |
|---|---|---|
| Detected at | 2026-12-11 06:08:29 +0530 | History detail (`07_rapido_offer_detail.png`); notification `when=1796949509362` = 06:08:29.362 |
| Foreground app at the time | **Home screen** (`com.motorola.launcher3`), so this is background detection | watcher screenshot `live/shots/060834.png` |
| Platform | Rapido | History, Diagnostics |
| Fare | ₹152 ("Single currency amount found") | Diagnostics "Last offer pipeline" (`08_diagnostics_2.png`) |
| Pickup distance | **Not available in evidence.** Neither History nor Diagnostics displays it, and debug logs are stripped. | — |
| Destination | Not captured (not displayed by ShyBlack; addresses deliberately not logged) | — |
| Extraction source | `accessibility` (window text); **OCR not used** for this offer | History detail |
| OCR output | none (OCR not triggered) | — |
| Confidence | 70% (threshold 60%) | History, Diagnostics |
| Fare filter | Eligible: "Fare ₹152.00 meets minimum ₹50.00" | Diagnostics |
| Eligibility | ELIGIBLE | History |
| Detection latency | 68 ms (Diagnostics "Detection latency"); pipeline total duration 59 ms | Diagnostics |
| Notification | Posted 06:08:33 (watcher), channel `shyblack_eligible`, title "₹152 offer • Rapido", text "Meets your minimum. Tap to return to Rapido and accept manually." | `dumpsys notification`, `live/shots/060834.png` |
| Auto-accept decision | Not attempted: production auto-accept OFF, Diagnostics "Auto Accept outcome PRODUCTION_OFF" | `08_diagnostics_1.png` |
| Dispatch result | `not_reached`; Safety gate `not_reached`; Acceptance verification `not_attempted` | Diagnostics |
| Persisted | Yes: History row "Rapido · 11 Dec 06:08 AM · ₹152 · ELIGIBLE · Awaiting driver"; Detected/persisted/notified 1/1/1 | `06_…png`, `09_final_history.png` |
| Offer fingerprint | `rapido|15200|f6eab14894d5b…` (truncated by UI) | History detail |
| Driver outcome | Notification cleared at 06:08:48 when the shade was opened (`live/shots/060849.png`). Whether the driver accepted in Rapido is **unknown**; ShyBlack records "Awaiting driver". | watcher |

### Uber
No Uber offer arrived during the window. Diagnostics shows Uber event reception ACTIVE and window inspection HEALTHY
(last Uber window event "3m ago" at ~06:10), so the integration was receiving events. Detection of an Uber offer is
**NOT VERIFIED** this session.

## Duplicate handling
- One offer, one History row, one alert notification. Diagnostics "Duplicates prevented 0" and Detected/persisted/notified 1/1/1.
- The same offer was **not** processed repeatedly (would show as additional rows or notifications).
- Duplicate suppression of a re-shown offer was **not exercised** (no repeat event occurred).

## Not covered / not observed
| Case | Status |
|---|---|
| Low-fare (below ₹50) offer → IGNORED | NOT OBSERVED (no such offer arrived) |
| Pickup beyond 2 km → REJECTED | NOT OBSERVED |
| Missing pickup distance | Not determinable from release evidence |
| OCR fallback on a real offer | NOT OBSERVED |
| Uber / Ola offers | Uber: no offer · Ola: account blocked |

No synthetic, replayed or Detection Lab offers were used.
