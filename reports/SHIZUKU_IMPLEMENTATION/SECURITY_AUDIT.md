# Security Audit: Shizuku Integration

## Requirement checklist (Step 6)
| Requirement | How it is met | Enforced by |
|---|---|---|
| No fake finger touches | No `injectInputEvent`, `input`, `dispatchGesture` or `performAction` in `shizuku/` | `ShizukuSafetyTest` forbidden-API scan (UNIT) |
| No bypass of Uber/Rapido/Ola security | Module isolated from ride code; no command execution | Isolation scan: `accessibility/`, `platform/`, `database/`, `service/`, `floating/`, `ocr/`, `entitlement/` must not reference `rikka.shizuku` or `.shizuku.` (UNIT) |
| No protected app memory or tokens | No `newProcess`, `bindUserService`, `transactRemote`, `ShizukuBinderWrapper`, `logcat` or `READ_LOGS` use | Forbidden-API scan (UNIT) |
| No interference with GPay/PhonePe/banking | No command names another package; the only package queried is the Shizuku manager's own version | Code review; `SecureAppPolicy` unchanged |
| No unauthorized commands against other apps | No commands at all | Forbidden-API scan |
| Do not disable Android protections | No settings writes, no `pm grant`, no `force-stop`, no `Shizuku.exit` | Forbidden-API scan |
| Do not weaken ComplianceGate | `ComplianceGate.kt`, `PlatformInteractionPolicy`, `DispatchAuthorizationPolicy` and `AutoAcceptPolicy` untouched (`git diff` shows only the 4 modified files listed in IMPLEMENTATION_REPORT) | git diff |
| No unauthorized automatic acceptance | Shizuku is not part of the acceptance path; nothing new taps anything | Isolation scan |

## Attack surface added
1. **Exported `ShizukuProvider`:** guarded by `INTERACT_ACROSS_USERS_FULL` (signature|installer), so ordinary apps cannot call it. Its `call()` only accepts a binder or returns the stored one (library code inspected with `javap`).
2. **Binder from the Shizuku server:** ShyBlack calls only read-only methods on it (version, uid, SELinux context, permission checks).
3. **Sui auto-initialisation** in the provider's `onCreate`: one binder lookup per process start. Library default; documented in DEPENDENCY_AUDIT.
4. **Own prefs file `shyblack_shizuku`:** a single boolean. It is excluded from backup by the existing `data_extraction_rules.xml` (`sharedpref` excluded) and `allowBackup=false`.

## Residual risk (outside ShyBlack's control)
Granting ShyBlack in Shizuku gives the ShyBlack **uid** a shell-capable binder. A future code change could misuse it. Mitigations:
- the source-scan tests fail on the dangerous APIs;
- the module is small (5 files);
- the driver can "Turn off" or revoke at any time.

Shizuku itself needs Developer options and wireless debugging (see `reports/SHIZUKU_INTEGRATION/SECURITY_AND_COMPLIANCE.md` §1). Some UPI or banking apps may refuse to run with those on; not verified.

## Privacy
- No other app's data is collected: exit reasons and standby bucket are for ShyBlack's own package.
- Nothing leaves the device.
- Logcat (`ShyBlackShizuku`) logs only event names and error class/message.

## Open item unchanged from the audit
ComplianceGate remains `true` (owner decision 2026-12-13). This task did not change it.
