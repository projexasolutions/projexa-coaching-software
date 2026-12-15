# Engineering checkpoint — 2026-12-15 19:08 IST

## Repository
- Branch: `audit/continuous-bugfix-loop-2026-11`
- Head before this documentation commit: `f8639e5b085fb48cb5c920094fe858c3b9ddbcc0`
- Base: `feat/phase-1-auth-access`
- Ahead/behind: 1,241 / 0

## CI run #2253
Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/49541997929
- API Maven tests: passed.
- Frontend unit tests, E2E and build: passed.
- Static source/migration checks: passed.
- Authenticated browser tenant-isolation job: failed before browser assertions because Maven Central returned HTTP 429 while resolving Spring Boot Maven plugin 3.5.6 dependencies. Treat as transient dependency-resolution failure, not as a tenant-isolation test assertion result.

## Source evidence
- Finance payment verification publishes `finance.payment.confirmed` with payment, invoice, student, amount, receipt and balance fields after transactionally updating payment/invoice and ensuring receipt.
- Successful payment replay returns the existing receipt without publishing a duplicate event.
- WhatsApp queue request/INSERT/LOOKUP and worker claim SQL/DTO still lack payment/receipt identity.
- Production worker uses shared `sendAny` final-send. Existing invoice reminder and homework metadata contracts must not be weakened.
- Payment verification lock order is payment → invoice. Shared final-send locks tenant/settings/template/consent then optional invoice and claim. Establish a global lock order and concurrent PostgreSQL proof before adding payment-row locks; no deadlock is claimed until reproduced.
- OutboxPublisher has fenced claims, publisher confirms, lease recovery and cautious handling of ambiguous confirms; preserve these semantics.

## Next milestone
1. Enumerate receipt writers, constraints and consumers.
2. Trace finance event registration to WhatsApp action.
3. Design and test deterministic lock ordering.
4. Implement payment receipt metadata across event mapping, queue, idempotency, claim and final-send.
5. Add PostgreSQL regression tests for duplicates, partial/reversed payment, receipt mismatch, tenant mismatch, recipient change and consent revocation.
6. Run full exact-head CI.

No application code or migration changed in this checkpoint. No live Meta credentials, approved templates or delivery claimed.
