# Final verdict: three independent Uber auto-accept approaches

## **All three BLOCKED.** No authorized technical route to accept Uber offers automatically exists today on this device and app version (Uber Driver 4.609.10002, Android API 37).

| Requirement | Status |
|---|---|
| 1. Detect a genuine Uber offer | **Met** (REAL DEVICE, OCR; 30/30 sightings 2026-12-14) |
| 2. Apply all ShyBlack filters | **Met** (fare, pickup fail-closed, entitlement, ComplianceGate, single-flight) |
| 3. Authorized platform interaction | **Not available** (all 3 approaches blocked) |
| 4. Uber confirms acceptance | **Not achieved** (0 confirmations ever) |
| 5. Persist the confirmed result | Implemented (CONFIRMED is recorded only on platform text), but nothing to persist |

## Exactly what is missing
1. **An official Uber capability:** a driver dispatch API with an "accept offer" operation and a scope for third parties. The Driver API has only read-only profile, payments and trip-history scopes, behind limited access.
2. **Or** Uber exposing the offer card's Match control to non-tool accessibility services. Today the card window gives ShyBlack no root, or 18 characters of tree.
3. **Or** an Uber-posted offer notification with an accept action that Uber permits third parties to use. Today offers are an overlay with no notification.

Each requires Uber. The only legitimate path forward is to ask Uber for partner access (the "apply for access" link on the Drivers API page), which in its current documented form would still not cover acceptance.

## Product consequence
Keep Uber in **detect-and-notify** mode: ShyBlack shows the fare and pickup, and the driver taps Match. UC1 already stops futile Uber taps. No fourth gesture variant is proposed.

## Changes
- Production code: **none**.
- New: `reports/UBER_THREE_APPROACH_INVESTIGATION/` (5 files).
- Not committed or pushed. No input sent to the phone, no PendingIntent invoked, no API called.
