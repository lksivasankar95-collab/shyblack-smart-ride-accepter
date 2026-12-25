/**
 * UNIT tests: Expense Tracker trial and UPI autopay (core/expense.ts).
 * Razorpay is a fake gateway per mode; no real credentials or payments.
 */
import assert from "node:assert/strict";
import { beforeEach, describe, test } from "node:test";

import {
  deviceHash, EC, emailHash, ExpenseError, handleExpense, normalizeEmail, PLANS,
  type AccountDoc, type ExpenseDeps, type RemoteSubscription, type SubscriptionDoc,
} from "../src/core/expense";
import type { PaymentMode } from "../src/core/mode";
import { MemoryStore } from "../src/core/store";

const DAY = 86400000;
const T0 = Date.parse("2026-12-25T06:00:00Z");
const PHONE = "a1b2c3d4e5f60718";
const USER = { uid: "u1", email: "ravi.kumar@gmail.com" };
type Remote = RemoteSubscription & { mode: PaymentMode; startAtSec: number | null; expireBySec: number; planId: string; cycles: number };

let store: MemoryStore;
let clock: number;
let remote: Record<string, Remote>;
let plans: Array<{ mode: PaymentMode; period: string; amount: number }>;
let cancels: Array<[string, boolean]>;
let removed: string[];
let cancelFails: boolean;
let fetchFails: boolean;
let fetches: number;
let d: ExpenseDeps;

beforeEach(() => {
  store = new MemoryStore();
  clock = T0;
  remote = {};
  plans = [];
  cancels = [];
  removed = [];
  cancelFails = false;
  fetchFails = false;
  fetches = 0;
  d = {
    store,
    normalMode: "live",
    now: () => clock,
    warn: () => undefined,
    removeLogin: async (uid) => { removed.push(uid); },
    gateway: (mode) => ({
      createPlan: async ({ period, amount }) => { plans.push({ mode, period, amount }); return `plan_${mode}_${period}`; },
      createSubscription: async (i) => {
        const id = `sub_${Object.keys(remote).length}`;
        remote[id] = { mode, status: "created", paidCount: 0, currentStart: null, currentEnd: null, ...i };
        return { id, shortUrl: `https://rzp.io/i/${id}` };
      },
      getSubscription: async (id) => {
        fetches++;
        assert.equal(remote[id].mode, mode, "asked with the other mode's keys");
        if (fetchFails) throw new ExpenseError("unavailable", "razorpay_error");
        return remote[id];
      },
      cancelSubscription: async (id, atEnd) => {
        assert.equal(remote[id].mode, mode, "cancelled with the other mode's keys");
        if (cancelFails) throw new ExpenseError("unavailable", "razorpay_error");
        cancels.push([id, atEnd]);
        if (!atEnd) remote[id].status = "cancelled";
      },
    }),
  };
});

type Out = Record<string, unknown> & { state: string; ends: number; until: number };
const ask = (data: Record<string, unknown>, who = USER) => handleExpense(d, who, { device: PHONE, ...data }) as Promise<Out>;
const charge = (id: string, from: number, to: number, paidCount = 1) =>
  Object.assign(remote[id], { status: "active", paidCount, currentStart: from / 1000, currentEnd: to / 1000 });
const lapse = async () => { await ask({ action: "status" }); clock += 8 * DAY; };
const fails = (p: Promise<unknown>, message: string) => assert.rejects(p, (e: Error) => e.message === message);

describe("expense tracker trial", () => {
  test("gives 7 days, then locks", async () => {
    assert.equal((await ask({ action: "status" })).state, "trial");
    clock += 7 * DAY - 1000;
    assert.equal((await ask({ action: "status" })).state, "trial");
    clock += 2000;
    assert.equal((await ask({ action: "status" })).state, "expired");
  });

  test("one inbox gets one trial, however the address is written", async () => {
    await lapse();
    for (const email of ["RaviKumar@gmail.com", "ravi.kumar+new@googlemail.com", "r.a.v.i.kumar@gmail.com"]) {
      assert.equal((await ask({ action: "status", device: "another-phone-1" }, { uid: "u2", email })).state, "expired");
    }
    assert.equal(normalizeEmail("a.b+x@yahoo.com"), "a.b@yahoo.com");
  });

  test("one phone gets one trial, whichever email is used", async () => {
    await ask({ action: "status" });
    const second = await ask({ action: "status" }, { uid: "u2", email: "new@gmail.com" });
    assert.equal(second.state, "expired");
    assert.equal(second.trialBlocked, true);
    assert.equal((await ask({ action: "status", device: "another-phone-1" }, { uid: "u3", email: "third@gmail.com" })).state, "trial");
  });

  test("a new email without a phone id gets no trial, and can still get one later", async () => {
    await fails(ask({ action: "status", device: undefined }), "no_device");
    assert.equal(store.all(EC.accounts).length, 0);
    assert.equal((await ask({ action: "status" })).state, "trial");
    assert.equal(deviceHash("x"), null);
    assert.ok(!JSON.stringify(store.all(EC.devices)).includes(PHONE));
  });
});

describe("expense tracker autopay", () => {
  for (const plan of ["monthly", "yearly"] as const) {
    test(`${plan}: price and plan come from the server, made once`, async () => {
      await lapse();
      const { url } = await ask({ action: "checkout", plan, amount: 1 });
      assert.equal(url, "https://rzp.io/i/sub_0");
      assert.deepEqual(plans, [{ mode: "live", period: plan, amount: plan === "yearly" ? 99900 : 9900 }]);
      assert.equal(remote.sub_0.cycles, PLANS[plan].cycles);
      assert.equal(remote.sub_0.startAtSec, null);
      assert.equal(remote.sub_0.expireBySec, clock / 1000 + 3600);
      clock += 2 * DAY;
      await ask({ action: "checkout", plan });
      assert.equal(plans.length, 1);
    });
  }

  test("rejects unknown plans and actions", async () => {
    await fails(ask({ action: "checkout", plan: "toString" }), "bad_plan");
    await fails(ask({ action: "nope" }), "bad_action");
  });

  test("opens only after Razorpay has charged", async () => {
    await lapse();
    await ask({ action: "checkout", plan: "monthly" });
    assert.equal((await ask({ action: "sync" })).state, "expired");
    remote.sub_0.status = "authenticated";
    assert.equal((await ask({ action: "sync" })).state, "expired");
    charge("sub_0", clock, clock + 30 * DAY);
    const paid = await ask({ action: "status" });
    assert.deepEqual([paid.state, paid.autopay, paid.plan, paid.ends], ["paid", true, "monthly", clock + 30 * DAY]);
  });

  test("paying during the trial keeps the free days", async () => {
    await ask({ action: "checkout", plan: "yearly" });
    assert.equal(remote.sub_0.startAtSec, (T0 + 7 * DAY) / 1000);
    remote.sub_0.status = "authenticated";
    const r = await ask({ action: "sync" });
    assert.deepEqual([r.state, r.autopay, r.ends], ["trial", true, T0 + 7 * DAY]);
  });

  test("a renewal is noticed without a webhook, counts once, and a late one gets a few days", async () => {
    await lapse();
    await ask({ action: "checkout", plan: "monthly" });
    const start = clock;
    charge("sub_0", start, start + 30 * DAY);
    await ask({ action: "sync" });
    fetches = 0;
    clock = start + 10 * DAY;
    await ask({ action: "status" });
    assert.equal(fetches, 0, "mid-cycle needs no question to Razorpay");
    clock = start + 31 * DAY;
    Object.assign(remote.sub_0, { status: "pending", currentStart: (start + 30 * DAY) / 1000, currentEnd: (start + 60 * DAY) / 1000 });
    const late = await ask({ action: "status" });
    assert.deepEqual([late.state, late.paymentFailed, late.ends], ["paid", true, start + 30 * DAY]);
    clock = start + 34 * DAY;
    assert.equal((await ask({ action: "status" })).state, "expired");
    charge("sub_0", start + 30 * DAY, start + 60 * DAY, 2);
    await ask({ action: "status" });
    const renewed = await ask({ action: "sync" });
    assert.deepEqual([renewed.state, renewed.ends], ["paid", start + 60 * DAY]);
  });

  test("status still answers when Razorpay is down", async () => {
    await ask({ action: "checkout", plan: "monthly" });
    fetchFails = true;
    assert.equal((await ask({ action: "status" })).state, "trial");
    await fails(ask({ action: "sync" }), "razorpay_error");
  });

  test("never makes two approvals", async () => {
    await lapse();
    const a = await ask({ action: "checkout", plan: "yearly" });
    assert.deepEqual(await ask({ action: "checkout", plan: "yearly" }), a);
    clock += 45 * 60 * 1000;
    assert.equal((await ask({ action: "checkout", plan: "yearly" })).url, "https://rzp.io/i/sub_1");
    assert.equal(remote.sub_0.status, "cancelled");
    await ask({ action: "checkout", plan: "monthly" });
    assert.equal(remote.sub_1.status, "cancelled");
    charge("sub_2", clock, clock + 30 * DAY);
    await fails(ask({ action: "checkout", plan: "yearly" }), "already_on");
  });

  test("cancelling keeps the paid days, then locks", async () => {
    await lapse();
    await ask({ action: "checkout", plan: "monthly" });
    const start = clock;
    charge("sub_0", start, start + 30 * DAY);
    const r = await ask({ action: "cancel_autopay" });
    assert.deepEqual([r.state, r.autopay, r.until], ["paid", false, start + 30 * DAY]);
    assert.deepEqual(cancels, [["sub_0", true]]);
    clock = start + 30 * DAY + 1000;
    assert.equal((await ask({ action: "status" })).state, "expired");
  });

  test("cancelling before the first payment keeps the free days", async () => {
    await ask({ action: "checkout", plan: "monthly" });
    remote.sub_0.status = "authenticated";
    const r = await ask({ action: "cancel_autopay" });
    assert.deepEqual([r.state, r.autopay], ["trial", false]);
    assert.deepEqual(cancels, [["sub_0", false]]);
  });
});

describe("expense tracker accounts", () => {
  test("deleting stops autopay first, or does not delete; no second trial after", async () => {
    await lapse();
    await ask({ action: "checkout", plan: "monthly" });
    charge("sub_0", clock, clock + DAY);
    cancelFails = true;
    await fails(ask({ action: "delete_account" }), "razorpay_error");
    assert.deepEqual(removed, []);
    cancelFails = false;
    await ask({ action: "delete_account" });
    assert.equal(remote.sub_0.status, "cancelled");
    assert.deepEqual(removed, ["u1"]);
    assert.ok(!JSON.stringify(store.all(EC.accounts)).includes("ravi"));
    clock += 2 * DAY;
    assert.equal((await ask({ action: "status" }, { uid: "u9", email: USER.email })).state, "expired");
  });

  test("everyone pays for real; only the console can make an admin", async () => {
    assert.equal((await ask({ action: "status", isAdmin: true, mode: "test" })).test, false);
    await ask({ action: "checkout", plan: "monthly", mode: "test", isAdmin: true });
    assert.equal(remote.sub_0.mode, "live");
    const hash = emailHash(USER.email);
    const doc = store.doc<AccountDoc>(EC.accounts, hash)!;
    await store.runTransaction(async (tx) => tx.set(EC.accounts, hash, { ...doc, isAdmin: true }));
    assert.equal((await ask({ action: "status" })).test, true);
    await ask({ action: "checkout", plan: "monthly" });
    assert.equal(remote.sub_1.mode, "test");
    assert.equal(remote.sub_0.status, "cancelled", "the live page was stopped with the live keys");
    charge("sub_1", clock, clock + 30 * DAY);
    await ask({ action: "sync" });
    assert.equal(store.doc<AccountDoc>(EC.accounts, hash)!.isAdmin, true);
  });

  test("never touches the ride app's records", async () => {
    await lapse();
    await ask({ action: "checkout", plan: "monthly" });
    charge("sub_0", clock, clock + 30 * DAY);
    await ask({ action: "sync" });
    await ask({ action: "cancel_autopay" });
    await ask({ action: "delete_account" });
    assert.deepEqual([...store.data.keys()].filter((c) => store.all(c).length > 0).sort(), Object.values(EC).sort());
    assert.equal(store.all<SubscriptionDoc>(EC.subscriptions).length, 1);
  });
});
