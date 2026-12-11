# APK Signature and Hash

Captured 2026-12-11 05:55:22 +0530 (`logs/apk_info.txt`).

| Field | Value |
|---|---|
| File | `build/app/outputs/flutter-apk/app-release.apk` |
| Modified | 2026-12-11 05:55:12 +0530 |
| Size | 86,517,085 bytes (82.5 MB) |
| SHA-256 | `d8ca591f2887d06048c0c42b9d7fd1ebdf1a535a4a8464cdfe4a2e979117527f` |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| versionName / versionCode | `1.0.1` / `3` |
| compileSdk / targetSdk / minSdk | 36 / 36 / 28 |

## `apksigner verify --verbose --print-certs`
```
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): false
Number of signers: 1
V2 Signer: certificate DN: CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN
V2 Signer: certificate SHA-256 digest: cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6
V2 Signer: certificate SHA-1 digest: 5974419ecf0f0989353f142d3687a80d3697253b
V2 Signer: key algorithm: RSA, key size (bits): 2048
```

The certificate matches the QA identity recorded in `reports/PRODUCTION_REMEDIATION/PHASE_7_DEVICE_RECOVERY_REPORT.md`
(`cbec7421…63a6`). It is **not** a production identity.

## Installed APK on device (REAL DEVICE)
`sha256sum` of `/data/app/.../base.apk` on ZN5224DQ2V =
`d8ca591f2887d06048c0c42b9d7fd1ebdf1a535a4a8464cdfe4a2e979117527f`. **Matches** the built artifact (`logs/install.txt`).
