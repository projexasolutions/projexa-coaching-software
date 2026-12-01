# Finance reminder dispatch synchronization design

**Status:** Design checkpoint — not implemented or verified  
**Date:** 2026-12-02  
**Scope:** Serialize invoice payment verification with the final provider side effect for finance DUE/OVERDUE reminders.

## Evidence

- `FinanceController.verifyPayment` locks the pending payment and then the invoice row using `FOR UPDATE` before it changes `paid_amount` and `status`.
- `FinanceInvoiceReminderPreflightService` reads the tenant/invoice/student/contact snapshot in a read-only preparation transaction, which ends before the external send.
- `WhatsAppDispatchWorker` performs a final policy/preflight and claim-token check, but neither check is held across the provider side effect.
- `MetaWhatsAppCloudApiClient.sendTemplate` uses a 10-second request timeout and a 5-second connection timeout.
- A payment may therefore commit after final preflight and before/during the provider request. Claim-token fencing protects queue ownership, not invoice/payment ordering.

## Candidate boundary

Use a dedicated Spring service (not self-invocation inside the worker) for the finance final-send path:

1. Start a bounded read-write transaction.
2. Lock the tenant-scoped invoice row with `SELECT ... FOR UPDATE`.
3. Re-run preparation/preflight inside this transaction so the balance, status, tenant-local reminder date/offset, recipient linkage, settings, template approval/mapping and consent are read after the lock is acquired.
4. Lock and verify the claimed WhatsApp message row/token before the side effect; a stale/cancelled claim must suppress send.
5. Invoke the provider within this transaction, using the existing bounded 10-second send timeout.
6. Return a result; persist the queue transition after the boundary returns. Ambiguous outcomes remain dead-lettered and are never automatically retried.

The invoice lock is the serialization point shared with `FinanceController.verifyPayment`. If payment verification obtains the invoice lock first, the worker waits and then suppresses a paid/ineligible invoice. If the worker obtains it first, the reminder send is ordered before payment verification; payment verification waits for the bounded send transaction to finish. The lock is per invoice, so unrelated invoices remain independent.

## Operational guardrails to implement/test

- Keep the worker default-disabled and the finance queue guard closed until the tests pass.
- Bound the provider request and transaction duration; do not introduce unbounded network waits.
- Handle invoice-lock acquisition timeout by deferring/retrying the claimed message without sending.
- Ensure the worker never retries an ambiguous provider outcome.
- Preserve tenant scoping and claim-token fencing.
- Avoid nested/self-invoked transaction methods; the boundary must be a separate proxied bean.
- Do not add a migration unless test evidence shows a durable reservation table is necessary. This candidate design uses the existing invoice row lock.

## PostgreSQL concurrency test matrix

1. Payment verification locks/updates the invoice first; the finance dispatch waits, then suppresses the paid invoice.
2. Dispatch locks an unpaid invoice first; a mock provider send completes; payment verification waits and then proceeds.
3. Partial payment committed before dispatch; preflight refreshes the remaining balance and sends only refreshed variables.
4. Provider retryable response; lock releases and queue retry remains bounded.
5. Provider ambiguous timeout/transport outcome; dead-letter and no automatic retry.
6. Claim token/status mismatch while waiting; send suppressed.
7. Invoice-lock timeout; no provider call and bounded deferral.
8. Tenant mismatch; invoice lock/preflight never reads or sends across tenants.

## Limitations

This candidate boundary serializes payment verification and the finance provider send, but it does **not** yet serialize consent opt-out, tenant suspension, settings disable, or template changes with the provider side effect. Those cancellation races remain separately documented and must not be described as eliminated. No code, schema, or live provider change has been made from this design checkpoint.
