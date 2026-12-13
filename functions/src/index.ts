import { randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { HttpsError, onCall, onRequest, type CallableRequest } from "firebase-functions/https";
import { defineSecret } from "firebase-functions/params";
import { onSchedule } from "firebase-functions/scheduler";
import Razorpay from "razorpay";

import * as svc from "./core/service";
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

function deps(): svc.Deps {
  const keyId = RAZORPAY_KEY_ID.value();
  const keySecret = RAZORPAY_KEY_SECRET.value();
  const razorpay = new Razorpay({ key_id: keyId, key_secret: keySecret });
  return {
    store: new FirestoreStore(getFirestore()),
    gateway: {
      createOrder: async (input) => {
        const o = await razorpay.orders.create(input);
        return { id: o.id, amount: Number(o.amount), currency: o.currency };
      },
      fetchPayment: async (id) => {
        const p = await razorpay.payments.fetch(id);
        return {
          id: p.id,
          order_id: p.order_id ?? null,
          amount: Number(p.amount),
          currency: p.currency,
          status: p.status,
        };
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
  guarded(() => svc.createOrder(deps(), requireUid(req), req.data?.sessionId)),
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

export const razorpayWebhook = onRequest(
  { region: REGION, secrets: callableSecrets },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).send("method_not_allowed");
      return;
    }
    try {
      const r = await svc.handleWebhook(
        deps(),
        req.rawBody,
        req.get("x-razorpay-signature"),
        req.get("x-razorpay-event-id"),
      );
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
