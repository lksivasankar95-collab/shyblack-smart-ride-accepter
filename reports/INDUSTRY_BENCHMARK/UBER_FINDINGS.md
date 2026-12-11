# Uber Driver (`com.ubercab.driver` 4.608.10001): Findings

Label: **REAL DEVICE** (moto g57 power, Android 17 / API 37), 2026-12-11, unless marked.

| Check (Phase 5) | Result | Evidence |
|---|---|---|
| Offer detection | **PASS** | dozens of genuine offers today (07:47–09:38, 21:26–21:27); `detect … platform=uber ocr=true` |
| Fare extraction | **PASS** on the samples checked | ₹117.80, ₹50.03, ₹41.19, ₹32.00 in screenshots match the logged farePaise (11780 / 5003 / 4119 / 3200) |
| Pickup distance | **PASS with known gaps** | "7 min (2.1 km)" → `pickupKm=2.1`. Some first frames return `EXTRACTION_FAILED` (09:38, 21:26). These fail closed. 1.0.8 adds a single re-evaluation of the same offer. |
| Platform identification | **PASS** | the OCR source window belongs to `com.ubercab.driver` |
| Actual button bounding box | **PASS** | `boundsSource=button [66,2169][1014,2284]` from pixels |
| Green target alignment | **PASS** | screenshots at 08:39, 08:52, 09:20 and 09:28 show the box exactly on Match. In 1.0.9 it clears when the card goes (09:20). |
| No notification-button acceptance | **PASS** | the alert offers "Open Uber" / "Details" only (CODE + screenshots) |
| Duplicate protection | **PASS** | 09:20:10 and 09:28:11: the same offer was seen again and no second tap was sent (`claimed=false`) |
| Offer expiration handling | **PASS** | 21:27:03: the offer moved or went before the tap, so it was cancelled (`failed_offer_not_stable_or_gone`) |
| Phone-call safety | **FAIL** | 09:36:00: a tap was dispatched during an active call. It reached no app window, but no call gate exists (G1/G2). |
| Automatic acceptance | **BLOCKED** | 0/11. The tap is delivered to Uber's window and Uber ignores it. |
| Manual acceptance result | **Driver-reported, not captured** | the driver reports that a finger tap on Match accepts. No independent capture yet. |

## Classification (Phase 6)
**3. Blocked by Android or platform restrictions.** Automatic acceptance is not legitimately possible.

**Workflow to ship: 2. manual confirmation only.** That means:
- detection;
- fare and pickup filter;
- a green highlight on the real Match button;
- a heads-up alert;
- the driver taps;
- independent verification of the result.

**4. An official Uber integration** would be the only route to genuine automation. No public driver-side API for this exists.
