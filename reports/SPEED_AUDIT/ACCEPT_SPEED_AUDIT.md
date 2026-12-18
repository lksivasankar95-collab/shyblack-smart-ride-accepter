# Accept speed audit — 2026-12-18

Read-only. No code changed. Labels: **CODE** (read from source), **REAL DEVICE** (from saved
logcat in `reports/`).

## Measured (REAL DEVICE, saved logs)

| Path | n | ShyBlack: offer event → tap | Android: draw → event delivered |
|---|---|---|---|
| Rapido, screen-tree tap (`path=node`) | 22 | median **160 ms**, max 505 ms | median 163 ms, max 354 ms |
| Uber, screenshot/OCR tap (settle step only) | ~20 | settle alone 130–360 ms; +~400 ms per recheck; cancelled at ~1.4 s when the re-read fare did not match | — |

Breakdown of one Rapido accept (₹170, 13 Dec 09:06:56): identify 33 ms, extract 7, decide 0,
queue 3, start 12, tap 48 → 103 ms. All safety checks together cost < 20 ms.

**Conclusion:** once ShyBlack *sees* a Rapido offer, it taps in about 0.3 s. The time is lost
*before* it sees the offer, and on Uber in the screenshot steps.

## Where time is lost (CODE)

| # | Step | Cost | Can it be skipped/reduced? |
|---|---|---|---|
| 1 | **Periodic check slows down when no ride event arrives** (`AdaptiveInspectionCadence`): 0.8 s for 15 s after a ride event, then 2 s (to 2 min), 5 s (to 10 min), then 3 s. If the ride app draws an offer without sending an accessibility event, ShyBlack finds it only at the next check. | up to **2–5 s** | **Yes — biggest gain.** Check every 0.8–1 s whenever monitoring runs. A check with no ride window only lists windows (~40 ms, logged p50 40–45 ms); OCR stays behind its own gate. Cost: some battery. |
| 2 | Uber/OCR path: 3 screenshots in a row (detect → settle → confirm), Android allows one per ~333 ms (`SCREENSHOT_MIN_INTERVAL_MS = 350`). | ~**1.0–1.5 s** | Partly. Settle check needed (taps during slide-in were ignored); confirm screenshot is the stale-offer safety check — **keep**. Could skip settle when the first frame already sits at the known settled position. |
| 3 | Uber settle cancels when the fare re-read from the cropped button area differs (`fareMatch=false` → 4 rechecks → CANCEL at ~1.4 s). | offer **missed** | Fix, not skip: compare the fare only when the crop actually contains it. |
| 4 | Accept delay (Settings, 0–1000 ms, default 0). | 0–1 s | Set to 0 if speed matters. |
| 5 | Cross-platform hold: when another platform also shows an unread offer, wait once. | 400 ms | Only with several platforms on; keep (prevents taking the smaller fare). |
| 6 | Ola: button disabled during Ola's countdown; poll every 150 ms, verify 450 ms. | Ola's own timer | No — Ola decides. |
| 7 | Phone load: Android delivery up to 354 ms; g45 showed Google Play services 27 % CPU, 2 GB swap in use. | 0.1–0.4 s | Not ShyBlack; close heavy apps, battery saver off for ShyBlack. |

## Must NOT be skipped (all < 20 ms combined)

Dispatch authorization, stale-offer/freshness check, single-flight claim, call block, UPI /
payment-app block, minimum fare and pickup-distance check, foreground/window ownership.

## Recommended fixes, in order

1. Keep the periodic check at ~0.8–1 s while monitoring (item 1). Measure battery after.
2. Uber settle: skip the second frame when position is already the settled one; do not cancel on
   an unreadable fare in the crop (items 2–3).
3. Add one log line per offer: `offerDrawn → firstSeen → tapped` so slowness can be proven per
   offer instead of guessed.

## Not determined

The ₹600 Rapido miss on the g45: its logs had already rolled out of the phone's buffer and the
in-app export is now hidden. Needs a live capture of the next offer.
