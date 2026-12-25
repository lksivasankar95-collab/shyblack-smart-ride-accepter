/**
 * Firestore document shapes. All times are server ms since epoch.
 *
 * `mode`: the Razorpay mode the record belongs to. Written on every new
 * payment, entitlement, mandate and renewal; absent on records written before
 * 2026-12-18, which are all TEST (see mode.ts).
 */
import type { PaymentMode } from "./mode";

export interface UserDoc {
  activeSessionId: string | null;
  /** Legacy TEST-mode Razorpay customer (before per-mode ids existed). */
  razorpayCustomerId?: string | null;
  /** Razorpay customer per mode (needed for UPI AutoPay mandates). */
  razorpayCustomerIds?: Partial<Record<PaymentMode, string>>;
  sessionStartedAt: number | null;
  lastPayment: { orderId: string; status: PaymentStatus; updatedAt: number } | null;
  // Roles (2026-12-18). Written only by Cloud Functions; see core/roles.ts.
  email?: string | null;
  /** Owner may type it in the console; read via roles.normalizeRole. */
  role?: "normal_user" | "admin_user" | string;
  /** Display only, derived from role; never used to route a payment. */
  paymentMode?: PaymentMode;
  status?: "active" | "disabled";
  createdAt?: number;
  updatedAt?: number;
  roleUpdatedAt?: number;
  roleUpdatedBy?: string;
  /** Implementation charges paid, per Razorpay mode (admin: test). */
  implementation?: Partial<Record<PaymentMode, ImplementationPaid>>;
}

export interface ImplementationPaid {
  orderId: string;
  paymentId: string;
  paidAt: number;
}

export interface SessionDoc {
  uid: string;
  createdAt: number;
  revokedAt: number | null;
  revokedReason: "replaced_by_new_device" | "logout" | null;
}

export type PaymentStatus =
  | "created" // order created, checkout not completed
  | "pending" // authorized but not captured: never unlocks
  | "captured" // verified with Razorpay: unlocks 24h
  | "failed"
  | "rejected" // amount/currency/order mismatch or duplicate payment
  | "refunded"
  | "disputed";

/** Absent on documents written before AutoPay existed: means one_time. */
export type PaymentKind = "one_time" | "mandate_auth" | "autopay_renewal" | "implementation";

export interface PaymentDoc {
  mode?: PaymentMode;
  uid: string;
  orderId: string;
  kind?: PaymentKind;
  /** The renewal this order belongs to (autopay_renewal only). */
  renewalId?: string | null;
  /** Session that started the purchase; null for server-initiated AutoPay. */
  sessionId: string | null;
  amount: number;
  currency: string;
  status: PaymentStatus;
  paymentId: string | null;
  signatureVerified: boolean;
  entitlementGranted: boolean;
  /** implementation only: this payment settled the one-time charge. */
  implementationGranted?: boolean;
  /** The 24-hour period this payment bought (set when granted). */
  periodStart: number | null;
  periodEnd: number | null;
  createdAt: number;
  /** Set when Razorpay reports refund.failed; access is not restored automatically. */
  refundFailedAt?: number;
  updatedAt: number;
  note: string | null;
}

export type EntitlementStatus = "active" | "expired" | "revoked";

export interface EntitlementDoc {
  mode?: PaymentMode;
  uid: string;
  status: EntitlementStatus;
  activatedAt: number;
  expiresAt: number;
  lastOrderId: string;
  lastPaymentId: string;
  revokedReason: string | null;
  updatedAt: number;
}

export type DenyReason =
  | "no_session"
  | "session_revoked"
  | "no_subscription"
  | "expired"
  | "revoked";

/* ---------------------------- UPI AutoPay ---------------------------- */

export type MandateStatus =
  | "authorizing" // ₹69 authorization order created, checkout not finished
  | "active" // token confirmed by the bank
  | "paused" // paused by the customer in their UPI app
  | "rejected" // registration failed
  | "cancel_requested" // cancel sent to Razorpay, awaiting token.cancelled
  | "cancelled";

export interface MandateDoc {
  mode?: PaymentMode;
  uid: string;
  customerId: string;
  authOrderId: string;
  tokenId: string | null;
  status: MandateStatus;
  frequency: string;
  maxAmount: number;
  /** Mandate end (ms). */
  expireAt: number;
  /** From the authorization payment; required by Razorpay for each debit. */
  email: string | null;
  contact: string | null;
  statusReason: string | null;
  lastRenewalId: string | null;
  createdAt: number;
  updatedAt: number;
}

export type RenewalStatus =
  | "creating" // claimed; creating the order + pre-debit notification
  | "notification_pending" // waiting for Razorpay to deliver the notification
  | "notified" // delivered; debit allowed at earliestDebitAt
  | "debit_creating"
  | "debit_pending" // debit submitted; waiting for captured/failed
  | "captured"
  | "failed"
  | "notification_failed"
  | "error" // ambiguous API failure: never retried automatically
  | "skipped"; // already renewed manually, or mandate no longer active

export interface RenewalDoc {
  mode?: PaymentMode;
  uid: string;
  customerId: string;
  tokenId: string;
  /** Expiry of the period this renewal continues (also part of the id). */
  cycleExpiresAt: number;
  orderId: string | null;
  status: RenewalStatus;
  notifiedAt: number | null;
  earliestDebitAt: number | null;
  paymentId: string | null;
  failureReason: string | null;
  createdAt: number;
  updatedAt: number;
}
