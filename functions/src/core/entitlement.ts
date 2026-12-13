import { PERIOD_MS } from "./config";
import type {
  DenyReason,
  EntitlementDoc,
  SessionDoc,
  UserDoc,
} from "./model";

export type EntitlementDecision =
  | { entitled: true }
  | { entitled: false; reason: DenyReason };

/**
 * The single authoritative server-side decision. Every input is read from
 * Firestore inside the same request; nothing from the client is trusted
 * except the Firebase-verified uid and the session id being checked.
 */
export function evaluateEntitlement(
  uid: string,
  sessionId: string | undefined | null,
  user: UserDoc | null,
  session: SessionDoc | null,
  ent: EntitlementDoc | null,
  nowMs: number,
): EntitlementDecision {
  if (!sessionId || !session || session.uid !== uid) {
    return { entitled: false, reason: "no_session" };
  }
  if (session.revokedAt !== null || user?.activeSessionId !== sessionId) {
    return { entitled: false, reason: "session_revoked" };
  }
  if (!ent) return { entitled: false, reason: "no_subscription" };
  if (ent.status === "revoked") return { entitled: false, reason: "revoked" };
  // Checked on every request, so an expired subscription is rejected even if
  // the scheduled cleanup has not marked it yet. Exactly-at-expiry is denied.
  if (ent.status !== "active" || nowMs >= ent.expiresAt) {
    return { entitled: false, reason: "expired" };
  }
  return { entitled: true };
}

/**
 * Each verified payment buys exactly 24 hours. Renewing while still active
 * queues the new period after the current expiry, so no paid time is lost
 * and a period is never granted twice.
 */
export function nextPeriod(
  current: EntitlementDoc | null,
  nowMs: number,
): { start: number; end: number; continuing: boolean } {
  const continuing =
    current !== null && current.status === "active" && current.expiresAt > nowMs;
  const start = continuing ? current.expiresAt : nowMs;
  return { start, end: start + PERIOD_MS, continuing };
}
