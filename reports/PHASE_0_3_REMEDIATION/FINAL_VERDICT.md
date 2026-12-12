# Final verdict: Phases 0–3

Date: 2026-12-12. Evidence level: **UNIT** + debug build. No device.

| Phase | Verdict | Basis |
|---|---|---|
| 0 Second-device evidence | **BLOCKED** | Second phone unavailable; `adb devices` empty. No results fabricated. The exact procedure, fields and decision table are in DEVICE_EVIDENCE_TEMPLATE.md |
| 1 Truthful outcome UI | **PASS (UNIT)** | One canonical `OfferOutcome` feeds dashboard, history, monitoring and export. Eligible, blocked, dispatched, delivered, unknown and verified are distinct. No "Verified by Uber". Manual reports cannot downgrade native states (S1). 274/274 Flutter tests |
| 2 Reason propagation | **PASS (UNIT)** | Pickup, decision code, gate, dispatch, mode, stage, reason, method and verification source/result/evidence cross the bridge and persist (schema v6, additive). Shared fixtures pin both sides. 351/351 Kotlin tests |
| 3 Privacy-safe export | **PASS (UNIT)** | Allow-list builder, scrub-before-strip, leak gate before Share; tested against hostile synthetic data |

**Release readiness: not claimed.** Unit tests passing does not make this release-ready. Before that:

1. Run the new build on the developer's moto g57 and check the outcome labels against logcat (REAL DEVICE).
2. Inspect one real export.
3. Run Phase 0 on the second user's phone.

What changed for that user: their next run can tell which hypothesis is true. The History sheet now shows "Auto-accept decision: Pickup distance not readable", "Tap blocked: another ride app was in front", "Auto-accept is off" and so on, where it used to show "Awaiting driver". The root cause itself is **still undetermined**.

Per the mission, work stops here. No AccessibilityService refactoring or platform-adapter expansion has started.
