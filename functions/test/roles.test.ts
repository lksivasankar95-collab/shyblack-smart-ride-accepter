/**
 * UNIT tests: server-side roles, custom-claim sync and per-user Razorpay mode
 * (2026-12-18). Razorpay is a fake gateway per mode; no real credentials.
 * payerMode here uses the same code as production (roles.payerModeOf over the
 * Firestore user doc + the custom claim).
 */
import { createHmac, generateKeyPairSync } from "node:crypto";
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import * as autopay from "../src/core/autopay";
import { C, PERIOD_MS, PRICE_PAISE } from "../src/core/config";
import type { EntitlementDoc, PaymentDoc, UserDoc } from "../src/core/model";
import type { PaymentMode } from "../src/core/mode";
import * as roles from "../src/core/roles";
import * as svc from "../src/core/service";
import { MemoryStore } from "../src/core/store";

const SECRETS: Record<PaymentMode, { key: string; webhook: string }> = {
  test: { key: "test_key_secret", webhook: "test_webhook_secret" },
  live: { key: "live_key_secret", webhook: "live_webhook_secret" },
};
const { privateKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
const PRIV = privateKey.export({ type: "pkcs8", format: "pem" }).toString();

type Pay = { id: string; order_id: string | null; amount: number; currency: string; status: string };

let store: MemoryStore;
let clock: number;
let ids: number;
let orderSeq: number;
let payments: Map<string, Pay>;
let claims: Map<string, Record<string, unknown>>;
let gatewayCalls: Record<PaymentMode, number>;
let claimFails: boolean;
let revoked: string[];
let lookupFails: boolean;

const ADMIN = "adminUid1";
const ADMIN2 = "adminUid2";
const NORMAL = "normalUid1";

function deps(mode: PaymentMode): svc.Deps {
  return {
    store,
    gateway: {
      createOrder: async (i) => {
        gatewayCalls[mode]++;
        return { id: `order_${mode}_${++orderSeq}`, amount: i.amount, currency: i.currency };
      },
      fetchPayment: async (id) => {
        const p = payments.get(id);
        if (!p) throw new Error("not found");
        return p;
      },
      createCustomer: async () => ({ id: `cust_${mode}` }),
      createMandateOrder: async (i) => ({ id: `order_${mode}_${++orderSeq}`, amount: i.amount, currency: i.currency }),
      createNotifiedOrder: async (i) => ({ id: `order_${mode}_${++orderSeq}`, amount: i.amount, currency: i.currency }),
      createRecurringPayment: async () => { throw new Error("unused"); },
      fetchTokenStatus: async () => "confirmed",
      cancelToken: async () => ({ status: "cancellation_initiated" }),
    },
    mode,
    activeMode: mode,
    normalMode: "live",
    payerMode: async (uid) => {
      if (lookupFails) throw new svc.ServiceError("unavailable", "role_lookup_failed");
      const user = (store.data.get(C.users)?.get(uid) ?? null) as UserDoc | null;
      return roles.payerModeOf(user, claims.get(uid)?.admin, "live");
    },
    autopayEnabled: mode === "test",
    keyId: `rzp_${mode}_key`,
    keySecret: SECRETS[mode].key,
    webhookSecret: SECRETS[mode].webhook,
    signingKeyPem: PRIV,
    now: () => clock,
    newId: () => `id_${++ids}`,
  };
}

const dir: roles.AdminDirectory = {
  setAdminClaim: async (uid, admin) => {
    if (claimFails) throw new Error("auth unavailable");
    const c = { ...(claims.get(uid) ?? {}) };
    if (admin) c.admin = true;
    else delete c.admin;
    claims.set(uid, c);
  },
  revokeTokens: async (uid) => { revoked.push(uid); },
};

/** Trusted caller, exactly as callerOf() resolves it in index.ts. */
function caller(uid: string): roles.Caller {
  const user = (store.data.get(C.users)?.get(uid) ?? null) as UserDoc | null;
  return roles.resolveCaller(uid, user, claims.get(uid)?.admin, "live");
}

function putUser(uid: string, doc: Partial<UserDoc>) {
  const col = store.data.get(C.users) ?? new Map();
  store.data.set(C.users, col);
  const existing = col.get(uid) ?? { activeSessionId: null, sessionStartedAt: null, lastPayment: null };
  col.set(uid, { ...existing, ...doc });
}

function makeAdmin(uid: string) {
  putUser(uid, { role: "admin_user" });
  claims.set(uid, { admin: true });
}

function setAdminIndex(uids: string[]) {
  const col = store.data.get(C.meta) ?? new Map();
  store.data.set(C.meta, col);
  col.set(roles.ADMIN_INDEX_ID, { uids, updatedAt: 0 });
}

const authNow = () => Math.floor(clock / 1000);

async function session(uid: string) {
  return (await svc.startSession(deps("live"), uid, `${uid}@example.com`)).sessionId;
}

/** Checkout + server verification in the caller's own mode. */
async function buy(uid: string) {
  const sid = await session(uid);
  const c = caller(uid);
  const d = deps(c.mode);
  const o = await svc.createOrder(d, uid, sid);
  const p = { id: `pay_${o.orderId}`, order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
  payments.set(p.id, p);
  const sig = createHmac("sha256", SECRETS[c.mode].key).update(`${o.orderId}|${p.id}`).digest("hex");
  const v = await svc.verifyCheckout(d, uid, sid, { orderId: o.orderId, paymentId: p.id, signature: sig });
  return { sid, orderId: o.orderId, payment: p, verify: v, mode: c.mode };
}

async function webhook(mode: PaymentMode, event: string, p: Pay, eventId: string) {
  const body = JSON.stringify({ event, payload: { payment: { entity: p } } });
  const sig = createHmac("sha256", SECRETS[mode].webhook).update(body).digest("hex");
  return svc.handleWebhook(deps(mode), Buffer.from(body), sig, eventId);
}

const ent = (uid: string) => store.data.get(C.entitlements)?.get(uid) as EntitlementDoc | undefined;

beforeEach(() => {
  store = new MemoryStore();
  clock = Date.UTC(2026, 11, 18, 10, 0, 0);
  ids = 0;
  orderSeq = 0;
  payments = new Map();
  claims = new Map();
  gatewayCalls = { test: 0, live: 0 };
  claimFails = false;
  revoked = [];
  lookupFails = false;
});

describe("role resolution (fail closed)", () => {
  test("the database role alone decides (owner rule 2026-12-20)", () => {
    // Admin only when the stored role says admin.
    assert.equal(roles.resolveRole("admin_user", true), "admin_user");
    assert.equal(roles.resolveRole("admin_user", undefined), "admin_user"); // set by hand in the console
    assert.equal(roles.resolveRole("admin", undefined), "admin_user");
    assert.equal(roles.resolveRole(" Admin_User ", undefined), "admin_user");
    // Everything else is a normal user, whatever the claim says.
    assert.equal(roles.resolveRole(undefined, undefined), "normal_user");
    assert.equal(roles.resolveRole(null, undefined), "normal_user");
    assert.equal(roles.resolveRole("normal_user", false), "normal_user");
    assert.equal(roles.resolveRole("user", undefined), "normal_user");
    assert.equal(roles.resolveRole("normal_user", true), "normal_user"); // stale claim grants nothing
    assert.equal(roles.resolveRole(undefined, true), "normal_user");
    assert.equal(roles.resolveRole("superuser", true), "normal_user");
    assert.equal(roles.resolveRole("", true), "normal_user");
    assert.equal(roles.resolveRole(true, true), "normal_user");
  });

  test("a hand-set admin role pays in TEST; a stale claim alone pays in LIVE", () => {
    putUser("hand", { role: "admin" });
    assert.equal(caller("hand").mode, "test");
    assert.equal(roles.payerModeOf({ role: "admin_user" } as UserDoc, undefined, "live"), "test");
    putUser("stale", { role: "normal_user" });
    claims.set("stale", { admin: true });
    assert.equal(caller("stale").mode, "live");
    assert.equal(roles.payerModeOf({} as UserDoc, true, "live"), "live");
  });

  test("admin uses TEST, normal users use LIVE", () => {
    assert.equal(roles.modeForRole("admin_user", "live"), "test");
    assert.equal(roles.modeForRole("normal_user", "live"), "live");
  });

  test("disabled accounts get no payment identity", () => {
    putUser("u2", { status: "disabled" });
    assert.throws(() => caller("u2"), /account_disabled/);
    assert.equal(roles.payerModeOf({ status: "disabled" } as UserDoc, undefined, "live"), null);
  });

  test("a client-supplied role or paymentMode is never an input", () => {
    // resolveCaller has no client input; a stored display paymentMode that
    // disagrees with the role is ignored.
    putUser("u3", { role: "normal_user", paymentMode: "test" });
    assert.equal(caller("u3").mode, "live");
  });
});

describe("registration defaults", () => {
  test("a new user becomes normal_user / live / active, server-side", async () => {
    await session("newUser");
    const u = store.data.get(C.users)?.get("newUser") as UserDoc;
    assert.equal(u.role, "normal_user");
    assert.equal(u.paymentMode, "live");
    assert.equal(u.status, "active");
    assert.equal(u.email, "newUser@example.com");
    assert.equal(typeof u.createdAt, "number");
  });

  test("an existing user with no role is stored as normal_user on sign-in", async () => {
    putUser("old", { email: "old@example.com" }); // created before roles existed
    await session("old");
    const u = store.data.get(C.users)?.get("old") as UserDoc;
    assert.equal(u.role, "normal_user");
    assert.equal(u.paymentMode, "live");
    assert.equal(caller("old").mode, "live");
  });

  test("a hand-typed admin role survives sign-in and shows TEST", async () => {
    putUser("owner", { role: "admin" });
    await session("owner");
    const u = store.data.get(C.users)?.get("owner") as UserDoc;
    assert.equal(u.role, "admin");
    assert.equal(u.paymentMode, "test");
    assert.equal(caller("owner").role, "admin_user");
  });

  test("an existing admin role is never changed by signing in; nobody is promoted", async () => {
    makeAdmin(ADMIN);
    await session(ADMIN);
    assert.equal((store.data.get(C.users)?.get(ADMIN) as UserDoc).role, "admin_user");
    putUser("legacy", {}); // pre-roles user
    await session("legacy");
    assert.equal((store.data.get(C.users)?.get("legacy") as UserDoc).role, "normal_user");
  });
});

describe("role changes", () => {
  test("a normal user cannot promote themselves or anyone else", async () => {
    putUser(NORMAL, { role: "normal_user" });
    putUser("other", {});
    setAdminIndex([ADMIN]);
    for (const target of [NORMAL, "other"]) {
      await assert.rejects(
        roles.setRole(deps("live"), dir, caller(NORMAL), authNow(), target, "admin_user", "live"),
        /admin_required/,
      );
    }
    assert.equal(claims.get(NORMAL)?.admin, undefined);
  });

  test("admin promotes: Firestore role, claim, index and audit all updated", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN]);
    putUser(NORMAL, { role: "normal_user" });
    const r = await roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), NORMAL, "admin_user", "live");
    assert.deepEqual(r, { uid: NORMAL, role: "admin_user", changed: true });
    const u = store.data.get(C.users)?.get(NORMAL) as UserDoc;
    assert.equal(u.role, "admin_user");
    assert.equal(u.paymentMode, "test");
    assert.equal(u.roleUpdatedBy, ADMIN);
    assert.equal(claims.get(NORMAL)?.admin, true);
    assert.equal(roles.resolveRole(u.role, claims.get(NORMAL)?.admin), "admin_user"); // in sync
    assert.deepEqual((store.data.get(C.meta)?.get("admins") as roles.AdminIndexDoc).uids, [ADMIN, NORMAL].sort());
    const history = await roles.roleHistory(deps("test"), caller(ADMIN), NORMAL);
    assert.equal(history.length, 1);
    assert.deepEqual([history[0]!.from, history[0]!.to, history[0]!.by], ["normal_user", "admin_user", ADMIN]);
  });

  test("admin demotes another admin: claim removed and tokens revoked", async () => {
    makeAdmin(ADMIN);
    makeAdmin(ADMIN2);
    setAdminIndex([ADMIN, ADMIN2]);
    await roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), ADMIN2, "normal_user", "live");
    assert.equal((store.data.get(C.users)?.get(ADMIN2) as UserDoc).role, "normal_user");
    assert.equal(claims.get(ADMIN2)?.admin, undefined);
    assert.deepEqual(revoked, [ADMIN2]);
    assert.equal(caller(ADMIN2).mode, "live");
  });

  test("the last admin cannot be removed", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN]);
    await assert.rejects(
      roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), ADMIN, "normal_user", "live"),
      /last_admin/,
    );
    assert.equal(claims.get(ADMIN)?.admin, true);
  });

  test("stale sign-in, bad uid, bad role, unknown user and a missing index are refused", async () => {
    makeAdmin(ADMIN);
    putUser(NORMAL, {});
    const d = deps("test");
    const c = caller(ADMIN);
    await assert.rejects(roles.setRole(d, dir, c, authNow() - 6 * 60, NORMAL, "admin_user", "live"), /recent_sign_in_required/);
    await assert.rejects(roles.setRole(d, dir, c, undefined, NORMAL, "admin_user", "live"), /recent_sign_in_required/);
    await assert.rejects(roles.setRole(d, dir, c, authNow(), "../x", "admin_user", "live"), /bad_uid/);
    await assert.rejects(roles.setRole(d, dir, c, authNow(), NORMAL, "owner", "live"), /bad_role/);
    await assert.rejects(roles.setRole(d, dir, c, authNow(), "nobody", "admin_user", "live"), /user_not_found/);
    await assert.rejects(roles.setRole(d, dir, c, authNow(), NORMAL, "admin_user", "live"), /admin_index_missing/);
  });

  test("a failed claim update does not change what the database role decides", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN]);
    putUser(NORMAL, {});
    claimFails = true;
    await assert.rejects(roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), NORMAL, "admin_user", "live"));
    const stored = (store.data.get(C.users)?.get(NORMAL) as UserDoc).role;
    assert.equal(caller(NORMAL).role, roles.normalizeRole(stored));
  });

  test("setting the same role on a hand-set admin adds no audit entry", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN]);
    putUser("half", { role: "admin_user" }); // claim missing: still admin by the database
    assert.equal(caller("half").role, "admin_user");
    const r = await roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), "half", "admin_user", "live");
    assert.equal(r.changed, false);
    assert.equal(caller("half").role, "admin_user");
    assert.equal((await roles.roleHistory(deps("test"), caller(ADMIN), "half")).length, 0);
  });

  test("role history is admin-only", async () => {
    putUser(NORMAL, {});
    await assert.rejects(roles.roleHistory(deps("live"), caller(NORMAL), NORMAL), /admin_required/);
  });
});

describe("Razorpay mode isolation by role", () => {
  test("admin buys with TEST keys only; normal user with LIVE keys only", async () => {
    makeAdmin(ADMIN);
    putUser(NORMAL, {});
    const a = await buy(ADMIN);
    const n = await buy(NORMAL);
    assert.equal(a.mode, "test");
    assert.equal(n.mode, "live");
    assert.deepEqual(gatewayCalls, { test: 1, live: 1 });
    assert.equal(a.verify.granted, true);
    assert.equal(n.verify.granted, true);
    assert.equal(ent(ADMIN)!.mode, "test");
    assert.equal(ent(NORMAL)!.mode, "live");
    assert.equal((store.data.get(C.payments)?.get(a.orderId) as PaymentDoc).mode, "test");
    assert.equal((store.data.get(C.payments)?.get(n.orderId) as PaymentDoc).mode, "live");
  });

  test("a TEST payment of a normal user never grants (e.g. demoted admin's late capture)", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN, ADMIN2]);
    makeAdmin(ADMIN2);
    const sid = await session(ADMIN2);
    const o = await svc.createOrder(deps("test"), ADMIN2, sid);
    await roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), ADMIN2, "normal_user", "live");
    const p = { id: "pay_late", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    payments.set(p.id, p);
    const r = await webhook("test", "payment.captured", p, "evt_1");
    assert.equal(r.result, "inactive_mode");
    assert.equal(ent(ADMIN2), undefined);
  });

  test("a LIVE payment cannot be processed as TEST, and an admin never gets a LIVE grant", async () => {
    putUser(NORMAL, {});
    const n = await buy(NORMAL);
    // LIVE capture replayed to the TEST endpoint (signed with the TEST secret).
    const r = await webhook("test", "payment.captured", n.payment, "evt_2");
    assert.equal(r.result, "mode_mismatch");
    // An order created in LIVE for someone who is now admin: no grant.
    const sid = await session("u5");
    const o = await svc.createOrder(deps("live"), "u5", sid);
    makeAdmin("u5");
    const p = { id: "pay_u5", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    payments.set(p.id, p);
    assert.equal((await webhook("live", "payment.captured", p, "evt_3")).result, "inactive_mode");
    assert.equal(ent("u5"), undefined);
  });

  test("a TEST entitlement never counts for a LIVE (normal) user", async () => {
    makeAdmin(ADMIN);
    setAdminIndex([ADMIN, ADMIN2]);
    makeAdmin(ADMIN2);
    const a = await buy(ADMIN2);
    assert.equal((await svc.getEntitlement(deps("test"), ADMIN2, a.sid)).entitled, true);
    await roles.setRole(deps("test"), dir, caller(ADMIN), authNow(), ADMIN2, "normal_user", "live");
    assert.equal((await svc.getEntitlement(deps(caller(ADMIN2).mode), ADMIN2, a.sid)).entitled, false);
  });

  test("an admin keeps an already-paid LIVE pass until it expires, then uses TEST", async () => {
    putUser(ADMIN, {});
    const live = await buy(ADMIN); // paid as a normal user
    assert.equal(live.mode, "live");
    makeAdmin(ADMIN); // promoted afterwards
    const d = deps(caller(ADMIN).mode);
    assert.equal(d.mode, "test");
    assert.equal((await svc.getEntitlement(d, ADMIN, live.sid)).entitled, true);
    // No TEST purchase over the paid LIVE time.
    await assert.rejects(svc.createOrder(d, ADMIN, live.sid), /already_active/);
    clock += PERIOD_MS + 1;
    assert.equal((await svc.getEntitlement(d, ADMIN, live.sid)).entitled, false);
    const t = await buy(ADMIN);
    assert.equal(t.mode, "test");
    assert.equal(t.verify.granted, true);
    assert.equal(ent(ADMIN)!.mode, "test");
  });

  test("a failed role lookup never loses a paid capture: aborted, then redelivered and granted", async () => {
    putUser(NORMAL, {});
    const sid = await session(NORMAL);
    const o = await svc.createOrder(deps("live"), NORMAL, sid);
    const p = { id: "pay_flaky", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    payments.set(p.id, p);
    lookupFails = true;
    await assert.rejects(webhook("live", "payment.captured", p, "evt_flaky"), /role_lookup_failed/);
    assert.equal(store.data.get(C.webhookEvents)?.get("evt_flaky"), undefined); // nothing recorded
    assert.equal(ent(NORMAL), undefined);
    const sig = createHmac("sha256", SECRETS.live.key).update(`${o.orderId}|${p.id}`).digest("hex");
    await assert.rejects(
      svc.verifyCheckout(deps("live"), NORMAL, sid, { orderId: o.orderId, paymentId: p.id, signature: sig }),
      /role_lookup_failed/,
    );
    assert.notEqual((store.data.get(C.payments)?.get(o.orderId) as PaymentDoc).status, "captured");
    lookupFails = false;
    assert.equal((await webhook("live", "payment.captured", p, "evt_flaky")).result, "granted");
    assert.equal(ent(NORMAL)!.mode, "live");
  });

  test("duplicate webhook delivery is processed once", async () => {
    putUser(NORMAL, {});
    const sid = await session(NORMAL);
    const o = await svc.createOrder(deps("live"), NORMAL, sid);
    const p = { id: "pay_dup", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    payments.set(p.id, p);
    const first = await webhook("live", "payment.captured", p, "evt_dup");
    const again = await webhook("live", "payment.captured", p, "evt_dup");
    assert.equal(first.result, "granted");
    assert.equal(again.result, "duplicate_event");
    assert.equal(ent(NORMAL)!.expiresAt, clock + PERIOD_MS);
  });

  test("admin AutoPay is TEST-only; LIVE AutoPay stays disabled for normal users", async () => {
    makeAdmin(ADMIN);
    putUser(NORMAL, {});
    const sa = await session(ADMIN);
    const sn = await session(NORMAL);
    const m = await autopay.createMandateOrder(deps(caller(ADMIN).mode), ADMIN, sa, { name: "Admin", email: "a@x.in" });
    assert.match(m.keyId, /^rzp_test_/);
    await assert.rejects(
      autopay.createMandateOrder(deps(caller(NORMAL).mode), NORMAL, sn, { name: "Driver", email: "n@x.in" }),
      /autopay_disabled/,
    );
  });
});
