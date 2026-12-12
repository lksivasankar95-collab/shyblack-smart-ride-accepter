# Final Engineering Verdict

Commit `6102402`, version 1.0.14+16, audited 2026-12-12. Evidence scope: source code, 339
Kotlin + 134 Dart unit tests (all passing), and REAL DEVICE logs/screenshots from one phone
(moto g57 power, Android 17 / API 37). The external user's phone: REPORTED only, no artifacts.

| Item | Verdict | Basis |
|---|---|---|
| **Existing architecture** | **PARTIALLY CORRECT** | Pure policy layer and safety gates are sound and tested (`accessibility/*Policy.kt`, `AcceptanceLifecycle.kt`; 339 UNIT). Orchestration is a 3 584-line untested service; no platform adapters; lossy bridge (L1–L4); UI misstates outcomes (L5–L8, S1). `KEEP_FIX_REDESIGN_MISSING.md` |
| **Detection engine** | **PASS** (Rapido, Uber on 1 device) / **BLOCKED** (Ola, no evidence) | REAL DEVICE: 20 Rapido, 85 Uber unique `detect` lines; Ola 0. External device: detection reported working |
| **Parsing engine** | **PASS** (UNIT + 1 device, English) | `FareExtractorTest`, `UberOrderDetectionEngineTest`, `PickupDistancePolicyTest`, `RapidoOfferCardTest`; live fares/pickups correct in PLATFORM_AWARE_FIXES. Not evidenced for other languages or layouts. Confidence uncalibrated (`OCR_RELIABILITY_AUDIT.md`) |
| **Eligibility engine** | **PASS** (logic) | `OfferEvaluator.kt:53-58`, `AutoAcceptPolicy.kt:80`: fail-closed and UNIT-tested. Presentation of eligibility is defective (L8), which is a UI FIX, not an engine failure |
| **Platform adapters** | **FAIL** | No production adapter abstraction (`RidePlatform.kt` is config only; platform branches in svc / `OfferEvaluator` / `AcceptanceConfirmationPolicy`); Dart adapters are Detection-Lab-only; Ola has one platform-specific line |
| **Authorized execution** | Rapido **PASS on 1 device only** (5/9 taps accepted; 4 lost to competing captains) · Uber **BLOCKED (external)** (0/17) · Ola **BLOCKED (no evidence)** · External device **FAIL (REPORTED)** | `RAPIDO_FEASIBILITY_AND_AUDIT.md`, `UBER_…`, `OLA_…` |
| **Acceptance verification** | **PASS for precision; FAIL for coverage** → overall **FAIL** for multi-device use | 0 false CONFIRMED (REAL DEVICE). Rapido CONFIRMED only through OCR (API ≥30), English phrases only; S1 lets the UI downgrade verified rows; S3 can mark a success FAILED |
| **Device compatibility** | **FAIL** (one device tested; second device failed, REPORTED) · cause **BLOCKED** pending evidence | `DEVICE_COMPATIBILITY_AUDIT.md`; no device identity or capability reporting in code |
| **Release readiness** | **FAIL** | Misleading UI states, no diagnostics export, single-device evidence, unresolved external dependencies (Play Accessibility policy, platform terms, Uber protection) |

## Explicit assumptions

1. The external user ran a 1.0.13/1.0.14 build with production auto-accept enabled through the
   dialog. The build number was not reported.
2. Rapido's behaviour on the dev phone (node click honoured) holds for the Rapido version
   installed then; Rapido may change it at any time.
3. The Uber mechanism (data-sensitive views or an equivalent check) is inferred, not proven.
4. Platform terms: only Uber's community-guideline text was found. Absence of Rapido/Ola text
   is not permission.
5. OEM behaviours in the risk register are general Android knowledge, not tested here.

## Single most important conclusion

The project's decision core is trustworthy. What it lacks is **truthful reporting and device
evidence**. Without changing a single decision rule, Phases 1–3 of the roadmap would have
made the external user's failure self-explaining. That work comes before any new automation.
