# Ola: Feasibility and Audit

Packages assumed: `com.olacabs.driver`, `com.olacabs.oladriver` (`RidePlatform.kt`,
manifest `<queries>`). **Neither package has been observed on any device.**

## 1. Evidence

| Item | Count | Source |
|---|---|---|
| Ola `detect` lines (any report/evidence) | **0** | grep over `reports/`, `evidence/` |
| Ola dispatches | **0** | same |
| Ola verifications | **0** | same |
| Ola account status | "under review" | known-issues N11 |

## 2. Implementation audit (CODE only)

Ola has **no platform-specific logic** except one list of confirmation phrases
(`AcceptanceConfirmationPolicy.kt:43`: "arrived", "start trip", "enter otp", "go to pickup").
Everything else runs through the generic Rapido-shaped path: `FareExtractor.looksLikeOffer`
with Ola keywords, the generic pickup rules (pair inference **disabled** for Ola,
`OfferEvaluator.kt:44-45`, so Ola needs a *labelled* pickup distance), and the generic accept
allowlist. Whether Ola's accept control is a node, a swipe, or an overlay is unknown.

| Aspect | Status |
|---|---|
| Package attribution | Unverified (names not confirmed on a device) |
| Detection / parsing | Unverified; UNIT tests use synthetic text only |
| Pickup | Likely unreadable unless Ola labels it ("pickup 1.2 km") → fail closed |
| Accept target / interaction type | Unknown |
| Verification phrases | Guessed, not captured |
| Terms | Not found in this audit (external dependency) |

## 3. Observation D

"Automatic acceptance was expected" for Ola. Today it **cannot be claimed or even
assessed**. The Settings dialog text ("ShyBlack will tap Accept or Confirm on eligible Rapido
and Ola offers", `settings_page.dart`) promises behaviour that has never been observed.
**FIX: the disclosure should say Ola is unverified.**

## 4. Verdict

All Ola stages **BLOCKED: no evidence** (requires an active Ola driver account and a live
offer session, with explicit per-session authorization for any tap).
