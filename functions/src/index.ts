import { randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { HttpsError, onCall, onRequest, type CallableRequest } from "firebase-functions/https";
import { defineSecret } from "firebase-functions/params";
import { onSchedule } from "firebase-functions/scheduler";
import Razorpay from "razorpay";

import * as autopay from "./core/autopay";
import type { GatewayPayment } from "./core/common";
import * as svc from "./core/service";
import { diagnoseSignatureMismatch } from "./core/signatures";
import { FirestoreStore } from "./firestoreStore";

initializeApp();

// All credentials live in Secret Manager (`firebase functions:secrets:set`).
// Nothing secret is compiled into the Android app.
const RAZORPAY_KEY_ID = defineSecret("RAZORPAY_KEY_ID");
const RAZORPAY_KEY_SECRET = defineSecret("RAZORPAY_KEY_SECRET");
const RAZORPAY_WEBHOOK_SECRET = defineSecret("RAZORPAY_WEBHOOK_SECRET");
const ENTITLEMENT_SIGNING_KEY = defineSecret("ENTITLEMENT_SIGNING_KEY");

const REGION = "asia-south1";
const callableSecrets = [
  RAZORPAY_KEY_ID,
  RAZORPAY_KEY_SECRET,
  RAZORPAY_WEBHOOK_SECRET,
  ENTITLEMENT_SIGNING_KEY,
];

/** Live keys are refused: this build is TEST MODE only (owner decision). */
function requireTestKey(keyId: string): void {
  if (!keyId.startsWith("rzp_test_")) {
    throw new Error("Razorpay key is not a test-mode key; live payments are not enabled");
  }
}

function orderOut(o: { id: string; amount: number | string; currency: string }) {
  return { id: o.id, amount: Number(o.amount), currency: o.currency };
}

function deps(): svc.Deps {
  const keyId = RAZORPAY_KEY_ID.value();
  requireTestKey(keyId);
  const keySecret = RAZORPAY_KEY_SECRET.value();
  const razorpay = new Razorpay({ key_id: keyId, key_secret: keySecret });
  // The SDK's request types do not cover every documented recurring field
  // (`token`, `notification`), so those bodies are passed untyped.
  const rawOrder = (body: Record<string, unknown>) =>
    razorpay.orders.create(body as never) as Promise<{ id: string; amount: number | string; currency: string }>;
  return {
    store: new FirestoreStore(getFirestore()),
    gateway: {
      createOrder: async (input) =>
        orderOut(await rawOrder({ ...input, payment_capture: true })),
      fetchPayment: async (id): Promise<GatewayPayment> => {
        const p = (await razorpay.payments.fetch(id)) as unknown as Record<string, unknown>;
        const str = (v: unknown) => (typeof v === "string" && v ? v : null);
        return {
          id: String(p.id),
          order_id: str(p.order_id),
          amount: Number(p.amount),
          currency: String(p.currency),
          status: String(p.status),
          token_id: str(p.token_id),
          customer_id: str(p.customer_id),
          email: str(p.email),
          contact: str(p.contact),
          error_description: str(p.error_description),
        };
      },
      createCustomer: async ({ name, email }) => {
        const c = await razorpay.customers.create({
          name,
          ...(email ? { email } : {}),
          fail_existing: 0,
        } as never);
        return { id: (c as { id: string }).id };
      },
      createMandateOrder: async (i) =>
        orderOut(await rawOrder({
          amount: i.amount,
          currency: i.currency,
          receipt: i.receipt,
          notes: i.notes,
          customer_id: i.customerId,
          method: "upi",
          payment_capture: true,
          token: { max_amount: i.maxAmount, expire_at: i.expireAtSec, frequency: i.frequency },
        })),
      createNotifiedOrder: async (i) =>
        orderOut(await rawOrder({
          amount: i.amount,
          currency: i.currency,
          receipt: i.receipt,
          notes: i.notes,
          payment_capture: true,
          notification: { token_id: i.tokenId, payment_after: i.paymentAfterSec },
        })),
      createRecurringPayment: async (i) => {
        const r = await razorpay.payments.createRecurringPayment({
          email: i.email,
          contact: i.contact,
          amount: i.amount,
          currency: i.currency,
          order_id: i.orderId,
          customer_id: i.customerId,
          token: i.tokenId,
          recurring: true,
          method: "upi",
          notes: i.notes,
        } as never);
        return { paymentId: r.razorpay_payment_id ?? null };
      },
      cancelToken: async (customerId, tokenId) => {
        const r = await razorpay.api.put<undefined, { status?: string }>({
          url: `/customers/${encodeURIComponent(customerId)}/tokens/${encodeURIComponent(tokenId)}/cancel`,
        });
        return { status: String(r?.status ?? "") };
      },
    },
    keyId,
    keySecret,
    webhookSecret: RAZORPAY_WEBHOOK_SECRET.value(),
    signingKeyPem: ENTITLEMENT_SIGNING_KEY.value(),
    now: () => Date.now(),
    newId: () => randomBytes(32).toString("base64url"),
  };
}

function requireUid(req: CallableRequest): string {
  const uid = req.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "sign_in_required");
  return uid;
}

async function guarded<T>(fn: () => Promise<T>): Promise<T> {
  try {
    return await fn();
  } catch (e) {
    if (e instanceof svc.ServiceError) throw new HttpsError(e.code, e.message);
    if (e instanceof HttpsError) throw e;
    logger.error("ShyBlack backend error", { error: String(e) });
    throw new HttpsError("internal", "internal_error");
  }
}

const callOpts = { region: REGION, secrets: callableSecrets, enforceAppCheck: false };

export const startSession = onCall(callOpts, (req) =>
  guarded(() => svc.startSession(deps(), requireUid(req))),
);

export const endSession = onCall(callOpts, (req) =>
  guarded(() => svc.endSession(deps(), requireUid(req), String(req.data?.sessionId ?? ""))),
);

export const createOrder = onCall(callOpts, (req) =>
  guarded(() =>
    svc.createOrder(deps(), requireUid(req), req.data?.sessionId, {
      allowWhileAutopayPending: req.data?.allowWhileAutopayPending,
    }),
  ),
);

export const createMandateOrder = onCall(callOpts, (req) =>
  guarded(() =>
    autopay.createMandateOrder(deps(), requireUid(req), req.data?.sessionId, {
      name: req.auth?.token.name,
      email: req.auth?.token.email,
    }),
  ),
);

export const cancelMandate = onCall(callOpts, (req) =>
  guarded(() => autopay.cancelMandate(deps(), requireUid(req), req.data?.sessionId)),
);

export const getSubscriptionStatus = onCall(callOpts, (req) =>
  guarded(() => autopay.getSubscriptionStatus(deps(), requireUid(req), req.data?.sessionId)),
);

export const verifyPayment = onCall(callOpts, (req) =>
  guarded(() =>
    svc.verifyCheckout(deps(), requireUid(req), req.data?.sessionId, {
      orderId: req.data?.orderId,
      paymentId: req.data?.paymentId,
      signature: req.data?.signature,
    }),
  ),
);

export const getEntitlement = onCall(callOpts, (req) =>
  guarded(() => svc.getEntitlement(deps(), requireUid(req), req.data?.sessionId)),
);

/**
 * Non-sensitive delivery facts for diagnosing signature failures: event name,
 * Razorpay event id, signature header presence and length, body size. Never
 * logs the secret, the signature value or the payload.
 */
function webhookDiagnostics(
  req: { rawBody?: Buffer; get(name: string): string | undefined },
  result: string,
) {
  let event = "unparsed";
  try {
    const e = JSON.parse((req.rawBody ?? Buffer.alloc(0)).toString()) as { event?: unknown };
    if (typeof e.event === "string") event = e.event.slice(0, 60);
  } catch {
    // keep "unparsed"
  }
  const sig = req.get("x-razorpay-signature");
  return {
    result,
    event,
    eventId: (req.get("x-razorpay-event-id") ?? "").slice(0, 40),
    signaturePresent: typeof sig === "string" && sig.length > 0,
    signatureLength: typeof sig === "string" ? sig.length : 0,
    signatureIsHex: typeof sig === "string" && /^[0-9a-f]+$/.test(sig),
    bodyBytes: req.rawBody?.length ?? 0,
  };
}

export const razorpayWebhook = onRequest(
  { region: REGION, secrets: callableSecrets },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).send("method_not_allowed");
      return;
    }
    try {
      const d = deps();
      const signature = req.get("x-razorpay-signature");
      const r = await svc.handleWebhook(d, req.rawBody, signature, req.get("x-razorpay-event-id"));
      const diag: Record<string, unknown> = webhookDiagnostics(req, r.result);
      if (r.result === "invalid_signature" && typeof signature === "string") {
        // Label only (e.g. "dashboard_secret_differs"); never secret data.
        diag.diagnosis = diagnoseSignatureMismatch(req.rawBody, signature, d.webhookSecret, d.keySecret);
      }
      logger.info("Webhook delivery", diag);
      res.status(r.httpStatus).json({ result: r.result });
    } catch (e) {
      logger.error("Webhook processing failed", { error: String(e) });
      // Non-2xx makes Razorpay retry; processing is idempotent.
      res.status(500).json({ result: "error" });
    }
  },
);

export const expireEntitlements = onSchedule(
  { region: REGION, schedule: "every 15 minutes", secrets: callableSecrets },
  async () => {
    const n = await svc.expireEntitlements(deps());
    logger.info("Expired entitlements", { count: n });
  },
);

/** UPI AutoPay renewals: request pre-debit notifications and submit due debits. */
export const autopayRenewals = onSchedule(
  { region: REGION, schedule: "every 5 minutes", secrets: callableSecrets },
  async () => {
    const r = await autopay.runAutopayRenewals(deps());
    logger.info("AutoPay renewals", r);
  },
);
