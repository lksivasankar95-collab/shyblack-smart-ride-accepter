# Final Verdict: Real-Device Automatic Ride Acceptance

**Verdict: BLOCKED** (status at 2026-12-11 07:22 +0530; live monitoring continues for Rapido).

No genuine offer has been accepted and confirmed by a platform, so this is not PASS. The reason is external: Uber, the only platform that produced offers, does not act on the automated tap, and that cannot be legitimately worked around. Rapido produced no offers (driver app probably offline). Ola's account is under review.

| Requirement | Result | Label |
|---|---|---|
| Root cause of "never attempted" found and fixed | Done (7 causes) | SOURCE |
| Production auto-accept and real actions enabled | ON / ALLOWED (native Diagnostics) | REAL DEVICE |
| Filters preserved | Min ₹50 unchanged; confidence 60% unchanged. Pickup limit 2.0 → 5.0 km was changed on the device, not by Claude. Zero-km parsing was changed deliberately (F2) | REAL DEVICE |
| Tests | flutter analyze clean; Flutter **134/134**; Kotlin **274/274** (31 suites) | UNIT |
| Release build verified | 1.0.4+6, SHA-256 `ecbe8cd0…9723`, QA cert `cbec7421…63a6`, gestures/screenshot/timeout 0 in the APK, gate compiled in | REAL BUILD |
| In-place install, data preserved | `adb install -r` ×3, History retained, a11y bound (cap 161), FGS alive | REAL DEVICE |
| Eligible offer detected → real tap dispatched | **3 genuine Uber offers**, 326–453 ms event → tap | REAL DEVICE |
| Ineligible / duplicate never tapped | 0 wrong taps; 15 duplicates suppressed; fail-closed on unreadable pickup | REAL DEVICE |
| Platform-confirmed acceptance | **0**: Uber ignored all 3 taps | REAL DEVICE |
| 1 ms latency | Not achievable (OCR-bound); decision path 0–3 ms | REAL DEVICE |

What would change the verdict:
- **Rapido:** put Rapido Captain online. ShyBlack's OCR-assist path, which supplies the missing target and pickup, is live and unverified until a Rapido offer arrives.
- **Uber:** cannot be accepted by ShyBlack without bypassing Uber's behavior. That is out of scope by instruction.

Account risk reminder: Uber registered 3 automated taps on its offer cards. Platforms may restrict accounts for automation. Auto-accept can be turned off immediately in Settings.
