# Security & Safety Audit

No P0 (critical security, safety or data-integrity) defect was found. Every protection below was
traced in code; "observed" items are also seen in REAL DEVICE logs.

| Protection | Implementation | Status |
|---|---|---|
| Platform authorization hard stop | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` checked in `executeAcceptAction` and gesture path before any click | Intact |
| Subscription enforcement | `EntitlementGate.isValid` (server-signed token, uid, session, boot count, monotonic age) at decision and inside `DispatchAuthorizationPolicy` immediately before the tap | Intact. Redundant 2nd call for notification text only (B5) — not a weakness |
| Production auto-accept default OFF; forced OFF after update/boot | `MonitoringRestartReceiver` → `auto-accept-forced-off action=MY_PACKAGE_REPLACED` | Observed 07:50:26 after install |
| Enabling only via confirmed dialog | `AutoAcceptEnablePolicy`, `armAutomaticAcceptanceEnable` | Intact (not changed by audit) |
| Test mode cannot act | `DetectionStore.enableAutoAcceptTestMode` forces `realPlatformActionsAllowed=false` | Intact |
| Operator/ADB controls debug-only | `OperatorControlPolicy` | Intact; installed build is release |
| Payment/UPI app protection | `SecureAppPolicy`, `enterSecureApp`, `isManualUpiProtectionActive` checked per event and pre-tap | Intact |
| Phone-call protection | `CallSafetyPolicy` — 3 checks (before claim, dispatch start, just before click) | Intact |
| Foreground / window ownership | `DispatchAuthorizationPolicy.foregroundConflicts`, `nodeMatchesPlatform`, `ConfirmationWindowPolicy` | Intact |
| Stale target | `actionNode.refresh()`, visible/enabled/clickable, label re-check, fare-less & exit frame holds | Intact; observed holds |
| Duplicate taps | `ActionSingleFlightGuard`, `ActionClaimLifecyclePolicy` (claim released only on FAILED or pre-tap block) | Intact; 0 duplicates observed |
| Fail closed on missing pickup / ambiguous fare | `PickupDistancePolicy`, `FareExtractor` | Intact; observed (`pickupStatus=EXTRACTION_FAILED` → rejected) |
| Own windows never analysed | `isSelfPackage` | Intact |
| Build signing | Release signed with QA cert SHA-256 `9a964a13…515239` (verified with apksigner on the 07:50 build) | Intact |
| Sensitive data in logs | Logcat lines carry numbers/enums only; new L3 line logs only a phrase from a fixed list | Intact |
| Sensitive data on disk (audit artefacts) | Screenshots with rider addresses and raw logcat are under `reports/**/screens/` and `reports/**/live_logcat*.txt` — both gitignored (`.gitignore:111-112`, verified with `git check-ignore`) | Intact; keep them out of commits |

## Observations (not defects)

* **S-1 (P3):** `EntitlementGate.isValid` also runs on the worker thread at decision time and on the
  main thread pre-tap; both read the same SharedPreferences — consistent, no race that could
  authorise a revoked session (the pre-tap call is authoritative).
* **S-2 (P3):** Audit-time state — the installed APK (07:50) contains uncommitted diagnostics-only
  lines L1–L3. They neither add nor remove any check. If the owner rejects them, reinstalling a
  build from `0d05526` restores the committed behaviour (with the same certificate).
