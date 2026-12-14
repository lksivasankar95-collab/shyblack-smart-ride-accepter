# Safety Regression Report

## Protected controls — unchanged (verified by diff)

`git diff` shows **no change** to:
* `lib/core/compliance.dart`
* `android/.../platform/` (including `ComplianceGate.kt`, `PLATFORM_ACCEPTANCE_AUTHORIZED`)
* `android/.../database/DetectionStore.kt`

| Control | Status |
|---|---|
| ComplianceGate / platform authorization | Unchanged |
| `productionAutoAcceptEnabled` / `automaticAcceptanceEnabled` default OFF, forced OFF on update/boot | Unchanged (receiver only gained a journal write *after* the forced-off) |
| `realPlatformActionsAllowed`, Test Mode defaults | Unchanged |
| Payment / UPI / secure-app protection | Unchanged. The off-main reader reads only the tapped platform's own windows; OCR still refuses while a secure app is active (`ocrRegion` unchanged) |
| Phone-call protection | Unchanged |
| Foreground / dispatch authorization (`DispatchAuthorizationPolicy`, `isDispatchAuthorized`) | Unchanged; Fix 2 is entirely after the tap |
| Duplicate-action protection (single-flight, held claims) | Unchanged semantics: `verify_timeout`/`verify_superseded` start with `verify_` and therefore **hold** the claim (tested); only FAILED releases, as before |
| Missing distance / ambiguous fare fail closed | Unchanged (no detection or decision code touched) |
| ShyBlack's own windows never analysed | Off-main reader skips `isSelfPackage`; root package must equal the tapped platform |

## Honesty rules

* A timeout is recorded as `acceptanceUnverified` + `verify_timeout`, never accepted (tested in
  Kotlin and Dart).
* A superseded check is recorded as "result unknown", never accepted or failed.
* A History merge cannot set an accepted state or `native-verified` (tested).

## Privacy

* The journal stores only allowlisted short tokens. Screen text, failure phrases, names, phone
  numbers and addresses are rejected (tested).
* The export replaces offer ids with aliases, converts times to ISO, and passes
  `DiagnosticsRedactor.findLeaks` (tested).

## Actions during this phase

* No real platform action. No taps, no `adb input`, no `uiautomator`.
* Only read-only `adb` queries: package version, accessibility setting, process id, focus and
  call state.
* The app was not installed, uninstalled or cleared; no settings were changed; no signing key was
  changed (the existing QA keystore was used for the release build). Nothing was committed or pushed.

## New risks introduced (and mitigations)

| Risk | Mitigation |
|---|---|
| Accessibility reads on a background thread | Reader touches no main-thread state; errors fall back to the original main path; the `destroyed` guard; one thread |
| Journal disk I/O | Separate daemon thread, bounded queue, never throws, ≤ 512 KiB |
| Late visible-window polling | Bounded at 20 s; ≤ 6 OCR (tested) |
