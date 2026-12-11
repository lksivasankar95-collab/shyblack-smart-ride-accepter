# Latency Report — REAL DEVICE, build 1.0.5+7, release logs (`ShyBlackTiming`)

| Offer | T1→T2 event→identified (incl. screenshot+OCR) | T2→T3 extract | T3→T4 decide | T4→queue | queue→start (settle re-OCR = T5) | T5→T6 start→tap | T1→T6 event→tap | tap→gesture done | T7 confirmed |
|---|---|---|---|---|---|---|---|---|---|
| 07:47:54 | 451 ms | 1 ms | 0 ms | 5 ms | 175 ms | 35 ms | **667 ms** | 141 ms | none |
| 07:49:38 | 254 ms | 1 ms | 0 ms | 1 ms | 269 ms | 28 ms | **553 ms** | 143 ms | none |
| 07:51:08 | 467 ms | 1 ms | 0 ms | 1 ms | 129 ms | 22 ms | **620 ms** | 129 ms | none |
| 07:55:00 | 185 ms | 4 ms | 0 ms | 2 ms | 303 ms | 113 ms | **607 ms** | 423 ms | none |

Notes:
- T1 is the accessibility event time, not the moment Uber drew the card. The true on-screen appearance time is not observable.
- The local decision (extract + decide) is **1–4 ms**, consistent with the 1 ms local-decision target. **End-to-end is 553–667 ms, not 1 ms**, and no acceptance occurred, so there is no end-to-end acceptance latency.
- The 1.0.5 settle re-capture adds 129–303 ms, dominated by the screenshot rate limit and OCR. This is the price of never tapping stale coordinates. On 1.0.2/1.0.3, event→tap was 326–453 ms, but those taps hit mid-animation positions.
- T7 does not exist; Uber never accepted.
