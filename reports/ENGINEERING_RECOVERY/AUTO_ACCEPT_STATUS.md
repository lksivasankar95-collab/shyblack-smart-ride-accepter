# Automatic Acceptance: Status and Architecture (2026-12-12)

**Verdict: automatic acceptance is UNAVAILABLE by design. It is not broken and not "missing code".**
It is hard-blocked at build level by `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` (owner decision, commit `8e4115e`), because no ride platform has provided documented authorization. This task did not remove, bypass or weaken the gate. No real platform tap was sent. **Do not describe automatic acceptance as working.**

## Why the user sees "auto-accept missing"

| Layer | Behaviour in this build | Evidence | Label |
|---|---|---|---|
| Build gate | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false`; Dart mirror `kPlatformAcceptanceAuthorized = false` | `ComplianceHardBlockTest`, `test/compliance_gate_test.dart` | UNIT |
| Interaction mode | `PlatformInteractionPolicy.mode(...)` = MANUAL for Rapido, Uber and Ola, whatever the setting says | `everyPlatformIsManualOnlyInTheShippedBuild` | UNIT |
| Settings switch | Disabled (`onChanged: null`). Subtitle starts with "Automatic acceptance unavailable — platform authorization required." | `lib/core/compliance.dart` `Disclosures.autoAcceptDisabled`; `test/notification_status_test.dart` | UNIT |
| Pipeline | Eligible offers are evaluated, and the dispatch decision is turned into `simulated_not_executed:blocked_by_compliance_gate` | logcat `accept-simulated … reason=simulated_not_executed:blocked_by_compliance_gate` (see `NOTIFICATION_DEVICE_VALIDATION.md`) | REAL DEVICE |
| Test mode (ON, owner order) | Also forces `realPlatformActionsAllowed=false`. It is an independent second block | prefs `auto_accept_test_mode=true`, `real_platform_actions_allowed=false` | REAL DEVICE |

## Eligible offers are still identified correctly

Detection, fare extraction, pickup-distance checks and eligibility run unchanged. Eligible offers are persisted with `decisionCode`, pickup distance and state. See `NOTIFICATION_DEVICE_VALIDATION.md` for genuine offers recorded after this build was installed.

## What the driver sees instead (manual workflow, changed in this task)

| Surface | Text / behaviour |
|---|---|
| Notification (one per unique eligible offer) | Title `₹<fare> eligible offer • <Platform>`. Text "Automatic acceptance unavailable — platform authorization required." Action button **"Open <Platform> to accept"**, which opens the ride app's launcher activity. Tapping the body opens ShyBlack → History |
| History row | Gate-withheld offers read **"Auto-accept unavailable — authorization required"**, not "Tap blocked by safety check" |
| History detail | Rows **Automatic acceptance: "Automatic acceptance unavailable — platform authorization required"** and **Notification: sent / not sent / failed (reason)** |
| Dashboard | Eligible tile: "N notified • M not delivered — not acceptance". Tap-sent tile: "N withheld — auto-accept unavailable, authorization required" |
| "Accepted" | Counted only for `acceptedConfirmed`, which only native platform-screen verification writes. Simulated or withheld offers are never counted as taps or acceptances (`OfferOutcome.tapSent` / `isPlatformVerified`) |

The "Open <Platform> to accept" action uses `PackageManager.getLaunchIntentForPackage(<source package>)`, resolved from the package that showed the offer (Rapido `com.rapido.rider`, Uber `com.ubercab.driver`, Ola per `RidePlatform.packageNames`). It only brings the ride app to the front; ShyBlack does not interact with it. If the app cannot be opened, the action is omitted and the text says so.

## What would be required before any automatic acceptance could be enabled

These are prerequisites, not a plan to implement now.

1. **Documented, written authorization from each platform** (Uber; Rapido, operated by Roppen Transportation Services; Ola, operated by ANI Technologies), separately per platform. It must explicitly permit a third-party app to accept ride offers on a driver's behalf via on-device automation, on the driver's own account. Driver consent alone is not platform authorization. Each platform's driver terms must be checked for clauses on automation, bots or third-party tools, because a breach can lead to account suspension.
2. **Prefer a supported integration over UI automation.** If a platform offers an official driver-side or fleet-partner API, SDK or partner programme that supports offer acceptance, it should replace accessibility-based tapping. We know of no public driver-side offer-acceptance API for these three platforms; this must be confirmed with each platform, not assumed.
3. **Never bypass platform protections.** Uber already ignores accessibility taps on its offer card (REAL DEVICE earlier: 0/17). Working around that (fake touches, input injection, changing `isAccessibilityTool`) is out of bounds whatever any authorization says.
4. **Google Play policy.** Any build using an AccessibilityService for automation must meet Play's Accessibility API policy: prominent disclosure, consent, accurate declaration. The current disclosures say ShyBlack never taps; they must be rewritten before any change.
5. **Engineering conditions before flipping anything:**
   - The authorization document must be stored with the release evidence.
   - The gate should become **per-platform**, not one global switch.
   - The duplicate-action single-flight guard must be device-verified, and `markDispatched` wired up.
   - S3 (failure inferred from old screens) must be resolved.
   - Confirmation must stay independent: "Accepted" only from the platform's own accepted screen.
   - The owner must re-authorize per session, as CLAUDE.md rule 7 requires.

## Remaining blockers

- No platform authorization (hard blocker for any automation).
- Ola is unverified on the device (0 offers observed).
- The minimum fare on the device is still ₹42; the owner wants ₹50 (set it in ShyBlack → Fare settings).
