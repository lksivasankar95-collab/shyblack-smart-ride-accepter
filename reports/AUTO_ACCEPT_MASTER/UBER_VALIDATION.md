# Uber Validation

| Check | Result | Notes |
|---|---|---|
| Uber auto-accept preference ON/OFF, persistence, isolation | PASS (UNIT/widget) | `auto_accept_config_test.dart`, `PlatformAutoAcceptConfigTest` |
| Switch editable / restart persistence on the device | NOT VERIFIED | Owner action needed in the Settings screen |
| Genuine Uber offers on the device in this session | NOT VERIFIED | 0 Uber lines in the 20:34–20:40 capture; the driver was working Rapido. Detection code was not modified by this task |
| Execution authorization | BLOCKED | ComplianceGate false; Uber is also manual-only (Uber ignores accessibility taps, REAL DEVICE 2026-12-11) |
| Actual acceptance independently confirmed | BLOCKED | No authorized execution path |

> **Superseded 2026-12-12:** per-platform auto-accept flags were removed at the owner's request. See `CORRECTION_ORIGINAL_FLAG.md`.
