# Final Validation Report: AR1 release integration

Date: 2026-12-13, 22:30–23:00 IST. Branch `platform-aware-fixes-1.0.14`, HEAD `bb1ef94`.
**Verdict: PARTIAL.** Build, tests, signature check and install pass. Live acceptance was NOT verified.

## 1. Original root cause
The Rapido ₹108 row was refused by the single-flight duplicate guard (key `rapido|10800`, 60 s rolling
hold). A granted claim was never released when its attempt stopped before any tap (D), and
pre-reboot claims could linger (C). History mislabelled the refusal as "Action failed" and the method as
"Notification + manual driver action" (H). Which earlier attempt held the ₹108 claim is **unproven**
(logs rotated). Details: ROOT_CAUSE_REPORT.md.

## 2. Code changes (uncommitted)
- `android/.../accessibility/ActionSingleFlightGuard.kt`: `release()`, reboot-safe liveness.
- `android/.../accessibility/ActionClaimLifecyclePolicy.kt` (new): release, verification and state rules.
- `android/.../accessibility/ShyBlackAccessibilityService.kt`: claim bookkeeping, `markDispatched` wiring, release on pre-tap block / verification FAILED.
- `lib/domain/entities/offer_outcome.dart`, `lib/features/ride_history/ride_history_page.dart`: refusal text, evidence-based acceptance method.
- Tests: `AutoAcceptRootCauseTest.kt` (13), `test/acceptance_method_classification_test.dart` (9).
- Docs: `.claude/skills/project-audit/references/known-issues.md` (AR1 entry), reports in this folder.

## 3. Audit of the requested properties (code reading + UNIT)
| Property | Result |
|---|---|
| Failed pre-tap attempt releases its claim | YES: every `recordDispatchBlocked` site is pre-tap. Exceptions held: `blocked_duplicate_action`, `failed_duplicate_dispatch_suppressed`, unknown reasons. Release checks `actionEventId` |
| Dispatched tap cannot be repeated | YES: DISPATCHED stays held; refusals extend the hold; record-level `gestureDispatchedOffers` unchanged |
| Uncertain outcome is conservative | YES: click false, exception, cancelled gesture, UNVERIFIED and STILL_OFFERING all keep the claim |
| Reboot leaves no stale lock | YES: a claim more than `holdMs` in the future is discarded; ms skew is still held (t10) |
| Same-fare offers distinguished | **Records: yes** (label + pickup ±0.3 km + 30 s gap). **Actions: no, deliberately** (platform + fare). A different same-fare offer within 60 s of a delivered tap is still refused (fail closed; pickup-aware keys would reopen the D1 double tap) |
| No duplicate taps from OCR / repeated events | YES (UNIT t02, t03; existing D1 tests 17/17) |
| History labels reflect outcomes | YES (Dart groups 11/12); approved ≠ tap, delivered ≠ accepted, driver report ≠ automatic |

## 4. Subscription / authorization preserved
Not modified by this work: `functions/*`, `firestore.rules`, `lib/features/subscription/*`, `entitlement/*`,
`ComplianceGate`, `DispatchAuthorizationPolicy`, `EntitlementGate`. The other session's billing work is committed
(`bb1ef94`) and untouched. The entitlement check (`EntitlementGate.isValid`) still gates the decision and the dispatch.
A subscription is not platform permission: `ComplianceGate` and `PlatformInteractionPolicy` are independent of it.

## 5. Tests
| Suite | Result |
|---|---|
| `flutter analyze` | No issues found |
| `flutter test` | 345 passed, 0 failed |
| Kotlin `:app:testDebugUnitTest` | 499 tests, 0 failures, 0 errors, 0 skipped (50 classes). Gradle reported the task UP-TO-DATE: results from the 16:59 UTC run on identical inputs |
| Backend `functions` `npm test` | 52 passed, 0 failed |
| Firestore rules (emulator) | 10 passed, 0 failed (`firebase emulators:exec … npm --prefix firestore-tests test` from the repo root; the `emulator-test` npm script fails when run from inside `firestore-tests`, a pre-existing path issue) |

## 6. Release APK
`build/app/outputs/flutter-apk/app-release.apk`, 91,604,263 bytes, 1.0.14 (16),
SHA-256 `2079fce4485517cbaf87e083493c9a8ade7ef1d7a5f6c009cd356f0a01f1a04c`.
- Entitlement public key embedded: **yes** (DER SHA-256 `cbaf8f47…761754`, the same as the deployed backend key).
- **Correction:** the APK built in the previous step (`0850b828…`) had **no** entitlement key (the variable was not loaded into the build process). It would have failed closed (auto-accept impossible). It was never installed.
- APK secret scan (dex, assets, json, properties): no `rzp_test_`, `rzp_live_`, private key PEM, `whsec`, `storePassword` or signing-key name.
- Git diff / report scan: no secrets, emails, phone numbers or addresses (two regex false positives: a hex digest, and "broadcast").
- Firebase config: project `shyblack-trading-intelli-3ce5b`, package matches.

## 7. Signing and installation
| | Certificate SHA-256 |
|---|---|
| Installed app (pulled base.apk) | `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` |
| New APK | `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (match, QA key reused, no new keystore) |

`adb install -r` → `Success` (`logs/install.txt`). Pulled installed APK SHA-256 = `2079fce4…1a04c` (matches the build).
- firstInstallTime 2026-12-13 08:56:00, unchanged (no uninstall, so app data kept). lastUpdateTime 19:45:00 → 22:58:07.
- Accessibility service still enabled and re-bound (`ServiceRecord b7226d0`).
- `ShyBlackRestart: restart-broadcast action=MY_PACKAGE_REPLACED status=stopped platforms=3`: monitoring was already stopped before the install.
- **M6 side-effect (by design):** the update receiver calls `forceAutomaticAcceptanceOff()`. Production auto-accept is now OFF until the owner re-enables it in Settings (confirmed dialog).
- Login / History visually intact: **NOT VERIFIED**. The phone was in active use (game in the foreground), so the app UI was not opened. App data is retained per `firstInstallTime`.
- Side note: `adb logcat -c` cleared the phone's log buffer before the install capture (no AR1 evidence was in it).

## 8. Real-device offer testing
**Not performed.** No explicit authorization for live acceptance was given this session. Monitoring was stopped,
auto-accept was forced OFF by the update, and the owner was using the phone.
| Platform | Offer | Fare | Pickup | Detected | Decision | Guard | Dispatched | Android result | Platform confirmed | Outcome |
|---|---|---|---|---|---|---|---|---|---|---|
| – | none observed | – | – | – | – | – | – | – | – | – |

Read-only state not verifiable without the UI: monitoring switch (inferred OFF from `status=stopped`), Firebase
session, subscription status, auto-accept switch (forced OFF by the update).

## 9. Remaining blockers / platform limitations
1. Live acceptance unverified. It needs the owner to start monitoring, re-enable auto-accept and authorize real taps for a session.
2. No documented Rapido/Uber/Ola authorization for automated acceptance (B2). `ComplianceGate` is enabled by the owner's decision only. A paid subscription does not grant platform permission. Uber has ignored synthetic taps (0/17 earlier). Rapido has its own native Auto Accept.
3. Case A (different same-fare offers within 60 s after a delivered tap) is refused by design.
4. The ₹108 predecessor is unproven. Check History for another Rapido ₹108 row in the preceding 60 s.
5. Uber records still split one card into several rows (the guard prevents a second tap).
