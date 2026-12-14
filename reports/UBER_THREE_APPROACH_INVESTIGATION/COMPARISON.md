# Comparison

| | 1. Official API | 2. Native accessibility action | 3. Uber notification action |
|---|---|---|---|
| Evidence | Uber docs: 4 endpoints, 3 read-only scopes | Live: no Match node; card root missing or 18 characters | Live: no Uber notification during offers, only Android's overlay notice |
| Technical feasibility | No accept endpoint | No node to act on | No action to invoke |
| Platform permission | Limited access; read-only | Documented API, but the target is withheld | n/a |
| What is missing | An Uber dispatch/accept API for third parties | Uber exposing Match to non-tool accessibility services | An Uber accept action, and permission to use it |
| Who can provide it | Uber (partnership) | Uber (app change) | Uber (app change + policy) |
| Verdict | **BLOCKED** | **BLOCKED** | **BLOCKED** |

All three approaches need a capability that only Uber can grant. None can be produced by ShyBlack within Android's and Uber's rules.
