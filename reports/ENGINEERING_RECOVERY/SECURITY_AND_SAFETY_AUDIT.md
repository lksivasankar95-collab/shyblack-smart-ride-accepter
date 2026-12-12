# Security and Safety Audit

## 1. Safety invariants (CLAUDE.md), checked after this recovery

| Invariant | Status | How checked |
|---|---|---|
| Production auto-accept defaults OFF; enabled only via the confirmed dialog | Unchanged | No code touched in `AutoAcceptEnablePolicy` / Settings; device pref `automatic_acceptance_enabled=false` |
| Test mode forces `realPlatformActionsAllowed=false` | Unchanged | `DetectionStore.enableAutoAcceptTestMode` untouched; device pref `real_platform_actions_allowed=false` |
| ADB/intent operator controls are debug-only | Unchanged | `OperatorControlPolicy` untouched |
| Dispatch re-validates monitoring, secure/UPI, foreground, node freshness, window ownership | Unchanged, and **strengthened** by a single-flight claim placed *before* all of them | `dispatchRealAccept` |
| Missing pickup / ambiguous fare never auto-accepts | Unchanged | `AutoAcceptPolicy` untouched; the dedupe pickup rule treats unknown pickup as "same offer" (never as a new offer that could dispatch) |
| Never analyse ShyBlack's own windows or protected payment apps | Unchanged | `isSelfPackage`, `SecureAppPolicy` untouched |
| Uber fixed MANUAL | Unchanged | `PlatformInteractionPolicy` untouched |

## 2. Can any change in this recovery cause a tap that would not have happened before?

| Change | Can it add a tap? | Analysis |
|---|---|---|
| Single-flight guard | No; it only removes taps | It returns early (blocked) on refusal and is otherwise transparent |
| Identity/dedupe | No net increase | It turns more frames into duplicates. Frames split by pickup (> 0.3 km) were already new records under the old fingerprint rule. Any second dispatch on the same fare is refused by the guard |
| O1 test-mode persistence | No | It runs only when `testMode`; real dispatch requires `!testMode` |
| U4 `labelForNode` | **Yes, in principle**: a node labelled "Accept" in both text and description becomes a valid target where it was not before | It still needs the strict allowlist with negative words, `ActionTargetSelector` (exactly one candidate), and full dispatch re-validation. No such node has been observed on Rapido (Rapido uses "CONFIRM" text only). Stated as a behaviour change |
| DR1 / DR2 detection | DR2 can let one more frame of an active ride window be inspected | That frame passes the same decision and dispatch gates |

## 3. Privacy

- No screen text, addresses or identity keys are added to logs. New log lines carry ids, platform, fare in paise, claim ids and statuses only.
- Claim store `action_single_flight_claims` holds `platform|farePaise`, a UUID, timestamps and a status. No PII.
- The session capture `logs/live_capture_redacted.txt` is limited to ShyBlack tags, with `ocr-text` payloads replaced by `[redacted: screen text]`. The unredacted capture stayed in the local scratchpad and is not committed.
- No screenshots were taken in this task (an earlier run accidentally captured addresses and a personal notification; that approach was avoided).
- The prior-session working-tree change to the committed `reports/INDUSTRY_BENCHMARK/logs/phase5_logcat.txt` appends 210 system `input_interaction` lines that name other apps the user used (e.g. Chrome). **It is not committed** and is left in the working tree.

## 4. Repository secrets scan (before commit)

See `TEST_RESULTS.md` §4 for the command output. Patterns: keystore/jks files, `.env`, `key.properties`, `password=`, `storePassword`, API-key prefixes, private keys.

## 5. Platform terms

See `ACCEPTANCE_PIPELINE_AUDIT.md` §5. No platform authorization for automated acceptance exists in evidence, so all three platforms are classified BLOCKED for automated acceptance. No bypass of any platform protection was attempted (Uber's ignored taps were not worked around).
