# Final 30-Minute Dual-Platform Validation

- Date: 2026-12-08 (IST)
- Window: **08:26:36 → 08:58:03** (≈31.5 minutes)
- Device: moto g57 power, Android 17 / API 37, serial `ZN5224DQ2V`
- Build: `com.shyblack.shyblack_smart_ride_accepter` 1.0.0 (versionCode 1)
  - Installed APK SHA-256 `2FA760B9CED87FBBE6A4CA3BE9B8593E66F8C1FBBDBCC042C1196DD3C7290782`
  - Signed with `CN=ShyBlack E2E` (cert SHA-256 `cbec7421…663a6`)
- Driver apps online: Uber `com.ubercab.driver` (**online**), Rapido `com.rapido.rider` (**ON DUTY**)
- Evidence: `evidence/dual_platform_20261208_081958/`

## Headline results
| Item | Result |
|---|---|
| Uber live detection | **PASS** (17 events, 15 unique, Rs 36.04–163.20) |
| Rapido live detection | **PASS after patch** (25 events, 16 unique, Rs 50–250) |
| Parallel monitoring | **PASS** (both windows inspected each tick; 42 detections total) |
| Latency | **PASS** (p50 203 ms, p95 413 ms, p99 730 ms, max 827 ms) |
| Acceptance dispatch | **NONE** (decision=false, dispatch=not_reached) |
| Acceptance confirmation | **NOT TESTED / BLOCKED** |
| Production auto accept | **OFF** |
| Real platform actions | **BLOCKED** |
| Resource usage | **PASS** (battery stable, PSS plateau ≈120–124 MB) |

## Key finding: Rapido was blocked by a package mismatch
Before this run the installed build monitored only `com.rapido.captain`, which is not installed.
The captain app on this device is `com.rapido.rider`. The mapping was patched
(`RidePlatform`, manifest `<queries>`, Dart `knownPackages`), tests updated, and the app rebuilt and
reinstalled in place (same signer). Real Rapido Captain offers were then detected immediately.

## Key finding: the auto-accept decision is unreachable in this build
Across **all 48** detection events (42 in-window + 6 pre-window), `pickupKm=null`. The auto-accept
policy requires a valid pickup distance, so `decision=false` for every offer. This is a fail-safe
behavior but means automated acceptance cannot be validated or produced by this build. Rapido also
never exposed a resolved accept-button target (`actionTarget=false`, 0/25).

## Detections
- Total detection events (logcat, 08:19–08:58): **48**
- In-window: **42** (Rapido 25, Uber 17); unique fingerprints: Rapido 16, Uber 15
- Persisted offer records ("Today" History): **34**, all `ELIGIBLE`, all `Awaiting driver`, ACCEPTED = 0
- Duplicates suppressed by fingerprint: in-window Rapido 8, Uber 9

## Safety
- Production auto accept was confirmed OFF before, during (switch `checked=false`) and after the
  window (persisted across relaunch).
- Diagnostics: `Real platform actions BLOCKED`, `Last dispatch not_reached`, `Safety gate not_reached`,
  `Auto Accept outcome PRODUCTION_OFF`.
- No offer reached a real platform action; nothing was accepted.

## Known issues / recommendations
1. **Pickup distance extraction is broken** for both Uber and Rapido (`pickupKm=null` always). Fix
   before relying on auto accept.
2. **Rapido accept-target resolution** never succeeds (`actionTarget=false`). Verify label/keyword
   matching against the current Rapido offer screen.
3. **Corrupted Indic keywords** in `RidePlatform` (mojibake `�` strings) — restore proper UTF-8
   Tamil/Hindi keywords or detection will degrade in non-English UI.
4. **Combined-package risk**: `com.rapido.rider` also serves rider (booking) mode. Confirm the
   captain-only signal before shipping this mapping; consider gating on captain-mode indicators.
5. **Service restarts 16/8** — inflated by reinstall/force-stops; monitor for stability on a clean run.
6. Acceptance must be validated only with explicit authorization and a controlled offer once bugs 1–2
   are fixed.

## Overall verdict
**Dual-platform live detection: PASS.** Uber and Rapido Captain offers were detected live and in
parallel over a ≥30-minute window with good latency and stable resources. **Acceptance: NOT TESTED**
— production auto accept was intentionally OFF, and the decision path is currently unreachable due to
missing pickup distance. No acceptance was attempted or confirmed.
