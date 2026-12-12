# Duplicate Prevention Audit

| Layer | Key | Scope | Stops a second tap for the same Rapido card? |
|---|---|---|---|
| `OfferIntakeGuard` (`guard.tryBegin`) | `platform\|stableKey` (a11y); `ocr\|platform\|stableKey` (OCR) | only while one evaluation runs | No: sequential frames; OCR and a11y keys differ |
| Single `worker` executor | — | serialises evaluations | No: serialises but does not deduplicate |
| `signatureDedupe` | exact text signature | short window | No when the text changes |
| `isDuplicateRecentOffer` (`@Synchronized`) | dedupeKey, else fingerprint | 30 s re-appear gap | **No: Rapido dedupeKey is `""` → text fingerprint** |
| `isPendingDuplicate` / `addPending` | same policy as above | pending queue | No: same reason |
| `claimReevaluation` | one-shot claim | re-evaluation only | N/A (not the incident path) |
| `gestureDispatchedOffers` | record id | gesture path only | No: new record id; node path not covered |
| `executeAcceptAction` re-validation | node freshness, foreground, auth | per dispatch | No: validates *that* a tap is safe, not *whether one already happened* |
| Flutter `insertIfNew` | Dart dedupe_key, 30 s | history only | Not a dispatch guard; it **hides** the duplicate |

**Conclusion:** no layer guarantees one action per offer. All of them depend on text stability or on record id.

## Proposed single-flight guard

`ActionSingleFlightGuard` + `OfferActionKey`: reference implementation in `android/.../accessibility/ActionSingleFlightGuard.kt`. It is **not wired into any dispatch path**.

- **Atomic claim:** `tryClaim(key, now)` under a lock. Exactly one `Granted` per key. Every call returns a unique action-event id.
- **Covers both paths:** call it in `dispatchRealAccept`, before the node/gesture branch, so the node, gesture, OCR, a11y, early-dispatch and re-evaluation routes all pass through one gate.
- **Holds through every state:** claimed, dispatched, failed or timed out. **No automatic retry.**
- **Sliding hold:** each sighting extends the hold (default 60 s, longer than the card lifetime). The claim is released only after the card has been unseen for the whole hold.
- **Persisted before the tap:** a SharedPreferences `commit()` store, so it survives process or service recreation.
- **Fail-closed trade-off:** two genuinely different offers with the same platform, fare, pickup and label within the hold window → the second is *missed*, never double-tapped.

Integration notes for the eventual change:
- Native and Dart identity must use identical inputs. Either pass the action label natively too, or stop recomputing it in Dart.
- `recordRecentOffer` should run before dispatch, not after.
- Persist method and time with the claim (fixes F2).

These are behaviour changes and need a separately authorized task.
