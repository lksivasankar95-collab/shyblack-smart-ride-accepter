# Git Regression Comparison: Rapido automatic acceptance

Branches: `main`, `platform-aware-fixes-1.0.14` (current, HEAD `3b82a0d`; same as origin). No tags.

## Last known working Rapido acceptance
**Commit `669640d` (2026-12-11 23:21, "Platform-aware acceptance, Rapido detection and verification (1.0.5–1.0.14)")**, build 1.0.14 installed 23:13:57.
REAL DEVICE evidence (`reports/PLATFORM_AWARE_FIXES/logs/rapido_accept_*_shyblack.txt`):

| Time (12-11) | offerId | Dispatch | Event→tap | Verification |
|---|---|---|---|---|
| 22:21:54.330 / 22:21:54.498 | c73d653a / 3e89ff7e | node, clicked=true, **twice in 168 ms** | 236 ms | Rapido accepted (owner); this is incident **D1** (duplicate physical tap) |
| 22:47:24.469 | f1588075 | node, clicked=true | 112 ms | not CONFIRMED in log |
| 22:56:24.932 | d9a9899f | node, clicked=true | 206 ms | **CONFIRMED** (OCR, +2.76 s) |
| 23:00:07.895 | bae38df0 | node, clicked=true | 157 ms | **CONFIRMED** (OCR, +3.01 s) |
| 23:08:02.294 | c70137ba | node, clicked=true | 140 ms | **CONFIRMED** (OCR, +3.62 s) |

At that commit: `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true` and `kPlatformAcceptanceAuthorized = true` (owner decision of 2026-12-11).

## Commits since (`logs/commits_since_working.txt`)
| Commit | Time (12-12) | Effect on Rapido acceptance |
|---|---|---|
| `e1edc2a` | 18:34 | **Safety fix D1**: `ActionSingleFlightGuard` (one tap per platform+fare per 60 s), native identity for Rapido. Narrows dispatch; does not disable it |
| **`8e4115e`** | **18:59** | **Gate OFF**: `PLATFORM_ACCEPTANCE_AUTHORIZED true → false` (Kotlin + Dart). `PlatformInteractionPolicy.autoSupported` now ANDs the gate, so **Rapido becomes MANUAL**. Settings switch execution blocked. Commit message: "Owner decision 2026-12-12: no ride platform has provided verified authorization for automated acceptance." (`logs/gate_off_commit_8e4115e.diff`) |
| `25082e1` | 19:27 | Notifications independent of test mode. No dispatch change |
| `9db2d1c` | 20:04 | Hidden Rapido config (₹50 / 2.0 km), exit-frame guard R1, fare guard R2, target diagnostics. Dispatch still gated |
| `00824f2` | 20:41 | Per-platform auto-accept switches (later removed) |
| `b245cd6` | 20:53 | Back to the single `automatic_acceptance_enabled` flag |
| `3b82a0d` | 21:14 | Removes the hidden Rapido ₹50/2.0 km override; Rapido uses the saved global limits (owner request) |

Full source diffstat `669640d..HEAD`: 44 files, +3105/−236 (`logs/diffstat_669640d_HEAD.txt`). Outside `8e4115e`, every change on the acceptance path either adds safety checks (D1 guard, N20 confirmation window) or only reports state. None of them disables dispatch.

## Conclusion
The single change that stops Rapido automatic acceptance is **`8e4115e`: `ComplianceGate` true → false**, an intentional owner decision, not an accidental regression.
