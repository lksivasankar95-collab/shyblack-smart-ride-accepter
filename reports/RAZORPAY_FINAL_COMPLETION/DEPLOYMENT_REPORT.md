# Deployment report (Test Mode only)

Project `shyblack-trading-intelli-3ce5b`, region `asia-south1`, Node 22, 2nd gen.

| Deploy | Functions | Code | Result |
|---|---|---|---|
| Owner, ~13:58 UTC | all 11, Firestore rules and indexes | up to 779f668 | live |
| This work, 15:3x UTC | razorpayWebhook (delivery diagnostics) | uncommitted at the time; now part of bb1ef94 | Successful update |
| This work, 16:4x UTC | razorpayWebhook (staged results, mismatch diagnosis, refund.failed) | bb1ef94 | Successful update |
| This work, 17:0x UTC | getSubscriptionStatus (payment history), razorpayWebhook | bb1ef94 | Successful update; pre-deploy tests 52/52 |

The other 9 functions run the code from the owner's deploy; their logic is unchanged in bb1ef94. Hosting (website) was not deployed. No secrets were changed; no Live keys.

## Post-deploy checks (REAL BACKEND)
- `razorpayWebhook`: GET 405, unsigned 400 `missing_signature`, malformed 400 `malformed_signature`.
- `startSession` / `getEntitlement` signed out: 401. Firestore anonymous read and write: 403.
- Schedulers: `autopayRenewals` (5 min) and `expireEntitlements` (15 min) ran without errors.
