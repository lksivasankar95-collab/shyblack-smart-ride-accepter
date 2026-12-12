# Cross-App Monitoring Design (Phase 2)

## Principle

ShyBlack never needs to be in the foreground. Detection is driven by the AccessibilityService, which Android binds independently of the app's UI process state. For every foreground app the service:

1. receives the event and derives the package from `event.packageName` (or the active root);
2. drops its own windows;
3. checks protected/payment apps first (safety);
4. **identifies a ride platform only from a verified package name** (`RidePlatform.fromPackage`; window titles are never trusted);
5. enumerates windows and reads **text only from windows owned by an enabled ride package**. Other windows contribute only metadata (id, type, bounds) used for OCR masking;
6. never persists non-ride package names (`recordAccessibilityEvent` "last event" is ride or protected packages only).

## Scenario analysis

| Foreground app | Events reaching ShyBlack | What is read | Detection possible when a ride offer appears | Evidence |
|---|---|---|---|---|
| Home launcher | launcher + ride overlay events | ride windows only | Yes: ride overlay window is enumerated | **REAL DEVICE PASS** (₹152 Rapido, `com.motorola.launcher3` foreground, `reports/FINAL_RELEASE_LIVE_TEST/LIVE_OFFER_DETECTION_REPORT.md`) |
| Chrome | throttled (800 ms) | ride windows only | Expected (same path) | NOT VERIFIED |
| WhatsApp | throttled | ride windows only | Expected | Overlay visible over WhatsApp verified; offer detection NOT VERIFIED |
| YouTube | throttled; video may be fullscreen/PiP | ride windows only | Unknown: fullscreen video may suppress ride overlays (ride-app behaviour) | NOT VERIFIED |
| Instagram | throttled | ride windows only | Expected | NOT VERIFIED |
| Phone/Dialer (in call) | throttled | ride windows only | Detection yes; **actions blocked by `CallSafetyPolicy`** | NOT VERIFIED (detection) |
| Other ordinary apps (e.g. Gmail) | throttled | ride windows only | Depends on whether the ride app shows an overlay or only a notification. One past session saw Uber stay backgrounded with no inspectable offer while Gmail was active | REAL DEVICE observation (Uber, earlier session) |

**Platform dependency (not under our control):** cross-app detection requires the ride app to *render* the offer: an overlay or heads-up window, or bringing itself to the front. If a ride app shows only a system notification, no ride window exists to read. ShyBlack does not read notifications (no NotificationListener), by design.

## Event scope decision

- **Not TYPE_ALL.** Five event types are needed:
  - window state/content: the offer card appears and changes;
  - windows changed: overlays added;
  - scrolled/clicked: cards rendered in lists.
- **`packageNames = null` is kept.** Narrowing it to ride + protected packages would reduce wake-ups from ordinary apps. It would also:
  - drop the event trigger for ride cards whose window is owned by another package (SDK overlay), which the code documents;
  - remove the non-ride events that drive `visibleProtectedPackage` safety checks.

  The cost is bounded: non-ride events are throttled to 800 ms and never read text. Changing this is a detection behaviour change and needs on-device measurement first (validation plan step V7).
- **Polling:** the 800 ms periodic tick runs only after recent ride activity and stops after 10 min idle (`OcrSchedulingPolicy`). It is not unrestricted polling.

## Changes made in this project

None to event scope or detection. Tests now pin the package-identification rules (`AllAppBackgroundCompatibilityTest`):
- ordinary apps (launchers, Chrome, WhatsApp, YouTube, Instagram, dialers, look-alike packages) are never ride platforms;
- reused window ids are forgotten;
- root-less windows resolve only to verified ride packages.

## Detection pipeline (Phase 5): mapping to existing code

Detection is already separate from action. Under the safety lock, the pipeline ends at the decision: the gate reports `blocked_by_safety_gate` / `actionBlocked`.

| Stage | Where | Recorded reason / evidence |
|---|---|---|
| EVENT_RECEIVED | `onAccessibilityEvent` → `recordAccessibilityEvent` | batched event counts (`DiagnosticsBatcher`); per-screen `ride_event` count (new) |
| TARGET_PACKAGE_IDENTIFIED | `RidePlatform.fromPackage`, `WindowPackageRegistry` | ride context; non-ride packages not stored |
| WINDOW_ACCESS_CHECK | `inspectRelevantWindows` | `skipReason` (self / null-root / transient / non-ride / platform-disabled / no-bounds), `recordWindowInspection` |
| OFFER_CANDIDATE_FOUND | `FareExtractor.looksLikeOffer`, `UberOrderDetectionEngine` | `node-skip … not-offer`; OCR assist reason (no-fare / no-target / no-pickup) |
| PARSING → PARSED / PARSE_FAILED | `OfferEvaluator.evaluate` | `decision_code` e.g. `fare_unreadable_or_low_confidence` |
| ELIGIBILITY | `OfferEvaluator`, `PickupDistancePolicy` | eligible / ignored / rejected + `decision_code` |
| DECISION_RECORDED | `evaluateAndRecord` | `detect offerId=… decision= gate= dispatch= screen=` log line; production: `addPending` → Flutter history; **test mode: `addAutoAcceptTestResult` only (not in history)** |

No new stage enum was added. The existing codes cover every stage, and duplicating them would create a second vocabulary.
