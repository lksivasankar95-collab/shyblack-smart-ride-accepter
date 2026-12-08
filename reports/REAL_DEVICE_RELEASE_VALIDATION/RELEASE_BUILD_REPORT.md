# Release Build Report

Date: 2026-12-08 (Asia/Kolkata)
Project: `E:\Shy Black\shyblack_smart_ride_accepter`
Build mode: `release`
Target: Android APK

## Result: PASS (signed release APK built and verified)

## Signing configuration

- Signing material was already present locally; no new keystore was generated.
- Credentials source: git-ignored local evidence file `evidence/usb_e2e_20261204_200917/signing-credentials.txt`.
- Keystore: git-ignored local `evidence/usb_e2e_20261204_200917/shyblack_e2e_release.jks`.
- All four required values were present and non-empty: keystore path, key alias, keystore password, key password.
- Values were injected into the build process as `SHYBLACK_*` environment variables for the build command only.
- No credential value was printed, logged, committed, or pushed.
- No `key.properties` file was created or committed.

## Build steps

```text
flutter clean
flutter pub get
flutter build apk --release
```

Result:

```text
Running Gradle task 'assembleRelease'... 489.0s
√ Built build\app\outputs\flutter-apk\app-release.apk (82.5MB)
Build exit code: 0
```

- `flutter clean` removed the previous stale release APK dated 2026-12-05 before this build.
- The built APK is a new artifact, not the prior file.

## APK artifact

| Field | Value |
|---|---|
| Path | `build\app\outputs\flutter-apk\app-release.apk` |
| Size | 86,483,281 bytes (82.5 MB) |
| Timestamp | 2026-12-08 05:31:16 |
| SHA-256 | `8FE7CC321377AB0C0B85B1B89D2D735760B67C151F9D5191FF143B85E676F8A7` |

The artifact remains under the git-ignored `build/` directory and was not committed.

## Package metadata

```text
package: name='com.shyblack.shyblack_smart_ride_accepter'
versionCode='1'
versionName='1.0.0'
minSdkVersion='28'
targetSdkVersion='36'
application-label:'ShyBlack Smart Ride Accepter'
native-code: 'arm64-v8a' 'armeabi-v7a' 'x86_64'
```

## Signature verification

`apksigner verify --verbose --print-certs` result:

```text
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): false
Verified using v3.1 scheme (APK Signature Scheme v3.1): false
Verified using v3.2 scheme (APK Signature Scheme v3.2): false
Verified using v4 scheme (APK Signature Scheme v4): false
Number of signers: 1
V2 Signer: certificate DN: CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN
V2 Signer: certificate SHA-256 digest: cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6
V2 Signer: certificate SHA-1 digest: 5974419ecf0f0989353f142d3687a80d3697253b
V2 Signer: key algorithm: RSA
V2 Signer: key size (bits): 2048
V2 Signer: public key SHA-256 digest: bdb456b2626f3af1232b084d8d862b6e206f63a698b255547dfc0df699679397
```

## Notes and limitations

- The APK is genuinely release-signed and is not debug-signed.
- The available signing identity is the existing local E2E/QA keystore (`CN=ShyBlack E2E, OU=QA`). Production identity ownership was not independently verified.
- Signature compatibility with any app currently installed on the target phone could not be checked because the device is not connected.
- Build logs: `E:\Shy Black\release-clean.log`, `E:\Shy Black\release-pub-get.log`, `E:\Shy Black\release-build-signed.log`.
