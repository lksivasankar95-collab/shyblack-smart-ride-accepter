/**
 * Implementation charges: one ₹100 payment per account (owner request
 * 2026-12-24). It uses the same flow as the daily payment (server-created
 * order, signature check, Razorpay fetch, webhook, TEST mode for admins and
 * LIVE for normal users) but never touches the 24-hour entitlement.
 */
import { audit, emptyUser, requireActiveSession, ServiceError, type Deps, type GatewayPayment } from "./common";
import { C, CURRENCY, IMPLEMENTATION_PRICE_PAISE } from "./config";
import { docMode, type PaymentMode } from "./mode";
import type { ImplementationPaid, PaymentDoc, UserDoc } from "./model";
import type { Tx } from "./store";

/** A payment the bank is still confirming blocks a second one this long. */
export const PENDING_BLOCK_MS = 24 * 60 * 60 * 1000;

export function implementationPaid(user: UserDoc | null, mode: PaymentMode): ImplementationPaid | null {
  return user?.implementation?.[mode] ?? null;
}

export async function createImplementationOrder(
  d: Deps,
  uid: string,
  sessionId: unknown,
): Promise<{ orderId: string; amount: number; currency: string; keyId: string }> {
  const now = d.now();
  if (d.mode !== d.activeMode) {
    throw new ServiceError("failed-precondition", "payment_mode_inactive");
  }
  const ids = await d.store.listIdsWhere(C.payments, "uid", uid);
  await d.store.runTransaction(async (tx) => {
    const { user } = await requireActiveSession(tx, uid, sessionId);
    if (implementationPaid(user, d.mode)) {
      throw new ServiceError("failed-precondition", "implementation_already_paid");
    }
    for (const id of ids) {
      const p = await tx.get<PaymentDoc>(C.payments, id);
      if (p?.kind === "implementation" && p.uid === uid && docMode(p) === d.mode &&
          p.status === "pending" && now - p.updatedAt < PENDING_BLOCK_MS) {
        throw new ServiceError("failed-precondition", "implementation_payment_pending");
      }
    }
  });
  const order = await d.gateway.createOrder({
    amount: IMPLEMENTATION_PRICE_PAISE,
    currency: CURRENCY,
    receipt: `sbi_${now}`,
    notes: { uid, product: "implementation_charges" },
  });
  if (order.amount !== IMPLEMENTATION_PRICE_PAISE || order.currency !== CURRENCY) {
    throw new ServiceError("unavailable", "order_amount_mismatch");
  }
  await d.store.runTransaction(async (tx) => {
    tx.set(C.payments, order.id, {
      mode: d.mode,
      uid,
      orderId: order.id,
      kind: "implementation",
      renewalId: null,
      sessionId: sessionId as string,
      amount: IMPLEMENTATION_PRICE_PAISE,
      currency: CURRENCY,
      status: "created",
      paymentId: null,
      signatureVerified: false,
      entitlementGranted: false,
      implementationGranted: false,
      periodStart: null,
      periodEnd: null,
      createdAt: now,
      updatedAt: now,
      note: null,
    } satisfies PaymentDoc);
    audit(tx, d, { type: "implementation_order_created", uid, orderId: order.id });
  });
  return { orderId: order.id, amount: IMPLEMENTATION_PRICE_PAISE, currency: CURRENCY, keyId: d.keyId };
}

/** Settles the charge once. All reads were done by the caller; writes only. */
export function applyCapturedImplementation(
  tx: Tx,
  d: Deps,
  doc: PaymentDoc,
  user: UserDoc,
  payment: GatewayPayment,
  payerMode: PaymentMode | null,
  source: string,
): { granted: boolean; reason: string } {
  const now = d.now();
  const { uid, orderId } = doc;
  const base = { uid, orderId, paymentId: payment.id, source };
  if (doc.implementationGranted) {
    if (doc.paymentId === payment.id) return { granted: false, reason: "already_granted" };
    audit(tx, d, { type: "duplicate_payment_needs_refund_review", ...base });
    return { granted: false, reason: "duplicate_payment" };
  }
  const record = (over: Partial<PaymentDoc>) =>
    tx.set(C.payments, orderId, { ...doc, paymentId: payment.id, updatedAt: now, ...over } satisfies PaymentDoc);
  if (payment.amount !== IMPLEMENTATION_PRICE_PAISE || payment.currency !== CURRENCY ||
      doc.amount !== IMPLEMENTATION_PRICE_PAISE) {
    record({ status: "rejected", note: "amount_or_currency_mismatch" });
    audit(tx, d, { type: "capture_rejected_amount", ...base });
    return { granted: false, reason: "amount_mismatch" };
  }
  if (payerMode !== d.mode) {
    record({ status: "captured", note: "captured_in_inactive_mode" });
    audit(tx, d, { type: "capture_inactive_mode", ...base, mode: d.mode, payerMode });
    return { granted: false, reason: "inactive_mode" };
  }
  if (implementationPaid(user, d.mode)) {
    // Paid twice through two orders: recorded for a refund, nothing changes.
    record({ status: "captured", note: "duplicate_implementation_payment" });
    audit(tx, d, { type: "duplicate_payment_needs_refund_review", ...base });
    return { granted: false, reason: "duplicate_payment" };
  }
  record({ status: "captured", implementationGranted: true });
  tx.set(C.users, uid, {
    ...user,
    implementation: {
      ...user.implementation,
      [d.mode]: { orderId, paymentId: payment.id, paidAt: now },
    },
  } satisfies UserDoc);
  audit(tx, d, { type: "implementation_paid", ...base });
  return { granted: true, reason: "granted" };
}

/** Refund or dispute: only the payment that settled the charge undoes it. */
export function revokeImplementation(
  tx: Tx,
  d: Deps,
  doc: PaymentDoc,
  user: UserDoc | null,
  status: "refunded" | "disputed",
): string {
  tx.set(C.payments, doc.orderId, { ...doc, status, updatedAt: d.now() } satisfies PaymentDoc);
  if (user && implementationPaid(user, d.mode)?.orderId === doc.orderId) {
    const implementation = { ...user.implementation };
    delete implementation[d.mode];
    tx.set(C.users, doc.uid, { ...(user ?? emptyUser()), implementation } satisfies UserDoc);
    audit(tx, d, { type: "implementation_revoked", uid: doc.uid, orderId: doc.orderId, reason: status });
  }
  return status;
}
