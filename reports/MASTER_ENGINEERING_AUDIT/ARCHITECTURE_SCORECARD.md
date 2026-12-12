# Architecture Scorecard

Scores 0–5: 5 = production-grade and evidenced on multiple devices, 3 = sound but single-device
or partially tested, 1 = present but defective/misleading, 0 = absent. Scores are a summary
of `KEEP_FIX_REDESIGN_MISSING.md`; the reasoning and references live there.

| Area | Score | Class | One-line basis |
|---|---|---|---|
| Flutter presentation | 2 | FIX | Misleading labels/counters (L5–L8) |
| Riverpod state | 4 | KEEP | Clean, reconciles native OFF |
| Domain logic | 3 | FIX | Native policies good; Dart duplicate parser |
| Detection engine | 3 | FIX | Works on 1 device; untested orchestration |
| OCR | 3 | FIX | API ≥30 only; uncalibrated confidence |
| AccessibilityService structure | 1 | REDESIGN | 3 584-line god class, 0 tests |
| Platform adapters | 1 | REDESIGN | No production abstraction; Ola unexercised |
| Android lifecycle | 3 | KEEP/FIX | FGS + restore sound; no unbind detection |
| Background execution | 1 | MISSING | No restriction diagnostics |
| MethodChannel | 3 | KEEP/FIX | Lossy payloads |
| Persistence | 3 | FIX | Ack queue good; schema missing stage data |
| Event processing | 4 | KEEP | Low latency, dedupe, idle gates |
| Action authorization | 5* | KEEP | Layered, fail-closed (*UNIT + 1 device) |
| Acceptance verification | 3 | FIX | No false positives; narrow coverage |
| Error handling | 2 | FIX | Reasons never reach the offer record |
| Observability | 1 | MISSING | ADB-only; no export |
| Security / privacy | 4 | KEEP | Offline, PII-scrubbed |
| Device compatibility | 0–1 | MISSING/BLOCKED | One device; no capability model |

**Pattern.** The scores are high where code is *pure policy* (decisions, gates, dedupe:
heavily unit-tested) and low where code *meets the device or the user* (service
orchestration, adapters, observability, device compatibility, UI truthfulness). The project's
problems are in the second group.
