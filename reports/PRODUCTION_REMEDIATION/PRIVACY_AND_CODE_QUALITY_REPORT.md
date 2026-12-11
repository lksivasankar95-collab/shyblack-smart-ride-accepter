# Phase 4: Privacy and Code Quality Report

## Privacy

| # | Item | Status | Change |
|---|---|---|---|
| 1 | PII in logcat (P1) | FIXED | The `detect` log no longer contains `pickupRawText`, `dedupeKey`, `fingerprint` or the package name. Release builds strip `Log.d`/`Log.v` via `-assumenosideeffects` in `proguard-rules.pro`. |
| 2 | Debug dump in release (P1) | FIXED | The `dumpAutoAcceptState` MethodChannel call returns `not_available` unless the build is debuggable (`OperatorControlPolicy`). |
| 3 | Identity keys contain addresses | FIXED | `OfferIdentity.digest` (SHA-256) is persisted natively, in Flutter and in logs instead of the raw key. Dedupe behaviour is unchanged (test `identity digest is stable and hides addresses`). |
| 4 | Retention (P2) | FIXED | `OffersController.build` calls `applyRetention`: offers older than **30 days** are deleted, and pickup/drop addresses and identity keys are cleared after **7 days**. The same cutoff applies to `offers_backup_v3`. Test: `old offers are deleted and addresses are redacted`. |
| 5 | Backup / device transfer | FIXED | `res/xml/data_extraction_rules.xml` excludes all domains from cloud backup and device-to-device transfer (Android 12+). `allowBackup="false"` is kept. |
| 6 | Other apps' package names on disk | FIXED | Event diagnostics persist "last event" only for ride or protected packages (H6). |
| 7 | OCR screenshots | Unchanged (already transient) | Bitmaps are recycled after OCR; the hardware buffer is now also closed when a stale job's callback is discarded. Disclosures now state this truthfully. |
| 8 | Accurate disclosures | FIXED | See `COMPLIANCE_AND_SAFETY_REPORT.md` §3. |
| 9 | Existing evidence logcats | NOT CHANGED | Older `evidence/` logcats may contain addresses. Per the "never delete evidence" rule they were kept; they should be reviewed before sharing. |

## Dead or incomplete code

| Item | Verification | Action |
|---|---|---|
| `publishDetection` + EventChannel `com.shyblack.ride/events` + Dart `detectionEvents` | grep: no Dart listener; `setEventSink` was used only by `MainActivity` | **Removed** (Kotlin and Dart) |
| `isInterestingSnapshot`, `logWindowSnapshot`, `UBER_AMOUNT_REGEX` | grep: no callers | **Removed** |
| `lastDiagEventAt`, `DIAG_EVENT_THROTTLE_MS`, `RIDE_CONTEXT_TTL_MS`, `PROCESSED_OFFER_TTL_MS`, `lastRideContextAt` | Replaced by the batcher and the adaptive cadence | **Removed** |
| Active root traversed twice | `rootInActiveWindow` was always appended | **Fixed**: added only if its window id was not already enumerated |
| `OfferIntakeGuard.canProcess`, `DetectionCadence.resetOcr` | Referenced by existing unit tests | **Kept**: removing them would mean deleting tests |
| Dart confidence threshold not synced to native | Native uses fixed 0.6 | **Unchanged**: documented. The Settings UI already shows the fixed 60 %. |
| Detection Lab not representative | The Dart `FareDecisionEngine` diverges from Kotlin | **Fixed**: new `OfferEvaluator` is the single production decision function, used by the service. The Lab calls it via the new `evaluateOfferText` MethodChannel and shows the "Production engine (SIMULATED)" result next to the Dart result. Test: `OfferEvaluatorTest`. |
| Test-screen assets and ML Kit size | Release APK 82.5 MB at baseline | **Unchanged**: documented in `RELEASE_REPORT.md` |
| Contradictory root-level reports | — | **Kept**, superseded by this folder |

## Code quality

- `flutter analyze`: no issues (see `evidence/final/flutter_analyze.txt`).
- Kotlin compiles with no errors. The Gradle warnings about the deprecated `kotlin-android` plugin existed at baseline.
- `dart format` touched two unrelated files by accident; both were reverted with `git checkout` (verified with `git status`).
