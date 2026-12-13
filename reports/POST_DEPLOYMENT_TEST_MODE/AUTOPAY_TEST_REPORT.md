# UPI AutoPay — Test Mode

Model: ₹69 daily UPI mandate (decoupled flow). Each debit happens only after the current period ends
**and** at least 24h after the pre-debit notification. A manual ₹69 payment is the fallback.

| Item | Status | Evidence |
|---|---|---|
| Mandate set-up, linking, confirmation and rejection logic | PASS (UNIT) | Backend tests "₹69 authorisation payment grants 24h and links a daily mandate…", "failed registration…", "token.confirmed arriving before…" |
| Renewal: notify, then debit after expiry and 24h notice; one renewal per period; no retry on failure | PASS (UNIT) | 8 backend renewal tests |
| Cancellation keeps the paid period; a late event cannot revive the mandate | PASS (UNIT) | 4 backend cancel tests |
| Scheduler runs in production | PASS (REAL BACKEND) | `autopayRenewals` every 5 min: 0 notifications, 0 debits (no mandates yet) |
| Test Mode mandate creation backend → Razorpay | PASS (REAL BACKEND, earlier probe) | Mandate-style order created via the API (no payment) |
| Mandate set-up on the phone with Razorpay Test Mode | **NOT TESTED** | Needs the owner's Test Mode checkout and UPI AutoPay enabled on the account |
| Status transitions from real webhooks (`token.*`) | **NOT TESTED** | Needs the Dashboard webhook |
| Cancellation against Razorpay | **NOT TESTED** | Needs a confirmed test mandate |
| Renewal notification and debit against Razorpay | **NOT TESTED** | Test Mode only simulates these; in Test Mode pre-debit notifications always succeed |
| Real bank debit or a real daily renewal | **NOT VERIFIED; cannot be verified in Test Mode** | Needs Live Mode with real money, which is not approved |
