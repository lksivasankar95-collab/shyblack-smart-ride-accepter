# Safety & Platform Compliance Review (actual current code)

| Control | Current implementation | Value / behaviour |
|---|---|---|
| `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` | `android/.../platform/ComplianceGate.kt:22`, Dart mirror `kPlatformAcceptanceAuthorized` (`lib/core/compliance.dart`) | **`true`**. File comment: "RE-ENABLED 2026-12-13 by explicit owner instruction … **No ride platform has provided written authorization for this; the owner accepts that risk.**" |
| Production auto-accept switch (`automaticAcceptanceEnabled`) | Settings, confirmed dialog only (`AutoAcceptEnablePolicy`, `armAutomaticAcceptanceEnable`) | Default OFF; forced OFF after update/boot (observed `auto-accept-forced-off action=MY_PACKAGE_REPLACED` 07:50:26). Re-enabled by the owner ≈ 07:53 (tap at 07:53:57 `mode=auto`) |
| `productionEnabledFor(platform, …)` | `PlatformInteractionPolicy.kt:40` | `productionEnabled && autoSupported(platform, complianceAuthorized)` |
| `realPlatformActionsAllowed` / Test Mode | `DetectionStore.enableAutoAcceptTestMode` forces `false`; logs `testMode=false` today | Test mode cannot act |
| Platform-specific | Uber: UC1 stops taps after 3 STILL_OFFERING (Uber ignores injected taps); Rapido: node `ACTION_CLICK`; Ola: same pipeline, no live evidence | — |
| Accessibility action restrictions | Only `performAction(ACTION_CLICK)` on a node of the platform's own package, or a gesture (Uber), after re-validation. No root, no Shizuku, no ADB input, no private APIs | Verified in code |
| Pre-tap dynamic checks | see COMPLETE_PIPELINE_ANALYSIS.md stage 11 | Intact |

## Compliance verdict for automatic acceptance

By the rule given for this review — *"If a platform does not authorize automated acceptance, clearly
mark automatic acceptance as BLOCKED and recommend a compliant manual workflow"*:

* **Rapido: BLOCKED (no platform authorization).** Technically it works on this device (4
  CONFIRMED today), but Rapido has not authorized automated acceptance. It is enabled only because
  the owner chose to accept that risk (13 Dec).
* **Uber: BLOCKED** (no authorization, and Uber ignores the taps — `UBER_THREE_APPROACH_INVESTIGATION`).
* **Ola: BLOCKED** (no authorization; no device evidence).

**Compliant manual workflow (already in the app):** detection → fare/pickup filter →
eligible-offer notification + on-screen highlight (`manual-target`) → the driver taps Accept
themselves. Switching to it needs no code change: leave the Settings "Automatic acceptance"
switch OFF (the default after every update).

This review does **not** change the gate, the setting or any code; the decision stays with the
owner. No real platform action was sent during this review.
