/**
 * UNIT tests for the subscription backend. Razorpay is a fake gateway and the
 * signing key is generated per run: no real credentials or payments.
 */
import { createHmac, generateKeyPairSync } from "node:crypto";
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import { C, PERIOD_MS, PRICE_PAISE, TOKEN_TTL_MS } from "../src/core/config";
import type { EntitlementDoc, PaymentDoc, SessionDoc } from "../src/core/model";
import * as svc from "../src/core/service";
import { MemoryStore } from "../src/core/store";
import { verifyEntitlementToken } from "../src/core/token";
import { checkWebhookSignature, diagnoseSignatureMismatch } from "../src/core/signatures";

const KEY_SECRET = "test_key_secret";
const WEBHOOK_SECRET = "test_webhook_secret";
const { privateKey, publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
const PRIV = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
const PUB = publicKey.export({ type: "spki", format: "pem" }).toString();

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

async function signedInWithOrder(uid = "uidA") {
  const { sessionId } = await svc.startSession(d, uid);
  const order = await svc.createOrder(d, uid, sessionId);
  return { uid, sessionId, orderId: order.orderId };
}

function capturedPayment(orderId: string, id = `pay_${orderId}`, status = "captured"): FakePayment {
  const p = { id, order_id: orderId, amount: PRICE_PAISE, currency: "INR", status };
  payments.set(id, p);
  return p;
}

async function pay(uid: string, sessionId: string, orderId: string, status = "captured") {
  const p = capturedPayment(orderId, undefined, status);
  return svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: p.id, signature: sign(orderId, p.id) });
}

function webhookBody(event: string, p: FakePayment) {
  return JSON.stringify({ event, payload: { payment: { entity: p } } });
}
const whSig = (body: string) => createHmac("sha256", WEBHOOK_SECRET).update(body).digest("hex");

describe("auto-accept entitlement", () => {
  test("unpaid user is not entitled", async () => {
    const { uid, sessionId } = await signedInWithOrder();
    const r = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(r.entitled, false);
    assert.equal(r.reason, "no_subscription");
    assert.equal(r.token, null);
  });

  test("pending (authorized, not captured) payment is not entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const v = await pay(uid, sessionId, orderId, "authorized");
    assert.deepEqual(v, { paymentStatus: "pending", granted: false });
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("failed payment is not entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const v = await pay(uid, sessionId, orderId, "failed");
    assert.equal(v.paymentStatus, "failed");
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("invalid payment signature is rejected and not entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const p = capturedPayment(orderId);
    await assert.rejects(
      svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: p.id, signature: "0".repeat(64) }),
      /invalid_payment_signature/,
    );
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("verified captured payment grants exactly 24h and a valid short-lived token", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    assert.deepEqual(await pay(uid, sessionId, orderId), { paymentStatus: "captured", granted: true });
    const r = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(r.entitled, true);
    assert.equal(r.subscription.activatedAt, clock);
    assert.equal(r.subscription.expiresAt, clock + PERIOD_MS);
    const t = verifyEntitlementToken(r.token!, PUB);
    assert.ok(t);
    assert.equal(t.uid, uid);
    assert.equal(t.sid, sessionId);
    assert.equal(t.exp - t.iat, TOKEN_TTL_MS);
    assert.equal(t.subExp, clock + PERIOD_MS);
  });

  test("token never outlives the subscription", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    clock += PERIOD_MS - 10_000;
    const t = verifyEntitlementToken((await svc.getEntitlement(d, uid, sessionId)).token!, PUB)!;
    assert.equal(t.exp, t.subExp);
  });

  test("exactly at expiry and after expiry: not entitled (before cleanup runs)", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    clock += PERIOD_MS - 1;
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, true);
    clock += 1;
    const atExpiry = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(atExpiry.entitled, false);
    assert.equal(atExpiry.reason, "expired");
    assert.equal(atExpiry.subscription.status, "expired");
    clock += 60_000;
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
    assert.equal(await svc.expireEntitlements(d), 1);
    assert.equal(store.doc<EntitlementDoc>(C.entitlements, uid)!.status, "expired");
  });

  test("full refund revokes the entitlement", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const p = payments.get(`pay_${orderId}`)!;
    const body = webhookBody("refund.processed", p);
    const r = await svc.handleWebhook(d, body, whSig(body), "evt_refund");
    assert.equal(r.result, "revoked");
    const e = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(e.entitled, false);
    assert.equal(e.reason, "revoked");
  });

  test("dispute on a queued renewal removes only that period", async () => {
    // Two checkouts opened before access began; both paid.
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const o2 = await svc.createOrder(d, uid, sessionId);
    await pay(uid, sessionId, orderId);
    await pay(uid, sessionId, o2.orderId);
    const p2 = payments.get(`pay_${o2.orderId}`)!;
    const body = webhookBody("payment.dispute.created", p2);
    assert.equal((await svc.handleWebhook(d, body, whSig(body), "evt_d")).result, "reduced");
    const e = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(e.entitled, true);
    assert.equal(e.subscription.expiresAt, clock + PERIOD_MS);
  });

  test("logout revokes the session: not entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    await svc.endSession(d, uid, sessionId);
    const e = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(e.entitled, false);
    assert.equal(e.reason, "session_revoked");
  });

  test("second-device login revokes the old session; subscription and history kept", async () => {
    const { uid, sessionId: oldSid, orderId } = await signedInWithOrder();
    await pay(uid, oldSid, orderId);
    const second = await svc.startSession(d, uid);
    assert.equal(second.replacedSession, true);

    const old = await svc.getEntitlement(d, uid, oldSid);
    assert.equal(old.entitled, false);
    assert.equal(old.reason, "session_revoked");
    assert.equal(old.lastPayment, null, "revoked device must not see payment details");
    assert.equal(store.doc<SessionDoc>(C.sessions, oldSid)!.revokedReason, "replaced_by_new_device");
    await assert.rejects(svc.createOrder(d, uid, oldSid), /session_revoked/);

    assert.equal((await svc.getEntitlement(d, uid, second.sessionId)).entitled, true);
    assert.equal(store.doc<PaymentDoc>(C.payments, orderId)!.status, "captured");
  });

  test("Razorpay unavailable during verification: pending, not entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    gatewayDown = true;
    assert.deepEqual(await pay(uid, sessionId, orderId), { paymentStatus: "pending", granted: false });
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("checkout callback cannot unlock with a payment from another order", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const other = capturedPayment("order_someone_else", "pay_other");
    await assert.rejects(
      svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: other.id, signature: sign(orderId, other.id) }),
      /payment_order_mismatch/,
    );
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("another user cannot verify someone else's order", async () => {
    const a = await signedInWithOrder("uidA");
    const { sessionId: sidB } = await svc.startSession(d, "uidB");
    const p = capturedPayment(a.orderId);
    await assert.rejects(
      svc.verifyCheckout(d, "uidB", sidB, { orderId: a.orderId, paymentId: p.id, signature: sign(a.orderId, p.id) }),
      /order_not_found/,
    );
  });

  test("wrong amount is rejected", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    payments.set("pay_low", { id: "pay_low", order_id: orderId, amount: 100, currency: "INR", status: "captured" });
    const v = await svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: "pay_low", signature: sign(orderId, "pay_low") });
    assert.equal(v.granted, false);
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
  });

  test("duplicate webhook and webhook+checkout grant only one 24h period", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const p = capturedPayment(orderId);
    const body = webhookBody("payment.captured", p);
    assert.equal((await svc.handleWebhook(d, body, whSig(body), "evt_1")).result, "granted");
    assert.equal((await svc.handleWebhook(d, body, whSig(body), "evt_1")).result, "duplicate_event");
    const order = JSON.stringify({ event: "order.paid", payload: { payment: { entity: p } } });
    assert.equal((await svc.handleWebhook(d, order, whSig(order), "evt_2")).result, "already_granted");
    await svc.verifyCheckout(d, uid, sessionId, { orderId, paymentId: p.id, signature: sign(orderId, p.id) });
    assert.equal(store.doc<EntitlementDoc>(C.entitlements, uid)!.expiresAt, clock + PERIOD_MS);
  });

  test("second captured payment on a paid order does not extend", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const dup = { id: "pay_dup", order_id: orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    const body = webhookBody("payment.captured", dup);
    assert.equal((await svc.handleWebhook(d, body, whSig(body), "evt_dup")).result, "duplicate_payment");
    assert.equal(store.doc<EntitlementDoc>(C.entitlements, uid)!.expiresAt, clock + PERIOD_MS);
    assert.ok(store.all<{ type: string }>(C.audit).some((a) => a.type === "duplicate_payment_needs_refund_review"));
  });

  test("webhook with an invalid signature is rejected", async () => {
    const { orderId } = await signedInWithOrder();
    const body = webhookBody("payment.captured", capturedPayment(orderId));
    assert.equal((await svc.handleWebhook(d, body, "bad", "evt")).httpStatus, 400);
    assert.equal(store.doc<PaymentDoc>(C.payments, orderId)!.entitlementGranted, false);
  });

  test("late failure event cannot downgrade a captured payment", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const body = webhookBody("payment.failed", { ...payments.get(`pay_${orderId}`)!, status: "failed" });
    await svc.handleWebhook(d, body, whSig(body), "evt_f");
    assert.equal(store.doc<PaymentDoc>(C.payments, orderId)!.status, "captured");
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, true);
  });

  test("manual payment is refused while access is active (no charge for paid time)", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    clock += 3 * 60 * 60 * 1000;
    await assert.rejects(svc.createOrder(d, uid, sessionId), { message: "already_active" });
    clock = store.doc<EntitlementDoc>(C.entitlements, uid)!.expiresAt;
    await svc.createOrder(d, uid, sessionId); // allowed again at expiry
  });

  test("a second payment captured while active queues exactly one more 24h period", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const o2 = await svc.createOrder(d, uid, sessionId); // opened before paying
    await pay(uid, sessionId, orderId);
    const start = clock;
    clock += 3 * 60 * 60 * 1000;
    await pay(uid, sessionId, o2.orderId);
    const e = store.doc<EntitlementDoc>(C.entitlements, uid)!;
    assert.equal(e.activatedAt, start);
    assert.equal(e.expiresAt, start + 2 * PERIOD_MS);
  });

  test("concurrent logins on two devices leave exactly one active session", async () => {
    const [a, b] = await Promise.all([svc.startSession(d, "uidA"), svc.startSession(d, "uidA")]);
    const active = [a.sessionId, b.sessionId].filter(
      (s) => store.doc<SessionDoc>(C.sessions, s)!.revokedAt === null,
    );
    assert.equal(active.length, 1);
    assert.equal(store.doc<{ activeSessionId: string }>(C.users, "uidA")!.activeSessionId, active[0]);
  });

  test("missing or foreign session id is never entitled", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    assert.equal((await svc.getEntitlement(d, uid, undefined)).reason, "no_session");
    assert.equal((await svc.getEntitlement(d, uid, "forged")).reason, "no_session");
    assert.equal((await svc.getEntitlement(d, "uidB", sessionId)).reason, "no_session");
  });

  test("token signed with a different key does not verify", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const other = generateKeyPairSync("ec", { namedCurve: "P-256" }).publicKey
      .export({ type: "spki", format: "pem" }).toString();
    assert.equal(verifyEntitlementToken((await svc.getEntitlement(d, uid, sessionId)).token!, other), null);
  });
});

describe("webhook verification stages", () => {
  const body = JSON.stringify({ event: "payment.captured", payload: {} });
  const sigWith = (secret: string, b = body) => createHmac("sha256", secret).update(b).digest("hex");

  test("valid signature over the exact raw body is accepted", () => {
    assert.equal(checkWebhookSignature(body, whSig(body), WEBHOOK_SECRET), "ok");
    assert.equal(checkWebhookSignature(Buffer.from(body), whSig(body), WEBHOOK_SECRET), "ok");
  });

  test("re-serialised body (one byte different) does not verify", () => {
    const reformatted = JSON.stringify(JSON.parse(body), null, 1);
    assert.equal(checkWebhookSignature(reformatted, whSig(body), WEBHOOK_SECRET), "signature_mismatch");
  });

  test("each failure stage is distinguished", async () => {
    assert.equal(checkWebhookSignature(body, undefined, WEBHOOK_SECRET), "missing_signature");
    assert.equal(checkWebhookSignature(body, "", WEBHOOK_SECRET), "missing_signature");
    assert.equal(checkWebhookSignature(body, "xyz", WEBHOOK_SECRET), "malformed_signature");
    assert.equal(checkWebhookSignature(body, whSig(body).toUpperCase(), WEBHOOK_SECRET), "malformed_signature");
    assert.equal(checkWebhookSignature(body, sigWith("other"), WEBHOOK_SECRET), "signature_mismatch");
    assert.equal(checkWebhookSignature(body, whSig(body), ""), "secret_not_configured");

    assert.deepEqual(await svc.handleWebhook(d, body, undefined, "e1"), { httpStatus: 400, result: "missing_signature" });
    assert.deepEqual(await svc.handleWebhook(d, body, "nothex", "e2"), { httpStatus: 400, result: "malformed_signature" });
    assert.deepEqual(await svc.handleWebhook(d, body, sigWith("other"), "e3"), { httpStatus: 400, result: "invalid_signature" });
    const bad = "{not json";
    assert.deepEqual(await svc.handleWebhook(d, bad, whSig(bad), "e4"), { httpStatus: 400, result: "invalid_json" });
    assert.deepEqual(
      await svc.handleWebhook({ ...d, webhookSecret: "" }, body, whSig(body), "e5"),
      { httpStatus: 500, result: "secret_not_configured" },
    );
  });

  test("a rejected delivery is not recorded, so its valid redelivery is processed once", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    const p = capturedPayment(orderId);
    const b = webhookBody("payment.captured", p);
    assert.equal((await svc.handleWebhook(d, b, sigWith("old_secret", b), "evt_retry")).result, "invalid_signature");
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);
    assert.equal((await svc.handleWebhook(d, b, whSig(b), "evt_retry")).result, "granted");
    assert.equal((await svc.handleWebhook(d, b, whSig(b), "evt_retry")).result, "duplicate_event");
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, true);
  });

  test("mismatch diagnosis names common Dashboard mistakes without exposing the secret", () => {
    const S = WEBHOOK_SECRET;
    const diag = (dashboardSecret: string) =>
      diagnoseSignatureMismatch(body, sigWith(dashboardSecret), S, KEY_SECRET);
    assert.equal(diag(S + "\n"), "dashboard_secret_has_trailing_newline");
    assert.equal(diag(S + " "), "dashboard_secret_has_trailing_space");
    assert.equal(diag(" " + S), "dashboard_secret_has_leading_space");
    assert.equal(diag(S.slice(0, 12)), "dashboard_secret_truncated_to_12");
    assert.equal(diag(KEY_SECRET), "dashboard_uses_api_key_secret");
    assert.equal(diag("completely_different"), "dashboard_secret_differs");
    for (const label of [diag(S + " "), diag("completely_different")]) {
      assert.ok(!label.includes(S), "diagnosis must not contain the secret");
    }
  });
});

describe("refund lifecycle", () => {
  test("refund.failed is recorded for review and does not restore access", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const p = payments.get(`pay_${orderId}`)!;
    const created = webhookBody("refund.created", p);
    assert.equal((await svc.handleWebhook(d, created, whSig(created), "evt_rc")).result, "revoked");
    const failed = webhookBody("refund.failed", p);
    assert.equal((await svc.handleWebhook(d, failed, whSig(failed), "evt_rf")).result, "refund_failed_review");
    const e = await svc.getEntitlement(d, uid, sessionId);
    assert.equal(e.entitled, false);
    const doc = store.doc<PaymentDoc>(C.payments, orderId);
    assert.equal(typeof doc?.refundFailedAt, "number");
  });

  test("refund.processed after refund.created does not double-revoke", async () => {
    const { uid, sessionId, orderId } = await signedInWithOrder();
    await pay(uid, sessionId, orderId);
    const p = payments.get(`pay_${orderId}`)!;
    const a = webhookBody("refund.created", p);
    const b = webhookBody("refund.processed", p);
    assert.equal((await svc.handleWebhook(d, a, whSig(a), "evt_a")).result, "revoked");
    assert.equal((await svc.handleWebhook(d, b, whSig(b), "evt_b")).result, "already_refunded");
  });
});
