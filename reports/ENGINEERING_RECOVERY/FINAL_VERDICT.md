# Final Verdict: Engineering Recovery (Detection + Acceptance)

**DEBUG BUILD, NOT RELEASE.** Device: moto g57 power, Android 17. Date: 2026-12-12.
**No real platform action was sent during this task.** Test mode was ON and real actions false throughout. Production auto-accept is OFF after the update, which the owner approved.

## Verdicts

| Area | Verdict | Label |
|---|---|---|
| "not-visible-ride-window" | **Root-caused**: 99.97 % idle Uber/Rapido floating bubbles (no text), correctly ignored but mislabelled. Precise reasons are now logged (0 old-label lines on the fixed build; 4,631 on the old build) | REAL DEVICE + UNIT |
| Detection pipeline stages 1–10 | **PASS**: 13 natural offers (12 Rapido, 1 Uber via OCR) | REAL DEVICE |
| Stages 11–12 (persist, Flutter) under test mode (O1) | **FAIL before → PASS after**: 0/8 → 5/5 offers in the Flutter DB | REAL DEVICE |
| Duplicate offer records (D1 identity) | **PASS after fix**: 8 sightings → 1 record; distinct same-fare offers kept apart on both sides | REAL DEVICE + UNIT |
| One offer → at most one action attempt (single-flight) | **Implemented, UNIT PASS**; refusal on the device **NOT VERIFIED** (needs a real tap) | UNIT |
| Action safety gate | **PASS**: every eligible offer `blocked_by_safety_gate`; 0 dispatches | REAL DEVICE |
| Outcome vocabulary (TAP_SENT / CONFIRMED / REJECTED / TIMED_OUT / UNKNOWN) | **Present**; attempts never counted as accepted; ShyBlack's own windows are never read | CODE + UNIT |
| Independent platform confirmation | Software verification of the platform's UI only. **No server-side confirmation exists** | — |
| Automated acceptance, Rapido / Uber / Ola | **BLOCKED**: no platform authorization in evidence (Uber also technically ignores taps) | — |
| Force-stop recovery | Truthful state PASS (earlier); needs the user to re-enable a11y | REAL DEVICE (earlier) |
| Reboot recovery | **BLOCKED** (PIN; needs a genuine user unlock) | — |
| Instagram foreground | **BLOCKED** (not installed) | — |
| Screen off ≥ 10 min | **BLOCKED / NOT VERIFIED** (earlier: needs unplugged) | — |
| Ola | **NOT VERIFIED** (0 observations) | — |

## Tests

Flutter analyze clean · Flutter **286/286** · Kotlin **393/393** · debug APK built (`ed137d41…`).

## Files changed by this recovery

**Kotlin:**
- `accessibility/ShyBlackAccessibilityService.kt` (guard wiring, identity call, O1, DR1 reasons, DR2 root bounds, U4 call sites)
- `accessibility/ActionSingleFlightGuard.kt` (wired header, `OfferActionKey` = platform + fare, `ActionClaimCodec`)
- `accessibility/WindowInspectionPolicy.kt` (`Verdict`, `decide`)
- `accessibility/ActionLabelPolicy.kt` (`labelForNode`)
- `database/OfferIdentity.kt` (`forDetection`)
- `database/OfferDedupePolicy.kt` (pickup compatibility)
- `database/DetectionStore.kt` (pickup through the dedupe paths, test-result `dedupeKey`/`pickupKm`, `actionClaimStore`)

**Dart:** `lib/data/repositories/sqlite_ride_offer_repository.dart` (pickup rule in `insertIfNew`).

**Tests:** `DuplicateTapIncidentTest.kt`, `WindowInspectionPolicyTest.kt`, `ActionLabelPolicyTest.kt`, `test/duplicate_tap_incident_test.dart`.

**Docs:** `.claude/skills/project-audit/references/known-issues.md`, `reports/ENGINEERING_RECOVERY/*`.

The same commit also includes the **previously uncommitted 2026-12-12 work** from four earlier sessions:
- Phase 0–3 remediation;
- duplicate-tap investigation;
- all-app/background;
- their reports and logs.

Those changes were already installed on the device and are described in their own report folders. `reports/INDUSTRY_BENCHMARK/logs/phase5_logcat.txt` (210 appended system input lines) is intentionally **not** committed.

## Unresolved / decisions for the owner

1. **ComplianceGate is `true`** (owner decision of 2026-12-11), while no platform authorization exists. Set it to `false` to hard-disable automated taps in the build. Your call; not changed silently.
2. **Settings changed on the phone around 18:19 (not by the operator):** minimum fare ₹50 → ₹42, and auto-accept was turned on (then forced OFF by the update). Please confirm that ₹42 is intended.
3. Device proof that the guard refuses a second real tap needs an authorized real tap.
4. Open: S3 (by design, existing test), F2, N2 (pickup not shown in UI), U5, `markDispatched` not wired, Ola unverified.


## Addendum 2026-12-12 (later): compliance gate OFF by owner decision

See `COMPLIANCE_GATE_OFF_ADDENDUM.md`. `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` (build-level hard block). **Rapido, Uber and Ola are manual-only. Automated acceptance is NOT production-ready.**
- REAL DEVICE: eligible offers now log `simulated_not_executed:blocked_by_compliance_gate`, with 0 dispatches.
- Tests: Flutter 290/290, Kotlin 403/403.
- The minimum fare is **still ₹42 on the device**; the ₹50 restore is BLOCKED (the phone was in live use).
