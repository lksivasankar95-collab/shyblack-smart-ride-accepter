# Rapido Configuration (isolated)

Code: `platform/RapidoConfig.kt` (`RapidoConfig`, `PlatformLimits`) and `DetectionStore.loadRapidoConfig`. UNIT-tested in `RapidoAcceptanceFixTest`.

| Setting | Source | Default | Configurable now? |
|---|---|---|---|
| rapidoEnabled | Existing platform toggle (`enabled_platforms` contains `rapido`) | follows Platform selection | **Yes** (app: Platform selection) |
| rapidoAutoAcceptEnabled | pref `rapido_auto_accept_enabled` | **false** | **No.** No UI or intent sets it, on purpose. Even if true, dispatch also needs the global production switch **and** `ComplianceGate` (false) |
| rapidoMinimumFare | pref `rapido_minimum_fare_paise` | **₹50 (5000 paise)** | Debug builds only: `adb shell am start -n com.shyblack.shyblack_smart_ride_accepter/.MainActivity --el rapido_minimum_fare_paise 5000`. No in-app UI yet |
| rapidoMaximumPickupDistance | pref `rapido_max_pickup_km` | **2.0 km** | Debug builds only: `--es rapido_max_pickup_km 2.0`. No in-app UI yet |
| rapidoDuplicateProtection | constant | **ON** | No. It is a safety property and cannot be turned off |
| rapidoAcceptanceConfirmationRequired | constant | **REQUIRED** | No. "Accepted" only from Rapido's own in-order screen |

Invalid stored values (≤ 0, NaN, > ₹10,000, > 50 km) fall back to the defaults.

## Isolation guarantees (UNIT: `rapidoLimitsNeverReachUberOrOla`, `rapidoNeedsItsOwnOptInAndToBeEnabled`)
- `PlatformLimits.forPlatform` returns the **global** minimum fare and pickup limit unchanged for Uber and Ola.
- `PlatformLimits.productionFlag` returns the global production flag unchanged for Uber and Ola. For Rapido it is `global && rapidoEnabled && rapidoAutoAcceptEnabled`.
- The Rapido-only behaviours (R1 exit-frame skip, R2 fare guard, target diagnostics) check `platform == RAPIDO`.

## Visible behaviour change (intentional, owner decision ₹50)
The Rapido minimum is now **₹50**, while the app's global minimum (used by Uber and Ola) is still **₹42** on the test phone. Rapido offers from ₹42.00 to ₹49.99 are now **ignored**. The Flutter "Fare settings" screen still shows the global ₹42 and does not yet show the Rapido values; this is a known UI gap, not fixed here because of scope.

> **Update 2026-12-12 (AUTO_ACCEPT_MASTER):** `rapidoAutoAcceptEnabled` is now set from the in-app Settings switch "Rapido auto-accept" (preference only; execution still blocked by ComplianceGate). See `reports/AUTO_ACCEPT_MASTER/CONFIGURATION_IMPLEMENTATION.md`.

> **Superseded 2026-12-12:** per-platform auto-accept flags were removed at the owner's request. See `CORRECTION_ORIGINAL_FLAG.md`.
