# Root Cause Analysis

**Classification: CONFIRMED**
- **Mechanism:** reproduced in UNIT tests and matched by the persisted REAL DEVICE state.
- **Trigger** (which text changed between the frames): **UNKNOWN**, because the logcat is lost.

## Root cause: native offer identity is empty for every Rapido offer

`ShyBlackAccessibilityService.kt:1442` builds the native identity key:

```kotlin
OfferIdentity.digest(OfferIdentity.create(platform, farePaise,
    category = uberDetails?.category, … actionLabel = uberDetails?.actionLabel, …))
```

- `OfferIdentity.create` (`database/OfferIdentity.kt:36-45`) returns `""` unless at least one discriminator is present.
- For Rapido `uberDetails` is null, so **every Rapido dedupeKey is `""`**.
- Device proof: all 7 entries in `recent_processed_offers` have `dedupeKey=''`.

With an empty key, `OfferDedupePolicy.findMatch` falls back to the **text fingerprint**:
- `TextNormalizer.fingerprint` hashes `stableKey(text)`.
- `stableKey` masks fares, times and distances, but not other text that changes between frames: a late-rendered line, a status label, or a changed tag.

When frame 2 of the same card differed in such text:
1. `signatureDedupe` passed, because the signature was different.
2. `isDuplicateRecentOffer` returned false, because the fingerprint was different.
3. `isPendingDuplicate` returned false, by the same rule.
4. A new record id B was created and took the `earlyDispatch` path.
5. `executeAcceptAction` clicked CONFIRM again. **The node path has no per-offer single-flight guard.** The gesture path's `gestureDispatchedOffers` is keyed by record id, so it would not have helped either.

Device proof:
- `recent_processed_offers` holds 08:50:32.616 and 08:50:33.876: same fare, different fingerprints.
- The second entry is NOT in the Flutter DB.
- Record B has native `click_executed` at 08:50:33.987.

## Why it was invisible: Flutter uses different identity inputs

- Dart `NativeDetection.toRideOffer` (`lib/domain/entities/detection_event.dart:102`) recomputes the key when native sends `""`.
- It passes the record's `actionLabel` (`"CONFIRM"`), which *is* a discriminator.
- Flutter's key for A and B is therefore equal and non-empty, and `insertIfNew` dropped B.
- Result: native treated two offers as different and tapped twice; history treated them as one and showed one tap.

## Hypotheses examined and excluded

| Hypothesis | Verdict | Reason |
|---|---|---|
| Concurrent evaluation (threads) | Excluded | All evaluation runs on the single-thread `worker` executor; the two records are 1.26 s apart |
| Re-evaluation upgrade (`claimReevaluation`) | Excluded | That path reuses the original record id; B has its own id. Device entries have no `reevaluable` flag |
| Internal retry / second tap inside one dispatch | Excluded | `executeAcceptAction` clicks once; `retryCapture` (svc:844) re-captures but goes through `evaluateAndRecord` again (that *is* the route the second frame took) |
| `prefs.apply()` race on recent offers | Excluded | SharedPreferences is consistent in memory; the A entry was present, it just did not match |
| OCR + a11y both dispatching | Not supported | Both records were `node`-method (a11y) dispatches |
| MethodChannel double delivery | Excluded | Bridge delivery is id-idempotent (UNIT t4); it cannot create a native tap |

## Missing evidence (stated explicitly)

- The `detect offerId=…` lines for A and B (duplicate flag, gate and dispatch results) and the `accept-dispatch … clicked=` lines are lost from logcat.
- The screen text of either frame was never stored, by design (privacy).
- Rapido's server-side result for either tap is not known.
