# Final Verdict — Uber / Ola automation research (2026-12-13/14)

## Uber Driver: **BLOCKED**

- Detection and extraction work (REAL DEVICE, OCR path).
- Uber exposes no accessibility node for Match/Confirm.
- Accessibility gestures are delivered at the button but Uber does not act on them: 0 of 9 completed taps confirmed, 5 left the card on screen; 17/17 ignored earlier.
- The ShyBlack overlay was ruled out as the cause (U8 was installed).
- The only external "fix" found (Rider: Shizuku/ADB input injection) bypasses the platform restriction and is refused.
- No official Uber integration or driver setting exists for third-party acceptance.

**Shipped:** UC1. Uber taps stop after 3 proven rejections and the driver is told to accept by hand. This is a fresh trial on any Uber update or when auto-accept is re-confirmed.

## Ola Driver: **NOT TESTED**

Ola Driver 9.9.2.7.2 is installed, but no genuine Ola offer exists in any capture. No Ola-specific code was written, because there is no evidence to build it on. To unblock it, see the detect-only capture steps in OLA_ROOT_CAUSE.md.

## External projects

| Reference | Result |
|---|---|
| SmartDrivo | 404 (not inspectable) |
| Rider | decompiled, re-signed third-party APK with no license. No code reused. Its source independently corroborates the Uber finding |
| Reddit thread | unreadable (fetch blocked) |

## Build (installed 2026-12-14 03:14)

| | |
|---|---|
| APK | `build/app/outputs/flutter-apk/app-release.apk`, 14-12 00:04:01, 87.4 MB |
| SHA-256 | `a8a54263fedb8673224801e5201c3c38f89a3c3e2828f54295aca1756dcd0d0c` |
| Signer | QA certificate SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239`, the same as the installed app |
| UC1 code | present in `classes.dex`; entitlement public key embedded |
| Installed on phone | **YES**, 2026-12-14 03:14:54 via `adb install -r` (see INSTALL_VALIDATION.md) |

## Source files changed (uncommitted)

**Modified:**

- `android/.../accessibility/ActionClaimLifecyclePolicy.kt`
- `android/.../accessibility/ShyBlackAccessibilityService.kt`
- `android/.../database/DetectionStore.kt`
- `android/.../service/MonitoringRestartReceiver.kt` (NT1)
- `android/.../service/NotificationHelper.kt` (NT1)
- `lib/domain/entities/offer_outcome.dart`

**New:**

- `android/.../accessibility/UberInteractionCapabilityPolicy.kt`
- `android/.../service/AutoAcceptStatusText.kt` (NT1)
- `android/app/src/test/.../accessibility/UberInteractionCapabilityPolicyTest.kt`
- `android/app/src/test/.../service/AutoAcceptStatusTextTest.kt`
- `test/uber_platform_ignored_taps_reason_test.dart`

NT1 comes from the earlier "no tap happens" task in this session. Its notification wording also applies to Rapido alerts (text only; Rapido tap and decision logic are untouched).

## Tests

- Kotlin: 514/514 passing.
- Flutter: 346/346 passing.
- `flutter analyze`: clean.

## Safety

These are all unchanged:

- ComplianceGate
- entitlement and subscription checks
- single-flight duplicate protection
- the fare and pickup filters
- the auto-accept switch and the M6 forced-OFF behaviour
- fail-closed behaviour
- UPI and secure-app protection

UC1 can only withhold taps, never cause them. Nothing was pushed or committed, and no real tap was sent. The APK was installed afterwards on the owner's instruction (INSTALL_VALIDATION.md).

## Remaining blockers

1. Uber: a platform restriction. It can't be solved within the rules.
2. Ola: needs a genuine offer captured in detect-only mode.
3. Installed 2026-12-14 03:14; the dashboard still shows a stale "switched ON" banner after update (INSTALL_VALIDATION.md note A).
