/**
 * UPI AutoPay (Razorpay Recurring Payments, UPI, decoupled flow).
 *
 * Enabled per Razorpay mode by AUTOPAY_ENABLED (config.ts): TEST on, LIVE off
 * at launch. Every mandate, renewal and customer id is kept per mode, and a
 * record of one mode is never sent to the other mode's Razorpay API.
 *
 * What this does and does not promise (see docs/billing/):
 * - The customer authorises a ₹69 `daily` UPI mandate. The authorisation
 *   payment itself is a verified ₹69 payment and buys the first 24 hours.
 * - For each later period, the server creates an order with a `notification`
 *   object (Razorpay sends the pre-debit notification), and creates the
 *   debit only when BOTH the current period has ended AND 24 hours have
 *   passed since the notification was delivered. Nothing is charged before
 *   the current access expires.
 * - Access is granted only when Razorpay reports the debit `captured`, from
 *   that moment. Bank confirmation can be delayed, so there is always a gap
 *   between expiry and the renewed access; the app offers manual payment.
 * - One automatic attempt per period. A failed or ambiguous attempt is never
 *   retried automatically (no risk of a double debit); the driver can pay
 *   manually, and AutoPay continues from the next paid period.
 */
import {
  AUTOPAY_ENABLED,
  C,
  CURRENCY,
  IMPLEMENTATION_PRICE_PAISE,
  MANDATE_FREQUENCY,
  MANDATE_MAX_AMOUNT_PAISE,
  MANDATE_VALIDITY_MS,
  PDN_MIN_NOTICE_MS,
  PRICE_PAISE,
} from "./config";
import {
  audit,
  emptyUser,
  requireActiveSession,
  ServiceError,
  type Deps,
  type GatewayPayment,
} from "./common";
import { evaluateEntitlement } from "./entitlement";
import { implementationPaid } from "./implementation";
import { docMode, effectiveEntitlement, sameMode, type PaymentMode } from "./mode";
import type {
  DenyReason,
  EntitlementDoc,
  MandateDoc,
  MandateStatus,
  PaymentDoc,
  PaymentKind,
  RenewalDoc,
  RenewalStatus,
  SessionDoc,
  UserDoc,
} from "./model";
import type { Tx } from "./store";

export type TokenEvent = "confirmed" | "rejected" | "cancelled" | "paused";

export interface TokenEventDoc {
  status: MandateStatus;
  at: number;
}

/** Renewal states in which a debit has been, or is being, submitted. */
export const DEBIT_IN_FLIGHT: ReadonlySet<RenewalStatus> = new Set([
  "debit_creating",
  "debit_pending",
]);

/** Renewal states that will still lead to a debit if nothing changes. */
const RENEWAL_OPEN: ReadonlySet<RenewalStatus> = new Set([
  "creating",
  "notification_pending",
  "notified",
]);

export function renewalId(uid: string, cycleExpiresAt: number): string {
  return `${uid}_${cycleExpiresAt}`;
}

/** True when AutoPay may run for `d` (its mode is active and enabled). */
export function autopayRunnable(d: Deps): boolean {
  return d.autopayEnabled && AUTOPAY_ENABLED[d.mode] && d.mode === d.activeMode;
}

/** The Razorpay customer of `mode`; the legacy field is TEST only. */
export function customerIdFor(user: UserDoc, mode: PaymentMode): string | null {
  const id = user.razorpayCustomerIds?.[mode];
  if (id) return id;
  return mode === "test" ? user.razorpayCustomerId ?? null : null;
}

function isActive(ent: EntitlementDoc | null, now: number): boolean {
  return ent !== null && ent.status === "active" && now < ent.expiresAt;
}

/**
 * Applies a Razorpay token status event. Cancelled and rejected are final:
 * webhooks can arrive out of order, so a late `confirmed` never revives a
 * cancelled mandate, and a requested cancel waits for `token.cancelled`.
 */
export function nextMandateStatus(cur: MandateStatus, ev: TokenEvent): MandateStatus {
  if (cur === "cancelled" || cur === "rejected") return cur;
  if (ev === "cancelled") return "cancelled";
  if (ev === "rejected") return "rejected";
  if (cur === "cancel_requested") return cur;
  return ev === "confirmed" ? "active" : "paused";
}

/* ------------------------------------------------------------------ */
/* Mandate set-up.                                                     */
/* ------------------------------------------------------------------ */

export async function createMandateOrder(
  d: Deps,
  uid: string,
  sessionId: unknown,
  profile: { name?: unknown; email?: unknown },
): Promise<{
  orderId: string;
  customerId: string;
  amount: number;
  currency: string;
  keyId: string;
}> {
  if (!autopayRunnable(d)) {
    // LIVE launch: one-time payments only (owner decision D3).
    throw new ServiceError("failed-precondition", "autopay_disabled");
  }
  const now = d.now();
  const user = await d.store.runTransaction(async (tx) => {
    const { user } = await requireActiveSession(tx, uid, sessionId);
    const ent = effectiveEntitlement(await tx.get<EntitlementDoc>(C.entitlements, uid), d.mode, now);
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.mode);
    if (isActive(ent, now)) {
      // Paying now would charge for time the driver already has.
      throw new ServiceError("failed-precondition", "already_active");
    }
    if (mandate && (mandate.status === "active" || mandate.status === "paused" ||
        mandate.status === "cancel_requested")) {
      throw new ServiceError("failed-precondition", "mandate_exists");
    }
    return user;
  });

  const email = typeof profile.email === "string" && profile.email ? profile.email : null;
  const rawName = typeof profile.name === "string" ? profile.name.trim() : "";
  const name = rawName.length >= 3 ? rawName.slice(0, 50) : "ShyBlack driver";
  // Never a customer id of the other mode (they do not exist there).
  const customerId =
    customerIdFor(user, d.mode) ?? (await d.gateway.createCustomer({ name, email })).id;

  const order = await d.gateway.createMandateOrder({
    amount: PRICE_PAISE,
    currency: CURRENCY,
    receipt: `sb_m_${now}`,
    notes: { uid, product: "auto_accept_24h", kind: "mandate_auth" },
    customerId,
    maxAmount: MANDATE_MAX_AMOUNT_PAISE,
    expireAtSec: Math.floor((now + MANDATE_VALIDITY_MS) / 1000),
    frequency: MANDATE_FREQUENCY,
  });
  if (order.amount !== PRICE_PAISE || order.currency !== CURRENCY) {
    throw new ServiceError("unavailable", "order_amount_mismatch");
  }

  await d.store.runTransaction(async (tx) => {
    const u = (await tx.get<UserDoc>(C.users, uid)) ?? emptyUser();
    const previous = await tx.get<MandateDoc>(C.mandates, uid);
    if (previous && docMode(previous) !== d.mode) {
      // Keep the other mode's mandate for auditing before it is replaced.
      audit(tx, d, { type: "mandate_replaced_other_mode", uid, previous });
    }
    tx.set(C.payments, order.id, {
      mode: d.mode,
      uid,
      orderId: order.id,
      kind: "mandate_auth",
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
      ...u,
      razorpayCustomerIds: { ...u.razorpayCustomerIds, [d.mode]: customerId },
      lastPayment: { orderId: order.id, status: "created", updatedAt: now },
    } satisfies UserDoc);
    tx.set(C.mandates, uid, {
      mode: d.mode,
      uid,
      customerId,
      authOrderId: order.id,
      tokenId: null,
      status: "authorizing",
      frequency: MANDATE_FREQUENCY,
      maxAmount: MANDATE_MAX_AMOUNT_PAISE,
      expireAt: now + MANDATE_VALIDITY_MS,
      email: null,
      contact: null,
      statusReason: null,
      lastRenewalId: null,
      createdAt: now,
      updatedAt: now,
    } satisfies MandateDoc);
    audit(tx, d, { type: "mandate_order_created", uid, orderId: order.id });
  });

  return { orderId: order.id, customerId, amount: PRICE_PAISE, currency: CURRENCY, keyId: d.keyId };
}

/**
 * Links the mandate token reported on the authorisation payment. Writes only:
 * the caller has already read `mandate` and `tokenEvent` in this transaction.
 */
export function linkMandateToken(
  tx: Tx,
  d: Deps,
  mandate: MandateDoc,
  orderId: string,
  payment: GatewayPayment,
  tokenEvent: TokenEventDoc | null,
  now: number,
): void {
  const tokenId = payment.token_id;
  if (!tokenId || mandate.tokenId || docMode(mandate) !== d.mode) return;
  if (mandate.authOrderId !== orderId) {
    audit(tx, d, { type: "mandate_token_for_stale_order", uid: mandate.uid, orderId, tokenId });
    return;
  }
  // Bank confirmation arrives as token.confirmed (possibly before this link).
  const status =
    mandate.status === "authorizing" && tokenEvent ? tokenEvent.status : mandate.status;
  tx.set(C.mandates, mandate.uid, {
    ...mandate,
    tokenId,
    status,
    email: payment.email ?? mandate.email,
    contact: payment.contact ?? mandate.contact,
    updatedAt: now,
  } satisfies MandateDoc);
  tx.set(C.mandateTokens, tokenId, { uid: mandate.uid, customerId: mandate.customerId, mode: d.mode });
  audit(tx, d, { type: "mandate_token_linked", uid: mandate.uid, tokenId, status });
}

/** token.confirmed / rejected / cancelled / paused webhooks. */
export async function applyTokenEvent(
  tx: Tx,
  d: Deps,
  tokenId: string,
  ev: TokenEvent,
): Promise<string> {
  const link = await tx.get<{ uid: string }>(C.mandateTokens, tokenId);
  const now = d.now();
  if (!link) {
    // Token not linked yet (webhook before payment capture): remember it.
    const prev = await tx.get<TokenEventDoc>(C.tokenEvents, tokenId);
    tx.set(C.tokenEvents, tokenId, {
      status: nextMandateStatus(prev?.status ?? "authorizing", ev),
      at: now,
    } satisfies TokenEventDoc);
    return "token_event_stored";
  }
  const mandate = await tx.get<MandateDoc>(C.mandates, link.uid);
  if (!mandate || mandate.tokenId !== tokenId) return "stale_token";
  if (docMode(mandate) !== d.mode) return "mode_mismatch";
  const status = nextMandateStatus(mandate.status, ev);
  if (status !== mandate.status) {
    tx.set(C.mandates, link.uid, {
      ...mandate,
      status,
      statusReason: `token_${ev}`,
      updatedAt: now,
    } satisfies MandateDoc);
    audit(tx, d, { type: "mandate_status", uid: link.uid, tokenId, from: mandate.status, to: status });
  }
  return `mandate_${status}`;
}

/* ------------------------------------------------------------------ */
/* Renewals (run by the scheduler).                                    */
/* ------------------------------------------------------------------ */

/**
 * Step 1 for every active mandate whose period has no renewal yet: create the
 * renewal order with a pre-debit notification. No money moves here.
 */
async function startRenewal(d: Deps, uid: string): Promise<string> {
  const now = d.now();
  const claim = await d.store.runTransaction(async (tx) => {
    // Never a mandate or entitlement of the other Razorpay mode.
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.mode);
    const ent = sameMode(await tx.get<EntitlementDoc>(C.entitlements, uid), d.mode);
    if (!mandate || mandate.status !== "active" || !mandate.tokenId) return null;
    if (!ent || !isActive(ent, now)) return null; // nothing to continue
    if (now >= mandate.expireAt) return null;
    const id = renewalId(uid, ent.expiresAt);
    if (await tx.get<RenewalDoc>(C.renewals, id)) return null; // one per period
    const r: RenewalDoc = {
      mode: d.mode,
      uid,
      customerId: mandate.customerId,
      tokenId: mandate.tokenId,
      cycleExpiresAt: ent.expiresAt,
      orderId: null,
      status: "creating",
      notifiedAt: null,
      earliestDebitAt: null,
      paymentId: null,
      failureReason: null,
      createdAt: now,
      updatedAt: now,
    };
    tx.set(C.renewals, id, r);
    tx.set(C.mandates, uid, { ...mandate, lastRenewalId: id, updatedAt: now } satisfies MandateDoc);
    return { id, r };
  });
  if (!claim) return "not_due";

  let order: { id: string; amount: number; currency: string };
  try {
    order = await d.gateway.createNotifiedOrder({
      amount: PRICE_PAISE,
      currency: CURRENCY,
      receipt: `sb_r_${now}`,
      notes: { uid, product: "auto_accept_24h", kind: "autopay_renewal", renewalId: claim.id },
      tokenId: claim.r.tokenId,
      // Never before the paid period ends, never sooner than 24h of notice.
      paymentAfterSec: Math.ceil(Math.max(claim.r.cycleExpiresAt, now + PDN_MIN_NOTICE_MS) / 1000),
    });
  } catch (e) {
    await markRenewal(d, claim.id, "error", "order_create_failed");
    return "error";
  }
  if (order.amount !== PRICE_PAISE || order.currency !== CURRENCY) {
    await markRenewal(d, claim.id, "error", "order_amount_mismatch");
    return "error";
  }
  await d.store.runTransaction(async (tx) => {
    const r = await tx.get<RenewalDoc>(C.renewals, claim.id);
    if (!r) return;
    tx.set(C.payments, order.id, {
      mode: d.mode,
      uid,
      orderId: order.id,
      kind: "autopay_renewal",
      renewalId: claim.id,
      sessionId: null,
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
    // A delivery webhook may already have moved it on; never move it back.
    tx.set(C.renewals, claim.id, {
      ...r,
      orderId: order.id,
      status: r.status === "creating" ? "notification_pending" : r.status,
      updatedAt: now,
    } satisfies RenewalDoc);
    audit(tx, d, { type: "renewal_notification_requested", uid, renewalId: claim.id, orderId: order.id });
  });
  return "notification_requested";
}

/**
 * Step 2: create the debit once the period has ended and 24h of notice have
 * passed. Skipped if the driver already renewed manually or the mandate is
 * no longer active.
 */
async function submitDebit(d: Deps, id: string): Promise<string> {
  const now = d.now();
  const claim = await d.store.runTransaction(async (tx) => {
    const r = await tx.get<RenewalDoc>(C.renewals, id);
    if (!r || r.status !== "notified" || r.earliestDebitAt === null || !r.orderId) return null;
    if (docMode(r) !== d.mode) return null; // never debit with the other mode's keys
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, r.uid), d.mode);
    const ent = sameMode(await tx.get<EntitlementDoc>(C.entitlements, r.uid), d.mode);
    if (now < r.earliestDebitAt || now < r.cycleExpiresAt) return null; // not yet
    let skip: string | null = null;
    const payerMode = await d.payerMode(r.uid);
    if (payerMode !== d.mode) {
      skip = "payer_mode_changed"; // e.g. admin demoted: never debit with the other mode
    } else if (!mandate || mandate.tokenId !== r.tokenId || mandate.status !== "active") {
      skip = `mandate_${mandate?.status ?? "missing"}`;
    } else if (ent && ent.expiresAt > r.cycleExpiresAt) {
      skip = "already_renewed"; // paid manually meanwhile: no second charge
    } else if (!mandate.email || !mandate.contact) {
      skip = "missing_customer_contact";
    }
    if (skip) {
      tx.set(C.renewals, id, { ...r, status: "skipped", failureReason: skip, updatedAt: now } satisfies RenewalDoc);
      audit(tx, d, { type: "renewal_skipped", uid: r.uid, renewalId: id, reason: skip });
      return null;
    }
    tx.set(C.renewals, id, { ...r, status: "debit_creating", updatedAt: now } satisfies RenewalDoc);
    return { r, mandate: mandate! };
  });
  if (!claim) return "not_due";

  // Live token status from Razorpay, not only the webhook-maintained copy: a
  // revoked or paused mandate whose webhook is late or lost is never debited.
  let tokenStatus: string;
  try {
    tokenStatus = await d.gateway.fetchTokenStatus(claim.r.customerId, claim.r.tokenId);
  } catch {
    await markRenewal(d, id, "error", "token_status_unavailable", "debit_creating");
    return "error";
  }
  if (tokenStatus !== "confirmed") {
    await markRenewal(d, id, "skipped", `token_${tokenStatus || "unknown"}`, "debit_creating");
    return "skipped";
  }

  try {
    const res = await d.gateway.createRecurringPayment({
      orderId: claim.r.orderId!,
      customerId: claim.r.customerId,
      tokenId: claim.r.tokenId,
      amount: PRICE_PAISE,
      currency: CURRENCY,
      email: claim.mandate.email!,
      contact: claim.mandate.contact!,
      notes: { uid: claim.r.uid, kind: "autopay_renewal", renewalId: id },
    });
    await d.store.runTransaction(async (tx) => {
      const r = await tx.get<RenewalDoc>(C.renewals, id);
      if (!r || r.status !== "debit_creating") return; // webhook got there first
      tx.set(C.renewals, id, {
        ...r,
        status: "debit_pending",
        paymentId: res.paymentId ?? r.paymentId,
        updatedAt: now,
      } satisfies RenewalDoc);
      audit(tx, d, { type: "renewal_debit_submitted", uid: r.uid, renewalId: id });
    });
    return "debit_submitted";
  } catch {
    // Unknown whether Razorpay created the debit: never retry. If it did, the
    // payment webhooks still settle it through the order.
    await markRenewal(d, id, "error", "debit_create_failed", "debit_creating");
    return "error";
  }
}

async function markRenewal(
  d: Deps,
  id: string,
  status: RenewalStatus,
  reason: string,
  onlyFrom?: RenewalStatus,
): Promise<void> {
  const now = d.now();
  await d.store.runTransaction(async (tx) => {
    const r = await tx.get<RenewalDoc>(C.renewals, id);
    if (!r || (onlyFrom && r.status !== onlyFrom)) return;
    if (r.status === "captured" || r.status === "failed") return;
    tx.set(C.renewals, id, { ...r, status, failureReason: reason, updatedAt: now } satisfies RenewalDoc);
    audit(tx, d, { type: "renewal_" + status, uid: r.uid, renewalId: id, reason });
  });
}

/** Scheduled every few minutes. Each step is idempotent and claim-based. */
export async function runAutopayRenewals(
  d: Deps,
): Promise<{ notificationsRequested: number; debitsSubmitted: number; disabled: boolean }> {
  let notificationsRequested = 0;
  let debitsSubmitted = 0;
  if (!autopayRunnable(d)) {
    // LIVE launch: no pre-debit notifications and no debits at all.
    return { notificationsRequested, debitsSubmitted, disabled: true };
  }
  for (const uid of await d.store.listIdsWhere(C.mandates, "status", "active")) {
    if ((await startRenewal(d, uid)) === "notification_requested") notificationsRequested++;
  }
  for (const id of await d.store.listIdsWhere(C.renewals, "status", "notified")) {
    if ((await submitDebit(d, id)) === "debit_submitted") debitsSubmitted++;
  }
  return { notificationsRequested, debitsSubmitted, disabled: false };
}

/** order.notification.delivered / .failed webhooks. */
export async function applyNotificationEvent(
  tx: Tx,
  d: Deps,
  orderId: string,
  delivered: boolean,
  reason: string | null,
): Promise<string | null> {
  const pay = await tx.get<PaymentDoc>(C.payments, orderId);
  if (pay && docMode(pay) !== d.mode) return "mode_mismatch";
  if (!pay || pay.kind !== "autopay_renewal" || !pay.renewalId) return null;
  const r = await tx.get<RenewalDoc>(C.renewals, pay.renewalId);
  if (!r) return null;
  if (r.status !== "creating" && r.status !== "notification_pending") {
    return "notification_already_handled";
  }
  const now = d.now();
  if (!delivered) {
    tx.set(C.renewals, pay.renewalId, {
      ...r,
      status: "notification_failed",
      failureReason: reason ?? "notification_failed",
      updatedAt: now,
    } satisfies RenewalDoc);
    return "notification_failed";
  }
  // Counted from when we learned of delivery (never earlier than delivery).
  tx.set(C.renewals, pay.renewalId, {
    ...r,
    status: "notified",
    notifiedAt: now,
    earliestDebitAt: Math.max(r.cycleExpiresAt, now + PDN_MIN_NOTICE_MS),
    updatedAt: now,
  } satisfies RenewalDoc);
  return "notified";
}

/* ------------------------------------------------------------------ */
/* Cancellation.                                                       */
/* ------------------------------------------------------------------ */

export async function cancelMandate(
  d: Deps,
  uid: string,
  sessionId: unknown,
): Promise<{ status: MandateStatus; debitInProgress: boolean }> {
  const m = await d.store.runTransaction(async (tx) => {
    await requireActiveSession(tx, uid, sessionId);
    // A mandate of the other mode is never sent to this mode's API.
    return sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.mode);
  });
  if (!m || m.status === "cancelled" || m.status === "rejected") {
    throw new ServiceError("failed-precondition", "no_active_mandate");
  }
  if (!m.tokenId) {
    // Razorpay has not reported the mandate yet; nothing to cancel there.
    throw new ServiceError("failed-precondition", "mandate_not_ready");
  }
  if (m.status !== "cancel_requested") {
    try {
      await d.gateway.cancelToken(m.customerId, m.tokenId);
    } catch {
      throw new ServiceError("unavailable", "cancel_failed");
    }
  }
  const now = d.now();
  return d.store.runTransaction(async (tx) => {
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.mode);
    const r = mandate?.lastRenewalId
      ? await tx.get<RenewalDoc>(C.renewals, mandate.lastRenewalId)
      : null;
    if (!mandate) throw new ServiceError("failed-precondition", "no_active_mandate");
    const status: MandateStatus =
      mandate.status === "cancelled" ? "cancelled" : "cancel_requested";
    tx.set(C.mandates, uid, {
      ...mandate,
      status,
      statusReason: "cancelled_by_user",
      updatedAt: now,
    } satisfies MandateDoc);
    // Stop any renewal that has not been submitted as a debit yet.
    if (r && RENEWAL_OPEN.has(r.status) && mandate.lastRenewalId) {
      tx.set(C.renewals, mandate.lastRenewalId, {
        ...r,
        status: "skipped",
        failureReason: "mandate_cancelled",
        updatedAt: now,
      } satisfies RenewalDoc);
    }
    audit(tx, d, { type: "mandate_cancel_requested", uid, tokenId: mandate.tokenId });
    return { status, debitInProgress: r !== null && DEBIT_IN_FLIGHT.has(r.status) };
  });
}

/* ------------------------------------------------------------------ */
/* Status for the subscription screen.                                 */
/* ------------------------------------------------------------------ */

export interface SubscriptionStatus {
  entitled: boolean;
  reason: DenyReason | null;
  serverNow: number;
  subscription: {
    status: EntitlementDoc["status"] | "none";
    activatedAt: number | null;
    expiresAt: number | null;
  };
  lastPayment: UserDoc["lastPayment"];
  mandate: {
    status: MandateStatus;
    frequency: string;
    maxAmount: number;
    createdAt: number;
    statusReason: string | null;
  } | null;
  renewal: {
    status: RenewalStatus;
    cycleExpiresAt: number;
    earliestDebitAt: number | null;
    failureReason: string | null;
    updatedAt: number;
  } | null;
  manualPayment: { allowed: boolean; blockedReason: string | null; autopayDebitPending: boolean };
  priceInr: number;
  /** True while the backend uses Razorpay test keys (no real money). */
  testMode: boolean;
  /** UPI AutoPay can be set up (false in LIVE at launch). */
  autopayAvailable: boolean;
  /** One-time Implementation charges, separate from the daily pass. */
  implementation: { paid: boolean; paidAt: number | null; priceInr: number };
  /** Most recent payment attempts, newest first (no ids or payment details). */
  history: PaymentHistoryItem[];
}

export interface PaymentHistoryItem {
  kind: PaymentKind;
  amountInr: number;
  status: PaymentDoc["status"];
  /** True only when the backend verified the payment and granted a period. */
  verified: boolean;
  periodEnd: number | null;
  updatedAt: number;
}

export const HISTORY_LIMIT = 10;

async function paymentHistory(
  d: Deps,
  uid: string,
  mode: PaymentMode,
): Promise<PaymentHistoryItem[]> {
  const ids = await d.store.listIdsWhere(C.payments, "uid", uid);
  const docs = await d.store.runTransaction(async (tx) => {
    const out: PaymentDoc[] = [];
    for (const id of ids) {
      const doc = await tx.get<PaymentDoc>(C.payments, id);
      // TEST records stay in Firestore but are not shown as LIVE payments.
      if (doc && doc.uid === uid && docMode(doc) === mode) out.push(doc);
    }
    return out;
  });
  return docs
    // Orders whose checkout never started are not shown as payments.
    .filter((p) => p.status !== "created")
    .sort((a, b) => b.updatedAt - a.updatedAt)
    .slice(0, HISTORY_LIMIT)
    .map((p) => ({
      kind: p.kind ?? "one_time",
      amountInr: p.amount / 100,
      status: p.status,
      // Captured and granted by the backend (checkout signature + Razorpay
      // fetch, or a signature-verified webhook). Client callbacks never count.
      verified: p.status === "captured" && (p.entitlementGranted || p.implementationGranted === true),
      periodEnd: p.periodEnd,
      updatedAt: p.updatedAt,
    }));
}

export async function getSubscriptionStatus(
  d: Deps,
  uid: string,
  sessionId: unknown,
): Promise<SubscriptionStatus> {
  const now = d.now();
  const sid = typeof sessionId === "string" && sessionId ? sessionId : null;
  const { user, session, ent, mandate, renewal } = await d.store.runTransaction(async (tx) => {
    const user = await tx.get<UserDoc>(C.users, uid);
    const session = sid ? await tx.get<SessionDoc>(C.sessions, sid) : null;
    // Only records of the active mode are shown or counted.
    const ent = effectiveEntitlement(await tx.get<EntitlementDoc>(C.entitlements, uid), d.activeMode, now);
    const mandate = sameMode(await tx.get<MandateDoc>(C.mandates, uid), d.activeMode);
    const renewal = mandate?.lastRenewalId
      ? sameMode(await tx.get<RenewalDoc>(C.renewals, mandate.lastRenewalId), d.activeMode)
      : null;
    return { user, session, ent, mandate, renewal };
  });
  const decision = evaluateEntitlement(uid, sid, user, session, ent, now);
  const sessionOk = decision.entitled ||
    (decision.reason !== "no_session" && decision.reason !== "session_revoked");
  const base: SubscriptionStatus = {
    entitled: decision.entitled,
    reason: decision.entitled ? null : decision.reason,
    serverNow: now,
    subscription: { status: "none", activatedAt: null, expiresAt: null },
    lastPayment: null,
    mandate: null,
    renewal: null,
    manualPayment: { allowed: false, blockedReason: "session", autopayDebitPending: false },
    priceInr: PRICE_PAISE / 100,
    testMode: d.activeMode === "test",
    autopayAvailable: autopayRunnable(d),
    implementation: { paid: false, paidAt: null, priceInr: IMPLEMENTATION_PRICE_PAISE / 100 },
    history: [],
  };
  // A revoked or foreign session sees nothing about the account.
  if (!sessionOk) return base;

  const active = isActive(ent, now);
  const debitPending = renewal !== null && DEBIT_IN_FLIGHT.has(renewal.status);
  const impl = implementationPaid(user, d.activeMode);
  return {
    ...base,
    subscription: {
      status: ent ? (ent.status === "active" && !active ? "expired" : ent.status) : "none",
      activatedAt: ent?.activatedAt ?? null,
      expiresAt: ent?.expiresAt ?? null,
    },
    lastPayment: user?.lastPayment ?? null,
    mandate: mandate
      ? {
          status: mandate.status,
          frequency: mandate.frequency,
          maxAmount: mandate.maxAmount,
          createdAt: mandate.createdAt,
          statusReason: mandate.statusReason,
        }
      : null,
    renewal: renewal
      ? {
          status: renewal.status,
          cycleExpiresAt: renewal.cycleExpiresAt,
          earliestDebitAt: renewal.earliestDebitAt,
          failureReason: renewal.failureReason,
          updatedAt: renewal.updatedAt,
        }
      : null,
    manualPayment: {
      allowed: !active,
      blockedReason: active ? "already_active" : null,
      autopayDebitPending: debitPending,
    },
    implementation: { ...base.implementation, paid: impl !== null, paidAt: impl?.paidAt ?? null },
    history: await paymentHistory(d, uid, d.activeMode),
  };
}
