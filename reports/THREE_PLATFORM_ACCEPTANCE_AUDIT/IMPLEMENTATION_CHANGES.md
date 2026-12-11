# Implementation Changes

Build: **1.0.5+7** (was 1.0.4+6). Ordering: every change below was made for the preceding "Uber Match button fix" request, **before** this audit request arrived. No code was changed after the audit request. Each change addresses a failure later confirmed in `ROOT_CAUSE.md`.

## Files changed (exact)

| File | Change |
|---|---|
| `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/GestureSettlePolicy.kt` | **New.** Pure decision function: `decide(previous, current, expectedFarePaise, currentFarePaise, recheck)` → DISPATCH / RECHECK / CANCEL. Tolerance 8 px, max 4 rechecks |
| `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt` | See the list below this table |
| `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/service/NotificationHelper.kt` | Ride-app launch action label "Match in <platform>" → "Open <platform>". Behaviour unchanged: it only launches the ride app |
| `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/GestureSettlePolicyTest.kt` | **New.** 10 regression tests built from the real device coordinates |
| `pubspec.yaml` | `1.0.4+6` → `1.0.5+7` |
| `.claude/skills/project-audit/references/known-issues.md` | N4 update; N8–N11 added |

Changes in `ShyBlackAccessibilityService.kt`:
- `GestureTarget` now carries the OCR `crop` and `masks`.
- `dispatchRealAccept` routes OCR targets through the new `settleAndDispatchGesture`. It re-screenshots the same crop, re-runs OCR (`ocrRegion`), re-reads the fare (`ocrFarePaise`), applies `GestureSettlePolicy`, and taps the **freshly located** coordinates. It cancels (`failed_offer_not_stable_or_gone` / `failed_target_not_revalidated`) if the offer is gone, changed, or never settles.
- One tap per offer: the `gestureDispatchedOffers` guard (`failed_duplicate_dispatch_suppressed`).
- `verifyAcceptAction(ocrVerify)` / `completeVerify`: after a gesture, if accessibility text is UNVERIFIED, the offer platform's own window region is OCR'd and classified. The log line includes `source=a11y|ocr`.
- Tap stroke 60 → 100 ms. Screenshot spacing is tracked (`lastScreenshotAt`, 350 ms).

## Safety invariants — unchanged
- Production auto-accept is still default OFF and enabled only through the confirmed Settings dialog (native arm, 60 s).
- Test mode still forces real actions off.
- `DispatchAuthorizationPolicy` re-validation still runs before every tap: monitoring, secure/UPI, foreground conflict, window still present.
- Missing pickup or an ambiguous fare still never accepts.
- ShyBlack and payment windows are still never analysed. OCR verification uses only the offer platform's window and masks ShyBlack's windows.
- Nothing sends or clicks a notification PendingIntent. That was already true; the audit confirmed it with a repository-wide search.

## Deliberately not changed
- **Uber ignoring the tap.** No touch spoofing, `input tap`, instrumentation or root injection. That would bypass the platform's controls.
- **Separate Rapido/Ola layout adapters.** There is no real Rapido or Ola offer-screen evidence with auto-accept on (Rapido offline, Ola account under review). Platform-specific button rules would be guesses. Both platforms use the shared, platform-agnostic contract: node first, then the OCR single-line allowlist, settle check, one tap and window-scoped verification. Adapters should be added when real screens can be captured.
- **Node-click path duplicate guard.** Not needed. The early and late dispatch sites are mutually exclusive per record (`earlyDispatch -> Unit`), and cross-record repeats are deduped by `OfferDedupePolicy` (TTL 2 min, reappear gap 30 s).
