# Acceptance verification

**DEBUG BUILD — NOT RELEASE.**

| Offer | Tap dispatched | Software verification (ShyBlack) | Independent platform confirmation | Status |
|---|---|---|---|---|
| #4 ₹94, 08:50:32 | yes, node click (twice; see LIVE_OFFER_EVENTS.md F1) | CONFIRMED by OCR (attempt 3) | **PENDING**: owner to confirm whether Rapido assigned this ride (Rapido trip or earnings history) | **UNCONFIRMED** until the owner answers |

A dispatched tap is not counted as acceptance. ShyBlack's OCR verification is software evidence, not platform evidence. Rapido's UI was not inspected by ADB: no uiautomator dump, which would also unbind the accessibility service, and no screenshots of Rapido, which could show rider details.
