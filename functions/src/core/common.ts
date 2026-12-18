import { C } from "./config";
import type { PaymentMode } from "./mode";
import type { SessionDoc, UserDoc } from "./model";
import type { Store, Tx } from "./store";

/** A payment as fetched from Razorpay or carried in a webhook payload. */
export interface GatewayPayment {
  id: string;
  order_id: string | null;
  amount: number;
  currency: string;
  status: string;
  /** UPI AutoPay: set on the authorization payment and on debits. */
  token_id?: string | null;
  customer_id?: string | null;
  email?: string | null;
  contact?: string | null;
  error_description?: string | null;
}

/** The subset of the Razorpay API the backend uses (one mode's keys). */
export interface PaymentGateway {
  /** One-time order, auto-captured. */
  createOrder(input: {
    amount: number;
    currency: string;
    receipt: string;
    notes: Record<string, string>;
  }): Promise<{ id: string; amount: number; currency: string }>;
  fetchPayment(paymentId: string): Promise<GatewayPayment>;
  /** Returns the existing customer when one with the same details exists. */
  createCustomer(input: { name: string; email: string | null }): Promise<{ id: string }>;
  /** UPI AutoPay authorization order (method upi + token object). */
  createMandateOrder(input: {
    amount: number;
    currency: string;
    receipt: string;
    notes: Record<string, string>;
    customerId: string;
    maxAmount: number;
    expireAtSec: number;
    frequency: string;
  }): Promise<{ id: string; amount: number; currency: string }>;
  /**
   * Decoupled flow step 1: order carrying a `notification` object, which
   * makes Razorpay send the pre-debit notification for `tokenId`.
   */
  createNotifiedOrder(input: {
    amount: number;
    currency: string;
    receipt: string;
    notes: Record<string, string>;
    tokenId: string;
    paymentAfterSec: number;
  }): Promise<{ id: string; amount: number; currency: string }>;
  /** Decoupled flow step 2: POST /payments/create/recurring. */
  createRecurringPayment(input: {
    orderId: string;
    customerId: string;
    tokenId: string;
    amount: number;
    currency: string;
    email: string;
    contact: string;
    notes: Record<string, string>;
  }): Promise<{ paymentId: string | null }>;
  /** PUT /customers/:id/tokens/:token/cancel. */
  cancelToken(customerId: string, tokenId: string): Promise<{ status: string }>;
}

export interface Deps {
  store: Store;
  /** Razorpay API bound to the credentials of `mode`. */
  gateway: PaymentGateway;
  /**
   * The Razorpay mode of these credentials: of the webhook endpoint that was
   * called, or the active mode for callables and schedulers.
   */
  mode: PaymentMode;
  /** The deployment's active mode (PAYMENT_MODE). Only it grants access. */
  activeMode: PaymentMode;
  /** UPI AutoPay set-up and renewals allowed (AUTOPAY_ENABLED[mode]). */
  autopayEnabled: boolean;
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

export function audit(tx: Tx, d: Deps, entry: Record<string, unknown>): void {
  tx.set(C.audit, d.newId(), { ...entry, at: d.now() });
}

export function emptyUser(): UserDoc {
  return { activeSessionId: null, sessionStartedAt: null, lastPayment: null };
}

/** Throws unless `sessionId` is the caller's current, unrevoked session. */
export async function requireActiveSession(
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
