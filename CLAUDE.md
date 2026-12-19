# ShyBlack Smart Ride Accepter — Claude Code Guide

Flutter (Dart, Riverpod 3, sqflite) app with a Kotlin Android layer that watches the
Rapido, Uber and Ola **driver** apps through an AccessibilityService. It extracts fares
from on-screen text or ML Kit OCR, filters them against a minimum fare and a maximum
pickup distance, and (only when production auto-accept is explicitly enabled) taps
the platform's Accept/Match/Confirm control.

## Architecture map

| Layer | Location | Notes |
|---|---|---|
| Flutter UI / state | `lib/features/*`, `lib/core/*`, `lib/domain/*`, `lib/data/*` | Riverpod `Notifier`/`AsyncNotifier`; SQLite DB `shyblack_smart_ride.db` (schema v9, `lib/core/database/app_database.dart`) |
| Bridge | `android/.../MainActivity.kt`, `lib/core/services/native_bridge.dart` | MethodChannel `com.shyblack.ride/control`; EventChannel `com.shyblack.ride/events` (no Dart listener) |
| Detection | `android/.../accessibility/ShyBlackAccessibilityService.kt` | Event-driven + 800 ms periodic tick; window-tree text, OCR fallback |
| Policies (pure, unit-tested) | `android/.../accessibility/*Policy.kt`, `UberOrderDetectionEngine.kt`, `platform/FareExtractor.kt`, `platform/RupeeMisreadRecovery.kt` | Authoritative production decision logic |
| Native state | `android/.../database/DetectionStore.kt` | SharedPreferences `shyblack_detection_store` (settings, status, pending queue JSON, diagnostics) |
| Lifecycle | `android/.../service/*` | Foreground service (specialUse), heartbeat, boot/update restore receiver |

`android/...` = `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter`.

The Dart `lib/features/fare_detection/*` parser is **not** the production decision path;
it powers the Detection Lab and UI examples only. Production decisions are made in Kotlin.

## Commands (verified from repo history)

```bash
flutter pub get
flutter analyze
flutter test                                   # Dart/Flutter unit tests in test/
cd android && ./gradlew :app:testDebugUnitTest # Kotlin JVM tests (gradlew.bat on cmd/PowerShell)
flutter build apk --debug
flutter build apk --release                    # needs SHYBLACK_KEYSTORE_PATH/_KEY_ALIAS/_KEYSTORE_PASSWORD/_KEY_PASSWORD
```

Logcat tags: `ShyBlackTiming`, `ShyBlackDiag`, `ShyBlackProvider`, `ShyBlackAutoAcceptTest`, `ShyBlackService`, `ShyBlackRestart`.
Package: `com.shyblack.shyblack_smart_ride_accepter`.

## Global engineering rules

1. Read the existing implementation before modifying code.
2. Never invent completed functionality. Reports in the repo root are frequently stale or contradictory; the code is the source of truth.
3. Never hide, skip, or delete failing tests.
4. Never delete existing reports or evidence (`*.md` reports, `evidence/`).
5. Never modify unrelated modules.
6. Never weaken security or safety restrictions (UPI/secure-app protection, dispatch authorization, stale-offer checks, debug-only intent controls) to make tests pass.
7. Never perform real platform actions (real ride acceptance, taps in ride or payment apps) without explicit, per-session authorization from the user.
8. Never use fake, synthetic, or replayed data as proof of real-device success.
9. Always label results as **SIMULATED**, **UNIT**, **EMULATOR**, or **REAL DEVICE**.
10. Always preserve existing functionality; behavior changes must be intentional and stated.
11. Run the relevant tests after modifications (see Commands).
12. Report the exact files changed.
13. Report test results (pass/fail counts) and unresolved blockers.
14. Never claim success without verifiable evidence (command output, logcat excerpt, screenshot, DB query).

## Safety invariants (do not regress)

- Production auto-accept defaults to OFF (`automaticAcceptanceEnabled = false`) and is enabled only through the confirmed Settings dialog.
- Test mode forces `realPlatformActionsAllowed = false` (`DetectionStore.enableAutoAcceptTestMode`).
- ADB/intent operator controls work only in debuggable builds (`OperatorControlPolicy`).
- Dispatch re-validates monitoring state, secure-app/UPI state, foreground platform, node freshness and window ownership (`DispatchAuthorizationPolicy`).
- Missing pickup distance or ambiguous fare must never auto-accept (fail closed).
- Never analyse ShyBlack's own windows or protected payment apps.

## Local data privacy (permanent owner rule, 2026-12-19 — release-blocking)

Audit data flows before every code change. Any change that sends ride-related data to a server is a release-blocking defect.

- ALL ride-related data stays on the device in local SQLite / SharedPreferences: ride history, detected offers, OCR text, fares, pickup locations, destinations, action attempts, acceptance events, diagnostics and logs.
- Never upload it. No cloud tables, APIs, Firebase collections, analytics events, telemetry, background uploads or sync jobs for ride data.
- The backend (Firebase Functions/Firestore, Razorpay) is ONLY for payments: account/session, subscription, entitlement, payments, mandates, renewals, Razorpay webhooks, admin roles. Keep it completely separate from ride storage.
- Local migrations must preserve existing history. Cloud backup/device transfer stay excluded (`data_extraction_rules.xml`, `allowBackup=false`); document honestly that clearing data, uninstalling or changing phones deletes ride history permanently.
- Guard test: `test/data_privacy_guard_test.dart` (allow-list of the only files that may reach the network). Extend the allow-list only for payment code.

## Known open issues

See `.claude/skills/project-audit/references/known-issues.md` (audit of 2026-12-10). Check it
before "fixing" something already understood, and update it when an issue is resolved.

## Skills

Project skills live in `.claude/skills/`. Each skill has its own `SKILL.md`; reports follow
`engineering-reporting`.
