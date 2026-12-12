# Test Results

All **UNIT** with synthetic inputs. Unit tests do not establish real-device compatibility.

| Suite | Before project | After | Result | Log |
|---|---|---|---|---|
| `flutter analyze` | clean | clean | No issues | `logs/flutter_analyze.txt` |
| `flutter test` | 278 | **283** | all passed | `logs/flutter_test.txt` |
| `gradlew :app:testDebugUnitTest` | 361 | **379** | 0 failures / 0 errors / 0 skipped | `logs/gradle_test.txt` |
| `flutter build apk --debug` | — | built | SHA-256 `f598e7688c0f46cb2265227adf7c32b5e50e85501a745a8e8f4191e3f2dccc53` (not installed) | `logs/build_debug.txt` |

## Required coverage → tests

| Requirement | Test(s) |
|---|---|
| All-app foreground transitions | `AllAppBackgroundCompatibilityTest.ordinaryForegroundAppsAreNeverRidePlatforms`, `foregroundTransitionsNeverAttributeOrdinaryAppWindows` |
| Background lifecycle | `processDeathOfForegroundServiceIsServiceStopped`, `userIntentWinsOverTransientConditions`, existing `MonitoringStatusPolicy` tests |
| Service reconnection | `enabledInSettingsButUnboundIsNeverActive`, `serviceReconnectionReturnsToActive` |
| Process death | `processDeathOfForegroundServiceIsServiceStopped`, `screenContextSurvivesProcessRecreationAndIsBounded`, `DuplicateTapIncidentTest.t7_…` |
| Screen lock / screen off | `screenOffAndLockAreExplicitStates`, `screenStatesAreClassifiedAndCountedSeparately` |
| Permission revocation | `permissionRevocation` |
| Battery restrictions | `batteryRestrictionsAndOcrUnavailableAreCapabilityRestricted` |
| OCR unavailable | same (`ocr_unavailable_api_below_30`) |
| Window inaccessible | `inaccessibleWindowFallsBackOnlyToVerifiedRidePackage`, `systemUiAndKeyboardsAreTransientNotOffers` |
| Duplicate event races | `concurrentCountsAreNotLost`; `DuplicateTapIncidentTest.t2_…` (proposed guard) |
| Duplicate offer candidates | `DuplicateTapIncidentTest.defect_*`, `t1`, `t3` |
| Cross-platform package identification | `crossPlatformPackageIdentification` |
| Diagnostics redaction | `all_app_background_test.dart` "diagnostics export keeps screen context counts and drops hostile keys", existing `diagnostics_export_test.dart` |
| UI never shows ACTIVE falsely | `all_app_background_test.dart` "status pill never shows MONITORING unless ACTIVE", "fully active only when…" |
| All 10 states reachable and mapped | `everyStateIsReachable` (Kotlin), "every native monitoring state maps" (Dart) |

During development, one test (`screenOffAndLockAreExplicitStates`) failed and exposed a real design flaw: a stale heartbeat during sleep was classified SERVICE_STOPPED. The policy was fixed (screen-off absorbs it), and the test is unchanged. One Dart expectation used the wrong timestamp format and was corrected.
