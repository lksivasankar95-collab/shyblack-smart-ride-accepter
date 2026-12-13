# Real-device detection report (Phase 6)

Device: moto g57 power `ZN5224DQ2V`, Android API 37. Uber Driver 4.609.10002. ShyBlack 1.0.14, installed 2026-12-14 03:14 by another session (APK `a8a54263…0d0c`, QA certificate).

## Status this session: **NOT RUN (no genuine offers available)**
Checked read-only at 03:35:
- ShyBlack accessibility service enabled; native auto-accept **OFF** (forced OFF on update, 03:14:55); monitoring **stopped**.
- Chrome was in the foreground (the phone is in use), no call active.
- It was 03:35 local time and no Uber session was running. No input was sent to the phone.

Detection-only testing needs the driver online and real offers. It cannot be simulated, and synthetic data is never presented as live evidence.

## Most recent saved REAL DEVICE evidence (2026-12-11 07:07–07:55, `reports/AUTO_ACCEPT_MISSION/logs/live_logcat.txt`, summarised with `scripts/summarize_capture.py`)

| Measure | Value |
|---|---|
| Uber `detect` lines | 73 |
| Distinct offers (fare, pickup) | 24 |
| Marked duplicate (repeat sightings of one card) | 46 |
| Source | OCR on 73/73 (tree text not usable) |
| Fare parsed | 73/73 |
| Pickup | KNOWN 65, EXTRACTION_FAILED 7, INVALID 1 |
| Action target found (OCR "Match"/"Confirm") | 73/73 |
| Match exposed as an accessibility node | **0** (never; `path=gesture` on every dispatch) |
| Detection latency, event to offer identified (1.0.5) | 185–467 ms (incl. screenshot + OCR) |
| False positives | none recorded on non-offer screens; not systematically measured |

## Owner procedure (read-only, no taps)
1. In ShyBlack: leave **Automatic acceptance OFF**, start **Monitoring**, then open Uber Driver and go online.
2. On the PC: `bash reports/UBER_REFERENCE_ARCHITECTURE/scripts/detect_only_capture.sh`. Stop with Ctrl+C after 5 or more offers.
3. Run `python -I reports/UBER_REFERENCE_ARCHITECTURE/scripts/summarize_capture.py reports/UBER_REFERENCE_ARCHITECTURE/live_logcat_detect_only_<time>.txt`.
4. Optional, settles H1. While an offer is on screen, run once:
   `adb shell uiautomator dump /sdcard/u.xml && adb pull /sdcard/u.xml reports/UBER_REFERENCE_ARCHITECTURE/uber_shots/offer.xml`
   then `python -I …/scripts/summarize_uiautomator_dump.py …/uber_shots/offer.xml`.
   - It prints structure only.
   - The XML contains addresses; `uber_shots/` is gitignored, so keep it local.
   - Note: a uiautomator dump briefly disconnects ShyBlack's accessibility service, so do this on one offer only.

Logs (`live_logcat*.txt`) and `uber_shots/` are gitignored. ShyBlack logs numbers and flags only, never addresses.
