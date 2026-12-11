# Match Button Detection

1. Uber's offer card exposes no accessibility text or actions, so there is no node to click. Detection and targeting use a screenshot crop of Uber's own window (`OcrTargetSelector`, platform-scoped `ocrCandidates`), with ShyBlack windows masked.
2. ML Kit lines are matched whole against the strict allowlist (`ActionLabelPolicy.labelFor`). Negative words are rejected. **More than one qualifying line means no target.**
3. Minimum box size is enforced. Target = line box centre + crop offset. No fixed coordinates exist anywhere.
4. **New in 1.0.5:** before the tap, the same crop is re-captured and re-OCR'd (`settleAndDispatchGesture`):
   - DISPATCH requires the same label, position within 8 px, and a fare equal to the decision fare;
   - RECHECK repeats the check (max 4);
   - CANCEL fires if the offer is gone, changed, or never settles.

REAL DEVICE results:

| Offer | Detection frame | Settle frame | Decision |
|---|---|---|---|
| 07:47:54 ₹78.08 | (539,2225) | (539,2225) | DISPATCH (located→now 175 ms) |
| 07:49:38 ₹78.08 | (539,2225) | (539,2225) | DISPATCH (268 ms) |
| 07:51:08 ₹78.08 | (541,2227) | (541,2226) | DISPATCH (129 ms) |

The settled button centre in the screenshots is y≈2225, which matches.
