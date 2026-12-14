# End-to-End Latency Audit — Rapido node path

All numbers are **REAL DEVICE** (moto g57 power, Android API 37, Rapido 5.104.0, ShyBlack 1.0.14 (16)),
taken from logcat captures kept locally (gitignored):

* `reports/REAL_DEVICE_LIVE_ACCEPTANCE/logs/live_logcat_session.txt` (13 Dec 23:08–23:49)
* `reports/RAPIDO_MISSED_OFFERS/live_logcat_rapido_20261214_0714.txt` (14 Dec from 07:14; the
  diagnostics build L1–L3 runs from 07:50:26, pid 14228)

Samples are small (8 Rapido taps). Percentiles over n < 20 are indicative only; P99 is not
reported where n is too small.

## 1. Which clock is which

| Name in log | Measured from → to | What it is **not** |
|---|---|---|
| `win-added … deliveryMs` (L1) | Android's window-added event creation → ShyBlack receipt | Not the visual paint time; the event itself can be delivered late (see §4) |
| `deliveryMs` on `accept-dispatch` | creation of the *last coalesced* ride-app event → ShyBlack receipt | Not the first event of the card |
| `eventToIdentifiedMs` | ShyBlack receipt → window read + target found | |
| `identifiedToExtractedMs`, `extractedToDecidedMs` | fare/pickup parsing, decision | |
| `decidedToQueuedMs`, `queuedToStartMs` | decision → dispatch runnable starts on main thread | `queuedToStart` = wait for the main thread |
| `startToExecutedMs` | pre-tap re-validation + `performAction(ACTION_CLICK)` | |
| `executedToObservedMs` (verify) | tap → screen read that classified the outcome | Not Rapido's server time |

## 2. Rapido taps, stage by stage (n = 8)

| Stage | P50 | P95 | Max |
|---|---|---|---|
| ride-app event → ShyBlack receipt (`deliveryMs`) | 191 | 354 | 354 |
| receipt → identified (window inspection) (`eventToIdentifiedMs`) | 77 | 226 | 312* |
| identified → extracted (parse) | 9 | 17 | 17 |
| extracted → decided (fare / pickup / policy) | 1 | 3 | 3 |
| decided → queued | 3 | 6 | 6 |
| queued → dispatch start (main-thread wait) | 20 | 80 | 80 |
| dispatch start → click executed (pre-tap checks + click) | 56 | 82 | 82 |
| **receipt → click executed (`eventToExecutedMs`)** | **168** | **288** | 288 |
| first sighting of the card window → click | 94 | 177 | 177 (one outlier excluded: window reused for 63 s) |

\* 312 ms from the 07:53:57 ₹101 tap (diagnostics build), outside the original 8.

Brief targets: detection→decision < 50 ms — **met** (parse + decide ≈ 10 ms P50).
Decision → dispatch < 30 ms — **not met** (≈ 79 ms P50: queue wait 20 + pre-tap 56 + queue 3).

## 3. Main-thread window inspection (L2, 07:50:26–07:58:00, 7.5 min)

Only passes ≥ 40 ms are logged.

| Trigger | n | P50 | P95 | P99 | Max (ms) |
|---|---|---|---|---|---|
| event | 203 | 58 | 171 | 307 | 448 |
| periodic (800 ms tick) | 97 | 54 | 119 | 239 | 528 |
| retry | 76 | 51 | 177 | 389 | 607 |

Total main-thread time in these passes: **27.9 s in 7.5 min**. A Rapido overlay window has one
root and ~190–260 characters of text; the cost is the per-node `getChild()` IPC in
`collectText` (`ShyBlackAccessibilityService.kt`, function `collectText`).

## 4. Event hand-over delay (L1/L2)

| Signal | n | P50 | P95 | P99 | Max (ms) |
|---|---|---|---|---|---|
| Rapido events delivered ≥ 100 ms late (`rapido-event-late`) | 993 | 524 | 2,318 | 2,823 | 3,300 |
| window-added events (`win-added deliveryMs`, all windows) | 147 | 98 | 1,928 | 2,804 | 2,824 |

The ≥ 1.5 s bursts (07:53:59, 07:55:37) occur **after** a tap, while the main thread runs
verification (OCR) and 248–528 ms periodic inspections of Rapido's transition windows.
A new offer arriving in such a window would be seen 1.5–3.3 s late. Before a tap, the late
events in the same card (07:53:57: 239–300 ms) coincide with a 307 ms inspection pass.

## 5. Single-offer timelines (diagnostics build)

**₹114, 07:53:38 (rejected, pickup 3.1 km)**
37.869 Rapido event created → 38.013 received (+144) → 38.083 inspection done (57 ms) → 38.103 decided.
Card → decision ≈ 234 ms, of which 144 ms is hand-over wait.

**₹101, 07:53:57 (CONFIRMED)**
Inspections of the same window at 56.00 (125 ms), 56.15 (113), 56.24 (66), 56.89 (73), 57.25 (307)
→ decided 57.324 → click 57.445. Events queued during the 307 ms pass were delivered 239–300 ms late.

## 6. Dispatch → Rapido response

| Offer | Tap at | Rapido full page | Final | executedToObservedMs |
|---|---|---|---|---|
| ₹154 07:17:48 | +0 | +1.1 s | CONFIRMED (OCR) | 2,305 |
| ₹130 07:14:58 | +0 | +1.6 s | FAILED | 1,933 |
| ₹89 07:24:59 | +0 | +2.2 s | FAILED | 2,552 |
| ₹188 07:26:05 | full page already open | — | CONFIRMED (OCR) | 1,882 |
| ₹75 07:26:54 | +0 | +0.9 s | CONFIRMED (OCR) | 2,774 |
| ₹101 07:53:57 | +0 | — | CONFIRMED (OCR) | 4,917 |
| ₹76 07:55:35 | +0 | +0.9 s (11-char window) | **UNVERIFIED** after 9 attempts | 5,567 |

## 7. Manual vs ShyBlack

Not measured. No instrumented manual (human) acceptances exist in the captured logs, and the
audit does not fabricate a human baseline. A fair comparison needs the driver to accept some
offers by hand while L1 is active (window-added → first input event); see PRIORITIZED_FIX_PLAN.md.

## 8. Does speed decide wins? (n = 8, indicative)

| Card→tap | Result |
|---|---|
| 82, 82, 164, 245, 288 ms | accepted |
| 155, 168, 212 ms | FAILED (a fixed platform failure phrase matched; which phrase was not logged before L3) |

No monotonic relation in this sample. It does not prove that speed never matters; it shows that
the losses in this sample are not explained by ShyBlack being slower than in the wins.
