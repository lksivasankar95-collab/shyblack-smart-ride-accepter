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

/** Webhook signature: HMAC_SHA256(raw request body, webhook secret). */
export function verifyWebhookSignature(
  rawBody: Buffer | string,
  signature: unknown,
  webhookSecret: string,
): boolean {
  if (!webhookSecret) return false;
  return safeEqualHex(hmacHex(webhookSecret, rawBody), signature);
}
