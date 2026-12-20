/**
 * Server-side roles and per-user Razorpay mode (owner request 2026-12-18).
 *
 * - Owner rule 2026-12-20: the Firestore field `users/{uid}.role` alone decides.
 *   "admin_user" (or "admin", any case) = admin; anything else, including no
 *   role, "user" or "normal_user", = normal user. Clients cannot write user
 *   docs (firestore.rules), so only the owner (console) or an admin callable
 *   sets it. The custom claim `{ admin: true }` is still kept in step by
 *   setRole but is no longer required, and a stale claim grants nothing.
 * - The Razorpay mode is derived from the verified role, never from the client:
 *   admin_user -> TEST, normal_user -> the deployment's normal mode
 *   (PAYMENT_MODE, "live" in production).
 * - `paymentMode` stored on the user doc is display only (derived, rewritten
 *   with every role change); it is never read to route a payment.
 * - Only admins change roles, with a recent sign-in, never removing the last
 *   admin, and every change is recorded in the immutable `roleAudit` log.
 */
import { C } from "./config";
import { ServiceError, type Deps } from "./common";
import type { PaymentMode } from "./mode";
import type { UserDoc } from "./model";
import type { Tx } from "./store";

export type Role = "normal_user" | "admin_user";
export type UserStatus = "active" | "disabled";
export const ROLES: readonly Role[] = ["normal_user", "admin_user"];

/** A role change needs a sign-in no older than this. */
export const FRESH_AUTH_MS = 5 * 60_000;

export const ADMIN_INDEX_ID = "admins";

export interface AdminIndexDoc {
  uids: string[];
  updatedAt: number;
}

export interface RoleAuditDoc {
  at: number;
  by: string;
  target: string;
  from: Role;
  to: Role;
  reason: string;
}

/** The stored role value, read leniently: only an explicit admin value is admin. */
export function normalizeRole(docRole: unknown): Role {
  const v = typeof docRole === "string" ? docRole.trim().toLowerCase() : "";
  return v === "admin_user" || v === "admin" ? "admin_user" : "normal_user";
}

/**
 * The trusted role: the Firestore role alone (owner rule 2026-12-20). The
 * claim is ignored. Never "conflict" any more; the type is kept for callers.
 */
export function resolveRole(docRole: unknown, _adminClaim?: unknown): Role | "conflict" {
  return normalizeRole(docRole);
}

export function modeForRole(role: Role, normalMode: PaymentMode): PaymentMode {
  return role === "admin_user" ? "test" : normalMode;
}

export interface Caller {
  uid: string;
  role: Role;
  mode: PaymentMode;
}

/**
 * The trusted payment identity of a signed-in user. Throws (fail closed) on a
 * role/claim conflict or a disabled account.
 */
export function resolveCaller(
  uid: string,
  user: UserDoc | null,
  adminClaim: unknown,
  normalMode: PaymentMode,
): Caller {
  if (user?.status === "disabled") {
    throw new ServiceError("permission-denied", "account_disabled");
  }
  const role = resolveRole(user?.role, adminClaim);
  if (role === "conflict") {
    throw new ServiceError("permission-denied", "role_conflict");
  }
  return { uid, role, mode: modeForRole(role, normalMode) };
}

/** Payment mode of a payer for webhook grants; null = no grant (fail closed). */
export function payerModeOf(
  user: UserDoc | null,
  adminClaim: unknown,
  normalMode: PaymentMode,
): PaymentMode | null {
  try {
    return resolveCaller("", user, adminClaim, normalMode).mode;
  } catch {
    return null;
  }
}

/**
 * Defaults for a user document that has no role yet (new registration, or an
 * existing user from before roles existed). Never promotes: a missing role is
 * always normal_user, and an existing role is left exactly as it is.
 */
export function withRoleDefaults(user: UserDoc, normalMode: PaymentMode, now: number): UserDoc {
  const role = user.role ?? "normal_user";
  return {
    ...user,
    role,
    // Display only; derived from the stored role (claims are checked per call).
    paymentMode: normalizeRole(role) === "admin_user" ? "test" : normalMode,
    status: user.status ?? "active",
    createdAt: user.createdAt ?? now,
    updatedAt: now,
  };
}

/** Directory operations backed by Firebase Auth (injected; faked in tests). */
export interface AdminDirectory {
  setAdminClaim(uid: string, admin: boolean): Promise<void>;
  revokeTokens(uid: string): Promise<void>;
}

/**
 * Changes `target`'s role. The caller must already be a verified admin
 * (resolveCaller) with a sign-in at `authTimeSec` (ID token `auth_time`).
 *
 * Order: the Firestore role is written first, then the claim. Between the two
 * the user is in conflict, so it has neither admin rights nor payment access
 * (fail closed). A failed claim update leaves that conflict and is reported.
 */
export async function setRole(
  d: Deps,
  dir: AdminDirectory,
  caller: Caller,
  authTimeSec: unknown,
  targetUid: unknown,
  newRole: unknown,
  normalMode: PaymentMode,
): Promise<{ uid: string; role: Role; changed: boolean }> {
  if (caller.role !== "admin_user") throw new ServiceError("permission-denied", "admin_required");
  const now = d.now();
  if (typeof authTimeSec !== "number" || now - authTimeSec * 1000 > FRESH_AUTH_MS) {
    throw new ServiceError("permission-denied", "recent_sign_in_required");
  }
  if (typeof targetUid !== "string" || !/^[A-Za-z0-9]{1,128}$/.test(targetUid)) {
    throw new ServiceError("invalid-argument", "bad_uid");
  }
  if (newRole !== "normal_user" && newRole !== "admin_user") {
    throw new ServiceError("invalid-argument", "bad_role");
  }
  const to: Role = newRole;
  const result = await d.store.runTransaction(async (tx: Tx) => {
    const user = await tx.get<UserDoc>(C.users, targetUid);
    const index = await tx.get<AdminIndexDoc>(C.meta, ADMIN_INDEX_ID);
    if (!user) throw new ServiceError("not-found", "user_not_found");
    const from: Role = normalizeRole(user.role);
    if (!index) throw new ServiceError("failed-precondition", "admin_index_missing");
    const admins = new Set(index.uids);
    if (to === "admin_user") {
      admins.add(targetUid);
    } else {
      admins.delete(targetUid);
      if (admins.size === 0) throw new ServiceError("failed-precondition", "last_admin");
    }
    if (from === to) {
      // Same role: repair only (index and, below, the claim), no audit entry.
      tx.set(C.meta, ADMIN_INDEX_ID, { uids: [...admins].sort(), updatedAt: now } satisfies AdminIndexDoc);
      return { changed: false };
    }
    tx.set(C.users, targetUid, {
      ...user,
      role: to,
      paymentMode: modeForRole(to, normalMode),
      roleUpdatedAt: now,
      roleUpdatedBy: caller.uid,
      updatedAt: now,
    } satisfies UserDoc);
    tx.set(C.meta, ADMIN_INDEX_ID, { uids: [...admins].sort(), updatedAt: now } satisfies AdminIndexDoc);
    tx.set(C.roleAudit, d.newId(), {
      at: now, by: caller.uid, target: targetUid, from, to, reason: "admin_console",
    } satisfies RoleAuditDoc);
    return { changed: true };
  });
  // Always (re)sync the claim with the stored role: this also repairs a
  // role/claim conflict.
  await dir.setAdminClaim(targetUid, to === "admin_user");
  // A demoted admin's existing ID tokens still carry the claim: revoke them
  // (and the conflict check refuses them meanwhile).
  if (result.changed && to === "normal_user") await dir.revokeTokens(targetUid);
  return { uid: targetUid, role: to, changed: result.changed };
}

/** Role-change history (newest first) for the admin screen. */
export async function roleHistory(d: Deps, caller: Caller, targetUid: unknown): Promise<RoleAuditDoc[]> {
  if (caller.role !== "admin_user") throw new ServiceError("permission-denied", "admin_required");
  const ids = typeof targetUid === "string" && targetUid
    ? await d.store.listIdsWhere(C.roleAudit, "target", targetUid)
    : [
      ...(await d.store.listIdsWhere(C.roleAudit, "reason", "admin_console")),
      ...(await d.store.listIdsWhere(C.roleAudit, "reason", "owner_bootstrap")),
    ];
  const docs = await d.store.runTransaction(async (tx) => {
    const out: RoleAuditDoc[] = [];
    for (const id of ids.slice(0, 200)) {
      const doc = await tx.get<RoleAuditDoc>(C.roleAudit, id);
      if (doc) out.push(doc);
    }
    return out;
  });
  return docs.sort((a, b) => b.at - a.at);
}
