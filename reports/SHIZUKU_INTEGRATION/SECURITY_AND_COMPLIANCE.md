# Phase 5: Security and Compliance

## 1. Threat model change if Shizuku is authorized for ShyBlack
ShyBlack already holds an AccessibilityService that reads every ride app window. Adding shell identity would let any code path in ShyBlack, or any bug in it, also:
- **inject input into any app** (`INJECT_EVENTS`), including GPay, PhonePe and Paytm. `SecureAppPolicy` only gates ShyBlack's own accessibility analysis and cannot police shell calls;
- **read the frame buffer** of any non-secure screen;
- **read system logs** (`READ_LOGS`), which may contain other apps' personal data;
- **force-stop apps, change app-ops and secure settings, and grant runtime permissions.**

**Repo exposure:** the repo is public, so these code paths are visible to anyone.

**Developer settings:** Shizuku needs Developer options and Wireless debugging enabled during every shift.
- That keeps an ADB service reachable on the Wi-Fi network. It is pairing-protected, but still an attack surface.
- Some payment and banking apps refuse to run while developer options or ADB are on. NOT VERIFIED for the driver's specific UPI apps. This would directly harm a driver who takes UPI payments.

**Supply chain:** on Android 17 only **unofficial forks** of Shizuku claim to work, so the driver would install a shell-privileged APK from an unvetted source.

## 2. Mandatory restrictions (this task, Phase 5): status

| Restriction | How Shizuku relates | Status |
|---|---|---|
| Never bypass Uber/Rapido/Ola security protections | Shell input injection is the known way around Uber/Ola ignoring accessibility taps | **Upheld: not proposed** |
| Never disable Android security mechanisms | Shizuku requires keeping wireless debugging on; it does not disable a mechanism itself | Upheld; risk noted |
| Never inject unauthorized input | `INJECT_EVENTS` is excluded from the design allowlist | **Upheld** |
| Never access protected app memory | Not possible as shell; not proposed | Upheld |
| Never extract authentication tokens | Not proposed; `READ_LOGS` excluded | Upheld |
| Never perform unauthorized ride acceptance | No acceptance was performed in this task | Upheld (this task). See §4 for current code |
| Never weaken ComplianceGate | Not touched | Upheld |
| Preserve manual acceptance | Not touched | Upheld |
| Keep productionAutoAcceptEnabled=false unless officially authorized | **Conflicts with the current code**; see §4 | **OPEN: owner decision** |

## 3. Policy considerations
- Play's AccessibilityService policy and the Android 17 Advanced Protection change (press, March 2026) both narrow what non-accessibility-tool apps may do.
- Pairing an accessibility automation app with shell-level injection is the pattern those changes target. It would likely draw Play Protect or Play policy enforcement (ANALYSIS, not verified).
- If the driver turns Advanced Protection on, ShyBlack's accessibility grant is revoked. Shizuku cannot fix that legitimately.

## 4. Discrepancy found: auto-accept authorization (CODE)
- This task requires auto-accept to stay off unless a documented, officially authorized integration exists.
- The current code has `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true` and `MANUAL_ONLY = emptySet()`, set on 2026-12-13 by explicit owner instruction. The KDoc says no platform has given written authorization.
- The production switch still defaults to OFF and needs the confirmed dialog, so the default is OFF, but the driver can enable it.
- No official Uber, Ola or Rapido driver-acceptance API exists (`reports/UBER_THREE_APPROACH_INVESTIGATION/APPROACH_1_OFFICIAL_API.md`).
- **This audit changed nothing** (Phase 1 and the execution rules forbid code changes). The owner should decide whether this task's Phase 5 rule replaces the 2026-12-13 instruction. If it does, the change is to set the gate back to `false` (Kotlin and the Dart mirror) and rerun both test suites.
