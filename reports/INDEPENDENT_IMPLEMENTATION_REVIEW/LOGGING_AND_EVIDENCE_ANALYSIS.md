# Logging & Evidence Analysis

## Facts

* `adb logcat -g` (08:00): main and system ring buffers are **256 KiB** each.
* ShyBlack pid 14228, 07:50:26–08:00:31: ~1,900 lines. By tag: `rapido-event-late` 993,
  `slow-inspection` 376, `rapido-target` 224, `win-added` 157, `ocr-assist-start` 115,
  `win-large` 112, `detect` 24.
* The phone's buffer copied at 07:13 held only 7 ShyBlack lines (all 07:13) out of 20,383 lines:
  the 07:05 ₹83 sequence was already gone.
* Lines `rapido-event-late` and `slow-inspection` were added today (L2) and **increase** pruning
  pressure — a regression for evidence retention, accepted only as temporary instrumentation.

## Correlation and timestamps

| Item | Status |
|---|---|
| Correlation ID | `offerId` (UUID) is shared by `detect`, `accept-single-flight-*`, `accept-dispatch`, `accept-verify`, `accept-dispatch-blocked`, `accept-verify-failure-phrase`, `notify-eligible` → a full sequence can be joined. `actionEventId` links claim and release |
| Missing link | `rapido-target`, `win-large`, `slow-inspection`, `rapido-event-late` carry **no** offerId (window id only) — joined by time/window id |
| Timestamps | logcat wall clock (ms); in-line deltas use `elapsedRealtime`; `deliveryMs` uses `uptimeMillis - event.eventTime` (same clock). Consistent |
| Device vs reports | Numbers in FULL_PROJECT_AUDIT were re-derived from the raw captures in this review; they match (n, P50/P95/max) |
| History vs logs | ₹130/₹89/₹154/₹188/₹75/₹101 logs and History agree on fare and time; ₹83/₹68/₹214 (07:05–07:07) have no log |

## Recommendation (durable, bounded, privacy-conscious)

1. **Persist the decision trail in the app DB, not logcat** — fixing R1 already stores stage,
   reason, method, verification per offer.
2. **Bounded on-device event file**: app-private JSONL ring (e.g. 2 × 512 KiB rotation) with only
   `offerId, platform, stage, reason code, method, ms deltas, windowId` — no screen text, no
   addresses, no names; exported only via the existing redacting Diagnostics export
   (`DiagnosticsRedactor.findLeaks`).
3. **Rate-limit logcat**: `rapido-target` only when the selection changes; L2 as one per-second
   summary (`count, max`) instead of one line per event.
4. Keep raw captures and screenshots local (already gitignored: `.gitignore:111-112`).
