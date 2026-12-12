# Execution Pipeline Audit (per platform)

| Stage | Rapido | Uber | Ola |
|---|---|---|---|
| Genuine offer identification | a11y tree card (`FareExtractor.looksLikeOffer`) | `UberOrderDetectionEngine` (+OCR) | a11y/OCR (`looksLikeOffer`) |
| Shared eligibility | `OfferEvaluator` (shared; Rapido limits via `PlatformLimits`) | same | same |
| Unique offer identity | `OfferIdentity` k1 + `OfferDedupePolicy` | same | same |
| Action target | `Accept` → CONFIRM, exactly one (`ActionTargetSelector`) | `Match`/`Confirm` | `Accept`/`Confirm` |
| Freshness | `DispatchFreshnessPolicy` (100 ms), expired signals | same | same |
| Preference | master ∧ selected ∧ `rapido_auto_accept_enabled` | master ∧ selected ∧ `uber_…` | master ∧ selected ∧ `ola_…` |
| Authorization | **BLOCKED**: `ComplianceGate` false | **BLOCKED**: gate false; also MANUAL_ONLY | **BLOCKED**: gate false |
| Action result | `simulated_not_executed:blocked_by_compliance_gate` | same | same |
| Independent confirmation | `AcceptanceConfirmationPolicy` (Rapido in-order phrases) | Uber phrases | Ola phrases |

**Authorized interfaces:** none documented for any of the three platforms. No public driver API for automated acceptance. Rapido Captain offers its own in-app "Auto Accept". Uber accessibility taps are ignored by Uber (REAL DEVICE 2026-12-11), and ShyBlack does not bypass that. Execution therefore remains **BLOCKED** for all three. No hidden APIs, injected input or security bypasses were added.
