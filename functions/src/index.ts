import { randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { HttpsError, onCall, onRequest, type CallableRequest } from "firebase-functions/https";
import { defineSecret, defineString } from "firebase-functions/params";
import { onSchedule } from "firebase-functions/scheduler";
import Razorpay from "razorpay";

import * as autopay from "./core/autopay";
import type { GatewayPayment } from "./core/common";
import { AUTOPAY_ENABLED } from "./core/config";
import * as expense from "./core/expense";
import {
  checkModeCredentials,
  ModeConfigError,
  otherMode,
  parsePaymentMode,
  type ModeCredentials,
  type PaymentMode,
} from "./core/mode";
import { createImplementationOrder as newImplementationOrder } from "./core/implementation";
import * as roles from "./core/roles";
import type { UserDoc } from "./core/model";
import * as svc from "./core/service";
import { diagnoseSignatureMismatch } from "./core/signatures";
import { FirestoreStore } from "./firestoreStore";

initializeApp();

// All credentials live in Secret Manager (`firebase functions:secrets:set`).
// Nothing secret is compiled into the Android app.
//
// TEST and LIVE use separate secrets. The TEST secrets keep their original
// names (they were the only ones before 2026-12-18), so the deployed TEST
// set-up keeps working unchanged.
const TEST_SECRETS = {
  keyId: defineSecret("RAZORPAY_KEY_ID"),
  keySecret: defineSecret("RAZORPAY_KEY_SECRET"),
  webhookSecret: defineSecret("RAZORPAY_WEBHOOK_SECRET"),
};
const LIVE_SECRETS = {
  keyId: defineSecret("RAZORPAY_LIVE_KEY_ID"),
  keySecret: defineSecret("RAZORPAY_LIVE_KEY_SECRET"),
  webhookSecret: defineSecret("RAZORPAY_LIVE_WEBHOOK_SECRET"),
};
const ENTITLEMENT_SIGNING_KEY = defineSecret("ENTITLEMENT_SIGNING_KEY");

/**
 * Which Razorpay mode sells access: "test" (default) or "live". Not a secret;
 * set in functions/.env.<projectId>. Only this mode creates orders, verifies
 * checkouts, grants entitlements and runs renewals.
 */
const PAYMENT_MODE = defineString("PAYMENT_MODE", {
  default: "test",
  description: "Razorpay mode that sells access: test or live",
});

const REGION = "asia-south1";
const callableSecrets = [
  TEST_SECRETS.keyId,
  TEST_SECRETS.keySecret,
  TEST_SECRETS.webhookSecret,
  LIVE_SECRETS.keyId,
  LIVE_SECRETS.keySecret,
  LIVE_SECRETS.webhookSecret,
  ENTITLEMENT_SIGNING_KEY,
];

function activeMode(): PaymentMode {
  const mode = parsePaymentMode(PAYMENT_MODE.value().trim());
  if (!mode) throw new Error("payment_config_refused:PAYMENT_MODE_invalid");
  return mode;
}

function credentials(mode: PaymentMode): ModeCredentials {
  const s = mode === "live" ? LIVE_SECRETS : TEST_SECRETS;
  return {
    keyId: s.keyId.value().trim(),
    keySecret: s.keySecret.value(),
    webhookSecret: s.webhookSecret.value(),
  };
}

function orderOut(o: { id: string; amount: number | string; currency: string }) {
  return { id: o.id, amount: Number(o.amount), currency: o.currency };
}

/**
 * Trusted mode of a payer: Firestore role + Auth custom claim. A role
 * conflict, disabled or deleted account is `null` (no grant). A failed lookup
 * THROWS instead: the payment transaction aborts with nothing recorded, so a
 * webhook returns 5xx and Razorpay redelivers, and a real capture is never
 * lost to a transient error.
 */
async function payerMode(uid: string): Promise<PaymentMode | null> {
  const [snap, user] = await Promise.all([
    getFirestore().collection("users").doc(uid).get(),
    getAuth().getUser(uid).catch((e: { code?: string }) => {
      if (e?.code === "auth/user-not-found") return null;
      throw new svc.ServiceError("unavailable", "role_lookup_failed");
    }),
  ]).catch((e) => {
    if (e instanceof svc.ServiceError) throw e;
    throw new svc.ServiceError("unavailable", "role_lookup_failed");
  });
  if (!user) return null;
  return roles.payerModeOf(
    snap.exists ? (snap.data() as UserDoc) : null,
    user.customClaims?.admin,
    activeMode(),
  );
}

/**
 * The verified caller of a payment callable. Role from Firestore, admin claim
 * from the verified ID token; anything the client sends is ignored.
 */
async function callerOf(req: CallableRequest): Promise<roles.Caller> {
  const uid = requireUid(req);
  const snap = await getFirestore().collection("users").doc(uid).get();
  return roles.resolveCaller(
    uid,
    snap.exists ? (snap.data() as UserDoc) : null,
    req.auth?.token.admin,
    activeMode(),
  );
}

const adminDirectory: roles.AdminDirectory = {
  setAdminClaim: async (uid, admin) => {
    const user = await getAuth().getUser(uid);
    const claims = { ...(user.customClaims ?? {}) } as Record<string, unknown>;
    if (admin) claims.admin = true;
    else delete claims.admin;
    await getAuth().setCustomUserClaims(uid, claims);
  },
  revokeTokens: (uid) => getAuth().revokeRefreshTokens(uid),
};

/**
 * Dependencies bound to one Razorpay mode `mode`. Callables pass the
 * verified caller's mode; webhooks the endpoint's mode; schedulers each mode.
 * Refuses (throws ModeConfigError, logged as a label only) when the
 * credentials do not belong to that mode.
 */
function deps(mode: PaymentMode = activeMode()): svc.Deps {
  const creds = credentials(mode);
  const check = checkModeCredentials(mode, creds, credentials(otherMode(mode)));
  if (check !== "ok") throw new ModeConfigError(mode, check);
  const { keyId, keySecret } = creds;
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
      fetchTokenStatus: async (customerId, tokenId) => {
        const r = await razorpay.api.get<undefined, { status?: string }>({
          url: `/customers/${encodeURIComponent(customerId)}/tokens/${encodeURIComponent(tokenId)}`,
        });
        return String(r?.status ?? "");
      },
      cancelToken: async (customerId, tokenId) => {
        const r = await razorpay.api.put<undefined, { status?: string }>({
          url: `/customers/${encodeURIComponent(customerId)}/tokens/${encodeURIComponent(tokenId)}/cancel`,
        });
        return { status: String(r?.status ?? "") };
      },
    },
    mode,
    activeMode: mode,
    normalMode: activeMode(),
    payerMode,
    autopayEnabled: AUTOPAY_ENABLED[mode],
    keyId,
    keySecret,
    webhookSecret: creds.webhookSecret,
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
    if (e instanceof ModeConfigError) {
      logger.error("Payment configuration refused", { mode: e.mode, check: e.check });
      throw new HttpsError("unavailable", "payments_unavailable");
    }
    logger.error("ShyBlack backend error", { error: String(e) });
    throw new HttpsError("internal", "internal_error");
  }
}

const callOpts = { region: REGION, secrets: callableSecrets, enforceAppCheck: false };

export const startSession = onCall(callOpts, (req) =>
  guarded(() => {
    const email = typeof req.auth?.token.email === "string" ? req.auth.token.email : null;
    return svc.startSession(deps(), requireUid(req), email);
  }),
);

export const endSession = onCall(callOpts, (req) =>
  guarded(() => svc.endSession(deps(), requireUid(req), String(req.data?.sessionId ?? ""))),
);

export const createOrder = onCall(callOpts, (req) =>
  guarded(() =>
    callerOf(req).then((c) => svc.createOrder(deps(c.mode), c.uid, req.data?.sessionId, {
      allowWhileAutopayPending: req.data?.allowWhileAutopayPending,
    })),
  ),
);

/** One-time ₹100 Implementation charges (admin: TEST, normal user: LIVE). */
export const createImplementationOrder = onCall(callOpts, (req) =>
  guarded(() =>
    callerOf(req).then((c) => newImplementationOrder(deps(c.mode), c.uid, req.data?.sessionId)),
  ),
);

export const createMandateOrder = onCall(callOpts, (req) =>
  guarded(() =>
    callerOf(req).then((c) => autopay.createMandateOrder(deps(c.mode), c.uid, req.data?.sessionId, {
      name: req.auth?.token.name,
      email: req.auth?.token.email,
    })),
  ),
);

export const cancelMandate = onCall(callOpts, (req) =>
  guarded(() => callerOf(req).then((c) => autopay.cancelMandate(deps(c.mode), c.uid, req.data?.sessionId))),
);

export const getSubscriptionStatus = onCall(callOpts, (req) =>
  guarded(() =>
    callerOf(req).then(async (c) => ({
      ...(await autopay.getSubscriptionStatus(deps(c.mode), c.uid, req.data?.sessionId)),
      role: c.role,
    })),
  ),
);

export const verifyPayment = onCall(callOpts, (req) =>
  guarded(() =>
    callerOf(req).then((c) => svc.verifyCheckout(deps(c.mode), c.uid, req.data?.sessionId, {
      orderId: req.data?.orderId,
      paymentId: req.data?.paymentId,
      signature: req.data?.signature,
    })),
  ),
);

export const getEntitlement = onCall(callOpts, (req) =>
  guarded(() => callerOf(req).then((c) => svc.getEntitlement(deps(c.mode), c.uid, req.data?.sessionId))),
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

/**
 * One webhook endpoint per Razorpay mode, each verified with that mode's own
 * webhook secret. Razorpay payloads carry no mode field, so the endpoint URL
 * (configured in that mode's Dashboard) is the mode; records of the other
 * mode are never touched, and only the active mode grants access.
 */
function webhookFor(mode: PaymentMode) {
  return onRequest(
    { region: REGION, secrets: callableSecrets },
    async (req, res) => {
      if (req.method !== "POST") {
        res.status(405).send("method_not_allowed");
        return;
      }
      try {
        const d = deps(mode);
        const signature = req.get("x-razorpay-signature");
        const r = await svc.handleWebhook(d, req.rawBody, signature, req.get("x-razorpay-event-id"));
        const diag: Record<string, unknown> = { mode, ...webhookDiagnostics(req, r.result) };
        if (r.result === "invalid_signature" && typeof signature === "string") {
          // Label only (e.g. "dashboard_secret_differs"); never secret data.
          diag.diagnosis = diagnoseSignatureMismatch(req.rawBody, signature, d.webhookSecret, d.keySecret);
        }
        logger.info("Webhook delivery", diag);
        res.status(r.httpStatus).json({ result: r.result });
      } catch (e) {
        if (e instanceof ModeConfigError) {
          logger.error("Webhook configuration refused", { mode: e.mode, check: e.check });
        } else {
          logger.error("Webhook processing failed", { mode, error: String(e) });
        }
        // Non-2xx makes Razorpay retry; processing is idempotent.
        res.status(500).json({ result: "error" });
      }
    },
  );
}

/** TEST Dashboard webhook (unchanged URL). */
export const razorpayWebhook = webhookFor("test");

/** LIVE Dashboard webhook. */
export const razorpayWebhookLive = webhookFor("live");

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
    // Each mode with its own keys: admin (TEST) mandates and normal (LIVE)
    // mandates; LIVE stays disabled by AUTOPAY_ENABLED.
    for (const mode of ["test", "live"] as const) {
      try {
        const r = await autopay.runAutopayRenewals(deps(mode));
        logger.info("AutoPay renewals", { mode, ...r });
      } catch (e) {
        // One mode failing (e.g. a role lookup error) never blocks the other;
        // unsubmitted renewals stay "notified" and are retried next run.
        logger.error("AutoPay renewals failed", { mode, error: String(e) });
      }
    }
  },
);

/* ------------------------------------------------------------------ */
/* Admin user management (admin_user only; verified server-side).      */
/* ------------------------------------------------------------------ */

async function requireAdmin(req: CallableRequest): Promise<roles.Caller> {
  const caller = await callerOf(req);
  if (caller.role !== "admin_user") throw new svc.ServiceError("permission-denied", "admin_required");
  return caller;
}

interface AdminUserRow {
  uid: string;
  email: string | null;
  role: roles.Role | "conflict";
  paymentMode: PaymentMode | null;
  status: string;
  roleUpdatedAt: number | null;
  roleUpdatedBy: string | null;
  lastSignIn: string | null;
}

/** Lists users, or finds one by exact email or uid. No payment details. */
export const adminListUsers = onCall(callOpts, (req) =>
  guarded(async () => {
    await requireAdmin(req);
    const query = typeof req.data?.query === "string" ? req.data.query.trim() : "";
    const auth = getAuth();
    let users: import("firebase-admin/auth").UserRecord[];
    if (query) {
      const found = query.includes("@")
        ? await auth.getUserByEmail(query).catch(() => null)
        : await auth.getUser(query).catch(() => null);
      users = found ? [found] : [];
    } else {
      users = (await auth.listUsers(100)).users;
    }
    const db = getFirestore();
    const rows: AdminUserRow[] = [];
    for (const u of users) {
      const snap = await db.collection("users").doc(u.uid).get();
      const doc = snap.exists ? (snap.data() as UserDoc) : null;
      const role = roles.resolveRole(doc?.role, u.customClaims?.admin);
      rows.push({
        uid: u.uid,
        email: u.email ?? null,
        role,
        paymentMode: role === "conflict" ? null : roles.modeForRole(role, activeMode()),
        status: doc?.status ?? (u.disabled ? "disabled" : "active"),
        roleUpdatedAt: doc?.roleUpdatedAt ?? null,
        roleUpdatedBy: doc?.roleUpdatedBy ?? null,
        lastSignIn: u.metadata.lastSignInTime ?? null,
      });
    }
    return { users: rows };
  }),
);

/** Promote / demote. Needs a sign-in within the last 5 minutes. */
export const adminSetRole = onCall(callOpts, (req) =>
  guarded(async () => {
    const caller = await requireAdmin(req);
    const r = await roles.setRole(
      deps(caller.mode), adminDirectory, caller, req.auth?.token.auth_time,
      req.data?.uid, req.data?.role, activeMode(),
    );
    logger.info("Role change", { by: caller.uid, target: r.uid, role: r.role, changed: r.changed });
    return r;
  }),
);

export const adminRoleHistory = onCall(callOpts, (req) =>
  guarded(async () => {
    const caller = await requireAdmin(req);
    return { entries: await roles.roleHistory(deps(caller.mode), caller, req.data?.uid) };
  }),
);

/* ------------------------------------------------------------------ */
/* Expense Tracker (com.shyblack.finance): trial and UPI autopay.      */
/* Same Razorpay account and keys; its own collections (core/expense). */
/* ------------------------------------------------------------------ */

function expenseGateway(mode: PaymentMode): expense.ExpenseGateway {
  const creds = credentials(mode);
  const check = checkModeCredentials(mode, creds, credentials(otherMode(mode)));
  if (check !== "ok") throw new ModeConfigError(mode, check);
  const razorpay = new Razorpay({ key_id: creds.keyId, key_secret: creds.keySecret });
  // The SDK rejects with a plain object; keep only its description.
  const ask = async <T>(call: () => Promise<unknown>): Promise<T> => {
    try {
      return (await call()) as T;
    } catch (e) {
      const r = e as { statusCode?: number; error?: { description?: string } };
      logger.error("Expense Razorpay call failed", { mode, status: r?.statusCode, reason: r?.error?.description });
      throw new expense.ExpenseError("unavailable", "razorpay_error");
    }
  };
  const notes = { app: "expense-tracker" };
  return {
    createPlan: async ({ period, amount, name }) =>
      (await ask<{ id: string }>(() => razorpay.plans.create(
        { period, interval: 1, item: { name, amount, currency: "INR" }, notes } as never))).id,
    createSubscription: async (i) => {
      const s = await ask<{ id: string; short_url: string }>(() => razorpay.subscriptions.create({
        plan_id: i.planId,
        total_count: i.cycles,
        quantity: 1,
        expire_by: i.expireBySec,
        ...(i.startAtSec === null ? {} : { start_at: i.startAtSec }),
        notes,
      } as never));
      return { id: s.id, shortUrl: s.short_url };
    },
    getSubscription: async (id) => {
      const s = await ask<{ status: string; paid_count?: number; current_start?: number | null; current_end?: number | null }>(
        () => razorpay.subscriptions.fetch(id));
      return {
        status: s.status, paidCount: s.paid_count ?? 0,
        currentStart: s.current_start ?? null, currentEnd: s.current_end ?? null,
      };
    },
    cancelSubscription: async (id, atCycleEnd) => {
      await ask(() => razorpay.subscriptions.cancel(id, atCycleEnd));
    },
  };
}

export const expenseBilling = onCall(
  { ...callOpts, secrets: callableSecrets.filter((s) => s !== ENTITLEMENT_SIGNING_KEY) },
  (req) =>
    guarded(async () => {
      const uid = requireUid(req);
      const token = req.auth!.token;
      if (!token.email || !token.email_verified || token.firebase.sign_in_provider !== "google.com") {
        throw new HttpsError("unauthenticated", "google_sign_in_required");
      }
      const d: expense.ExpenseDeps = {
        store: new FirestoreStore(getFirestore()),
        gateway: expenseGateway,
        normalMode: activeMode(),
        removeLogin: async (id) => {
          // Both apps share one login. A ride app driver keeps it.
          const ride = await getFirestore().collection("users").doc(id).get();
          if (!ride.exists) await getAuth().deleteUser(id);
        },
        warn: (message, data) => logger.warn(message, data),
        now: () => Date.now(),
      };
      try {
        return await expense.handleExpense(d, { uid, email: token.email }, (req.data ?? {}) as Record<string, unknown>);
      } catch (e) {
        if (e instanceof expense.ExpenseError) throw new HttpsError(e.code, e.message);
        throw e;
      }
    }),
);
