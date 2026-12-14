# Test Coverage Audit

## Results (run 2026-12-14 ≈ 08:00, working tree = installed build incl. L1–L3; label UNIT)

| Suite | Command | Result |
|---|---|---|
| Kotlin JVM | `cd android && ./gradlew :app:testDebugUnitTest` | **528 / 528 passed**, 0 skipped, 53 classes (526 before L3 + 2 L3 tests) |
| Flutter analyze | `flutter analyze` | **No issues found** |
| Flutter / Dart | `flutter test` | **354 / 354 passed** |
| Integration (instrumented) | none exist in the repo | — |
| Release build | `flutter build apk --release` (07:43–07:49) | **Success**, 87.4 MB, signed with QA cert `9a964a13…515239`, 1.0.14 (16) |
| Device | installed 07:50:25 as update | REAL DEVICE, see END_TO_END_LATENCY_AUDIT.md |

No test was skipped, hidden or changed to pass.

## Existing coverage (by suite name)

Kotlin (53): acceptance confirmation, pipeline, action labels, auto-accept enable/policy/root
cause, call safety, compliance hard block, confirmation window, dispatch authorization &
freshness, duplicate-tap incident, gesture settle, OCR offer policy, offer evaluator / intake /
re-evaluation / dedupe / identity, outcome reporting, pickup distance, platform interaction,
Rapido acceptance fix / fare-less frame / offer card / verification, Uber (7 suites),
window inspection/selection, entitlement policy, fare extractor & latency, operator control,
secure-app policy, monitoring status, notification policy.

Dart (30): acceptance lifecycle/method/state, auth, auto-accept switch/state/banner, bridge &
lifecycle contracts, compliance gate, diagnostics export, duplicate tap, fare decision/parser,
minimum fare, monitoring session, notification status, dedupe, identity, outcome, outcome
persistence, persistence, pickup distance, platform adapters, secure-app, subscription.

## Gaps (requested list)

| Area | Covered? | Gap |
|---|---|---|
| Startup validation | Partly (`MonitoringCapabilityPolicy`, auth flow) | No test that monitoring start rejects missing a11y/overlay in one place |
| Monitoring-session caching | No (no session cache exists) | Needed only if B5(b) is approved |
| Validation invalidation | Settings cache invalidation not unit-tested | Add `DetectionStore` settings-cache test (Robolectric not present) |
| Offer detection latency | `FareLatencyTest` (parser only) | No end-to-end latency test; device-only (instrumentation L1/L2) |
| Main-thread blocking | No | Not JVM-testable; needs device metric threshold (report, not gate) |
| OCR fallback | `OcrOfferPolicyTest`, Uber suites | No Rapido stacked-card fixture (R4) |
| Duplicate protection | Yes (Kotlin + Dart) | — |
| Stale offers | Yes (freshness, fare-less frame) | — |
| Wrong foreground app | Yes (`DispatchAuthorizationPolicyTest`) | — |
| Payment app protection | Yes (`SecureAppPolicyTest`, Dart secure_app_policy) | — |
| Action dispatch | Policies only | `executeAcceptAction` itself is service code, untested on JVM |
| Platform response | `RapidoVerificationTest`, `AcceptanceConfirmationPolicyTest` | No fixture for Rapido's 11-character post-tap screen (R3) |
| **Native state arriving after the record (R1)** | **No** | `outcome_persistence_test.dart` always inserts `acceptanceAuthorized` first; add the "record already terminal" case |
| Database failures | Partly (`persistence_test.dart`) | No test for SharedPreferences queue overflow (`MAX_STATE_EVENTS`) dropping events |
| Background service lifecycle | Policies (`MonitoringStatusPolicy`) | Receiver/service not JVM-tested; device evidence only (forced-off observed) |
