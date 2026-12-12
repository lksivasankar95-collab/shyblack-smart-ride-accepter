# Uber: Feasibility and Audit

Package: `com.ubercab.driver` (observed). Rider app `com.ubercab` is never attributed.

## 1. Observation C: "TAP MATCH YOURSELF"

Correct behaviour of the current build, not a defect. `PlatformInteractionPolicy.MANUAL_ONLY
= {UBER}`, and `requestDriverHighlight` (svc:2291-2310) renders
`TAP <label> YOURSELF (Uber: manual only)`. It conflicts with the stated product requirement
because the requirement cannot currently be met without a bypass (below).

The same overlay shows `TAP <label> YOURSELF (auto-accept off)` for **Rapido/Ola** when native
auto-accept is OFF. That makes it a cheap discriminator for the external-user case: if they
saw it on Rapido, native auto-accept was OFF.

## 2. Feasibility

| Question | Answer | Evidence |
|---|---|---|
| Can ShyBlack find the Match control? | Yes, by OCR only: Uber's offer card is an `APPLICATION_OVERLAY` window with no accessibility text/actions. | known-issues N4; `reports/UBER_INPUT_INVESTIGATION/` |
| Does Android deliver the tap? | Yes: `input_interaction` shows delivery to Uber's window. | REAL DEVICE 08:52, 09:20, 09:28 |
| Does Uber act on it? | **No: 0 of 17 unique gesture dispatches led to acceptance** (verification STILL_OFFERING via OCR). | REAL DEVICE logs, de-duplicated |
| Likely mechanism | Android 16+ `accessibilityDataSensitive` (or `filterTouchesWhenObscured`) denies non-`isAccessibilityTool` services, or an equivalent in-app check. Unconfirmed: Uber's code is not inspectable. | Android Developers Blog, Dec 2025; device is Android 17 |
| Bypass options | Falsely declaring `isAccessibilityTool`, synthetic input injection, overlays that relay touches: **all refused** (Play Protect blocks false tool declarations; they also defeat a platform security control). | mission rules; Google Play policy |
| Terms | Uber's community guidelines say not to let someone else accept requests through the driver's account unless expressly permitted. Automated acceptance by a third-party app is very likely outside that. | uber.com community guidelines |
| Official route | None known. An Uber-approved integration would be needed. | — |

## 3. Implementation audit

| Aspect | Status | Notes |
|---|---|---|
| Detection | PASS (1 device): 85 unique `detect` lines | `UberOrderDetectionEngine` |
| Parsing | PASS (UNIT + REAL DEVICE); dedicated engine, promo/per-km exclusion | `UberOrderDetectionEngineTest` |
| Target identification | PASS (OCR + `MatchButtonBounds`, settle re-check) | N8, N13 |
| Automatic execution | **BLOCKED (external)** | 0/17 |
| Driver assistance | Works: green highlight + notification | N12 |
| Dashboard copy | **FIX**: "Accepted — Verified by Uber" (`dashboard_page.dart:408`) though no Uber auto-accept exists | L7 |

## 4. Verdict

Detection PASS (1 device) · Parsing PASS · Target PASS · Authorized execution **BLOCKED
(external platform protection)** · Product requirement "Uber auto-accept" **not achievable
without Uber's permission**. Recommend the product requirement is restated as "Uber:
detect, filter and highlight; driver taps".
