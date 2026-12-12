# Final Verdict: Rapido Duplicate Tap Incident

**DEBUG BUILD — NOT RELEASE. Automatic actions remain DISABLED (test mode ON, real actions false).**

| Item | Verdict | Label |
|---|---|---|
| Two physical CONFIRM taps occurred (records A and B, 1.37 s apart) | **CONFIRMED** | REAL DEVICE (persisted native state) |
| Root cause: native Rapido identity key is `""` → dedupe falls back to the text fingerprint → a changed frame becomes a new offer → node path has no single-flight guard | **CONFIRMED** (mechanism) | UNIT reproduction + REAL DEVICE state |
| What text changed between the frames | **UNKNOWN** | logcat lost |
| Why history showed one tap: Dart recomputes the key with `actionLabel` and dedupes B | **CONFIRMED** | UNIT + REAL DEVICE |
| Rapido accepted or assigned the ride | **NOT CLAIMED** | needs independent confirmation |
| Single-flight guard | **PROPOSED**, reference implementation + tests, **not wired** | UNIT |
| Tests | Flutter 278/278, Kotlin 361/361, analyze clean | UNIT |

**Auto-accept must not be re-enabled** until the guard is wired into `dispatchRealAccept`, native and Dart identity are unified, and action events are persisted separately from history. That work needs separate authorization.

## Files changed in this investigation

New, non-production behaviour; no existing source modified:
- `android/app/src/main/kotlin/.../accessibility/ActionSingleFlightGuard.kt` (unreferenced by app code)
- `android/app/src/test/java/.../accessibility/DuplicateTapIncidentTest.kt`
- `test/duplicate_tap_incident_test.dart`
- `reports/DUPLICATE_TAP_INCIDENT/*.md` and `logs/`

Also: `reports/DEBUG_LIVE_VALIDATION/logs/logcat_live_raw.txt`. The capture was stopped, and `ocr-text` lines were redacted.

Device state changed: test-mode kill switch only (debug intent). No taps were sent, no data was cleared, and no thresholds were changed.
