/** Commercial terms. Changing these is a product decision, not a refactor. */
export const PRICE_PAISE = 6900; // ₹69.00
export const CURRENCY = "INR";

/**
 * Implementation charges (owner request 2026-12-24): paid once per account
 * for set-up and guidance. Separate from the daily pass: it never grants,
 * extends or removes access time.
 */
export const IMPLEMENTATION_PRICE_PAISE = 10000; // ₹100.00

/** One purchase unlocks exactly 24 hours, measured on server time. */
export const PERIOD_MS = 24 * 60 * 60 * 1000;

/**
 * Lifetime of a signed entitlement token. The phone re-checks the token
 * before every acceptance tap, so this bounds how long a revoked, expired or
 * logged-out session can keep acting while offline (owner choice: 1 minute).
 */
export const TOKEN_TTL_MS = 60 * 1000;

/**
 * UPI AutoPay (Razorpay Recurring Payments, decoupled flow). Each debit needs
 * a pre-debit notification at least 24 hours earlier (NPCI rule enforced by
 * Razorpay), so a debit is created only when BOTH the paid period has ended
 * and 24 hours have passed since the notification was delivered.
 */
export const MANDATE_FREQUENCY = "daily";
export const MANDATE_MAX_AMOUNT_PAISE = PRICE_PAISE; // never above the price
export const MANDATE_VALIDITY_MS = 365 * 24 * 60 * 60 * 1000;
export const PDN_MIN_NOTICE_MS = 24 * 60 * 60 * 1000;

/**
 * Whether UPI AutoPay may be set up and renewals run, per Razorpay mode.
 * LIVE stays off at launch (owner decision D3, 2026-12-18) until Razorpay
 * confirms live UPI AutoPay eligibility for a daily ₹69 mandate and the
 * end-to-end tests pass. Turning it on is a code change, reviewed and tested.
 */
export const AUTOPAY_ENABLED: Readonly<Record<"test" | "live", boolean>> = {
  test: true,
  live: false,
};

/** Firestore collection names. */
export const C = {
  users: "users",
  sessions: "sessions",
  entitlements: "entitlements",
  payments: "payments",
  webhookEvents: "webhookEvents",
  audit: "auditLog",
  mandates: "mandates", // keyed by uid
  mandateTokens: "mandateTokens", // tokenId -> uid (server only)
  tokenEvents: "tokenEvents", // token status seen before the token was linked
  renewals: "renewals", // `${uid}_${cycleExpiresAt}`
  meta: "meta", // meta/admins: admin uid index (last-admin protection)
  roleAudit: "roleAudit", // immutable role-change log
} as const;
