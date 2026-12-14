# Fix 3 — Lightweight, Bounded Logging

**Evidence level: UNIT only** (volume reduction estimated from the real 07:50–08:00 log mix, not
re-measured on device).

## Root cause

Logcat's 256 KiB main buffer is shared by the whole phone. ShyBlack wrote 2,059 lines in 10 minutes
(07:50–08:00). Of these, 1,592 (77%) were 3 diagnostic messages repeated per event or per pass:
`rapido-event-late` 993, `slow-inspection` 375 and `rapido-target` 224. Offer evidence was
overwritten within minutes, and nothing was kept on the phone.

## Solution

| File | Symbol | Change |
|---|---|---|
| `accessibility/DiagnosticRateLimiter.kt` (new) | `LatencySummary`, `ChangeOnly` | Pure, bounded limiters |
| `ShyBlackAccessibilityService.kt` | `rapido-event-late` | Own line only for outliers **≥ 1,000 ms**; all others summarised: `rapido-event-late-summary count p50 p95 max` at most once per 5 s |
| | `slow-inspection` | Own line only for **≥ 200 ms**; the rest summarised per 5 s |
| | `logRapidoTarget` | Logged only when the selection changes per window (`unchangedRepeats=N`) |
| | `timingLog`, `diagJournalLog` | All 21 `Log.i(TIMING_TAG, …)` sites and the `detect` line also go to the journal |
| | `onServiceConnected` / `onDestroy` | Journal opened and closed (`service-destroyed` record) |
| `database/EventJournal.kt` (new) | `EventJournal` | Bounded app-private journal |
| `service/MonitoringRestartReceiver.kt` | forced-off | `auto-accept-forced-off` is also journaled |
| `MainActivity.kt` | `eventJournalMap` | The newest 100 critical lines go into the device report |
| `lib/features/diagnostics/diagnostics_export.dart` | `_journal` | Exported as structured entries; offer ids become per-export aliases (o1, o2…); ISO times; values that look like personal data are dropped; passes `DiagnosticsRedactor` |

### Journal design

* Location: `filesDir/event_journal/`.
* Two tiers, each with a current file and one rotated file of 128 KiB:
  * **critical**: dispatch, block, single-flight, final verification, superseded, dropped,
    forced-off, Uber capability, and new eligible detections;
  * **routine**: everything else.
* Total ≤ 512 KiB. Routine volume can never rotate critical evidence away.
* Record: `{"t":wallMs,"e":event,"id":offerId,key:value…}`.
  * Correlation ID = offer id.
  * Values are allowlisted as `[A-Za-z0-9_.:-]{1,64}`, so screen text, phrases, names, phone
    numbers and addresses cannot be written.
* Writes happen on one daemon thread with a 512-slot bounded queue. Callers only format and
  enqueue, so dispatch never waits for disk. A full queue drops the line and counts it; the
  count appears in the next record (`droppedCritical`, `droppedRoutine`).
* Never throws to its caller; write failures are counted.

## Estimated effect (from the real 10-minute mix)

| Message | Before | After (estimate) |
|---|---|---|
| `rapido-event-late` | 993 | outliers ≥ 1 s + ≤ 120 summaries |
| `slow-inspection` | 375 | outliers ≥ 200 ms (≈ 10–15% of them, per the earlier P95 of 119–177 ms) + ≤ 120 summaries |
| `rapido-target` | 224 | changes only |

The real reduction must be measured on the device after installation.

## Tests

* `EventJournalTest` (9): storage within limits; rotation keeps the newest; critical events survive
  a routine flood; tier assignment; no screen text or personal data; non-event lines ignored;
  write failure never throws; a full queue drops and counts without blocking (5,000 enqueues);
  dropped counts are reported.
* `DiagnosticRateLimiterTest` (6): summary statistics and window; outliers; live-mix reduction
  (< 25% of lines); bounded samples; change-only repeats; bounded keys.
* `diagnostics_export_test.dart`: journal export has no ids or long numbers; redactor passes.

## Remaining limitations

* The journal is read only through the Diagnostics export. A release build has no `run-as`.
* `win-added` (151 per 10 min) and `ocr-assist-start` (115 per 10 min) are unchanged; they are
  lower volume and still useful.
* The routine tier keeps only about 256 KiB. Older routine records rotate away, as intended.
