# Implementation Details

Branch `platform-aware-fixes-1.0.14`, base `9dd3844`. Uncommitted, not pushed. Rapido decision and tap behaviour are unchanged.

## UC1 — Uber interaction capability checker (new, Uber-only)

**Problem (evidence: UBER_ROOT_CAUSE.md).** Uber ignored every automatic tap (0 of 9 completed gestures confirmed; 5 left the card on screen). ShyBlack still sent one tap to every eligible Uber offer, indefinitely, and the alert implied a tap was coming.

**Behaviour.**

- After **3 consecutive** Uber taps whose final verification is `STILL_OFFERING`, further Uber taps are withheld:
  - `accept-platform-rejected` is logged.
  - The record is blocked with reason `blocked_platform_ignored_taps` and state `actionBlocked`.
  - The driver is told to accept by hand.
- `UNVERIFIED` and `FAILED` are not counted, because they don't prove Uber ignored the tap. `CONFIRMED` resets the count.
- Fresh trial when:
  - **the Uber app's versionCode changes**, or
  - **the driver re-confirms auto-accept** in the Settings dialog (`armAutomaticAcceptanceEnable`).
- Rapido and Ola are never affected (unit-tested). For them the check returns at its first condition, so it adds no work to their tap path.
- It only ever **removes** taps. It cannot cause a tap. No safety gate changed.

| File | Change |
|---|---|
| `accessibility/UberInteractionCapabilityPolicy.kt` (new) | pure policy: `State`, `capability`, `mayDispatch`, `afterVerification` |
| `accessibility/ShyBlackAccessibilityService.kt` | gate at the top of `dispatchRealAccept`, before any claim. Fold the final Uber verification outcome in `completeVerify`. `uberVersionCode()`, `uberTapsAllowed()`. Pass `platformIgnoresTaps` to the alert |
| `accessibility/ActionClaimLifecyclePolicy.kt` | `blockedState`: the UC1 reason maps to `actionBlocked` (the tap was never sent), like a single-flight refusal |
| `database/DetectionStore.kt` | persisted `uber_tap_rejected_streak` / `uber_tap_streak_version_code`. Reset on arm |
| `lib/domain/entities/offer_outcome.dart` | History text: "Not tapped: Uber ignored the last automatic taps on this phone. Accept it yourself" |

## NT1 — honest auto-accept status (made earlier today; ships in the same build)

**Problem (REAL DEVICE 23:15:01).** An eligible Rapido ₹109 offer got no tap: the update had forced auto-accept OFF (M6, by design). The alert still said "With automatic acceptance on, ShyBlack taps … for you", and the monitoring notification said "follows your Settings".

| File | Change |
|---|---|
| `service/AutoAcceptStatusText.kt` (new) | state (platform → test mode → switch → entitlement) and the wording for each |
| `service/NotificationHelper.kt` | per-offer line says what will really happen. The monitoring notification shows "Auto-accept ON / OFF — turn on in Settings / blocked — subscription not verified". New `shyblack_status` channel. `showAutoAcceptForcedOff` |
| `service/MonitoringRestartReceiver.kt` | after a reboot or update forces auto-accept OFF (only if it was ON), posts a "Automatic acceptance turned OFF" notice |

Text only: nothing about whether a tap happens changed. The `AUTO_ACCEPT_UNAVAILABLE` wording pinned by an existing test is unchanged.

## Not implemented, and why

| Requested handler | Decision |
|---|---|
| Uber detector / parser / button recognizer | Already exist and are live-verified (OCR path, U1/U2, `UberOrderDetectionEngine`, `MatchButtonBounds`). The research produced no evidence of a better technique; Rider has no OCR and cannot read Uber at all |
| Uber confirmation detector | Exists (`AcceptanceConfirmationPolicy`, a11y plus OCR). Rider's "label gone = accepted" is rejected as misleading |
| Any Uber delivery change (Shizuku, ADB, root, disguised input) | **Refused**: defeats a platform restriction |
| Ola detector / parser / recognizer / state machine | **Not built**: no genuine Ola offer exists in any capture (OLA_ROOT_CAUSE.md) |
| Rapido | Out of scope by instruction |
