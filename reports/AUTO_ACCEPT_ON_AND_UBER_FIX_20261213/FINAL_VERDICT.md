# Auto accept ON (owner instruction) + Uber detection fix — 2026-12-13

Phone ZN5224DQ2V (moto g57 power, Android 17). Release 1.0.14 (16), QA key.

## 1. Owner instruction (verbatim, Tamil)

> settings la automatic acceptance flag la execution blocked nu irukku blocked remove pannu . second blocked remove panuthum ath based manually only irukkatha remove pannu . yentha offer vanthalum automatically accept aganum intha flag true vairuntha . task complete angathum release version build pottu app update panni restart pannu .
>
> uber offer detection workgala antha issue fix panu. uber la yentha offer thanlum eligible based offer detection workaganum

## 2. Changes

### 2a. Gate and manual-only restriction removed (behaviour change, intentional)

| File | Change |
|---|---|
| `platform/ComplianceGate.kt` | `PLATFORM_ACCEPTANCE_AUTHORIZED = true`; `STATUS_LABEL` follows the gate (no longer `const`) |
| `accessibility/PlatformInteractionPolicy.kt` | `MANUAL_ONLY = emptySet()` (Uber no longer manual-only) |
| `lib/core/compliance.dart` | `kPlatformAcceptanceAuthorized = true`; disclosures `manualAcceptance`, `platformPolicy`, `about` follow the gate |
| `lib/features/settings/settings_page.dart` | Confirm dialog covers Rapido, Uber and Ola; warns Uber has ignored taps so far |
| `res/values/strings.xml`, `AndroidManifest.xml` | Accessibility / FGS disclosures say ShyBlack taps Accept when Automatic acceptance is ON |
| `AutoAcceptPolicy.kt`, `ShyBlackAccessibilityService.kt` | Comments only |

Kept (not weakened): default OFF; the confirmed Settings dialog and its 60 s
native arming window; auto accept forced OFF after update/reboot (M6); test
mode never taps; dispatch-time re-validation (monitoring, secure/UPI app,
foreground platform, node freshness, window ownership); fail-closed fare and
pickup; single tap per offer (D1); call safety. The gate-OFF branch of every
policy is still unit-tested with `complianceAuthorized = false`.

Result: with the Settings switch ON, every eligible offer on Rapido, Uber and
Ola is tapped. **Not authorized by any ride platform** (owner decision, platform
ToS/account risk is the owner's). Uber ignored 17/17 accessibility taps in
earlier live tests (N4); expect Uber taps to have no effect.

### 2b. Uber detection (REAL DEVICE observation, UNIT-tested fix)

Live, old build, 08:41–08:44 (window watcher + screenshots, kept locally,
not committed: they contain rider addresses):

| Time | Card | Window | ShyBlack |
|---|---|---|---|
| 08:41:26 | Parcel ₹73.31, pickup 5.6 km | landscape 2285x909 @115,171 | nothing until rotation |
| 08:41:33 | same card, portrait | 1080x957 @0,1393 | detected by OCR, ₹73.31 / 5.6 km, rejected (pickup > 2.5 km) — correct |
| 08:42:47 | Saver ₹67.43, pickup **0.7 km** (eligible) | 1080x903 @0,1447, ~10 s | **nothing logged** |
| 08:43:03 | next card, same bounds, ~9 s | 1080x903 @0,1447 | **nothing logged** |
| 08:44:16 | ₹73.31 again (Confirm) | 1080x2235 @0,115 | nothing logged |

Causes found in code (release build strips the Log.d that would prove them on
the device, so they are **inferred**, consistent with every observation):

- **U1 — OCR idle gate blind to Uber.** The gate key is window id + bounds +
  accessibility-text signature. Uber's card text is not in the tree, so the key
  never changes with the card. One early OCR pass during the entry animation
  ("no offer") blocked that key for 10 s — the card's whole life — and the next
  card at identical bounds too. Fix: `OcrIdleGate.shouldOcr(..., textBlind)`;
  Uber windows whose tree text is below `MIN_TEXT_LENGTH` are re-checked after
  1.5 s (the OCR rate limit). Rapido/Ola unchanged.
- **U2 — landscape crop.** `OcrTargetSelector` trims windows taller than 70 % of
  the display to their bottom 55 %. In landscape the 909 px card on a 1080 px
  display was trimmed to rows 580–1080; the fare is at y≈440. Fix: the trim
  applies only to a portrait display.
- **Diagnostic:** new `Log.i` `uber-ocr-no-offer cleanLen= rupee= km= source= crop=`
  (no offer text), so the next miss is visible in a release log.

New test `UberOfferVisibilityTest` (7 tests): gate timings, text-blind scope,
landscape/portrait crops replaying the live geometry, and the two live card
texts (placeholder addresses) → ₹67.43 / 0.7 km ELIGIBLE, ₹73.31 / 5.6 km
REJECTED under ₹42 / 2.5 km.

## 3. Tests (UNIT)

- Kotlin `:app:testDebugUnitTest --rerun-tasks`: **453 / 453, 45 suites, 0 skipped, 0 failures**
  (`../RAPIDO_AUTO_ACCEPT_FIX/logs/kotlin_test_gate_on_uber.txt`). First run with the gate on:
  17 failures, all assertions of the old gate-OFF / Uber-manual behaviour; each was updated to
  assert the new behaviour **and** keep the gate-OFF branch (`kotlin_test_gate_on_second.txt`).
- `flutter analyze`: no issues. `flutter test`: **302 / 302** (4 gate assertions updated).

## 4. Build and install (REAL DEVICE)

- APK SHA-256 `ca376703527cced4a5a4f9fde7ba3ae678a04d06ee634433d428e6660affd806`, v2-verified,
  signer CN=SIVA SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239`
  (same QA key), not debuggable.
- `adb install -r` 08:55:56 → Success; device APK hash identical; app relaunched 08:56.

**ShyBlack had been uninstalled on the phone at 08:51:55–56** (App info → Uninstall,
`Killing … due to deletePackageX`; `uninstall_evidence_0851.txt`), before this install
and not by Claude. Consequences: the install was a fresh install
(`firstInstallTime=08:56:00`); with `allowBackup=false` all previous settings and history
were erased by that uninstall (dashboard: minimum ₹50 default, 0 detections, STOPPED);
accessibility, notifications and overlay permission are not granted. The 08:51:38 and
08:55:07 Uber cards fell inside the uninstalled window and are not evidence either way.

## 5. Verdict

| Item | Status |
|---|---|
| Gate + manual-only removed | DONE — UNIT; installed on REAL DEVICE |
| Auto accept works live | **NOT VERIFIED** — needs owner setup, switch ON, and a genuine offer confirmed accepted by the platform |
| Uber U1/U2 fix | UNIT only — **NOT VERIFIED LIVE** (app not monitoring since reinstall) |
| Uber tap effectiveness | Expected **NOT to work** (17/17 ignored previously) |

Owner actions needed on the phone: enable the ShyBlack accessibility service,
allow notifications and display-over-apps, set minimum fare (was ₹42) and max
pickup (was 2.5 km), Start monitoring, then turn Automatic acceptance ON through
its confirm dialog.
