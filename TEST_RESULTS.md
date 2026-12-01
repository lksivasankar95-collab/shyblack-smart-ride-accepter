# Test Results

Date: 2026-12-01
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
App: `com.shyblack.shyblack_smart_ride_accepter` `1.0.0` (`versionCode=1`)

## 1. Commands and Results

| Command | Working directory | Result |
|---|---|---|
| `flutter clean` | project root | PASS |
| `flutter pub get` | project root | PASS |
| `flutter analyze` | project root | PASS, `No issues found!` |
| `flutter test --reporter compact` | project root | PASS, 82 tests |
| `.\gradlew.bat testDebugUnitTest --console=plain --no-daemon` | `android` | PASS, 32 tests, 0 failures, 0 errors |
| `flutter build apk --debug` | project root | PASS |
| `flutter build apk --release` | project root | PASS |

## 2. Dart Test Result

```text
00:27 +82: All tests passed!
```

Coverage areas:

- Fare parser formats and negative keywords.
- Decimal paise extraction.
- Currency + Accept fallback.
- Expired offers.
- Promotional, wallet, cashback, and per-kilometre rejection.
- Decision boundaries for ₹30, ₹50, ₹80, ₹100.
- Dynamic Decision Rules generation.
- SQLite settings persistence.
- Paise round-trip.
- Database version 1 to version 3 migration.
- Acceptance state transitions and expiry.
- Same-fare, different-fingerprint offers.
- UPI protected-package policy.
- Monitoring session transitions.
- Offer deduplication and fingerprint stability.

## 3. Kotlin Test Result

Gradle summary:

```text
BUILD SUCCESSFUL in 2m 37s
118 actionable tasks: 9 executed, 109 up-to-date
```

Parsed XML report summary:

```text
Tests=32 Failures=0 Errors=0
```

Suites:

- `OfferIntakeGuardTest`
- `FareExtractorTest`
- `FareLatencyTest`
- `SecureAppPolicyTest`

## 4. Static Analysis

```text
flutter analyze
Analyzing shyblack_smart_ride_accepter...
No issues found! (ran in 12.2s)
```

## 5. Build Outputs

| Artifact | Path | Size | SHA-256 |
|---|---|---|---|
| Debug APK | `build\app\outputs\flutter-apk\app-debug.apk` | 205,540,309 bytes (196.02 MB) | `5D4A7418A1FE558E2732D50046DE45DD10987CD5885C3FC0338D79F9C0D0BADB` |
| Release APK | `build\app\outputs\flutter-apk\app-release.apk` | 85,664,101 bytes (81.70 MB) | `EA70A5E410038AE2A91E6248D8F0E90C930AA4B0D549E5DFF5BC94D8DC3B0424` |

## 6. APK Metadata

```text
package: com.shyblack.shyblack_smart_ride_accepter
versionCode: 1
versionName: 1.0.0
minSdkVersion: 28
targetSdkVersion: 36
compileSdkVersion: 36
launchable-activity: com.shyblack.shyblack_smart_ride_accepter.MainActivity
```

## 7. Signing Status

`apksigner verify` on the release APK:

```text
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
V2 Signer: certificate DN: C=US, O=Android, CN=Android Debug
V2 Signer: certificate SHA-256 digest:
454793cc3bc04b452b139f6b388b07822526fe7181d22aa5065fd452fd089e7c
```

The release APK is debug-signed. It is not Play Store-ready. The existing signing configuration was not replaced because no production keystore was provided.

## 8. Build Warnings

Observed and non-blocking:

- Gradle reports deprecated `org.jetbrains.kotlin.android` usage across Flutter plugins.
- `android.builtInKotlin=false` and `android.newDsl=false` are deprecated.
- A single-use Gradle daemon was forked because `--no-daemon` was used.
- Material icon font was tree-shaken by 99.4 percent in the release build.

No compile errors, test failures, or analyzer issues remain.

## 9. Test Limitations

- Automated tests do not prove live Rapido/Uber/Ola offer capture.
- Automated tests do not prove automatic acceptance.
- Automated tests do not prove payment-app compatibility.
- The physical-device live-offer path remains blocked by the absence of a real offer during the monitored window.
