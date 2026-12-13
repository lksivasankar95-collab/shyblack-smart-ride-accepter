/** Commercial terms. Changing these is a product decision, not a refactor. */
export const PRICE_PAISE = 6900; // ₹69.00
export const CURRENCY = "INR";

/** One purchase unlocks exactly 24 hours, measured on server time. */
export const PERIOD_MS = 24 * 60 * 60 * 1000;

/**
 * Lifetime of a signed entitlement token. The phone re-checks the token
 * before every acceptance tap, so this bounds how long a revoked, expired or
 * logged-out session can keep acting while offline (owner choice: 1 minute).
 */
export const TOKEN_TTL_MS = 60 * 1000;

/** Firestore collection names. */
export const C = {
  users: "users",
  sessions: "sessions",
  entitlements: "entitlements",
  payments: "payments",
  webhookEvents: "webhookEvents",
  audit: "auditLog",
} as const;
