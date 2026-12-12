# Duplicate Incident Status (Phase 6)

**Status: UNRESOLVED.** Full analysis: `reports/DUPLICATE_TAP_INCIDENT/`. Root cause CONFIRMED: the native Rapido identity key is `""`, so dedupe falls back to the text fingerprint, and there is no per-offer single-flight action guard.

| Required proof | Status | Why |
|---|---|---|
| One offer has one stable offer identity | **NOT PROVEN** | Native key still empty for Rapido/Ola; Dart computes a different key. The fix changes dedupe/dispatch behaviour → needs approval |
| Repeated callbacks cannot produce multiple attempts | **NOT PROVEN in production code** | `ActionSingleFlightGuard` exists and passes UNIT tests (50 repeats, 64-thread race) but is **not wired** |
| OCR and accessibility cannot race into duplicate decisions | Partly | Both run on one worker thread (no true race). Duplicate *decisions* across OCR/a11y still possible when the texts differ (same root cause) |
| Every event has a unique event ID | Partly | Detection records (UUID) and native state events (`eventId`) yes; **action attempts have no ID** |
| History dedupe cannot conceal physical actions | **NOT PROVEN** (defect reproduced, `defect t8`) | — |
| Every action attempt independently auditable | **NOT PROVEN** | No `action_events` store |

Dispatch remained disabled throughout this project. Nothing in this project touched dedupe, identity or dispatch code.

**Next step (needs approval, not started):**
1. Wire `ActionSingleFlightGuard` into `dispatchRealAccept`.
2. Unify native and Dart identity.
3. Add the append-only `action_events` table.
4. Invert the `defect_*` tests.
