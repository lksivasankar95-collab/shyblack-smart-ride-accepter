# Remaining blockers and open defects after Phases 0–3

Date: 2026-12-12.

## Blocking

| # | Blocker | Why it blocks | What clears it |
|---|---|---|---|
| B1 | **No second-device evidence (Phase 0)** | The external user's "0 accepted" root cause is still undetermined. Phases 1–3 make it diagnosable but have not diagnosed it | Run DEVICE_EVIDENCE_TEMPLATE.md on that phone and attach the export |
| B2 | **No device run of this build** | `adb devices` listed no device. The new UI, `getDeviceReport` and `shareText` are compiled (debug APK built) but never executed. All results are UNIT | Install on the developer's moto g57 (REAL DEVICE). Check the Diagnostics device section, one export and the History outcome labels against logcat `ShyBlackTiming` |
| B3 | **Real export not yet inspected** | The privacy audit is UNIT-only | Inspect one real export with `findLeaks` and by eye |

## Known defects deliberately left alone (out of scope: would change detection or acceptance behaviour)

| ID | Defect | Why not fixed here |
|---|---|---|
| U4 | Action-label check matches `"$text $description"`, so a node whose text and description are both "Accept" is not recognized | Fixing it changes which button is tapped (new auto-accept behaviour). Needs its own reviewed change and REAL DEVICE proof |
| U5 | Button labels and confirmation phrases are English-only | Same: changes target selection and verification. The export now records `actionLabel` letters so the language can be confirmed first |
| S2 | No native EXPIRED state | Dart now shows a stale authorized-but-never-dispatched row as OFFER_EXPIRED, and a stale delivered tap as VERIFICATION_UNKNOWN. Native still holds them non-terminal. Adding a native state touches the lifecycle used by dispatch |
| S3 | Verification FAILED scans all platform windows | Changes verification outcomes. Belongs to the verification redesign |
| L9 | Confidence threshold not synced to native | Changes eligibility, which is explicitly forbidden in this mission |
| (none) | AccessibilityService size (3.6k lines), platform adapters | The mission says stop after Phase 3 |

## External (unchanged from the master audit)

- Google Play Accessibility policy (autonomous actions by non-tool apps).
- Android 16+ `accessibilityDataSensitive`.
- Uber terms. Uber stays **manual-only** (`PlatformReadiness.MANUAL_ONLY`, `PlatformInteractionPolicy`).
- Ola has **no device evidence** (`unverified_no_device_evidence`).
- Rapido is verified on **one device** only (9 node dispatches, 3 CONFIRMED).
