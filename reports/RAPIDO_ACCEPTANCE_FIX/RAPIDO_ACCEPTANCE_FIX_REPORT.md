# Rapido Offer-Screen Acceptance Fix: Report (2026-12-12)

Branch `platform-aware-fixes-1.0.14`. Scope: Rapido only. Uber and Ola logic is unchanged (UNIT-tested isolation). No Rapido API integration.

## Root cause: why ShyBlack does not accept Rapido offers
The Accept control **is** found (REAL DEVICE, below). The pipeline stops on purpose, before any action, at three independent blocks:
1. `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false`, a build-level hard block (owner decision 2026-12-12). Dispatch outcome `simulated_not_executed:blocked_by_compliance_gate`.
2. Test mode ON, which forces `real_platform_actions_allowed=false`.
3. Production auto-accept OFF (and the new `rapidoAutoAcceptEnabled` OFF).

There is **no authorized automated acceptance path**. No public Rapido captain API, SDK or partner acceptance interface was found. Rapido Captain has its **own built-in "Auto Accept" setting**, and that is the legitimate route for drivers who want automatic acceptance. The real action therefore stays **BLOCKED**.

## Accept button detection: REAL DEVICE (20:01:47–20:01:50, `logs/device_rapido_offers.txt`)
`rapido-target result=selected candidates=[label=CONFIRM class=View clickable=true enabled=true visible=true hasText=false hasDesc=false bounds=174,650,1038,749]`
- Present in the accessibility tree: **yes**. It is a clickable `View` whose own text and contentDescription are empty. The "Accept" label comes from its child text, and the clickable ancestor is the target (`collectText` → `clickableAncestor`).
- Exactly one distinct target per window (`ambiguous` = 0). Bounds move with the card (650→590 top), and the target is re-resolved per frame, never cached.
- OCR fallback: **not needed** for Rapido (fare and target came from the tree, `ocr=false`).
- Belongs to the current offer: the target was in the same window as the parsed card (`window=6447`) and the offer was detected in the same frame.

## Defects fixed (Rapido only)
| ID | Defect | Evidence | Fix |
|---|---|---|---|
| CFG | Rapido shared global limits; no Rapido-specific config | code | `RapidoConfig`/`PlatformLimits` wired into evaluation, OCR pre-check, decision reason and dispatch revalidation. See `CONFIGURATION.md` |
| R1 | Fare-less exit frame of the same card saved as a new "rejected" offer | 15 of 74 Rapido DB rows (REAL DEVICE, earlier) | `RapidoExitFramePolicy`: skipped (counted as duplicate prevented) when a Rapido offer with a compatible pickup was seen ≤30 s ago |
| R2 | "₹" with missing digits + "1.4 km" on the next line read as ₹1.40 | UNIT probe (`fare=140`); likely origin of the ₹2.00 row (not proven) | `FareExtractor`: Rapido-only, drop a symbol→number match across a line break when the number is a distance or time |
| DIAG | No evidence of Accept node properties | — | Rapido-only `rapido-target` log (label, class, flags, bounds; no screen text), only for windows with a candidate |

Unchanged rejections (existing policies, re-tested): invalid/ambiguous fare, missing pickup, stale (expired signal, 100 ms freshness), duplicates, ambiguous/multiple targets, non-Rapido screens, unauthorized dispatch.

## Device validation (REAL DEVICE, ZN5224DQ2V; zero taps by Claude)
| Check | Result |
|---|---|
| Install `adb install -r`, data kept | PASS: offers 91 → 93, DB v7, prefs unchanged (`logs/*_snapshot.txt`) |
| Test mode ON, real actions OFF, production auto-accept OFF | PASS |
| Genuine Rapido offer ₹58 / 1.5 km → eligible under Rapido limits (₹50 / 2.0 km) | PASS (`minimumPaise=5000`) |
| Genuine Rapido offer ₹46 → **ignored** (global minimum is still ₹42) | PASS: Rapido isolation works on the device |
| Repeat frame of the ₹58 offer → `duplicate=true`, no second notification | PASS |
| Eligible notification posted | PASS (`status=posted`) |
| Accept node identified | PASS (above) |
| Real dispatch | BLOCKED by design: `accept-simulated … blocked_by_compliance_gate`, `accept-dispatch` = 0 |
| R1 exit-frame skip on the device | NOT VERIFIED: no exit frame occurred in the capture window |
| R2 on the device | NOT VERIFIED (UNIT only) |
| Independent acceptance confirmation | NOT VERIFIED on the device (no authorized acceptance); UNIT only |

## Tests
flutter analyze: no issues. Flutter **296/296**. Kotlin **431/431**, 0 skipped (new `RapidoAcceptanceFixTest`: 21). After the final log-volume tweak, the Kotlin suite re-ran green.

## Release
**BLOCKED.** Release signing is not configured (`RELEASE_BUILD_REPORT.md`). The installed and validated build is **debug-signed** `app-debug.apk`, SHA-256 `2d722c4af811724437d4f7aa7ec3b84b7bf12117b7b521e7c3127c4ec6c4b206`. It is not production-ready. Second device: plan only (`SECOND_DEVICE_TEST_PLAN.md`), **NOT VERIFIED**.

## Verdict
Rapido offer detection, Rapido-specific evaluation and Accept-target identification work on a real device. Automatic acceptance is **not available** and is not claimed: no authorized path exists, and the hard block remains.
