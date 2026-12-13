# Webhook diagnostics: `razorpayWebhook` (Test Mode)

## What was inspected
- `functions/src/core/signatures.ts`: HMAC-SHA256 over the exact raw body (`req.rawBody`), hex, constant-time compare. This matches Razorpay's documented scheme; no bug found.
- `functions/src/core/service.ts`: idempotency by event id (a `webhookEvents` record is written only after a delivery is accepted).
- Secret Manager: `RAZORPAY_WEBHOOK_SECRET` v1, enabled, byte-identical to `%USERPROFILE%\.shyblack-secrets\razorpay-webhook-secret.txt` (43 characters, no whitespace; hash comparison, value never printed).
- Function logs for every delivery since deployment.

## Evidence: all Razorpay deliveries so far
| UTC (2026-12-13) | Events | Event ids | Result |
|---|---|---|---|
| 15:04–15:06 | payment.authorized, payment.captured, order.paid (first sends plus retries) | 3 ids | 400 invalid_signature |
| 15:10, 15:15, 15:26, 15:47, 16:30 | the same 3 events | **the same 3 ids** | 400 invalid_signature |

- No delivery carried a new event id after the owner re-entered the secret. **No refund event was ever delivered**; the Razorpay API shows the ₹69 test payment with `amount_refunded = 0`.
- Every rejected Razorpay signature was well formed (64 lowercase hex characters), so Razorpay is signing; the secret it uses does not match ours.

## Conclusion
- The rejected deliveries are retries of events first sent at 15:04, **before** the secret was re-entered. A retry may carry a signature computed with the earlier Dashboard secret, so these rejections do not prove the new secret wrong.
- **Webhook signature verification is NOT verified end to end.** A fresh event (new event id) created after the secret change is required.

## What was changed (deployed to `razorpayWebhook` only)
- Staged results: `secret_not_configured` (500), `missing_signature`, `malformed_signature`, `invalid_signature` (mismatch), `invalid_json` (all 400). Verification was not weakened.
- Each delivery logs `event`, `eventId`, `signaturePresent`, `signatureLength`, `signatureIsHex`, `bodyBytes`. Never the secret, the signature value or the payload.
- On a mismatch, `diagnosis` labels the likely configuration error: `dashboard_secret_has_trailing_newline`, `_trailing_crlf`, `_trailing_space`, `_leading_space`, `stored_secret_has_whitespace`, `dashboard_uses_api_key_secret`, `dashboard_secret_truncated_to_N`, or `dashboard_secret_differs`. Labels only.
- `refund.failed` is now handled (recorded for review; access is not restored automatically).
- Live probes after the deploy: GET 405; unsigned POST 400 `missing_signature`; non-hex signature 400 `malformed_signature`.

## Tests (UNIT, backend)
Valid signature on raw string and Buffer; a re-serialised body fails; every failure stage; a rejected delivery is not recorded, so its valid redelivery is processed once and later copies are `duplicate_event`; each diagnosis label; refund.failed; refund.processed after refund.created. Part of 52/52.
