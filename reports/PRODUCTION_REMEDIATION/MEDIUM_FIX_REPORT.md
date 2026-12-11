# Phase 3: Medium Fix Report (M1–M8)

All results are **UNIT** unless stated. Tests are in `MediumFixRegressionTest.kt` and `MonitoringStatusPolicyTest.kt` (Kotlin) and `acceptance_lifecycle_test.dart` (Dart).

## M1: Payment-app protection independent of heartbeat: FIXED

- **Fix.** `DetectionStore.isProtectionRequired()` uses `MonitoringStatusPolicy.protectionRequired(status)`, which is true for running, paused and starting. The service uses it in `handleAccessibilityEvent` and `reconcileSecureState` instead of the heartbeat-based `effectiveStatus()`. A stale or killed foreground service therefore no longer switches UPI protection off while detection continues.
- **Not changed.** The default protected list (GPay, PhonePe, Paytm) is unchanged. Adding packages without verifying their ids on a device would be guesswork. Users can still add packages in Settings.
- **Test:** `payment protection follows monitoring intent not heartbeat`.

## M2: Fare false positives: FIXED

- **OCR-only recovery.** Rupee-glyph misread recovery now runs only on OCR text (`allowMisreadRecovery = ocrSource`, threaded through `FareExtractor.extract`, `UberOrderDetectionEngine.selectFare/toFareReading/extract` and `OfferEvaluator`). Accessibility text contains a real "₹", so a literal 7 is never reinterpreted.
- **Spaced "7 NNN" needs context.** It is accepted only when:
  - the amount is alone on its line,
  - a fare label is on the same or previous line, or
  - a per-km estimate corroborates it.
- **Spaced "7 NNN" is rejected** when followed by an address or measure word (feet, road, street, main, cross, nagar, layout, km, min, …) or preceded by no./#/door/plot/flat.
- **Uber duration handling.** Duration patterns (`7 min`) are stripped before the `min`/`minimum` non-fare check, so a fare sharing a line with "7 min away" is read, while "Minimum fare ₹50" is still excluded.
- **Loose decimals.** A bare decimal followed by km/min/hr/%/per/x/stars is never a fare candidate.
- **Datasets.**
  - Negative: `7 100 Feet Road`, `7 12 min`, `7 25 km`, `Gate 7 45`, `12.40 km`, `18.25 min`.
  - Positive: amount-only line, fare label on the previous line, Uber fare on a line with a duration, minimum-fare label exclusion.
  - Existing fixtures (`Total fare 7 58`, `7 116.93`, glued `761.91` with per-km) still pass.

## M3: Accept control selection: FIXED

- **Label allowlist.** `ActionLabelPolicy.labelFor` matches whole normalised labels against an allowlist: accept, accept ride/trip/order/request, match, confirm, confirm ride/trip/order, tap/swipe to accept, and the Tamil token. Any negative word (cancel, decline, reject, skip, not, don't, no, later, offline, close, back, report, dismiss, stop, end, pass) disqualifies the label.
- **Single target only.** `ActionTargetSelector` returns a target only when exactly one distinct control exists (deduplicated by bounds). Several controls are `Ambiguous` and no target is used.
  - Node traversal now collects all candidates instead of keeping the last one.
  - OCR uses whole lines instead of words and no longer picks the lowest match.
- **Real clicks remain disabled** (Phase 1).
- **Tests:** `negative or cancel labels are never accept controls`, `allowlisted accept labels are recognised`, `several distinct candidates are ambiguous`. Existing `ActionLabelPolicyTest` passes.

## M4: Post-action verification: FIXED (logic); runtime NOT VERIFIED

- **Classification.** `AcceptanceConfirmationPolicy.classify(platform, platformTexts, action)` returns `CONFIRMED`, `STILL_OFFERING`, `FAILED` or `UNVERIFIED`.
  - Only windows of the offer's platform are passed in (`verifyAcceptAction` filters by platform).
  - Generic "call/message rider" no longer confirms.
  - Platform-specific phrases need two independent hits.
  - Explicit failure phrases (expired, accepted by another driver) give `FAILED`.
  - Everything else is `UNVERIFIED`.
- **Lifecycle mapping.** `AcceptancePipeline.verificationState` maps the outcome. `STILL_OFFERING` after retries becomes `acceptanceUnverified`, never confirmed.
- **Runtime.** Verification cannot run because real dispatch is disabled; the runtime behaviour is **NOT VERIFIED**.

## M5: Pickup distance: FIXED

- **Word boundaries.** Pickup and drop label regexes are word-bounded. "Trip request", "New trip", "Trip fare/offer/earnings/radar" are stripped before label matching.
- **Pair inference.** Unlabelled inference requires at least two route distances, and the pickup row must not follow a drop/trip row. A single unlabelled distance is unknown, which fails closed because auto-decision requires a pickup distance.
- **Tests:** `trip request header is not a drop label`, `words containing drop or trip are not route labels`, `a single unlabelled distance is unknown not pickup`, `unlabelled row after the drop row is not pickup`. The existing `PickupDistancePolicyTest` (pair_order, away cue, drop-only) passes.

## M6: Kill switch and disable path: FIXED

- **Errors are surfaced.** Safety-relevant bridge calls (`syncSettings`, `pause/resume/stopMonitoring`, `setUpiProtectionActive`, `acknowledgeDetections`, `acknowledgeStateEvents`) throw `NativeBridgeException` instead of swallowing `PlatformException`.
  - `MonitoringController._guard` shows the failure in `MonitoringState.bridgeError` and `message`.
  - A failed settings push aborts `start()`.
- **UI shows native truth.** The native snapshot now includes `productionAutoAcceptEnabled`, `complianceAuthorized`, `complianceStatus` and `accessibilityConnected`, carried in `MonitoringState`.
- **Disabling is immediate.** Native `saveSettings` uses `commit()` and invalidates the settings cache.
- **Reboot/update.** These cannot enable auto-accept: the restart receiver forces it off, and `loadSettings` ANDs with the compliance gate.
- **Default** remains disabled.

## M7: Duplicates versus legitimate repeats: FIXED

- **Native dedupe.** It is measured from `lastSeenAt`. Each duplicate sighting refreshes it, so a card stays suppressed while visible. An identical card that was gone for more than `REAPPEAR_GAP_MS = 30 s` is a new offer.
  - This replaces the 10-minute `PROCESSED_OFFER_TTL_MS` (removed) and is applied to both recent offers and the pending queue.
- **Dart window.** `insertIfNew` now uses a 30 s window (was 120 s), and the native id stays idempotent.
- **Identity keys.** These are stored and sent as `OfferIdentity.digest` (SHA-256, `k1:` prefix), so a changed route gives a different key.
- **Tests:** `offer still visible stays a duplicate`, `identical offer that reappears after the gap is new`, `changed route is a different offer`, `identity digest is stable and hides addresses`, plus the Dart tests `redelivery inside 30 s is suppressed`, `same identity shown again after 45 s is a new offer` and `the same native id is idempotent`.
- **`SignatureDedupe` was not changed to multi-entry.** Alternating offers A/B/A are caught by the multi-entry recent-offer store, so the single slot no longer causes loss.

## M8: Status can stick at STARTING: FIXED

- **Status age.** `setStatus` records `monitoring_status_changed_at`. `effectiveStatus()` delegates to `MonitoringStatusPolicy.effective`: STARTING without a live service becomes ERROR after 20 s.
- **Confirmation.** `MonitoringForegroundService.refresh()` promotes STARTING to RUNNING once the service is alive.
- **Start action.** `startMonitoringInternal` uses `MonitoringStatusPolicy.startAction`: a stale STARTING or RUNNING status without a live service restarts the FGS.
- **Restore.** `ACTION_RESTORE` never overrides an explicit stop: a stopped status leads to `stopSelf`.
- **Tests:** 5 tests in `MonitoringStatusPolicyTest`.

## Unresolved

- M4 runtime behaviour: NOT VERIFIED (no real dispatch by design).
- M1: the protected-package list is not expanded (needs device-verified package ids).
