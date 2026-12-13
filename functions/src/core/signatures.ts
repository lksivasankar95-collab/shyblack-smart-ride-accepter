import { createHmac, timingSafeEqual } from "node:crypto";

function hmacHex(secret: string, message: string | Buffer): string {
  return createHmac("sha256", secret).update(message).digest("hex");
}

function safeEqualHex(expectedHex: string, provided: unknown): boolean {
  if (typeof provided !== "string" || provided.length !== expectedHex.length) {
    return false;
  }
  return timingSafeEqual(Buffer.from(expectedHex), Buffer.from(provided));
}

/**
 * Razorpay Standard Checkout signature:
 * HMAC_SHA256(order_id + "|" + payment_id, key_secret).
 * The order id must be the one stored on the server, never the client's.
 */
export function verifyCheckoutSignature(
  serverOrderId: string,
  paymentId: unknown,
  signature: unknown,
  keySecret: string,
): boolean {
  if (!keySecret || typeof paymentId !== "string" || !paymentId) return false;
  return safeEqualHex(
    hmacHex(keySecret, `${serverOrderId}|${paymentId}`),
    signature,
  );
}

/** Why a webhook signature check failed (or "ok"). Never contains secret data. */
export type WebhookSignatureCheck =
  | "ok"
  | "secret_not_configured"
  | "missing_signature"
  | "malformed_signature"
  | "signature_mismatch";

/**
 * Same check as verifyWebhookSignature, but says which stage failed.
 * Razorpay signs the exact raw body with HMAC-SHA256 and sends lowercase hex.
 */
export function checkWebhookSignature(
  rawBody: Buffer | string,
  signature: unknown,
  webhookSecret: string,
): WebhookSignatureCheck {
  if (!webhookSecret) return "secret_not_configured";
  if (typeof signature !== "string" || signature.length === 0) return "missing_signature";
  if (!/^[0-9a-f]{64}$/.test(signature)) return "malformed_signature";
  return safeEqualHex(hmacHex(webhookSecret, rawBody), signature)
    ? "ok"
    : "signature_mismatch";
}

/**
 * Diagnostic for a signature_mismatch: tests a few common configuration
 * mistakes (secret pasted with whitespace, cut short, or the API key secret
 * used instead) and returns only a label. Never returns or logs secret data.
 */
export function diagnoseSignatureMismatch(
  rawBody: Buffer | string,
  signature: string,
  webhookSecret: string,
  keySecret: string,
): string {
  const matches = (candidate: string) =>
    candidate.length > 0 && safeEqualHex(hmacHex(candidate, rawBody), signature);
  const variants: Array<[string, string]> = [
    ["dashboard_secret_has_trailing_newline", webhookSecret + "\n"],
    ["dashboard_secret_has_trailing_crlf", webhookSecret + "\r\n"],
    ["dashboard_secret_has_trailing_space", webhookSecret + " "],
    ["dashboard_secret_has_leading_space", " " + webhookSecret],
    ["stored_secret_has_whitespace", webhookSecret.trim()],
    ["dashboard_uses_api_key_secret", keySecret],
  ];
  for (const [label, candidate] of variants) {
    if (candidate !== webhookSecret && matches(candidate)) return label;
  }
  for (let n = webhookSecret.length - 1; n >= 8; n--) {
    if (matches(webhookSecret.slice(0, n))) return `dashboard_secret_truncated_to_${n}`;
  }
  return "dashboard_secret_differs";
}

/** Webhook signature: HMAC_SHA256(raw request body, webhook secret). */
export function verifyWebhookSignature(
  rawBody: Buffer | string,
  signature: unknown,
  webhookSecret: string,
): boolean {
  if (!webhookSecret) return false;
  return safeEqualHex(hmacHex(webhookSecret, rawBody), signature);
}
