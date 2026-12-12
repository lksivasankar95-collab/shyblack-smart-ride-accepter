# Platform Compatibility Matrix

One device only (moto g57 power, Android 17). No result is generalised across platforms or devices.
Labels: REAL DEVICE (this session), REAL DEVICE (earlier) = same phone, earlier 2026-12-12/11 sessions, UNIT, NOT VERIFIED, BLOCKED.

| Capability | Rapido (`com.rapido.rider`) | Uber (`com.ubercab.driver`) | Ola |
|---|---|---|---|
| Package detection | **PASS** REAL DEVICE | **PASS** REAL DEVICE | **NOT VERIFIED** (0 observations; account under review) |
| Offer window accessibility | **PASS**: the card exposes node text and a clickable `CONFIRM` node | **FAIL (external)**: the card is an `APPLICATION_OVERLAY` with no a11y text (N4) | NOT VERIFIED |
| Offer detection | **PASS**: 12 natural offers this session (7 pre-fix, 5 fixed build) | **PASS via OCR**: 18:18:55 this session; V4 earlier with WhatsApp/YouTube in front | NOT VERIFIED |
| Parsing (fare, pickup) | **PASS** (decision-consistent, 12/12; pickup from `pair_order`). Screen-level accuracy NOT VERIFIED (no screenshots) | **PARTIAL**: fare read by OCR; one earlier offer had pickup extraction fail (V4, fail-closed) | NOT VERIFIED |
| Eligibility | **PASS** 12/12 | **PASS** 1/1 this session (rejected: pickup 2.4 > 2.0) | NOT VERIFIED (UNIT only) |
| Duplicate prevention | **PASS** on the fixed build (REAL DEVICE): 8 sightings → 1 record; same fare with different pickup → 2 records | UNIT only on the fixed build (Uber key unchanged) | UNIT |
| Authorized action capability | **BLOCKED (no platform authorization in evidence)**. Technically: node click works (REAL DEVICE earlier: 9 taps, 5 accepted by Rapido). The duplicate-tap defect is fixed (UNIT); refusal is not device-verified | **BLOCKED**: no authorization, and Uber ignores automated taps (0/17, REAL DEVICE earlier). Fixed MANUAL in code. **Not bypassed** | **BLOCKED / NOT VERIFIED** |
| Independent platform confirmation | Software-verified only (OCR of Rapido's in-order screen; 3 CONFIRMED earlier, 0 false). No server-side confirmation API | None (taps ignored) | NOT VERIFIED |
| Legitimate user-confirmation workflow | **AVAILABLE**: eligible-offer notification ("Open Rapido") + green highlight on the real CONFIRM control (MANUAL mode); the driver taps | **AVAILABLE** (same, Uber is MANUAL-only); highlight observed live earlier (N12) | Available in code; NOT VERIFIED |
| Known restrictions | Card shows over the keyguard; its in-order screen does not (N18). English + one Tamil token only (U5) | Ignores a11y-service input (likely `accessibilityDataSensitive`, unproven) | Account under review |

## Automated acceptance classification

**BLOCKED for all three platforms** under this task's rule ("if a platform does not authorize automated acceptance, mark it UNSUPPORTED/BLOCKED"):
- No platform authorization was found or provided.
- The build-level `ComplianceGate` is still `true` because of the owner's 2026-12-11 decision. Runtime state now: test mode ON, production auto-accept OFF.
- Turning the gate back to `false` is an owner decision, listed in `FINAL_VERDICT.md`.


## Addendum 2026-12-12 (later): all platforms manual-only

| | Rapido | Uber | Ola |
|---|---|---|---|
| Interaction mode (shipped build) | **MANUAL only** (gate off) | **MANUAL only** | **MANUAL only** |
| Automated acceptance | **BLOCKED at build level** (`ComplianceGate` = false); no setting can enable it | **BLOCKED** | **BLOCKED** |
| Driver workflow | Notification + green highlight; the driver taps | Same | Same (NOT VERIFIED) |

Re-enable only with documented platform authorization. See `COMPLIANCE_GATE_OFF_ADDENDUM.md`.
