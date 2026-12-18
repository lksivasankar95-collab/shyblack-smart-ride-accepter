/**
 * Razorpay TEST / LIVE isolation.
 *
 * Razorpay keeps test and live data apart ("Transactions and entities created
 * in the test mode do not appear in the live mode"), but webhook payloads
 * carry no mode field and both modes share this Firebase project. So every
 * record this backend writes is tagged with the mode it belongs to, and a
 * record is only ever acted on with credentials of that same mode.
 *
 * Records written before this tag existed have no `mode`. Until 2026-12-18
 * the backend refused every key that did not start with `rzp_test_`
 * (`requireTestKey`), so an untagged record is always TEST.
 */
export type PaymentMode = "test" | "live";

export const PAYMENT_MODES: readonly PaymentMode[] = ["test", "live"];

export function parsePaymentMode(value: unknown): PaymentMode | null {
  return value === "test" || value === "live" ? value : null;
}

export function otherMode(mode: PaymentMode): PaymentMode {
  return mode === "test" ? "live" : "test";
}

/** The mode a stored record belongs to; untagged (legacy) records are TEST. */
export function docMode(doc: { mode?: unknown } | null | undefined): PaymentMode {
  return doc?.mode === "live" ? "live" : "test";
}

/** `doc` when it belongs to `mode`, otherwise null (treated as absent). */
export function sameMode<T extends { mode?: unknown }>(
  doc: T | null | undefined,
  mode: PaymentMode,
): T | null {
  return doc && docMode(doc) === mode ? doc : null;
}

/**
 * The entitlement that counts for a caller in `mode`. Same-mode only, with
 * one exception (owner decision 2026-12-18): an admin (TEST mode) keeps an
 * already-paid, still-active LIVE pass until it expires. A TEST entitlement
 * never counts for a LIVE (normal) user.
 */
export function effectiveEntitlement<
  T extends { mode?: unknown; status: string; expiresAt: number },
>(doc: T | null | undefined, mode: PaymentMode, now: number): T | null {
  const same = sameMode(doc, mode);
  if (same) return same;
  if (mode === "test" && doc && docMode(doc) === "live" && doc.status === "active" && now < doc.expiresAt) {
    return doc;
  }
  return null;
}

export interface ModeCredentials {
  keyId: string;
  keySecret: string;
  webhookSecret: string;
}

export type ModeConfigCheck =
  | "ok"
  | "key_id_missing"
  | "key_id_wrong_mode"
  | "key_secret_missing"
  | "webhook_secret_missing"
  | "webhook_secret_equals_key_secret"
  | "shares_secret_with_other_mode";

const KEY_ID_PATTERN = /^rzp_(test|live)_[A-Za-z0-9]+$/;

/**
 * Refuses credentials that do not belong to `mode`: a TEST key id in LIVE
 * mode (or the reverse), missing secrets, the API key secret reused as the
 * webhook secret, or any secret shared with the other mode (which would let
 * one mode's signatures verify in the other). Returns a label only, never
 * secret data.
 */
export function checkModeCredentials(
  mode: PaymentMode,
  creds: ModeCredentials,
  other: ModeCredentials | null,
): ModeConfigCheck {
  const keyId = creds.keyId.trim();
  if (!keyId) return "key_id_missing";
  const m = KEY_ID_PATTERN.exec(keyId);
  if (!m || m[1] !== mode) return "key_id_wrong_mode";
  if (!creds.keySecret) return "key_secret_missing";
  if (!creds.webhookSecret) return "webhook_secret_missing";
  if (creds.webhookSecret === creds.keySecret) return "webhook_secret_equals_key_secret";
  if (other) {
    const mine = [creds.keySecret, creds.webhookSecret];
    const theirs = [other.keySecret, other.webhookSecret].filter((s) => s.length > 0);
    if (mine.some((s) => theirs.includes(s))) return "shares_secret_with_other_mode";
  }
  return "ok";
}

export class ModeConfigError extends Error {
  constructor(readonly mode: PaymentMode, readonly check: ModeConfigCheck) {
    super(`payment_config_refused:${mode}:${check}`);
  }
}
