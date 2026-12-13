# Rolling 24-hour AutoPay — Razorpay / NPCI feasibility

**Date:** 2026-12-13 · **Status:** NOT SUPPORTED as specified · **Implementation:** none (by owner instruction: no approximation)

## Requested model (owner, 2026-12-13)

1. Charge ₹69 automatically **when the current 24-hour entitlement expires**.
2. On success, immediately grant the next 24 hours from the verified payment time.
3. No fixed calendar-day schedule.
4. No recurring charge before the current entitlement expires.
5. Report precisely if Razorpay / UPI AutoPay cannot do this; no silent fallback.

## Verdict

| Requirement | Supported? | Evidence |
|---|---|---|
| Daily recurring via Razorpay **Subscriptions** | **No** | Plan `interval`: "For daily plans, the minimum value should be `7`." [R1] |
| Daily recurring via **UPI AutoPay** (Recurring Payments API) | Yes, as a mandate frequency | `token.frequency` values include `daily` [R2] |
| (1) Debit **at** the expiry moment | **No — not controllable** | Each debit needs a Pre-Debit Notification ≥ 24 h earlier [R3]. Coupled flow: Razorpay "debits the customer 25 hours after it is delivered" [R4]. Decoupled flow: merchant may create the payment only after ≥ 24 h since the PDN [R5], but the payment "may take 1 working day for confirmation" [R5]. Secondary sources report NPCI peak-hour blocks on AutoPay execution [N1]; the NPCI circular itself could not be retrieved, so this is **unverified**. |
| (2) Grant next 24 h from verified payment time | Yes | Grant on `payment.captured` webhook (already implemented server-side for one-time payments). |
| (3) No calendar-day schedule | **Unclear** | "NPCI allows only one successful debit on a token per billing cycle" and "Do not create subsequent payments on the last day of the cycle. This will cause the payment to fail." [R5] For a `daily` mandate every day is the last day of its cycle; how Razorpay applies this to daily mandates is **not stated**. |
| (4) No charge before expiry | Yes (decoupled flow) | Send the PDN during the active period; create the debit only after expiry. The PDN is a notice, not a charge. |
| Recovery from a failed renewal | **Poor** | Decoupled flow: "Razorpay does not retry, so retry the debit manually" [R6]; every debit needs a fresh ≥ 24 h PDN [R3], so a failed renewal means **≥ 24 h without paid access** (unless the driver pays once). |
| Card payments | **No** | Daily frequency exists only on UPI mandates; Subscriptions (cards) minimum is 7 days [R1]. |
| Prove timing in Test Mode | **No** | Test mode does not simulate the 24-hour PDN gap or the `created` state [R7]; only Live mode (not authorised) would show real timing. |

### Conclusion

The exact rolling model — *charge at expiry, then immediately continue* — cannot be guaranteed:
the debit time is not under the merchant's control (≥ 24 h notice, asynchronous confirmation up
to a working day, possible NPCI execution windows), so every renewal has an unavoidable gap of
unknown length, and a failed debit costs at least another 24 hours. These behaviours cannot be
proven in Test Mode. Nothing has been implemented for recurring billing.

## Questions to put to Razorpay support (written confirmation needed)

1. For a UPI AutoPay token with `frequency: daily`, what is the billing cycle boundary (calendar
   day IST, or 24 h from mandate creation)? Does "do not create subsequent payments on the last
   day of the cycle" make daily debits impossible?
2. In the decoupled flow, how precisely is a payment created at `payment_after` executed, and what
   NPCI execution windows apply to UPI AutoPay debits today?
3. Typical and worst-case time from subsequent-payment creation to `payment.captured` for daily
   mandates at ₹69.
4. Is the Recurring Payments (UPI AutoPay) product enabled on this account, and can the timing be
   exercised in Test Mode?

## Technically valid alternatives (each needs owner approval)

- **A. UPI AutoPay daily mandate, decoupled, "renew after expiry".** PDN sent during the active
  period; debit created at expiry; access resumes on capture. Accepts an unpredictable daily gap
  and ≥ 24 h outage after any failed debit. UPI only.
- **B. One-time ₹69 per 24 hours** (already implemented and tested in the backend). Any payment
  method, no mandate, manual renewal; gap only when the driver chooses.
- **C. A and B together**: mandate for UPI users, one-time for everyone else / as fallback.
- Weekly or monthly plans are **not** proposed: they change the commercial requirement.

## References

- [R1] Razorpay — Create a Plan (`interval`): https://razorpay.com/docs/api/payments/subscriptions/create-plan.md
- [R2] Razorpay — UPI recurring, Create authorization transaction (`token.frequency`): https://razorpay.com/docs/api/payments/recurring-payments/upi/create-authorization-transaction.md
- [R3] Razorpay — UPI recurring payments overview (Pre-Debit Notification ≥ 24 h): https://razorpay.com/docs/payments/recurring-payments/upi.md
- [R4] Razorpay — UPI recurring integration (coupled flow timing): https://razorpay.com/docs/payments/recurring-payments/upi/integrate.md
- [R5] Razorpay — Create subsequent payments (decoupled flow, 1-working-day confirmation, one debit per cycle, last-day rule): https://razorpay.com/docs/api/payments/recurring-payments/upi/create-subsequent-payments.md
- [R6] Razorpay — UPI recurring integration (decoupled flow retries): https://razorpay.com/docs/payments/recurring-payments/upi/integrate.md
- [R7] Razorpay — UPI recurring Test Mode limitations: https://razorpay.com/docs/payments/recurring-payments/upi/test-mode.md
- Razorpay — Subscriptions FAQs and supported methods: https://razorpay.com/docs/payments/subscriptions/faqs.md , https://razorpay.com/docs/payments/subscriptions/supported-payment-methods.md
- [N1] Secondary sources only (NPCI primary circular not retrieved): https://paymentsecuritypros.com/rbi-e-mandate-framework-2026/ , https://www.capaxe.com/blog/upi-autopay-rules-subscriptions , https://slackroid.com/blog/upi-autopay-mandate-on-a-website-india

## Decision (owner, 2026-12-13): Option C — UPI AutoPay + one-time fallback

Implemented in Test Mode (not deployed). The exact rolling model above is **not** promised;
the implementation follows Razorpay's decoupled UPI recurring flow:

- Set-up: a ₹69 authorization order (`method: upi`, `token.frequency: "daily"`,
  `token.max_amount: 6900`, `expire_at` +12 months). Razorpay Test Mode accepted this order
  (HTTP 200, status `created`, amount 6900) in a read/write probe on 2026-12-13; no payment
  was made. The verified ₹69 authorization payment buys the first 24 hours.
- Each later period: a pre-debit notification is requested as soon as the period is granted;
  the debit is created only when the period has ended **and** 24 hours have passed since
  delivery of the notification; access resumes on `payment.captured`, 24 hours from that
  moment. One attempt per period; failures and delays show the manual ₹69 option.
- Still unverified (Test Mode cannot show it; ask Razorpay in writing): the daily-mandate
  cycle boundary / "last day of the cycle" rule, exact execution timing after
  `payment_after`, and NPCI execution windows.

Details: `BACKEND_API.md`, `WEBHOOK_SETUP.md`, `SECURITY_AUDIT.md`, `IMPLEMENTATION_REPORT.md`.
