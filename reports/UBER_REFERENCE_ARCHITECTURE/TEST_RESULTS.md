# Test results (2026-12-14)

## Kotlin JVM suite: `./gradlew :app:testDebugUnitTest` (UNIT)
**527 / 527 passed, 0 failures, 0 errors, 0 skipped** (53 result files), run with 13 new tests. One of them (UC1) was later removed because it depends on the other session's uncommitted `UberInteractionCapabilityPolicy`; the committed file has **12 tests, 12/12 passed** (rerun 2026-12-14 04:12).
- 514 tests were already in the working tree. This includes the other session's uncommitted UC1/NT1 tests.
- 13 were new in `UberReferenceArchitectureTest.kt` (12 kept).

Flutter tests were not re-run: no Dart file was changed in this task.

## New tests: `UberReferenceArchitectureTest` (UNIT, SYNTHETIC fixtures) — 12/12 passed

| Required case | Test | Result |
|---|---|---|
| Valid incoming offer | valid incoming offer passes every indicator and parses fare and pickup | PASS (₹152.40, pickup 1.2 km via `pair_order`) |
| Active trip screen | active trip screen is not an offer | PASS |
| Navigation screen with close button | navigation screen with close button is not an offer | PASS |
| Fare without accept control | fare and route without an action control is not an offer | PASS |
| Accept control without offer evidence | action control without fare or route is not an offer | PASS ("Match", "address+Match", "₹+Match" all rejected) |
| Compose semantics nodes / missing view ids | compose style node with description only and no view id still yields the label | PASS |
| Stale nodes | a target confirmation older than the freshness window is stale | PASS |
| Repeated accessibility events | repeated events for one card share one identity and are suppressed | PASS |
| Two distinct offers with the same fare | two different offers with the same fare stay distinct | PASS |
| Missing pickup distance | missing pickup distance is reported explicitly and never as zero | PASS |
| OCR disagreement | competing fare readings are ambiguous rather than guessed | PASS |
| Duplicate action prevention | existing committed `DuplicateTapIncidentTest` (17 tests); the UC1 test was removed from the committed file (depends on uncommitted code) | PASS |
| Platform acceptance not confirmed | dispatch without platform confirmation is never confirmed | PASS |
| Multiple windows | covered by the existing `WindowSelectionPolicyTest`, `WindowInspectionPolicyTest`, `UnattributedOverlayPolicyTest` | PASS (in the 527) |

## Probe (UNIT, not kept as a test)
A throwaway test (deleted afterwards) printed `OcrOfferPolicy.isGenuineUberCandidate` for three synthetic non-offer texts:

| Text (synthetic) | Result |
|---|---|
| `Uber Go / Collect cash / ₹152.40 / Confirm` | **genuine=true** |
| `Uber / ₹152.40 / Match` | **genuine=true** |
| `Trip completed / Uber Go / ₹152.40 / Confirm` | **genuine=true** |

Cause: the word "uber" alone satisfies the context cue. None of these screens has been observed live, and without a known pickup the auto-accept gate would still fail closed, but the classifier itself is too loose. See IMPLEMENTATION_PLAN.md P1.
