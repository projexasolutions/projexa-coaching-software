# Finance reminder dispatch synchronization design

**Status:** M7b-5 implementation verified in CI #925–#928; finance queue guard remains closed  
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


## Implementation checkpoint — 2026-12-02

The candidate invoice-lock boundary is now implemented on the audit branch:

- `FinanceInvoiceReminderFinalSendService` is a separate proxied Spring bean with a 12-second transaction timeout and a configurable PostgreSQL lock timeout (default 2 seconds).
- It locks the invoice by `tenant_id + invoice_id`, then locks the queue message by `message_id + tenant_id + PROCESSING + claim_token`.
- It reruns dispatch preparation after the invoice lock, reserves tenant rate capacity only after the locks are acquired, and calls the Meta client inside the bounded transaction.
- The worker routes invoice-linked claims through this service. Lock contention defers the claim for 15 seconds and restores the attempt count; stale claim ownership suppresses the send.
- The final claim-row lock also requires the persisted `invoice_id`, `reminder_kind`, `reminder_date` and `days_overdue` to match the claimed snapshot. A changed invoice linkage is treated as a lost claim and suppresses send.
- Rate-limit reservation occurs only after invoice and message locks. Lock contention in the invoice, message or rate-reservation lock path is deferred without consuming a provider attempt.

- Added PostgreSQL tests for payment-first suppression, dispatch-first serialization, stale claim token, and lock timeout, plus worker and deferral tests.

**Verification:** CI #925 (push), #926 (PR), #927 (push with invoice-linkage regression) and #928 (PR) passed static checks, API Maven/PostgreSQL tests, frontend unit tests and frontend production build. CI #919/#920 also passed after the constructor correction.

**Still not solved by this invoice lock:** consent opt-out, tenant suspension, settings disable, template approval/mapping changes, and student/guardian contact-linkage changes can still race the external request. Those require additional coordinated locks or a cancellation barrier with deterministic lock ordering and dedicated PostgreSQL tests.

**Operational caution:** the provider HTTP request executes while an invoice row lock and database transaction are held. The HTTP timeout is 10 seconds, transaction timeout 12 seconds, and lock acquisition timeout is bounded; nevertheless, connection-pool and throughput impact must be assessed before any operational enablement.

The finance queue guard remains fail-closed, the worker remains default-disabled, and no live Meta delivery is claimed.


## Consent synchronization checkpoint — 2026-12-02

The finance final-send transaction now takes the same tenant/recipient-hash PostgreSQL advisory transaction lock as `WhatsAppConsentService.optIn/optOut`, before it reruns the final policy/preflight. PostgreSQL regressions verify:

1. A committed opt-out is observed by final preflight and suppresses the provider request.
2. If the finance send owns the recipient lock first, a concurrent opt-out waits until the bounded provider request finishes and the transaction releases the lock.

CI #945/#946 passed the API/PostgreSQL tests, static checks, frontend unit tests and production build.

**Important scope boundary:** this consent serialization currently applies only to invoice-linked finance reminder sends routed through this service. Non-finance WhatsApp messages still use the legacy worker path and do not hold the shared consent lock across the provider call. Tenant suspension, settings disable, template state and student/guardian contact-linkage changes also remain separate races. The finance queue guard stays closed and the worker remains default-disabled.

## M7b-6b — shared final-send state synchronization (2026-12-02)

The final-send transaction is now shared by finance and non-finance WhatsApp claims in the production worker.

**Lock order and coordination**
- Tenant lifecycle row FOR SHARE, requiring ACTIVE.
- Tenant settings row FOR SHARE, requiring enabled + CONNECTED.
- Exact tenant/template/language row FOR SHARE, requiring provider status APPROVED.
- Tenant + recipient-hash transaction advisory lock shared with consent opt-in/opt-out.
- Optional invoice row FOR UPDATE for invoice-linked reminders.
- Queue message row FOR UPDATE, verifying PROCESSING status, claim token and null-safe invoice/reminder metadata.

Settings save/test-connection and template registration/mapping/provider-status persistence use FOR UPDATE locks. Template-list network pagination remains outside database locks; the provider status update transaction locks template rows in stable order before applying results. This avoids holding template locks across up to five HTTP pages, but Meta-side status changes before the next sync remain a freshness limitation.

**Bounded execution**
- Lock timeout defaults to 2 seconds, configurable 50–5000 ms.
- New property: app.whatsapp.dispatch.final-send-lock-timeout-ms; old app.whatsapp.dispatch.finance-lock-timeout-ms remains a fallback.
- Final-send transaction timeout: 16 seconds.
- Meta send request timeout: 10 seconds.
- Lock contention defers the fenced claim 15 seconds, restores the attempt count and does not reserve rate capacity or call Meta.

**Regression coverage added**
- Non-finance opt-out waits for an in-flight provider request.
- Inactive tenant, disabled settings and paused template suppress before preparation/rate reservation/provider send.
- Tenant suspension, settings disable and template pause wait for an in-flight bounded provider request.
- Existing finance payment-first/dispatch-first, consent opt-out, changed invoice linkage, stale claim token and lock-timeout tests remain.

**Verification:** CI #969 passed static checks while API and web jobs were still in progress at the last observation. The final timeout/provider-fetch lock-scope commits need a fresh CI result; no pass is claimed yet.

**Limitations:** non-finance student/guardian contact-linkage changes are not locked or revalidated against the current relationship; Meta-side template status can change before sync; provider HTTP remains inside a bounded database transaction and needs realistic load/connection-pool assessment. Payment-confirmation messages are not covered by the DUE/OVERDUE invoice linkage/preflight.

Finance DUE/OVERDUE queue guard remains fail-closed, worker default-disabled, no live Meta send, no migration or secret change.


## 2026-12-02 — Recipient ownership final-send boundary (M7b-6c)

The final-send transaction now uses persisted recipient ownership metadata. For `STUDENT`, it locks the tenant-scoped active student row and compares the current phone to the prepared recipient. For `PRIMARY_GUARDIAN`, it locks the active student, the current primary `student_parents` row, and the tenant-scoped parent row, then verifies the parent ID and current phone. Finance reminders with `PAYLOAD_PATH` derive the invoice student and accept only the current student phone or current primary guardian phone.

V53 adds a tenant key to `student_parents`, composite tenant FKs, one-primary-guardian uniqueness, and owner metadata/FKs on `whatsapp_messages`. Existing queue rows are marked `LEGACY_UNVERIFIED` and are suppressed rather than sent. Claim fencing and idempotency now include owner metadata.

PostgreSQL tests verify changed/inactive student, changed primary guardian, changed guardian phone, student-phone update waiting during provider request, and cross-tenant relationship rejection. Fresh-schema migration tests assert V53. CI #46809803760 and #46809810016 passed all jobs.

The migration is forward-only and does not delete records. It aborts on existing cross-tenant student-parent links or multiple primary guardians; run the diagnostic queries in `BUGFIX_AUDIT.md` before deployment. Production migration and live Meta delivery remain unverified. Next: add guardian-link concurrency and WhatsApp message owner-FK tests.

## Guardian relationship lock verification — M7b-6d (2026-12-02)

- Added a PostgreSQL test that starts a primary-guardian final send and holds the mocked provider request open. A concurrent update replacing `student_parents.parent_id` is asserted to wait until the provider request and final-send transaction finish.
- Added a PostgreSQL test asserting the V53 WhatsApp message owner composite FKs reject cross-tenant student and parent owner references.
- Test commit: `79d7d3b8c6b29110b1d95f9df25beaa11a50ae6e`.
- CI #1156 was still running at the last check: static passed; API and web jobs pending.
- The relationship mutation is performed directly in the integration test because no dedicated parent/student-parent management controller or service exists in the active source tree. Any future mutation endpoint must retain the lock order student -> student_parents primary link -> parent and must be tested against concurrent final sends.

### Guardian relationship regression verification — 2026-12-02

- The initial guardian-link replacement and cross-tenant message-owner FK tests passed push CI #1156 and PR CI #1157 (static, API/PostgreSQL and web).
- Follow-up test commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` now verifies an actual PostgreSQL lock wait through `pg_stat_activity` and `pg_blocking_pids`. This avoids a false-positive based only on a delayed future. Fresh CI is pending.
