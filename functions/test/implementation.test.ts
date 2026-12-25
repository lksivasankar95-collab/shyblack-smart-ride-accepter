/**
 * UNIT tests for the one-time Implementation charges. Razorpay is a fake
 * gateway: no real credentials or payments.
 */
import { createHmac, generateKeyPairSync } from "node:crypto";
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import { C, IMPLEMENTATION_PRICE_PAISE as FEE, PRICE_PAISE } from "../src/core/config";
import type { EntitlementDoc, PaymentDoc, UserDoc } from "../src/core/model";
import * as svc from "../src/core/service";
import { MemoryStore } from "../src/core/store";
import { getSubscriptionStatus } from "../src/core/autopay";
import { createImplementationOrder } from "../src/core/implementation";

const KEY_SECRET = "test_key_secret";
const WEBHOOK_SECRET = "test_webhook_secret";
const { privateKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
const PRIV = privateKey.export({ type: "pkcs8", format: "pem" }).toString();

type FakePayment = { id: string; order_id: string | null; amount: number; currency: string; status: string };

let store: MemoryStore;
let clock: number;
let ids: number;
let orders: number;
let payments: Map<string, FakePayment>;
let gatewayDown: boolean;
let d: svc.Deps;

beforeEach(() => {
  store = new MemoryStore();
  clock = Date.UTC(2026, 11, 13, 10, 0, 0);
  ids = 0;
  orders = 0;
  payments = new Map();
  gatewayDown = false;
  d = {
    store,
    gateway: {
      createOrder: async (input) => ({ id: `order_${++orders}`, amount: input.amount, currency: input.currency }),
      fetchPayment: async (id) => {
        if (gatewayDown) throw new Error("razorpay unavailable");
        const p = payments.get(id);
        if (!p) throw new Error("not found");
        return p;
      },
      // AutoPay is covered in autopay.test.ts.
      createCustomer: async () => { throw new Error("unused"); },
      createMandateOrder: async () => { throw new Error("unused"); },
      createNotifiedOrder: async () => { throw new Error("unused"); },
      createRecurringPayment: async () => { throw new Error("unused"); },
      fetchTokenStatus: async () => { throw new Error("unused"); },
      cancelToken: async () => { throw new Error("unused"); },
    },
    mode: "test",
    activeMode: "test",
    normalMode: "test",
    payerMode: async () => "test",
    autopayEnabled: true,
    keyId: "rzp_test_key",
    keySecret: KEY_SECRET,
    webhookSecret: WEBHOOK_SECRET,
    signingKeyPem: PRIV,
    now: () => clock,
    newId: () => `id_${++ids}`,
  };
});

const sign = (orderId: string, paymentId: string) =>
  createHmac("sha256", KEY_SECRET).update(`${orderId}|${paymentId}`).digest("hex");


const uid = "uidA";
let sessionId: string;

async function verify(orderId: string, over: Partial<FakePayment> = {}) {
  const p: FakePayment = { id: `pay_${orderId}`, order_id: orderId, amount: FEE, currency: "INR", status: "captured", ...over };
  payments.set(p.id, p);
  return svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: p.id, signature: sign(orderId, p.id) });
}
async function hook(event: string, orderId: string, evt: string) {
  const body = JSON.stringify({ event, payload: { payment: { entity: payments.get(`pay_${orderId}`) } } });
  const sig = createHmac("sha256", WEBHOOK_SECRET).update(body).digest("hex");
  return (await svc.handleWebhook(d, body, sig, evt)).result;
}
const fee = async () => (await getSubscriptionStatus(d, uid, sessionId)).implementation;
const order = async () => (await createImplementationOrder(d, uid, sessionId)).orderId;

describe("implementation charges", () => {
  beforeEach(async () => {
    sessionId = (await svc.startSession(d, uid)).sessionId;
  });

  test("costs 100 rupees, is paid once and never touches the daily pass", async () => {
    assert.deepEqual(await fee(), { paid: false, paidAt: null, priceInr: 100 });
    const o = await createImplementationOrder(d, uid, sessionId);
    assert.equal(o.amount, 10000);
    assert.deepEqual(await verify(o.orderId), { paymentStatus: "captured", granted: true });
    assert.deepEqual(await fee(), { paid: true, paidAt: clock, priceInr: 100 });
    assert.equal(store.doc<EntitlementDoc>(C.entitlements, uid), null);
    assert.equal(store.doc<UserDoc>(C.users, uid)?.lastPayment, null);
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
    const s = await getSubscriptionStatus(d, uid, sessionId);
    assert.equal(s.manualPayment.allowed, true);
    assert.deepEqual(s.history.map((h) => [h.kind, h.amountInr, h.verified]), [["implementation", 100, true]]);
    await assert.rejects(order(), /implementation_already_paid/);
  });

  test("the daily payment does not count as implementation charges", async () => {
    const { orderId } = await svc.createOrder(d, uid, sessionId);
    assert.equal((await verify(orderId, { amount: PRICE_PAISE })).granted, true);
    assert.equal((await fee()).paid, false);
    assert.ok(await order()); // allowed while the daily pass is active
  });

  test("still paid after signing in again", async () => {
    await verify(await order());
    sessionId = (await svc.startSession(d, uid)).sessionId;
    assert.equal((await fee()).paid, true);
  });

  test("wrong amount, failed payment and bad signature never count", async () => {
    assert.equal((await verify(await order(), { amount: PRICE_PAISE })).granted, false);
    assert.equal((await verify(await order(), { status: "failed" })).paymentStatus, "failed");
    const o = await order();
    await assert.rejects(
      svc.verifyCheckout(d, uid, sessionId, { orderId: o, paymentId: "pay_x", signature: "bad" }),
      /invalid_payment_signature/,
    );
    assert.equal((await fee()).paid, false);
    assert.equal(store.doc<UserDoc>(C.users, uid)?.lastPayment, null);
  });

  test("a pending payment blocks a second one, then the webhook settles it", async () => {
    const o = await order();
    assert.equal((await verify(o, { status: "authorized" })).paymentStatus, "pending");
    await assert.rejects(order(), /implementation_payment_pending/);
    payments.get(`pay_${o}`)!.status = "captured";
    assert.equal(await hook("payment.captured", o, "e1"), "granted");
    assert.equal(await hook("order.paid", o, "e2"), "already_granted");
    assert.equal((await fee()).paid, true);
  });

  test("two orders both paid: the second is kept for refund; refunding it changes nothing", async () => {
    const [a, b] = [await order(), await order()];
    await verify(a);
    assert.equal((await verify(b)).granted, false);
    assert.equal(store.doc<PaymentDoc>(C.payments, b)?.note, "duplicate_implementation_payment");
    assert.equal(await hook("refund.processed", b, "r1"), "refunded");
    assert.equal((await fee()).paid, true);
    assert.equal(await hook("refund.processed", a, "r2"), "refunded");
    assert.equal((await fee()).paid, false);
  });

  test("refunding it keeps the daily pass", async () => {
    const daily = (await svc.createOrder(d, uid, sessionId)).orderId;
    await verify(daily, { amount: PRICE_PAISE });
    const before = store.doc<EntitlementDoc>(C.entitlements, uid);
    const o = await order();
    await verify(o);
    await hook("refund.created", o, "r");
    assert.deepEqual(store.doc<EntitlementDoc>(C.entitlements, uid), before);
  });

  test("admin pays in TEST, normal user in LIVE; one never counts for the other", async () => {
    await verify(await order()); // TEST, as an admin
    d = { ...d, mode: "live", activeMode: "live", payerMode: async () => "live" };
    assert.equal((await fee()).paid, false);
    await verify(await order());
    const u = store.doc<UserDoc>(C.users, uid)!;
    assert.deepEqual(Object.keys(u.implementation!).sort(), ["live", "test"]);
    // A TEST payment by a normal user is recorded but does not count.
    d = { ...d, mode: "test", activeMode: "test" };
    store.data.get(C.users)!.set(uid, { ...u, implementation: {} });
    assert.equal((await verify(await order())).granted, false);
    assert.equal((await fee()).paid, false);
  });

  test("another device's revoked session sees nothing and cannot pay", async () => {
    await verify(await order());
    const old = sessionId;
    await svc.startSession(d, uid);
    assert.equal((await getSubscriptionStatus(d, uid, old)).implementation.paid, false);
    await assert.rejects(createImplementationOrder(d, uid, old), /session_revoked/);
  });
});
