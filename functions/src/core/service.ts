import { C, CURRENCY, PRICE_PAISE, TOKEN_TTL_MS } from "./config";
import { evaluateEntitlement, nextPeriod } from "./entitlement";
import {
  applyNotificationEvent,
  applyTokenEvent,
  DEBIT_IN_FLIGHT,
  linkMandateToken,
  type TokenEvent,
  type TokenEventDoc,
} from "./autopay";
import { applyCapturedImplementation, revokeImplementation } from "./implementation";
import type {
  DenyReason,
  EntitlementDoc,
  MandateDoc,
  PaymentDoc,
  RenewalDoc,
  PaymentStatus,
  SessionDoc,
  UserDoc,
} from "./model";
import {
  audit,
  emptyUser,
  requireActiveSession,
  ServiceError,
  type Deps,
  type GatewayPayment,
} from "./common";
import { docMode, effectiveEntitlement, sameMode } from "./mode";
import { withRoleDefaults } from "./roles";
import { checkWebhookSignature, verifyCheckoutSignature } from "./signatures";
import type { Tx } from "./store";
import { signEntitlementToken } from "./token";

export { ServiceError } from "./common";
export type { Deps, GatewayPayment, PaymentGateway } from "./common";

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
  email: string | null = null,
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
    // Role defaults are assigned here, server-side only: a missing role is
    // normal_user; an existing role is never changed by a sign-in.
    tx.set(C.users, uid, {
      ...withRoleDefaults(user, d.normalMode, now),
      email: email ?? user.email ?? null,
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

/* ------------------------------------------------------------------ */
/* Orders and payment verification.                                    */
/* ------------------------------------------------------------------ */

/**
 * Manual ₹69 payment. Refused while access is active (it would charge for
 * time already paid). While an AutoPay debit is already submitted, it is
 * refused unless the driver explicitly accepts that both may be charged
 * (the later one then buys the following 24 hours; nothing is lost).
 */
export async function createOrder(
  d: Deps,
  uid: string,
  sessionId: unknown,
  opts: { allowWhileAutopayPending?: unknown } = {},
): Promise<{
  orderId: string;
  amount: number;
  currency: string;
  keyId: string;
}> {
  const now = d.now();
  if (d.mode !== d.activeMode) {
    // Only the active mode sells access (never a TEST order in LIVE).
    throw new ServiceError("failed-precondition", "payment_mode_inactive");
  }
  // Revoked or foreign sessions cannot start a purchase.
  await d.store.runTransaction(async (tx) => {
    await requireActiveSession(tx, uid, sessionId);
    // Records of the other Razorpay mode never block or count here.
    // Records of the other mode never block or count here, except an admin's
    // still-active paid LIVE pass (no TEST purchase over it).
    const ent = effectiveEntitlement(await tx.get<EntitlementDoc>(C.entitlements, uid), d.mode, now);
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.mode);
    const renewal = mandate?.lastRenewalId
      ? await tx.get<RenewalDoc>(C.renewals, mandate.lastRenewalId)
      : null;
    if (ent && ent.status === "active" && now < ent.expiresAt) {
      throw new ServiceError("failed-precondition", "already_active");
    }
    if (renewal && DEBIT_IN_FLIGHT.has(renewal.status) &&
        opts.allowWhileAutopayPending !== true) {
      throw new ServiceError("failed-precondition", "autopay_debit_in_progress");
    }
  });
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
      mode: d.mode,
      uid,
      orderId: order.id,
      kind: "one_time",
      renewalId: null,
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
  payment: GatewayPayment,
  source: "checkout_verify" | "webhook",
): Promise<{ granted: boolean; reason: string }> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc) {
    audit(tx, d, { type: "capture_unknown_order", orderId, paymentId: payment.id, source });
    return { granted: false, reason: "unknown_order" };
  }
  if (docMode(doc) !== d.mode) {
    // An order of the other Razorpay mode: never processed with these keys.
    audit(tx, d, { type: "capture_mode_mismatch", uid: doc.uid, orderId, paymentId: payment.id, source, mode: d.mode });
    return { granted: false, reason: "mode_mismatch" };
  }
  // All reads first (Firestore transactions forbid reads after writes).
  const storedEnt = await tx.get<EntitlementDoc>(C.entitlements, doc.uid);
  // An entitlement of the other mode never continues into this one.
  const ent = sameMode(storedEnt, d.mode);
  const user = (await tx.get<UserDoc>(C.users, doc.uid)) ?? emptyUser();
  const kind = doc.kind ?? "one_time";
  const mandate = kind === "mandate_auth"
    ? sameMode(await tx.get<MandateDoc>(C.mandates, doc.uid), d.mode) : null;
  const tokenEvent = mandate && payment.token_id
    ? await tx.get<TokenEventDoc>(C.tokenEvents, payment.token_id) : null;
  const renewal = kind === "autopay_renewal" && doc.renewalId
    ? await tx.get<RenewalDoc>(C.renewals, doc.renewalId) : null;
  // The payer's trusted mode now (role + claim): a TEST payment grants only
  // to an admin, a LIVE payment only to a normal user; conflict -> no grant.
  const payerMode = await d.payerMode(doc.uid);
  if (kind === "implementation") {
    return applyCapturedImplementation(tx, d, doc, user, payment, payerMode, source);
  }
  const now = d.now();
  if (mandate) linkMandateToken(tx, d, mandate, orderId, payment, tokenEvent, now);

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
    if (renewal && doc.renewalId) {
      tx.set(C.renewals, doc.renewalId, {
        ...renewal, status: "failed", paymentId: payment.id,
        failureReason: "amount_or_currency_mismatch", updatedAt: now,
      } satisfies RenewalDoc);
    }
    audit(tx, d, { type: "capture_rejected_amount", uid: doc.uid, orderId, paymentId: payment.id, source });
    return { granted: false, reason: "amount_mismatch" };
  }
  if (payerMode !== d.mode) {
    // A real capture whose mode is not the payer's mode (a TEST payment of a
    // normal user, a LIVE payment of an admin, a role conflict, or a late
    // TEST payment after the LIVE cutover): recorded, never grants access.
    tx.set(C.payments, orderId, {
      ...doc,
      status: "captured",
      paymentId: payment.id,
      updatedAt: now,
      note: "captured_in_inactive_mode",
    } satisfies PaymentDoc);
    audit(tx, d, { type: "capture_inactive_mode", uid: doc.uid, orderId, paymentId: payment.id, source, mode: d.mode, payerMode });
    return { granted: false, reason: "inactive_mode" };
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
  if (storedEnt && !ent) {
    // Replacing the other mode's entitlement: keep a copy for auditing.
    audit(tx, d, { type: "entitlement_replaced_other_mode", uid: doc.uid, previous: storedEnt });
  }
  tx.set(C.entitlements, doc.uid, {
    mode: d.mode,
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
  if (renewal && doc.renewalId) {
    tx.set(C.renewals, doc.renewalId, {
      ...renewal, status: "captured", paymentId: payment.id, failureReason: null, updatedAt: now,
    } satisfies RenewalDoc);
  }
  audit(tx, d, {
    type: "entitlement_granted",
    kind,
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
  if (!doc || docMode(doc) !== d.mode) return null;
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
  // `lastPayment` describes the daily pass only.
  if (doc.kind !== "implementation") {
    tx.set(C.users, doc.uid, {
      ...user,
      lastPayment: { orderId, status, updatedAt: now },
    });
  }
  return next;
}

/**
 * payment.failed: records the failure; for AutoPay it marks the renewal (or
 * the mandate registration) as failed so the app offers manual payment.
 */
async function applyFailedPayment(
  tx: Tx,
  d: Deps,
  orderId: string,
  pay: GatewayPayment,
): Promise<string> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc) return "unknown_order";
  if (docMode(doc) !== d.mode) return "mode_mismatch";
  const kind = doc.kind ?? "one_time";
  const renewal = kind === "autopay_renewal" && doc.renewalId
    ? await tx.get<RenewalDoc>(C.renewals, doc.renewalId) : null;
  const mandate = kind === "mandate_auth"
    ? sameMode(await tx.get<MandateDoc>(C.mandates, doc.uid), d.mode) : null;
  await setPaymentStatus(tx, d, orderId, "failed", pay.id);
  const now = d.now();
  const reason = (pay.error_description ?? "payment_failed").slice(0, 200);
  if (renewal && doc.renewalId && renewal.status !== "captured") {
    tx.set(C.renewals, doc.renewalId, {
      ...renewal, status: "failed", paymentId: pay.id, failureReason: reason, updatedAt: now,
    } satisfies RenewalDoc);
    audit(tx, d, { type: "renewal_failed", uid: doc.uid, renewalId: doc.renewalId });
  }
  if (mandate && mandate.authOrderId === orderId && mandate.status === "authorizing") {
    tx.set(C.mandates, doc.uid, {
      ...mandate, status: "rejected", statusReason: reason, updatedAt: now,
    } satisfies MandateDoc);
  }
  return "failed";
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
  if (docMode(pre) !== d.mode || d.mode !== d.activeMode) {
    // e.g. a TEST order retried after the LIVE cutover: never checked with
    // the other mode's key secret, never granted.
    throw new ServiceError("failed-precondition", "order_mode_mismatch");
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

export async function handleWebhook(
  d: Deps,
  rawBody: Buffer | string,
  signature: unknown,
  eventId: unknown,
): Promise<{ httpStatus: number; result: string }> {
  const check = checkWebhookSignature(rawBody, signature, d.webhookSecret);
  if (check !== "ok") {
    // Distinct results per stage; all are 400 so Razorpay keeps retrying
    // (an old retry can never prove the current secret, see diagnostics).
    return {
      httpStatus: check === "secret_not_configured" ? 500 : 400,
      result: check === "signature_mismatch" ? "invalid_signature" : check,
    };
  }
  let event: {
    event?: string;
    payload?: {
      payment?: { entity?: GatewayPayment };
      refund?: { entity?: { id: string; payment_id: string } };
      token?: { entity?: { id?: string } };
      notification?: { entity?: { order_id?: string; status?: string } };
    };
  };
  try {
    event = JSON.parse(rawBody.toString());
  } catch {
    return { httpStatus: 400, result: "invalid_json" };
  }
  const type = event.event ?? "";
  const pay = event.payload?.payment?.entity;
  const tokenId = event.payload?.token?.entity?.id;
  const notification = event.payload?.notification?.entity;
  const id =
    typeof eventId === "string" && eventId
      ? eventId
      : `${type}:${pay?.id ?? event.payload?.refund?.entity?.id ?? tokenId ??
          notification?.order_id ?? "unknown"}`;
  const tokenEvents: Record<string, TokenEvent> = {
    "token.confirmed": "confirmed",
    "token.rejected": "rejected",
    "token.cancelled": "cancelled",
    "token.paused": "paused",
  };
  // Razorpay's docs use both spellings for the pre-debit notification events.
  const notificationDelivered =
    type === "order.notification.delivered" || type === "notification.delivered";
  const notificationFailed =
    type === "order.notification.failed" || type === "notification.failed";

  return d.store.runTransaction(async (tx) => {
    // Idempotency: an event id is processed at most once.
    if (await tx.get(C.webhookEvents, id)) {
      return { httpStatus: 200, result: "duplicate_event" };
    }
    let result = "ignored";
    if (tokenId && tokenEvents[type]) {
      result = await applyTokenEvent(tx, d, tokenId, tokenEvents[type]);
    } else if ((notificationDelivered || notificationFailed) && notification?.order_id) {
      const r = await applyNotificationEvent(
        tx, d, notification.order_id, notificationDelivered, notification.status ?? null,
      );
      if (r === null) {
        // The renewal order may not be recorded yet (race with order
        // creation): ask Razorpay to redeliver instead of losing the event.
        return { httpStatus: 503, result: "renewal_not_recorded_yet" };
      }
      result = r;
    } else if (pay?.order_id) {
      if (type === "payment.captured" || type === "order.paid") {
        if (pay.status === "captured") {
          result = (await applyCapturedPayment(tx, d, pay.order_id, pay, "webhook")).reason;
        }
      } else if (type === "payment.authorized") {
        result = (await setPaymentStatus(tx, d, pay.order_id, "pending", pay.id))
          ? "pending" : "unknown_order";
      } else if (type === "payment.failed") {
        result = await applyFailedPayment(tx, d, pay.order_id, pay);
      } else if (type === "refund.failed") {
        // Access was already removed when the refund was created (fail
        // closed). A failed refund is recorded for manual review and does
        // NOT restore access automatically.
        result = await markRefundFailed(tx, d, pay.order_id, pay.id);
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

async function markRefundFailed(
  tx: Tx,
  d: Deps,
  orderId: string,
  paymentId: string,
): Promise<string> {
  const doc = await tx.get<PaymentDoc>(C.payments, orderId);
  if (!doc || doc.paymentId !== paymentId) return "unknown_payment";
  if (docMode(doc) !== d.mode) return "mode_mismatch";
  tx.set(C.payments, orderId, { ...doc, refundFailedAt: d.now(), updatedAt: d.now() });
  audit(tx, d, { type: "refund_failed_review", uid: doc.uid, orderId, paymentId });
  return "refund_failed_review";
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
  if (docMode(doc) !== d.mode) return "mode_mismatch";
  // Only the entitlement of the payment's own mode can lose time.
  const ent = sameMode(await tx.get<EntitlementDoc>(C.entitlements, doc.uid), d.mode);
  const user = (await tx.get<UserDoc>(C.users, doc.uid)) ?? emptyUser();
  const now = d.now();
  if (doc.status === status) return "already_" + status;
  if (doc.kind === "implementation") return revokeImplementation(tx, d, doc, user, status);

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
    // Only the caller's mode counts: a TEST entitlement never grants LIVE
    // access. Exception: an admin keeps an already-paid LIVE pass until expiry.
    ent: effectiveEntitlement(await tx.get<EntitlementDoc>(C.entitlements, uid), d.activeMode, now),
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
