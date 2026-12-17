# New platforms: capture-first framework (2026-12-16)

Request: add Namma Yatri, inDrive, Porter and BluSmart to detection and accept. Capture first; no selectors from guesses.

## A. Packages on the test phone (REAL DEVICE, `pm list packages`, all third-party packages searched)

| Platform | Driver app on the phone | Status |
|---|---|---|
| Porter | `com.theporter.android.driverapp` 5.177.0 | Added, **capture only** |
| Namma Yatri | not installed | Not added (package can't be confirmed) |
| inDrive | not installed | Not added; bid model is ready in the framework |
| BluSmart | not installed | Skipped, as instructed |

The owner chose to add Porter now and the other two once their driver apps are installed.

## B. Framework (UNIT tested)

- `accessibility/OfferAdapter.kt`: one adapter per platform with `detectOffer`, `parseFare`, `parsePickup`, `acceptLabel`, `findAcceptNode` and `confirmAccepted`.
  - Rapido, Uber and Ola delegate to the exact code they used before. The callers that now go through the adapter are:
    - `OfferEvaluator.evaluate` (fare and pickup);
    - `OfferEvaluator.evaluateText` (offer detection);
    - the service's offer detection;
    - the service's per-node accept-label match in `collectText`.
  - **Not moved:** Rapido multi-card, Uber OCR and engine details, the Ola accept chain, and `AcceptanceConfirmationPolicy.classify` still branch on the platform inside their own policies. `confirmAccepted` delegates to the same `isConfirmedFor`.
- `AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY` for bid apps such as inDrive: accept only the shown fare. `BidSafety.isCounterBidLabel` marks counter-bid controls so they are never an accept target. Nothing sends a counter-bid.
- `RidePlatform.PORTER` with empty keywords, label and fare lists. Its `CaptureOnlyAdapter` returns no offer, no fare, no pickup, no accept node and no confirmation.

### Safety: Porter can never be acted on

- **Service:** a capture-only window is dumped, then skipped before evaluation. The OCR offer path and the OCR re-check also refuse it.
- **Auto accept and modes:**
  - `AutoAcceptPolicy`: `platformSupported` now requires `OfferAdapters.actionable`, which excludes Porter.
  - `PlatformInteractionPolicy.autoSupported` is false for capture-only platforms.
- **Auto reject and Multi-clicker:** neither can act, because Porter never produces an evaluated offer or an offer sighting.
- **Defaults:** Porter is off by default (native `DetectionStore` default = actionable platforms; Dart defaults unchanged). The driver turns it on in Platform selection.

## C. Capture

- `CaptureDumpPolicy`: logcat tag `ShyBlackCapture`.
  - Writes one dump per distinct screen, by a fingerprint of view ids, texts, descriptions and clickable bounds.
  - Throttled to one per second and at most 20 a minute per platform.
  - Each node line carries class, viewId, text, contentDescription, bounds, clickable, enabled, visible and depth. Password nodes are skipped; at most 300 nodes per dump.
- Captures contain rider text. They stay on the phone and the PC and are never committed (public repo).

## Tests (UNIT)

- **Kotlin:** 668/668 (66 suites, 0 failures, 0 errors, 0 skipped).
  - New `OfferAdapterTest`, 8 tests:
    - adapter output equals the old calls;
    - accept needs exactly one enabled, clickable control;
    - Porter never guesses and is never AUTO with every switch on;
    - counter-bid labels;
    - capture dedupe, throttle and cap;
    - dump line fields.
- **Flutter:** 395/395. `flutter analyze`: no issues.
- **Intentional test changes** (Porter is capture-only by design). These loops over "every platform" now loop over the actionable ride platforms; Rapido, Uber and Ola coverage is unchanged, and new tests assert the opposite for Porter:
  - Kotlin: `ComplianceHardBlockTest` (2), `PlatformInteractionPolicyTest` (2), `MinimumFareConsistencyTest` (2, plus a `PORTER` branch that errors);
  - Dart: `persistence_test` (default excludes Porter), `pickup_distance_test`, `platform_adapters_test` (plus a Porter test).

## Per-platform status

| Platform | Detected | Fare read | Accept works | Tap ignored |
|---|---|---|---|---|
| Porter | not yet (capture only) | no parser yet | not attempted | unknown |
| Namma Yatri | — app not installed | — | — | — |
| inDrive | — app not installed | — | — | — |
| BluSmart | — skipped | — | — | — |

Step D (parsers from real captures) has not started: no real Porter offer has been captured yet.

## Update 2026-12-17: Namma Yatri and inDrive added (capture only)

Step A is now done for both (REAL DEVICE, `pm list packages` and `dumpsys package`):

| Platform | Driver app on the phone | Status |
|---|---|---|
| Namma Yatri | `in.juspay.nammayatripartner` 4.15.0 | Added, **capture only** (`AcceptModel.FIXED_FARE` until captures show its model) |
| inDrive | `sinet.startup.inDriver` 5.197.0 | Added, **capture only** (`AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY`) |

- Both use `CaptureOnlyAdapter` and have empty keyword lists, the same as Porter. Every Porter safety point above applies to them unchanged.
- inDrive's package has capital letters. `RidePlatform.fromPackage` (Kotlin) and `PlatformRegistry.fromPackageName` (Dart) now compare in lowercase on both sides. The exact name is kept, because package lookups on the phone are case-sensitive.
- Both are off by default; the driver turns them on in Platform selection.
- Step C/D status: **no captures yet** for Porter, Namma Yatri or inDrive. Monitoring has not run since the 1.0.31 install, and `ShyBlackCapture` has 0 lines in the phone log.

| Platform | Detected | Fare read | Accept works | Tap ignored |
|---|---|---|---|---|
| Porter | not yet (capture only) | no parser yet | not attempted | unknown |
| Namma Yatri | not yet (capture only) | no parser yet | not attempted | unknown |
| inDrive | not yet (capture only) | no parser yet | never counter-bids; not attempted | unknown |
- Fix found while adding them: `DispatchAuthorizationPolicy.foregroundConflicts` treated any *known* platform in the foreground as a rival. Since 1.0.29 that included Porter, so an open Porter (and now Namma Yatri or inDrive) screen would have blocked a Rapido, Uber or Ola accept. Capture-only apps in the foreground now count as non-ride apps, which is how they were treated before they were known. A unit test covers it.
- The manifest `<queries>` block now lists the three capture-only packages, so the diagnostics "installed" check can see them on Android 11 and later.
