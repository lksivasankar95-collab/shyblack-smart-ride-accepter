# Test Results (UNIT)

Tree: HEAD `3b82a0d`, no source changes (`git status -- lib android test pubspec.yaml` empty). Run 2026-12-13 08:04–08:07; logs in
`reports/USB_E2E_LIVE_20261213/run_20261213_0803/logs/`.

| Suite | Result |
|---|---|
| `flutter analyze` | **PASS**: no issues |
| Flutter tests | **PASS**: 302/302 |
| Kotlin tests (`--rerun-tasks`, 106/106 tasks executed) | **PASS**: 434/434, 43 suites, 0 skipped, 0 failures |

No test was added, skipped, deleted or weakened (no code changed, so there is no new behaviour to cover).

## Coverage of the requested regression cases (existing tests)
| Requested case | Existing test(s) |
|---|---|
| Genuine Rapido offer detection | `RapidoAcceptanceFixTest.genuineRapidoCardIsDetected`, `nonOfferRapidoScreensAreNotOffers`, `ocrFallbackRecognisesTheCardAndLabelOnly` |
| Fare threshold | `RapidoAcceptanceFixTest.rapidoMinimumFareBoundaryIsFiftyRupees`; `MinimumFareConsistencyTest` (₹41.99/₹42/₹49.99/₹50 for Rapido, Uber, Ola) |
| Pickup threshold | `RapidoAcceptanceFixTest.rapidoPickupBoundaryIsInclusive`; `MinimumFareConsistencyTest.rapidoPickupFollowsTheConfiguredLimitToo` |
| Missing / unreadable fare | `invalidOrAmbiguousFareIsRejected`, `distanceOnTheNextLineIsNeverReadAsARapidoFare` |
| Missing pickup distance | `missingPickupDistanceNeverAutoAccepts` |
| Duplicate offers | `repeatedRapidoFramesAreDuplicates`; `DuplicateTapIncidentTest` (Rapido identity, single-flight) |
| Expired offers | `staleOffersAndTargetsAreRejected` |
| Acceptance state transitions | `AcceptancePipelineTest`, `test/acceptance_state_test.dart`, `test/acceptance_lifecycle_test.dart` |
| Acceptance confirmation | `onlyRapidosInOrderScreenConfirms`, `RapidoVerificationTest.singleRapidoPhraseIsNotProof` |
| Persistence after restart | `test/minimum_fare_consistency_test.dart`, `test/persistence_test.dart`, `test/outcome_persistence_test.dart` |
| Uber/Ola unchanged | `PlatformInteractionPolicyTest`, `ComplianceHardBlockTest`, `MinimumFareConsistencyTest` (all three platforms) |
| Rapido dispatch blocked without authorization | `RapidoAcceptanceFixTest.originalFlagOnStillCannotDispatchRapidoWithoutPlatformAuthorization`, `test/compliance_gate_test.dart` |

## After the F1/F2 fix (2026-12-13 08:19–08:27; logs `logs/*_fix.txt`)
| Suite | Result |
|---|---|
| Kotlin (`--rerun-tasks`) | **PASS**: 443/443, 44 suites, 0 skipped, 0 failures (434 existing + 9 new in `RapidoFarelessFrameTest`; 1 assertion in `RapidoAcceptanceFixTest` changed on purpose, see `CODE_CHANGES.md`) |
| `flutter analyze` | **PASS**: no issues |
| Flutter tests | **PASS**: 302/302 (no Dart change) |
| Release build | **PASS**: 1.0.14+16, QA cert `9a964a13…bf515239`, `apksigner` Verifies, not debuggable, APK SHA-256 `2342ccea76eaf7f00d6d55e62ca9073132a973790e4eb950f6ec0a595793ea53` |
