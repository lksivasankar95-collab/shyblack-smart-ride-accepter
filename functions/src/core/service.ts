import { C, CURRENCY, PRICE_PAISE, TOKEN_TTL_MS } from "./config";
import { evaluateEntitlement, nextPeriod } from "./entitlement";
import type {
  DenyReason,
  EntitlementDoc,
  PaymentDoc,
  PaymentStatus,
  SessionDoc,
  UserDoc,
} from "./model";
import { verifyCheckoutSignature, verifyWebhookSignature } from "./signatures";
import type { Store, Tx } from "./store";
import { signEntitlementToken } from "./token";

/** The subset of the Razorpay API the backend uses. */
export interface PaymentGateway {
  createOrder(input: {
    amount: number;
    currency: string;
    receipt: string;
    notes: Record<string, string>;
  }): Promise<{ id: string; amount: number; currency: string }>;
  fetchPayment(paymentId: string): Promise<{
    id: string;
    order_id: string | null;
    amount: number;
    currency: string;
    status: string;
  }>;
}

export interface Deps {
  store: Store;
  gateway: PaymentGateway;
  keyId: string;
  keySecret: string;
  webhookSecret: string;
  signingKeyPem: string;
  now: () => number;
  newId: () => string;
}

export class ServiceError extends Error {
  constructor(
    readonly code:
      | "failed-precondition"
      | "permission-denied"
      | "invalid-argument"
      | "not-found"
      | "unavailable",
    message: string,
  ) {
    super(message);
  }
}

function audit(tx: Tx, d: Deps, entry: Record<string, unknown>): void {
  tx.set(C.audit, d.newId(), { ...entry, at: d.now() });
}

function emptyUser(): UserDoc {
  return { activeSessionId: null, sessionStartedAt: null, lastPayment: null };
}

/* ------------------------------------------------------------------ */
/* Device sessions: one active session per Firebase uid.               */
/* ------------------------------------------------------------------ */

/**
 * Called after every successful Google sign-in. Creates a new server-side
 * session and revokes the previous one, which immediately removes the old
 * device's entitlement. Payment history is never touched.
 */
export async function startSession(
  d: Deps,
  uid: string,
): Promise<{ sessionId: string; replacedSession: boolean }> {
  const sessionId = d.newId();
  const now = d.now();
  return d.store.runTransaction(async (tx) => {
    const user = (await tx.get<UserDoc>(C.users, uid)) ?? emptyUser();
    const prevId = user.activeSessionId;
    const prev = prevId ? await tx.get<SessionDoc>(C.sessions, prevId) : null;
    if (prevId && prev && prev.revokedAt === null) {
      tx.set(C.sessions, prevId, {
        ...prev,
        revokedAt: now,
        revokedReason: "replaced_by_new_device",
      });
    }
    tx.set(C.sessions, sessionId, {
      uid,
      createdAt: now,
      revokedAt: null,
      revokedReason: null,
    } satisfies SessionDoc);
    tx.set(C.users, uid, {
      ...user,
      activeSessionId: sessionId,
      sessionStartedAt: now,
    } satisfies UserDoc);
    audit(tx, d, {
      type: "session_started",
      uid,
      sessionId,
      revokedSessionId: prevId && prev?.revokedAt === null ? prevId : null,
    });
    return {
      sessionId,
      replacedSession: Boolean(prevId && prev && prev.revokedAt === null),
    };
  });
}

/** Logout: revokes this device's session (only if it is the caller's). */
export async function endSession(
  d: Deps,
  uid: string,
  sessionId: string,
): Promise<void> {
  const now = d.now();
  await d.store.runTransaction(async (tx) => {
    const session = await tx.get<SessionDoc>(C.sessions, sessionId);
    const user = await tx.get<UserDoc>(C.users, uid);
    if (!session || session.uid !== uid) return;
    if (session.revokedAt === null) {
      tx.set(C.sessions, sessionId, {
        ...session,
        revokedAt: now,
        revokedReason: "logout",
      });
    }
    if (user && user.activeSessionId === sessionId) {
      tx.set(C.users, uid, { ...user, activeSessionId: null });
    }
    audit(tx, d, { type: "session_ended", uid, sessionId });
  });
}

async function requireActiveSession(
  tx: Tx,
  uid: string,
  sessionId: unknown,
): Promise<{ user: UserDoc; session: SessionDoc; sessionId: string }> {
  if (typeof sessionId !== "string" || !sessionId) {
    throw new ServiceError("failed-precondition", "no_session");
  }
  const user = await tx.get<UserDoc>(C.users, uid);
  const session = await tx.get<SessionDoc>(C.sessions, sessionId);
  if (!session || session.uid !== uid) {
    throw new ServiceError("failed-precondition", "no_session");
  }
  if (session.revokedAt !== null || user?.activeSessionId !== sessionId) {
    throw new ServiceError("failed-precondition", "session_revoked");
  }
  return { user: user!, session, sessionId };
}

/* ------------------------------------------------------------------ */
/* Orders and payment verification.                                    */
/* ------------------------------------------------------------------ */

export async function createOrder(
  d: Deps,
  uid: string,
  sessionId: unknown,
): Promise<{
  orderId: string;
  amount: number;
  currency: string;
  keyId: string;
}> {
  // Revoked or foreign sessions cannot start a purchase.
  await d.store.runTransaction((tx) => requireActiveSession(tx, uid, sessionId));
  const now = d.now();
  const order = await d.gateway.createOrder({
    amount: PRICE_PAISE,
    currency: CURRENCY,
    receipt: `sb_${now}`,
    notes: { uid, product: "auto_accept_24h" },
  });
  if (order.amount !== PRICE_PAISE || order.currency !== CURRENCY) {
    throw new ServiceError("unavailable", "order_amount_mismatch");
  }
  await d.store.runTransaction(async (tx) => {
    const user = (await tx.get<UserDoc>(C.users, uid)) ?? emptyUser();
    tx.set(C.payments, order.id, {
      uid,
      orderId: order.id,
      sessionId: sessionId as string,
      amount: PRICE_PAISE,
      currency: CURRENCY,
      status: "created",
      paymentId: null,
      signatureVerified: false,
      entitlementGranted: false,
      periodStart: null,
      periodEnd: null,
      createdAt: now,
      updatedAt: now,
      note: null,
    } satisfies PaymentDoc);
    tx.set(C.users, uid, {
      ...user,
      lastPayment: { orderId: order.id, status: "created", updatedAt: now },
    });
    audit(tx, d, { type: "order_created", uid, orderId: order.id });
  });
  return {
    orderId: order.id,
    amount: PRICE_PAISE,
    currency: CURRENCY,
    keyId: d.keyId,
  };
}

/**
 * Grants exactly one 24-hour period for one captured payment. Idempotent:
 * replays (duplicate webhooks, webhook + checkout verification) never extend
 * the subscription twice. Must run inside a transaction.
 */
async function applyCapturedPayment(
  tx: Tx,
  d: Deps,
  orderId: string,
  payment: { id: string; amount: number; currency: string },
  source: "checkout_verify" | "webhook",
): Promise<{ granted: boolean; reason: string }> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc) {
    audit(tx, d, { type: "capture_unknown_order", orderId, paymentId: payment.id, source });
    return { granted: false, reason: "unknown_order" };
  }
  const ent = await tx.get<EntitlementDoc>(C.entitlements, doc.uid);
  const user = (await tx.get<UserDoc>(C.users, doc.uid)) ?? emptyUser();
  const now = d.now();

  if (doc.entitlementGranted) {
    if (doc.paymentId !== payment.id) {
      // A second captured payment for an already-paid order: never extend.
      audit(tx, d, {
        type: "duplicate_payment_needs_refund_review",
        uid: doc.uid,
        orderId,
        paymentId: payment.id,
        source,
      });
      return { granted: false, reason: "duplicate_payment" };
    }
    return { granted: false, reason: "already_granted" };
  }
  if (payment.amount !== PRICE_PAISE || payment.currency !== CURRENCY ||
      doc.amount !== PRICE_PAISE) {
    const rejected: PaymentDoc = {
      ...doc,
      status: "rejected",
      paymentId: payment.id,
      updatedAt: now,
      note: "amount_or_currency_mismatch",
    };
    tx.set(C.payments, orderId, rejected);
    audit(tx, d, { type: "capture_rejected_amount", uid: doc.uid, orderId, paymentId: payment.id, source });
    return { granted: false, reason: "amount_mismatch" };
  }

  const period = nextPeriod(ent, now);
  tx.set(C.payments, orderId, {
    ...doc,
    status: "captured",
    paymentId: payment.id,
    entitlementGranted: true,
    periodStart: period.start,
    periodEnd: period.end,
    updatedAt: now,
  } satisfies PaymentDoc);
  tx.set(C.entitlements, doc.uid, {
    uid: doc.uid,
    status: "active",
    activatedAt: period.continuing && ent ? ent.activatedAt : period.start,
    expiresAt: period.end,
    lastOrderId: orderId,
    lastPaymentId: payment.id,
    revokedReason: null,
    updatedAt: now,
  } satisfies EntitlementDoc);
  tx.set(C.users, doc.uid, {
    ...user,
    lastPayment: { orderId, status: "captured", updatedAt: now },
  });
  audit(tx, d, {
    type: "entitlement_granted",
    uid: doc.uid,
    orderId,
    paymentId: payment.id,
    periodStart: period.start,
    periodEnd: period.end,
    source,
  });
  return { granted: true, reason: "granted" };
}

async function setPaymentStatus(
  tx: Tx,
  d: Deps,
  orderId: string,
  status: PaymentStatus,
  paymentId: string | null,
  extra: Partial<PaymentDoc> = {},
): Promise<PaymentDoc | null> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc) return null;
  const user = (await tx.get<UserDoc>(C.users, doc.uid)) ?? emptyUser();
  if (doc.status === "captured" && (status === "pending" || status === "failed")) {
    return doc; // never downgrade a captured payment from a late event
  }
  const now = d.now();
  const next: PaymentDoc = {
    ...doc,
    ...extra,
    status,
    paymentId: paymentId ?? doc.paymentId,
    updatedAt: now,
  };
  tx.set(C.payments, orderId, next);
  tx.set(C.users, doc.uid, {
    ...user,
    lastPayment: { orderId, status, updatedAt: now },
  });
  return next;
}

/**
 * Called by the app after Razorpay Checkout reports success. The checkout
 * callback alone never unlocks anything: the signature is verified with the
 * server-held secret AND the payment is fetched from Razorpay; only a
 * `captured` payment for this exact order and amount grants access.
 */
export async function verifyCheckout(
  d: Deps,
  uid: string,
  sessionId: unknown,
  input: { orderId?: unknown; paymentId?: unknown; signature?: unknown },
): Promise<{ paymentStatus: PaymentStatus; granted: boolean }> {
  if (typeof input.orderId !== "string" || !input.orderId) {
    throw new ServiceError("invalid-argument", "order_id_required");
  }
  const orderId = input.orderId;
  const pre = await d.store.runTransaction(async (tx) => {
    await requireActiveSession(tx, uid, sessionId);
    return tx.get<PaymentDoc>(C.payments, orderId);
  });
  if (!pre || pre.uid !== uid) {
    throw new ServiceError("not-found", "order_not_found");
  }
  if (!verifyCheckoutSignature(orderId, input.paymentId, input.signature, d.keySecret)) {
    await d.store.runTransaction(async (tx) => {
      audit(tx, d, { type: "checkout_signature_invalid", uid, orderId });
    });
    throw new ServiceError("permission-denied", "invalid_payment_signature");
  }
  const paymentId = input.paymentId as string;

  let payment;
  try {
    payment = await d.gateway.fetchPayment(paymentId);
  } catch {
    // Cannot confirm with Razorpay: record as pending, grant nothing.
    await d.store.runTransaction((tx) =>
      setPaymentStatus(tx, d, orderId, "pending", paymentId, { signatureVerified: true }),
    );
    return { paymentStatus: "pending", granted: false };
  }
  if (payment.order_id !== orderId) {
    throw new ServiceError("permission-denied", "payment_order_mismatch");
  }

  return d.store.runTransaction(async (tx) => {
    if (payment.status === "captured") {
      const r = await applyCapturedPayment(tx, d, orderId, payment, "checkout_verify");
      const status: PaymentStatus =
        r.granted || r.reason === "already_granted" ? "captured" : "rejected";
      return { paymentStatus: status, granted: r.granted || r.reason === "already_granted" };
    }
    const status: PaymentStatus = payment.status === "failed" ? "failed" : "pending";
    await setPaymentStatus(tx, d, orderId, status, paymentId, { signatureVerified: true });
    return { paymentStatus: status, granted: false };
  });
}

/* ------------------------------------------------------------------ */
/* Webhooks.                                                           */
/* ------------------------------------------------------------------ */

interface WebhookPaymentEntity {
  id: string;
  order_id: string | null;
  amount: number;
  currency: string;
  status: string;
}

export async function handleWebhook(
  d: Deps,
  rawBody: Buffer | string,
  signature: unknown,
  eventId: unknown,
): Promise<{ httpStatus: number; result: string }> {
  if (!verifyWebhookSignature(rawBody, signature, d.webhookSecret)) {
    return { httpStatus: 400, result: "invalid_signature" };
  }
  let event: {
    event?: string;
    payload?: {
      payment?: { entity?: WebhookPaymentEntity };
      refund?: { entity?: { id: string; payment_id: string } };
    };
  };
  try {
    event = JSON.parse(rawBody.toString());
  } catch {
    return { httpStatus: 400, result: "invalid_json" };
  }
  const type = event.event ?? "";
  const pay = event.payload?.payment?.entity;
  const id =
    typeof eventId === "string" && eventId
      ? eventId
      : `${type}:${pay?.id ?? event.payload?.refund?.entity?.id ?? "unknown"}`;

  return d.store.runTransaction(async (tx) => {
    // Idempotency: an event id is processed at most once.
    if (await tx.get(C.webhookEvents, id)) {
      return { httpStatus: 200, result: "duplicate_event" };
    }
    let result = "ignored";
    if (pay?.order_id) {
      if (type === "payment.captured" || type === "order.paid") {
        if (pay.status === "captured") {
          result = (await applyCapturedPayment(tx, d, pay.order_id, pay, "webhook")).reason;
        }
      } else if (type === "payment.authorized") {
        result = (await setPaymentStatus(tx, d, pay.order_id, "pending", pay.id))
          ? "pending" : "unknown_order";
      } else if (type === "payment.failed") {
        result = (await setPaymentStatus(tx, d, pay.order_id, "failed", pay.id))
          ? "failed" : "unknown_order";
      } else if (
        type === "refund.created" || type === "refund.processed" ||
        type === "payment.dispute.created"
      ) {
        result = await revokePaymentPeriod(
          tx, d, pay.order_id, pay.id,
          type === "payment.dispute.created" ? "disputed" : "refunded",
        );
      }
    }
    tx.set(C.webhookEvents, id, { type, result, processedAt: d.now() });
    audit(tx, d, { type: "webhook", event: type, eventId: id, result });
    return { httpStatus: 200, result };
  });
}

/**
 * Refunds and disputes remove the unused part of the period that payment
 * bought. If no paid time is left, the entitlement becomes `revoked`.
 */
async function revokePaymentPeriod(
  tx: Tx,
  d: Deps,
  orderId: string,
  paymentId: string,
  status: "refunded" | "disputed",
): Promise<string> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc || doc.paymentId !== paymentId) return "unknown_payment";
  const ent = await tx.get<EntitlementDoc>(C.entitlements, doc.uid);
  const user = (await tx.get<UserDoc>(C.users, doc.uid)) ?? emptyUser();
  const now = d.now();
  if (doc.status === status) return "already_" + status;

  tx.set(C.payments, orderId, { ...doc, status, updatedAt: now });
  tx.set(C.users, doc.uid, {
    ...user,
    lastPayment: { orderId, status, updatedAt: now },
  });
  if (!doc.entitlementGranted || doc.periodStart === null ||
      doc.periodEnd === null || !ent) {
    return status;
  }
  const unused = Math.max(0, doc.periodEnd - Math.max(doc.periodStart, now));
  const newExpiry = ent.expiresAt - unused;
  const revoked = ent.status === "active" && newExpiry <= now;
  tx.set(C.entitlements, doc.uid, {
    ...ent,
    expiresAt: newExpiry,
    status: revoked ? "revoked" : ent.status,
    revokedReason: revoked ? status : ent.revokedReason,
    updatedAt: now,
  } satisfies EntitlementDoc);
  audit(tx, d, {
    type: "entitlement_reduced",
    uid: doc.uid,
    orderId,
    paymentId,
    removedMs: unused,
    revoked,
    reason: status,
  });
  return revoked ? "revoked" : "reduced";
}

/* ------------------------------------------------------------------ */
/* Entitlement status and signed token.                                */
/* ------------------------------------------------------------------ */

export interface EntitlementResponse {
  entitled: boolean;
  reason: DenyReason | null;
  token: string | null;
  serverNow: number;
  subscription: {
    status: EntitlementDoc["status"] | "none";
    activatedAt: number | null;
    expiresAt: number | null;
  };
  lastPayment: UserDoc["lastPayment"];
}

export async function getEntitlement(
  d: Deps,
  uid: string,
  sessionId: unknown,
): Promise<EntitlementResponse> {
  const now = d.now();
  const sid = typeof sessionId === "string" ? sessionId : null;
  const { user, session, ent } = await d.store.runTransaction(async (tx) => ({
    user: await tx.get<UserDoc>(C.users, uid),
    session: sid ? await tx.get<SessionDoc>(C.sessions, sid) : null,
    ent: await tx.get<EntitlementDoc>(C.entitlements, uid),
  }));
  const decision = evaluateEntitlement(uid, sid, user, session, ent, now);
  const subscription = {
    status: ent
      ? ent.status === "active" && now >= ent.expiresAt
        ? ("expired" as const)
        : ent.status
      : ("none" as const),
    activatedAt: ent?.activatedAt ?? null,
    expiresAt: ent?.expiresAt ?? null,
  };
  // A revoked session must not see payment details of the account.
  const sessionOk = decision.entitled ||
    (decision.reason !== "no_session" && decision.reason !== "session_revoked");
  if (!decision.entitled) {
    return {
      entitled: false,
      reason: decision.reason,
      token: null,
      serverNow: now,
      subscription: sessionOk ? subscription : { status: "none", activatedAt: null, expiresAt: null },
      lastPayment: sessionOk ? user?.lastPayment ?? null : null,
    };
  }
  const token = signEntitlementToken(
    {
      v: 1,
      uid,
      sid: sid!,
      iat: now,
      exp: Math.min(now + TOKEN_TTL_MS, ent!.expiresAt),
      subExp: ent!.expiresAt,
    },
    d.signingKeyPem,
  );
  return {
    entitled: true,
    reason: null,
    token,
    serverNow: now,
    subscription,
    lastPayment: user?.lastPayment ?? null,
  };
}

/** Scheduled cleanup; the per-request check above is the real authority. */
export async function expireEntitlements(d: Deps): Promise<number> {
  const now = d.now();
  const uids = await d.store.listExpiredActiveEntitlements(now);
  let count = 0;
  for (const uid of uids) {
    await d.store.runTransaction(async (tx) => {
      const ent = await tx.get<EntitlementDoc>(C.entitlements, uid);
      if (ent && ent.status === "active" && ent.expiresAt <= now) {
        tx.set(C.entitlements, uid, { ...ent, status: "expired", updatedAt: now });
        audit(tx, d, { type: "entitlement_expired", uid });
        count++;
      }
    });
  }
  return count;
}
