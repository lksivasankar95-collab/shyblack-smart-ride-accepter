# FINAL VERDICT — Uber Visual Match Target

**Status: indicator BUILT and installed; Uber acceptance BLOCKED (external); live indicator not yet observed.**

| # | Question | Verdict | Basis |
|---|---|---|---|
| 1 | Actual Uber Match button identified | **PASS** | REAL DEVICE (settled OCR target on 4 genuine offers). OFFLINE: button bounds (66,2169)–(1014,2284) traced exactly on a real frame |
| 2 | Green highlight exactly matches the button | **PASS offline / not yet live** | Algorithm traces the real button exactly (`offline_button_bounds_real_frame.png`). The on-device overlay has not been seen over a live offer yet |
| 3 | Gesture reaches the intended target | **Delivered to Uber's window; discarded inside Uber** | REAL DEVICE: gesture completes; card window has no blocking flag and is not obscured (08:22 probe); Uber does not react (7/7) |
| 4 | Controlled retry works | **NOT BUILT** | The evidence shows Uber discards the injected event itself. Repeating it would only send the same discarded event again (`ROOT_CAUSE.md`). Built on the user's instruction to proceed with the indicator only |
| 5 | Uber accepted the ride | **BLOCKED** | Never observed |
| 6 | Acceptance independently verified | Mechanism **PASS** (OCR of Uber's window; only CONFIRMED counts); no acceptance to verify | REAL DEVICE |
| 7 | Real-device evidence available | Yes, for detection, target, settled tap and non-acceptance. Not for the live green box | — |

## Build and regression (1.0.7+9)
- **Tests:** Kotlin **294/294** (+10 vs 1.0.5: 10 `MatchButtonBoundsTest`). `flutter analyze` clean. `flutter test` **134/134** (run on 1.0.6; no Dart changes since).
- **APK:** SHA-256 `457b24f344f2ff56106a80dd0d4540599b7cf3429caed75a0725fecdbb01d143`; apksigner verifies; same cert `cbec7421…63a6`.
- **Install:** `adb install -r` Success 08:33:47. Device hash identical. a11y bound (capabilities=161). Both services running. History preserved (in-place update, no uninstall).
- **Settings:** production auto-accept is **OFF after the update** (M6 safety, by design). It must be re-enabled through the Settings dialog to exercise the indicator.
- **Notification actions:** unchanged ("Open Uber" / "Details"; no code sends a PendingIntent).
- **Rapido / Ola:** unchanged. The indicator path is gated on `platform == RidePlatform.UBER`; other platforms take the pre-existing `executeAcceptGesture` / node path.

## Files changed this round
- `android/.../accessibility/MatchButtonBounds.kt` (new)
- `android/.../accessibility/TargetIndicatorOverlay.kt` (new)
- `android/.../accessibility/ShyBlackAccessibilityService.kt`
- `android/app/src/test/.../accessibility/MatchButtonBoundsTest.kt` (new)
- `pubspec.yaml` (1.0.5+7 → 1.0.7+9)
- `.claude/skills/project-audit/references/known-issues.md` (N4 update, N12, N13)

## Reports in this folder
`ROOT_CAUSE.md`, `MATCH_TARGET_DETECTION.md`, `GREEN_TARGET_INDICATOR.md`, `FINAL_VERDICT.md`, `logs/`.

Not written, because the work they describe was not done:
- `RETRY_ENGINE.md`
- `ACCEPTANCE_VERIFICATION.md`: the existing mechanism is documented in `../UBER_MATCH_BUTTON_FIX/ACCEPTANCE_CONFIRMATION.md`
- `LIVE_DEVICE_TEST.md`, `LATENCY_METRICS.md`: no live run of this build yet

**Not complete.** The final success condition (a genuine Uber offer accepted and confirmed) has not been met, and the evidence indicates ShyBlack cannot meet it without bypassing Uber's protection.
