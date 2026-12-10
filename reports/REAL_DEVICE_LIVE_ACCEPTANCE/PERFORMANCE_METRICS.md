# Performance Metrics

Session: 2026-12-09, device `ZN5224DQ2V`
Scope: measurements actually captured this session, plus clearly-labelled prior
diagnostics. No end-to-end auto-accept latency exists because no offer was
auto-accepted.

## Headline

- **Auto-accept latency (offer → platform confirmation): NOT MEASURABLE.**
  There were 0 genuine offers, 0 auto-accept attempts, and 0 confirmations.
- **Detection-path latency IS measured** (window inspection → OCR
  classification), from device logcat timestamps.

## Measured detection-path timing (this session, Uber Driver)

OCR fallback, `ocr-start` → `ocr-text` → `ocr-candidate`:

| # | ocr-start | ocr-text | candidate | start→text | text→candidate |
| --- | --- | --- | --- | --- | --- |
| 1 | 20:27:22.952 | 20:27:23.272 | 20:27:23.277 | 320 ms | 5 ms |
| 2 | 20:27:24.902 | 20:27:25.122 | 20:27:25.129 | 220 ms | 7 ms |
| 3 | 20:27:26.408 | 20:27:27.488 | 20:27:27.498 | 1080 ms | 10 ms |
| 4 | 20:27:28.313 | 20:27:28.538 | 20:27:28.547 | 225 ms | 9 ms |
| 5 | 20:27:29.927 | 20:27:30.234 | 20:27:30.240 | 307 ms | 6 ms |

OCR start→text: min 220 ms, max 1080 ms, mean ≈ 430 ms.
Text→candidate classification: 5–10 ms.

All five OCR results: `confirm=false fare=null label=null offer=false`
(`ocr-no-offer`). No candidate proceeded to decision or action.

## Inspection cadence

- Accessibility window/OCR inspection cycled roughly every ~2.5 s during the
  Uber foreground period (e.g., `win-summary`/`ocr-start` at 22.9, 24.9, 26.4,
  28.3, 29.9 s within 20:27).
- Window snapshots in the 20:26 window repeatedly returned `len=0` /
  `short-text` / `not-visible-ride-window`.

## Offer-to-acceptance breakdown

| Stage | Measured |
| --- | --- |
| Offer appeared | 0 |
| Detected as offer | 0 |
| Eligibility evaluated | 0 |
| Auto-accept dispatched | 0 |
| Platform confirmed | 0 |
| Dispatch→confirm latency | N/A |

## Prior diagnostics (NOT this session — for reference only)

From the app's diagnostics screen captured during preflight:

| Metric | Value |
| --- | --- |
| Last measured pipeline latency | 110 ms |
| p50 | 200 ms |
| p95 | 413 ms |
| p99 | 640 ms |
| Max | 827 ms |
| Last acceptance verification | `blocked_by_safety_gate` |
| Eligible / ignored / rejected | 140 / 0 / 3 |
| Detected / persisted / notified | 143 / 110 / 108 |
| Duplicates prevented | 1458 |

These historical figures reflect an earlier, different session and must not be
presented as this session's live auto-accept performance.

## Conclusion

This session supports a claim of "detector ran and failed closed," **not** "auto
accept works." Any latency claim for auto-accept remains unverified until a
genuine offer reaches an armed device and the platform confirms the acceptance.
