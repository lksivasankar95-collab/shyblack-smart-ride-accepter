# OCR vs accessibility (REAL DEVICE)

(`ACCESSIBILITY_VS_OCR_COMPARISON.md`, named in the task, did not exist; this file covers it.)

| Item | OCR (ShyBlack screenshot of the card window) | Accessibility tree (ShyBlack) |
|---|---|---|
| Card present | yes, 30/30 | window present; root missing or 18 characters |
| Fare | ₹86.30 / ₹86.35, 30/30 | not present |
| Pickup | 27/30 known (0.0 or 0.3 km), 3 failed | not present |
| Match/Confirm control | found 30/30 (bounds 66,2169–1014,2284, confidence 90 %) | not present as a node |
| Agreement | — | **cannot be compared**: the tree carries no offer data at all |

Raw OCR text is deliberately not logged (it contains addresses). Only the parsed numbers and flags above exist.

OCR variance: the same card alternated between pickup "0 km" (KNOWN, with a short ETA) and EXTRACTION_FAILED. It fails closed (not eligible), as designed.
