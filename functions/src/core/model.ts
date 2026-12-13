/** Firestore document shapes. All times are server ms since epoch. */

export interface UserDoc {
  activeSessionId: string | null;
  sessionStartedAt: number | null;
  lastPayment: { orderId: string; status: PaymentStatus; updatedAt: number } | null;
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

export interface PaymentDoc {
  uid: string;
  orderId: string;
  sessionId: string;
  amount: number;
  currency: string;
  status: PaymentStatus;
  paymentId: string | null;
  signatureVerified: boolean;
  entitlementGranted: boolean;
  /** The 24-hour period this payment bought (set when granted). */
  periodStart: number | null;
  periodEnd: number | null;
  createdAt: number;
  updatedAt: number;
  note: string | null;
}

export type EntitlementStatus = "active" | "expired" | "revoked";

export interface EntitlementDoc {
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
