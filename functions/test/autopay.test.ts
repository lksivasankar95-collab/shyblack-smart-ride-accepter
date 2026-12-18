/**
 * UNIT tests for UPI AutoPay + manual fallback. Razorpay is a fake gateway;
 * no real credentials, mandates or payments are involved.
 */
import { createHmac, generateKeyPairSync } from "node:crypto";
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import * as autopay from "../src/core/autopay";
import { C, PDN_MIN_NOTICE_MS, PERIOD_MS, PRICE_PAISE } from "../src/core/config";
import type { EntitlementDoc, MandateDoc, RenewalDoc } from "../src/core/model";
import * as svc from "../src/core/service";
import { MemoryStore } from "../src/core/store";

const KEY_SECRET = "test_key_secret";
const WEBHOOK_SECRET = "test_webhook_secret";
const PRIV = generateKeyPairSync("ec", { namedCurve: "P-256" }).privateKey
  .export({ type: "pkcs8", format: "pem" }).toString();
const MIN = 60 * 1000;
const HOUR = 60 * MIN;

type Pay = svc.GatewayPayment;

let store: MemoryStore;
let clock: number;
let ids: number;
let orderSeq: number;
let payments: Map<string, Pay>;
let notifiedOrders: Array<{ id: string; tokenId: string; paymentAfterSec: number }>;
let debits: Array<{ orderId: string; tokenId: string; amount: number; email: string; contact: string }>;
let cancels: Array<{ customerId: string; tokenId: string }>;
let debitThrows: boolean;
let tokenStatus: string;
let tokenFetchThrows: boolean;
let tokenFetches: number;
let d: svc.Deps;

beforeEach(() => {
  store = new MemoryStore();
  clock = Date.UTC(2026, 11, 13, 10, 0, 0);
  ids = 0;
  orderSeq = 0;
  payments = new Map();
  notifiedOrders = [];
  debits = [];
  cancels = [];
  debitThrows = false;
  tokenStatus = "confirmed";
  tokenFetchThrows = false;
  tokenFetches = 0;
  d = {
    store,
    gateway: {
      createOrder: async (i) => ({ id: `order_${++orderSeq}`, amount: i.amount, currency: i.currency }),
      fetchPayment: async (id) => {
        const p = payments.get(id);
        if (!p) throw new Error("not found");
        return p;
      },
      createCustomer: async () => ({ id: "cust_1" }),
      createMandateOrder: async (i) => {
        assert.equal(i.frequency, "daily");
        assert.equal(i.maxAmount, PRICE_PAISE);
        return { id: `order_${++orderSeq}`, amount: i.amount, currency: i.currency };
      },
      createNotifiedOrder: async (i) => {
        const id = `order_${++orderSeq}`;
        notifiedOrders.push({ id, tokenId: i.tokenId, paymentAfterSec: i.paymentAfterSec });
        return { id, amount: i.amount, currency: i.currency };
      },
      createRecurringPayment: async (i) => {
        if (debitThrows) throw new Error("timeout");
        debits.push({ orderId: i.orderId, tokenId: i.tokenId, amount: i.amount, email: i.email, contact: i.contact });
        return { paymentId: `pay_${i.orderId}` };
      },
      fetchTokenStatus: async () => {
        tokenFetches++;
        if (tokenFetchThrows) throw new Error("timeout");
        return tokenStatus;
      },
      cancelToken: async (customerId, tokenId) => {
        cancels.push({ customerId, tokenId });
        return { status: "cancellation_initiated" };
      },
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

const sig = (o: string, p: string) => createHmac("sha256", KEY_SECRET).update(`${o}|${p}`).digest("hex");
const whSig = (b: string) => createHmac("sha256", WEBHOOK_SECRET).update(b).digest("hex");
let evt = 0;
async function webhook(event: string, payload: object) {
  const body = JSON.stringify({ event, payload });
  return svc.handleWebhook(d, body, whSig(body), `evt_${++evt}`);
}
const tokenHook = (ev: string, tokenId = "token_1") =>
  webhook(`token.${ev}`, { token: { entity: { id: tokenId } } });
const notifHook = (orderId: string, ev = "delivered") =>
  webhook(`order.notification.${ev}`, { notification: { entity: { order_id: orderId, status: ev } } });
const payHook = (ev: string, p: Pay) => webhook(ev, { payment: { entity: p } });

const mandate = (uid = "uidA") => store.doc<MandateDoc>(C.mandates, uid)!;
const ent = (uid = "uidA") => store.doc<EntitlementDoc>(C.entitlements, uid)!;
const lastRenewal = (uid = "uidA") => store.doc<RenewalDoc>(C.renewals, mandate(uid).lastRenewalId!)!;

/** Signs in, sets up and pays the ₹69 mandate authorisation, bank confirms. */
async function withActiveMandate(uid = "uidA", confirm = true) {
  const { sessionId } = await svc.startSession(d, uid);
  const o = await autopay.createMandateOrder(d, uid, sessionId, { name: "Driver One", email: "d@example.com" });
  const p: Pay = {
    id: `pay_${o.orderId}`, order_id: o.orderId, amount: PRICE_PAISE, currency: "INR",
    status: "captured", token_id: "token_1", customer_id: "cust_1",
    email: "d@example.com", contact: "+919999999999",
  };
  payments.set(p.id, p);
  const v = await svc.verifyCheckout(d, uid, sessionId, { orderId: o.orderId, paymentId: p.id, signature: sig(o.orderId, p.id) });
  assert.equal(v.granted, true);
  if (confirm) await tokenHook("confirmed");
  return { uid, sessionId, authOrderId: o.orderId };
}

/** Runs the scheduler and delivers the pre-debit notification. */
async function notifyRenewal() {
  await autopay.runAutopayRenewals(d);
  const order = notifiedOrders.at(-1)!;
  assert.equal((await notifHook(order.id)).result, "notified");
  return order;
}

describe("UPI AutoPay mandate set-up", () => {
  test("₹69 authorisation payment grants 24h and links a daily mandate; bank confirmation activates it", async () => {
    const { uid } = await withActiveMandate("uidA", false);
    assert.equal(ent(uid).expiresAt, clock + PERIOD_MS);
    assert.equal(mandate(uid).status, "authorizing");
    assert.equal(mandate(uid).tokenId, "token_1");
    assert.equal(mandate(uid).frequency, "daily");
    await tokenHook("confirmed");
    assert.equal(mandate(uid).status, "active");
  });

  test("token.confirmed arriving before the payment is linked is not lost", async () => {
    assert.equal((await tokenHook("confirmed")).result, "token_event_stored");
    const { uid } = await withActiveMandate("uidA", false);
    assert.equal(mandate(uid).status, "active");
  });

  test("failed registration marks the mandate rejected and grants nothing", async () => {
    const { sessionId } = await svc.startSession(d, "uidA");
    const o = await autopay.createMandateOrder(d, "uidA", sessionId, {});
    const p: Pay = { id: "pay_x", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "failed", error_description: "declined" };
    await payHook("payment.failed", p);
    assert.equal(mandate().status, "rejected");
    assert.equal(store.doc(C.entitlements, "uidA"), null);
  });

  test("set-up refused while access is active, and while a mandate already exists", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await assert.rejects(autopay.createMandateOrder(d, uid, sessionId, {}), { message: "already_active" });
    clock = ent(uid).expiresAt;
    await assert.rejects(autopay.createMandateOrder(d, uid, sessionId, {}), { message: "mandate_exists" });
  });

  test("no session or a revoked session cannot set up, cancel or read status", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await svc.startSession(d, uid); // another device takes over
    await assert.rejects(autopay.createMandateOrder(d, uid, sessionId, {}), { message: "session_revoked" });
    await assert.rejects(autopay.cancelMandate(d, uid, sessionId), { message: "session_revoked" });
    await assert.rejects(autopay.cancelMandate(d, uid, undefined), { message: "no_session" });
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.entitled, false);
    assert.equal(st.mandate, null);
    assert.equal(st.subscription.expiresAt, null);
    assert.deepEqual(st.history, []); // nothing about the account leaks
  });
});

describe("UPI AutoPay renewals", () => {
  test("notification first, debit only after expiry AND 24h notice, access from verified capture", async () => {
    const { uid, sessionId } = await withActiveMandate();
    const expiry = ent(uid).expiresAt;
    const order = await notifyRenewal();
    assert.equal(order.tokenId, "token_1");
    assert.ok(order.paymentAfterSec * 1000 >= expiry, "payment_after never before expiry");
    const r = lastRenewal(uid);
    assert.equal(r.status, "notified");
    assert.equal(r.earliestDebitAt, Math.max(expiry, clock + PDN_MIN_NOTICE_MS));

    clock = expiry - MIN; // still inside the paid period
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0, "never charged before the current access expires");

    clock = r.earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 1);
    assert.deepEqual(debits[0], {
      orderId: order.id, tokenId: "token_1", amount: PRICE_PAISE,
      email: "d@example.com", contact: "+919999999999",
    });
    assert.equal(lastRenewal(uid).status, "debit_pending");
    // Submitted but not captured: no access yet.
    assert.equal((await svc.getEntitlement(d, uid, sessionId)).entitled, false);

    clock += 2 * HOUR; // bank confirms later
    const p: Pay = { id: `pay_${order.id}`, order_id: order.id, amount: PRICE_PAISE, currency: "INR", status: "captured", token_id: "token_1" };
    assert.equal((await payHook("payment.captured", p)).result, "granted");
    assert.equal(ent(uid).expiresAt, clock + PERIOD_MS, "24h from the verified capture");
    assert.equal(lastRenewal(uid).status, "captured");
    // Duplicate capture events never extend twice.
    assert.equal((await payHook("order.paid", p)).result, "already_granted");
    assert.equal(ent(uid).expiresAt, clock + PERIOD_MS);
  });

  test("exactly one renewal per period, however often the scheduler runs", async () => {
    await withActiveMandate();
    await autopay.runAutopayRenewals(d);
    await autopay.runAutopayRenewals(d);
    clock += 3 * HOUR;
    await autopay.runAutopayRenewals(d);
    assert.equal(notifiedOrders.length, 1);
  });

  test("no debit when the notification failed", async () => {
    const { uid } = await withActiveMandate();
    await autopay.runAutopayRenewals(d);
    assert.equal((await notifHook(notifiedOrders[0].id, "failed")).result, "notification_failed");
    clock = ent(uid).expiresAt + 2 * PDN_MIN_NOTICE_MS;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
    const st = await autopay.getSubscriptionStatus(d, uid, store.doc<{ activeSessionId: string }>(C.users, uid)!.activeSessionId);
    assert.equal(st.renewal!.status, "notification_failed");
    assert.equal(st.manualPayment.allowed, true);
  });

  test("failed debit: shown as failed, never retried for that period, manual payment offered", async () => {
    const { uid, sessionId } = await withActiveMandate();
    const order = await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    await payHook("payment.failed", { id: `pay_${order.id}`, order_id: order.id, amount: PRICE_PAISE, currency: "INR", status: "failed", error_description: "Insufficient balance" });
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.entitled, false);
    assert.equal(st.renewal!.status, "failed");
    assert.equal(st.renewal!.failureReason, "Insufficient balance");
    assert.equal(st.manualPayment.allowed, true);
    clock += 6 * HOUR;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 1);
    assert.equal(notifiedOrders.length, 1);
  });

  test("manual payment while the notified renewal waits: debit skipped, no second charge", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await notifyRenewal();
    clock = ent(uid).expiresAt + 10 * MIN; // expired, debit not submitted yet
    const o = await svc.createOrder(d, uid, sessionId);
    const p: Pay = { id: "pay_manual", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" };
    payments.set(p.id, p);
    await svc.verifyCheckout(d, uid, sessionId, { orderId: o.orderId, paymentId: p.id, signature: sig(o.orderId, p.id) });
    assert.equal(ent(uid).expiresAt, clock + PERIOD_MS, "manual: 24h from verified payment");
    clock = Math.max(clock, lastRenewal(uid).earliestDebitAt!);
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
    const skipped = store.all<RenewalDoc>(C.renewals).find((r) => r.status === "skipped")!;
    assert.equal(skipped.failureReason, "already_renewed");
    // AutoPay continues for the new period.
    assert.equal(notifiedOrders.length, 2);
  });

  test("manual payment while a debit is pending needs explicit consent; the later capture queues, never lost", async () => {
    const { uid, sessionId } = await withActiveMandate();
    const order = await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    await assert.rejects(svc.createOrder(d, uid, sessionId), { message: "autopay_debit_in_progress" });
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.manualPayment.autopayDebitPending, true);
    const o = await svc.createOrder(d, uid, sessionId, { allowWhileAutopayPending: true });
    payments.set("pay_m", { id: "pay_m", order_id: o.orderId, amount: PRICE_PAISE, currency: "INR", status: "captured" });
    await svc.verifyCheckout(d, uid, sessionId, { orderId: o.orderId, paymentId: "pay_m", signature: sig(o.orderId, "pay_m") });
    const manualEnd = ent(uid).expiresAt;
    clock += HOUR;
    await payHook("payment.captured", { id: `pay_${order.id}`, order_id: order.id, amount: PRICE_PAISE, currency: "INR", status: "captured" });
    assert.equal(ent(uid).expiresAt, manualEnd + PERIOD_MS);
  });

  test("ambiguous debit error is recorded and never retried automatically", async () => {
    const { uid } = await withActiveMandate();
    await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    debitThrows = true;
    await autopay.runAutopayRenewals(d);
    assert.equal(lastRenewal(uid).status, "error");
    debitThrows = false;
    clock += HOUR;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
  });

  test("paused mandate: due debit skipped", async () => {
    const { uid } = await withActiveMandate();
    await notifyRenewal();
    await tokenHook("paused");
    clock = lastRenewal(uid).earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
    assert.equal(lastRenewal(uid).failureReason, "mandate_paused");
    await tokenHook("confirmed"); // customer resumed
    assert.equal(mandate(uid).status, "active");
  });

  test("mandate revoked at Razorpay but its webhook not yet received: no debit", async () => {
    const { uid } = await withActiveMandate();
    await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    tokenStatus = "cancelled"; // revoked in the UPI app; token.cancelled not delivered yet
    await autopay.runAutopayRenewals(d);
    assert.equal(tokenFetches, 1);
    assert.equal(debits.length, 0);
    assert.equal(lastRenewal(uid).status, "skipped");
    assert.equal(lastRenewal(uid).failureReason, "token_cancelled");
    clock += HOUR;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
  });

  test("token status unavailable: no debit, recorded as error, never retried for the period", async () => {
    const { uid } = await withActiveMandate();
    await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    tokenFetchThrows = true;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
    assert.equal(lastRenewal(uid).failureReason, "token_status_unavailable");
    tokenFetchThrows = false;
    clock += HOUR;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
  });

  test("confirmed token at Razorpay is checked once, then debited", async () => {
    const { uid } = await withActiveMandate();
    await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    assert.equal(tokenFetches, 1);
    assert.equal(debits.length, 1);
    assert.equal(lastRenewal(uid).status, "debit_pending");
  });

  test("notification webhook racing ahead of order creation asks Razorpay to retry", async () => {
    const r = await notifHook("order_unknown");
    assert.equal(r.httpStatus, 503);
  });
});

describe("UPI AutoPay cancellation", () => {
  test("cancel stops future debits; late confirmed event cannot revive it", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await autopay.runAutopayRenewals(d);
    const res = await autopay.cancelMandate(d, uid, sessionId);
    assert.deepEqual(res, { status: "cancel_requested", debitInProgress: false });
    assert.deepEqual(cancels, [{ customerId: "cust_1", tokenId: "token_1" }]);
    assert.equal(lastRenewal(uid).status, "skipped");
    await tokenHook("confirmed");
    assert.equal(mandate(uid).status, "cancel_requested");
    await tokenHook("cancelled");
    assert.equal(mandate(uid).status, "cancelled");
    await tokenHook("confirmed");
    assert.equal(mandate(uid).status, "cancelled");
    clock = ent(uid).expiresAt + 2 * PDN_MIN_NOTICE_MS;
    await autopay.runAutopayRenewals(d);
    assert.equal(debits.length, 0);
    // Access already paid for is kept until its expiry (checked before expiry).
  });

  test("cancel keeps the current paid period", async () => {
    const { uid, sessionId } = await withActiveMandate();
    const expiry = ent(uid).expiresAt;
    await autopay.cancelMandate(d, uid, sessionId);
    assert.equal((await autopay.getSubscriptionStatus(d, uid, sessionId)).entitled, true);
    assert.equal(ent(uid).expiresAt, expiry);
  });

  test("cancel while a debit is already submitted reports it honestly", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await notifyRenewal();
    clock = lastRenewal(uid).earliestDebitAt!;
    await autopay.runAutopayRenewals(d);
    const res = await autopay.cancelMandate(d, uid, sessionId);
    assert.equal(res.debitInProgress, true);
  });

  test("cancel before Razorpay reports the mandate token is refused (nothing to cancel yet)", async () => {
    const { sessionId } = await svc.startSession(d, "uidA");
    await autopay.createMandateOrder(d, "uidA", sessionId, {});
    await assert.rejects(autopay.cancelMandate(d, "uidA", sessionId), { message: "mandate_not_ready" });
  });
});

describe("subscription status", () => {
  test("status shows expiry, mandate and next renewal; manual blocked while active", async () => {
    const { uid, sessionId } = await withActiveMandate();
    await notifyRenewal();
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.entitled, true);
    assert.equal(st.priceInr, 69);
    assert.equal(st.testMode, true);
    assert.equal(st.subscription.expiresAt, ent(uid).expiresAt);
    assert.equal(st.mandate!.status, "active");
    assert.equal(st.renewal!.status, "notified");
    assert.ok(st.renewal!.earliestDebitAt! >= st.subscription.expiresAt!);
    assert.deepEqual(st.manualPayment, { allowed: false, blockedReason: "already_active", autopayDebitPending: false });
    // Payment history: the verified ₹69 mandate authorisation, newest first.
    assert.equal(st.history.length, 1);
    assert.equal(st.history[0].kind, "mandate_auth");
    assert.equal(st.history[0].amountInr, 69);
    assert.equal(st.history[0].status, "captured");
    assert.equal(st.history[0].verified, true);
    assert.equal(st.history[0].periodEnd, st.subscription.expiresAt);
  });

  test("history lists only this user's attempted payments, unverified ones marked", async () => {
    const { uid, sessionId } = await withActiveMandate();
    const other = await svc.startSession(d, "uidOther");
    await svc.createOrder(d, "uidOther", other.sessionId); // never checked out
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.history.length, 1);
    const st2 = await autopay.getSubscriptionStatus(d, "uidOther", other.sessionId);
    assert.deepEqual(st2.history, []); // created-only orders are not payments
  });

  test("expired subscription reported as expired and not entitled", async () => {
    const { uid, sessionId } = await withActiveMandate();
    clock = ent(uid).expiresAt;
    const st = await autopay.getSubscriptionStatus(d, uid, sessionId);
    assert.equal(st.entitled, false);
    assert.equal(st.reason, "expired");
    assert.equal(st.subscription.status, "expired");
  });
});
