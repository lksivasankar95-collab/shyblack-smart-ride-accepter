# Rapido (`com.rapido.rider` 5.103.0, combined captain/rider app): Findings

| Check (Phase 5) | Result | Evidence |
|---|---|---|
| Offer detection | **PASS (1 offer)** | REAL DEVICE: 1 genuine offer, ₹152, 2026-12-11 06:08 (`reports/THREE_PLATFORM_ACCEPTANCE_AUDIT/`) |
| Accessibility exposure | **Text exposed** | REAL DEVICE: the main window root exposes 46 characters of text to ShyBlack (2026-12-10 19:48, `evidence/live_final_20261210_185953/live_logcat.txt`). The floating bubble `[870,135][1080,345]` exposes none. |
| Fare / pickup extraction | UNIT only | `FareExtractor`, `PickupDistancePolicy` tests |
| Button bounding box / label | **Insufficient evidence** | Labels "Accept" and Tamil "ஏற்றுக்கொள்" are in CODE. Never observed live on an offer. Whether it is a tap or a swipe control is unknown. |
| Green target | **Not implemented** | the indicator is Uber-only (G5) |
| Notification safety | PASS (CODE) | — |
| Duplicates / expiry | shared policies, UNIT | — |
| Phone-call safety | **FAIL** (shared gap G1/G2) | — |
| Acceptance (auto or manual) | **Not tested** | no Rapido offer since auto-accept was enabled; the driver was offline on Rapido |

## Classification (Phase 6)
**5. Insufficient evidence.** Because Rapido exposes accessibility text, a supported interaction (`ACTION_CLICK` on the real node, or a gesture) **may** work. That must be shown on a genuine offer before it is treated as supported.

Until then, Rapido stays **manual-confirmation** or opt-in auto with full verification. It must not be assumed to behave like Uber, in either direction.
