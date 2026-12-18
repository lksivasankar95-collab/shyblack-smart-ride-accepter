/**
 * Razorpay TEST / LIVE isolation (2026-12-18). Fake gateways and in-memory
 * store only: no Razorpay call, no real payment.
 */
import { createHmac, generateKeyPairSync } from "node:crypto";
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import * as autopay from "../src/core/autopay";
import { AUTOPAY_ENABLED, C, PERIOD_MS, PRICE_PAISE } from "../src/core/config";
import {
  checkModeCredentials,
  docMode,
  type ModeCredentials,
  type PaymentMode,
} from "../src/core/mode";
import type { EntitlementDoc, MandateDoc, PaymentDoc, UserDoc } from "../src/core/model";
import * as svc from "../src/core/service";
import { MemoryStore } from "../src/core/store";

const PRIV = generateKeyPairSync("ec", { namedCurve: "P-256" }).privateKey
  .export({ type: "pkcs8", format: "pem" }).toString();

const SECRETS: Record<PaymentMode, { key: string; webhook: string; keyId: string }> = {
  test: { key: "test_key_secret", webhook: "test_webhook_secret", keyId: "rzp_test_abc123" },
  live: { key: "live_key_secret", webhook: "live_webhook_secret", keyId: "rzp_live_xyz789" },
};

type Pay = svc.GatewayPayment;
interface Calls { orders: number; customers: number; mandateOrders: number; notified: number; debits: number; cancels: number }

let store: MemoryStore;
let clock: number;
let ids: number;
let orderSeq: number;
let payments: Map<string, Pay>;
let calls: Record<PaymentMode, Calls>;
let evt: number;

const zero = (): Calls => ({ orders: 0, customers: 0, mandateOrders: 0, notified: 0, debits: 0, cancels: 0 });

beforeEach(() => {
  store = new MemoryStore();
  clock = Date.UTC(2026, 11, 18, 10, 0, 0);
  ids = 0;
  orderSeq = 0;
  payments = new Map();
  calls = { test: zero(), live: zero() };
  evt = 0;
});

/** Deps for one Razorpay mode; its fake gateway counts calls per mode. */
function deps(mode: PaymentMode, activeMode: PaymentMode): svc.Deps {
  const c = calls[mode];
  const order = (amount: number, currency: string) =>
    ({ id: `order_${mode}_${++orderSeq}`, amount, currency });
  return {
    store,
    gateway: {
      createOrder: async (i) => { c.orders++; return order(i.amount, i.currency); },
      fetchPayment: async (id) => {
        const p = payments.get(id);
        if (!p) throw new Error("not found");
        return p;
      },
      createCustomer: async () => { c.customers++; return { id: `cust_${mode}_new` }; },
      createMandateOrder: async (i) => { c.mandateOrders++; return order(i.amount, i.currency); },
      createNotifiedOrder: async (i) => { c.notified++; return order(i.amount, i.currency); },
      createRecurringPayment: async () => { c.debits++; return { paymentId: "pay_x" }; },
      fetchTokenStatus: async () => "confirmed",
      cancelToken: async () => { c.cancels++; return { status: "cancellation_initiated" }; },
    },
    mode,
    activeMode,
    // Pre-roles behaviour: every payer is a normal user of the active mode.
    normalMode: activeMode,
    payerMode: async () => activeMode,
    autopayEnabled: AUTOPAY_ENABLED[mode],
    keyId: SECRETS[mode].keyId,
    keySecret: SECRETS[mode].key,
    webhookSecret: SECRETS[mode].webhook,
    signingKeyPem: PRIV,
    now: () => clock,
    newId: () => `id_${++ids}`,
  };
}

const checkoutSig = (mode: PaymentMode, o: string, p: string) =>
  createHmac("sha256", SECRETS[mode].key).update(`${o}|${p}`).digest("hex");

/** Delivers a webhook to `d`, signed with `signedBy`'s webhook secret. */
function hook(d: svc.Deps, event: string, payload: object, signedBy: PaymentMode = d.mode, id?: string) {
  const body = JSON.stringify({ event, payload });
  const sig = createHmac("sha256", SECRETS[signedBy].webhook).update(body).digest("hex");
  return svc.handleWebhook(d, body, sig, id ?? `evt_${++evt}`);
}
const captured = (orderId: string, id = `pay_${orderId}`): Pay =>
  ({ id, order_id: orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" });

async function signIn(d: svc.Deps, uid = "uidA") {
  return (await svc.startSession(d, uid)).sessionId;
}

/** A TEST purchase completed while TEST was the active mode. */
async function buyInTest(uid = "uidA") {
  const t = deps("test", "test");
  const sid = await signIn(t, uid);
  const o = await svc.createOrder(t, uid, sid);
  payments.set(`pay_${o.orderId}`, captured(o.orderId));
  await svc.verifyCheckout(t, uid, sid, {
    orderId: o.orderId, paymentId: `pay_${o.orderId}`, signature: checkoutSig("test", o.orderId, `pay_${o.orderId}`),
  });
  return { sid, orderId: o.orderId };
}

const ent = (uid = "uidA") => store.doc<EntitlementDoc>(C.entitlements, uid);
const pay = (orderId: string) => store.doc<PaymentDoc>(C.payments, orderId)!;

describe("mode credential validation", () => {
  const good = (m: PaymentMode): ModeCredentials =>
    ({ keyId: SECRETS[m].keyId, keySecret: SECRETS[m].key, webhookSecret: SECRETS[m].webhook });

  test("each mode accepts only its own key id prefix", () => {
    assert.equal(checkModeCredentials("test", good("test"), good("live")), "ok");
    assert.equal(checkModeCredentials("live", good("live"), good("test")), "ok");
    assert.equal(checkModeCredentials("live", good("test"), null), "key_id_wrong_mode");
    assert.equal(checkModeCredentials("test", good("live"), null), "key_id_wrong_mode");
    assert.equal(
      checkModeCredentials("live", { ...good("live"), keyId: "rzp_live" }, null), "key_id_wrong_mode");
    assert.equal(
      checkModeCredentials("live", { ...good("live"), keyId: "unset" }, null), "key_id_wrong_mode");
  });

  test("missing or reused secrets are refused", () => {
    assert.equal(checkModeCredentials("live", { ...good("live"), keyId: " " }, null), "key_id_missing");
    assert.equal(checkModeCredentials("live", { ...good("live"), keySecret: "" }, null), "key_secret_missing");
    assert.equal(checkModeCredentials("live", { ...good("live"), webhookSecret: "" }, null), "webhook_secret_missing");
    assert.equal(
      checkModeCredentials("live", { ...good("live"), webhookSecret: SECRETS.live.key }, null),
      "webhook_secret_equals_key_secret");
  });

  test("a secret shared with the other mode is refused in both modes", () => {
    const live = { ...good("live"), webhookSecret: SECRETS.test.webhook };
    assert.equal(checkModeCredentials("live", live, good("test")), "shares_secret_with_other_mode");
    assert.equal(checkModeCredentials("test", good("test"), live), "shares_secret_with_other_mode");
    // An unset other mode (empty secrets) does not count as sharing.
    assert.equal(
      checkModeCredentials("test", good("test"), { keyId: "", keySecret: "", webhookSecret: "" }), "ok");
  });

  test("untagged (legacy) records are TEST", () => {
    assert.equal(docMode({}), "test");
    assert.equal(docMode({ mode: "live" }), "live");
    assert.equal(docMode({ mode: "LIVE" }), "test");
  });
});

describe("existing TEST subscriptions after the LIVE cutover", () => {
  test("a TEST entitlement grants no LIVE access, and its record is kept", async () => {
    const { sid } = await buyInTest();
    assert.equal(ent()!.status, "active");
    assert.equal(docMode(ent()), "test");

    const live = deps("live", "live");
    const r = await svc.getEntitlement(live, "uidA", sid);
    assert.equal(r.entitled, false);
    assert.equal(r.reason, "no_subscription");
    assert.equal(r.token, null);
    // Historical TEST record untouched.
    assert.equal(ent()!.status, "active");
  });

  test("LIVE status shows no TEST entitlement or TEST payments", async () => {
    const { sid } = await buyInTest();
    const st = await autopay.getSubscriptionStatus(deps("live", "live"), "uidA", sid);
    assert.equal(st.testMode, false);
    assert.equal(st.subscription.status, "none");
    assert.equal(st.history.length, 0);
    assert.equal(st.manualPayment.allowed, true);
  });

  test("a TEST entitlement does not block or extend a LIVE purchase", async () => {
    const { sid } = await buyInTest();
    const testExpiry = ent()!.expiresAt;
    const live = deps("live", "live");
    const o = await svc.createOrder(live, "uidA", sid);
    assert.equal(pay(o.orderId).mode, "live");
    assert.equal(o.keyId, SECRETS.live.keyId);
    payments.set("pay_live_1", captured(o.orderId, "pay_live_1"));
    const v = await svc.verifyCheckout(live, "uidA", sid, {
      orderId: o.orderId, paymentId: "pay_live_1", signature: checkoutSig("live", o.orderId, "pay_live_1"),
    });
    assert.equal(v.granted, true);
    // Fresh 24 h from now, not queued after the TEST period.
    assert.equal(ent()!.mode, "live");
    assert.equal(ent()!.expiresAt, clock + PERIOD_MS);
    assert.ok(testExpiry > clock);
    // The replaced TEST entitlement is preserved in the audit log.
    const archived = store.all<{ type: string; previous?: EntitlementDoc }>(C.audit)
      .find((a) => a.type === "entitlement_replaced_other_mode");
    assert.equal(docMode(archived?.previous), "test");
    assert.equal((await svc.getEntitlement(live, "uidA", sid)).entitled, true);
  });

  test("a TEST order cannot be verified after the cutover", async () => {
    const t = deps("test", "test");
    const sid = await signIn(t);
    const o = await svc.createOrder(t, "uidA", sid);
    payments.set("pay_t", captured(o.orderId, "pay_t"));
    await assert.rejects(
      svc.verifyCheckout(deps("live", "live"), "uidA", sid, {
        orderId: o.orderId, paymentId: "pay_t", signature: checkoutSig("test", o.orderId, "pay_t"),
      }),
      /order_mode_mismatch/,
    );
    assert.equal(ent(), null);
  });

  test("a late TEST capture on the TEST endpoint is recorded but grants nothing", async () => {
    const t = deps("test", "test");
    const sid = await signIn(t);
    const o = await svc.createOrder(t, "uidA", sid);
    const r = await hook(deps("test", "live"), "payment.captured", { payment: { entity: captured(o.orderId) } });
    assert.equal(r.httpStatus, 200);
    assert.equal(r.result, "inactive_mode");
    assert.equal(pay(o.orderId).status, "captured");
    assert.equal(pay(o.orderId).entitlementGranted, false);
    assert.equal(ent(), null);
  });

  test("callables refuse orders for an inactive mode", async () => {
    const t = deps("test", "live");
    const sid = await signIn(t);
    await assert.rejects(svc.createOrder(t, "uidA", sid), /payment_mode_inactive/);
    assert.equal(calls.test.orders, 0);
  });
});

describe("webhook endpoints are separate per mode", () => {
  async function liveOrder() {
    const live = deps("live", "live");
    const sid = await signIn(live);
    const o = await svc.createOrder(live, "uidA", sid);
    return { sid, orderId: o.orderId };
  }

  test("a LIVE event signed with the LIVE secret is rejected by the TEST endpoint", async () => {
    const { orderId } = await liveOrder();
    const r = await hook(deps("test", "live"), "payment.captured", { payment: { entity: captured(orderId) } }, "live");
    assert.equal(r.httpStatus, 400);
    assert.equal(r.result, "invalid_signature");
    assert.equal(ent(), null);
  });

  test("a LIVE payment never reaches the TEST endpoint's logic", async () => {
    // Even with a valid TEST signature (e.g. a dashboard pointed at the wrong
    // URL), a LIVE order is not processed with TEST keys.
    const { orderId } = await liveOrder();
    const r = await hook(deps("test", "live"), "payment.captured", { payment: { entity: captured(orderId) } });
    assert.equal(r.httpStatus, 200);
    assert.equal(r.result, "mode_mismatch");
    assert.equal(pay(orderId).status, "created");
    assert.equal(ent(), null);
  });

  test("the LIVE endpoint grants a LIVE payment exactly once", async () => {
    const { orderId } = await liveOrder();
    const live = deps("live", "live");
    const p = { payment: { entity: captured(orderId) } };
    assert.equal((await hook(live, "payment.captured", p, "live", "e1")).result, "granted");
    assert.equal((await hook(live, "payment.captured", p, "live", "e1")).result, "duplicate_event");
    assert.equal((await hook(live, "order.paid", p, "live", "e2")).result, "already_granted");
    assert.equal(ent()!.expiresAt, clock + PERIOD_MS);
    assert.equal(ent()!.mode, "live");
  });

  test("a LIVE refund, dispute or refund failure on the TEST endpoint changes nothing", async () => {
    const { orderId } = await liveOrder();
    const live = deps("live", "live");
    await hook(live, "payment.captured", { payment: { entity: captured(orderId) } });
    const before = { pay: pay(orderId), ent: ent() };
    const testHook = deps("test", "live");
    const p = { payment: { entity: captured(orderId) } };
    for (const ev of ["refund.created", "refund.processed", "payment.dispute.created", "refund.failed"]) {
      const r = await hook(testHook, ev, p);
      assert.equal(r.httpStatus, 200);
      assert.equal(r.result, "mode_mismatch", ev);
    }
    assert.deepEqual(pay(orderId), before.pay);
    assert.deepEqual(ent(), before.ent);
  });

  test("a TEST order on the LIVE endpoint is not processed", async () => {
    const t = deps("test", "test");
    const sid = await signIn(t);
    const o = await svc.createOrder(t, "uidA", sid);
    const live = deps("live", "live");
    const r = await hook(live, "payment.captured", { payment: { entity: captured(o.orderId) } });
    assert.equal(r.result, "mode_mismatch");
    assert.equal((await hook(live, "payment.failed", { payment: { entity: { ...captured(o.orderId), status: "failed" } } })).result, "mode_mismatch");
    assert.equal(pay(o.orderId).status, "created");
  });

  test("a TEST refund or dispute never reduces a LIVE entitlement", async () => {
    const { orderId: testOrder } = await buyInTest();
    // Cut over and buy LIVE.
    const live = deps("live", "live");
    const sid = await signIn(live);
    const o = await svc.createOrder(live, "uidA", sid);
    await hook(live, "payment.captured", { payment: { entity: captured(o.orderId) } });
    const liveExpiry = ent()!.expiresAt;

    const testHook = deps("test", "live");
    const p = { payment: { entity: captured(testOrder) } };
    const refund = await hook(testHook, "refund.processed", p);
    assert.equal(refund.httpStatus, 200);
    assert.equal(pay(testOrder).status, "refunded"); // TEST record updated
    assert.equal(ent()!.expiresAt, liveExpiry); // LIVE access untouched
    assert.equal(ent()!.status, "active");
    await hook(testHook, "payment.dispute.created", p);
    assert.equal(ent()!.expiresAt, liveExpiry);

    // A LIVE refund on the LIVE endpoint still removes the LIVE period.
    const r = await hook(live, "refund.processed", { payment: { entity: captured(o.orderId) } });
    assert.equal(r.result, "revoked");
    assert.equal(ent()!.status, "revoked");
  });
});

describe("UPI AutoPay is off in LIVE and isolated per mode", () => {
  test("launch configuration: AutoPay enabled in TEST, disabled in LIVE", () => {
    assert.equal(AUTOPAY_ENABLED.test, true);
    assert.equal(AUTOPAY_ENABLED.live, false);
  });

  test("LIVE refuses mandate set-up without calling Razorpay", async () => {
    const live = deps("live", "live");
    const sid = await signIn(live);
    await assert.rejects(autopay.createMandateOrder(live, "uidA", sid, {}), /autopay_disabled/);
    assert.deepEqual(calls.live, zero());
    const st = await autopay.getSubscriptionStatus(live, "uidA", sid);
    assert.equal(st.autopayAvailable, false);
  });

  test("an existing TEST mandate is never renewed, debited or cancelled through LIVE", async () => {
    // A confirmed TEST mandate with an active TEST period.
    const { sid } = await buyInTest();
    store.data.get(C.mandates)?.clear();
    await store.runTransaction(async (tx) => {
      tx.set(C.mandates, "uidA", {
        uid: "uidA", customerId: "cust_test_1", authOrderId: "order_x", tokenId: "token_t",
        status: "active", frequency: "daily", maxAmount: PRICE_PAISE, expireAt: clock + 365 * 86400000,
        email: "a@b.c", contact: "+919999999999", statusReason: null, lastRenewalId: null,
        createdAt: clock, updatedAt: clock,
      } satisfies MandateDoc); // untagged = legacy TEST
      tx.set(C.mandateTokens, "token_t", { uid: "uidA", customerId: "cust_test_1" });
    });
    const live = deps("live", "live");
    const r = await autopay.runAutopayRenewals(live);
    assert.deepEqual(r, { notificationsRequested: 0, debitsSubmitted: 0, disabled: true });
    clock += 2 * PERIOD_MS;
    await autopay.runAutopayRenewals(live);
    await assert.rejects(autopay.cancelMandate(live, "uidA", sid), /no_active_mandate/);
    assert.deepEqual(calls.live, zero());
    // A token event on the LIVE endpoint does not touch the TEST mandate.
    const t = await hook(live, "token.cancelled", { token: { entity: { id: "token_t" } } });
    assert.equal(t.result, "mode_mismatch");
    assert.equal(store.doc<MandateDoc>(C.mandates, "uidA")!.status, "active");
    const st = await autopay.getSubscriptionStatus(live, "uidA", sid);
    assert.equal(st.mandate, null);
  });

  test("TEST AutoPay still works and records its mode", async () => {
    const t = deps("test", "test");
    const sid = await signIn(t);
    const o = await autopay.createMandateOrder(t, "uidA", sid, { name: "Driver" });
    assert.equal(o.customerId, "cust_test_new");
    assert.equal(store.doc<MandateDoc>(C.mandates, "uidA")!.mode, "test");
    assert.equal(pay(o.orderId).mode, "test");
    const u = store.doc<UserDoc>(C.users, "uidA")!;
    assert.deepEqual(u.razorpayCustomerIds, { test: "cust_test_new" });
    assert.equal((await autopay.getSubscriptionStatus(t, "uidA", sid)).autopayAvailable, true);
  });
});

describe("customer ids are kept per mode", () => {
  test("a legacy TEST customer id is never used for LIVE", () => {
    const legacy: UserDoc = { activeSessionId: null, sessionStartedAt: null, lastPayment: null, razorpayCustomerId: "cust_old" };
    assert.equal(autopay.customerIdFor(legacy, "test"), "cust_old");
    assert.equal(autopay.customerIdFor(legacy, "live"), null);
    const both: UserDoc = { ...legacy, razorpayCustomerIds: { test: "cust_t", live: "cust_l" } };
    assert.equal(autopay.customerIdFor(both, "test"), "cust_t");
    assert.equal(autopay.customerIdFor(both, "live"), "cust_l");
  });

  test("TEST mandate set-up reuses the legacy TEST customer", async () => {
    const t = deps("test", "test");
    const sid = await signIn(t);
    await store.runTransaction(async (tx) => {
      const u = await tx.get<UserDoc>(C.users, "uidA");
      tx.set(C.users, "uidA", { ...u!, razorpayCustomerId: "cust_old" });
    });
    const o = await autopay.createMandateOrder(t, "uidA", sid, {});
    assert.equal(o.customerId, "cust_old");
    assert.equal(calls.test.customers, 0);
  });
});
