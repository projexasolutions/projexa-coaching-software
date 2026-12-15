# WhatsApp payment-confirmation boundary — 2026-12-15 17:08 IST

## Scope
Fresh remote source audit of Finance payment verification and WhatsApp queue → claim → shared final-send. No application files changed.

## Source evidence
- Queue: `WhatsAppMessageQueueService.java`, blob `7efeb1aad3352981f999a2dc08b4750da2e00985`. Enqueue request, INSERT, LOOKUP and idempotency comparison include invoice reminder and homework assignment linkage; payment/receipt identity is absent.
- Preflight: `FinanceInvoiceReminderPreflightService.java`, blob `14243e9a8c7bc5b793439e872b52aed267a36dbf`. This is already implemented and wired. It revalidates reminder eligibility, live balance, reminder date/offset, active student and current recipient linkage, and refreshes invoice-derived template variables.
- Preparation: `WhatsAppDispatchPreparationService.java`, blob `1898effce37e71507fd41b49a0c5dbc5d6ba9f6d`. Calls invoice preflight during dispatch preparation.
- Final-send: `FinanceInvoiceReminderFinalSendService.java`, blob `6faf82fc00f78f8a4fa878dbf2fb2bd4cb5b0b8e`. Locks tenant/settings/template/consent, optional invoice, homework linkage and claim, then repeats preparation before provider send. Invoice locking serializes reminder send against payment verification.
- Finance controller: `FinanceController.java`, blob `2acb9112a43c10d0e993da413c3d615029a1fc5f`. Successful verification locks payment then invoice, checks current balance, marks payment SUCCESS, updates invoice balance, ensures receipt, and publishes `finance.payment.confirmed` with payment/invoice/student/amount/receipt/balance fields. SUCCESS replay returns existing receipt without republishing.
- Queue schema: V42 blob `377b1290958a3267d1ce5c795d8820c19017e460`; later metadata constraints must be checked alongside it before any additive migration.

## Confirmed gap
Invoice reminder preflight is not payment confirmation validation. The current queue/claim metadata has no payment ID or receipt identity. Invoice linkage currently means reminder metadata; incomplete reminder metadata is denied. Template parameters must never be treated as proof of a payment or receipt.

## Safe implementation requirements
1. Preserve existing reminder metadata all-or-none validation and paid-invoice suppression.
2. Define a separate typed payment-confirmation metadata contract, with an explicit purpose discriminator and payment/receipt identity.
3. Enumerate every payment and receipt writer, FK/unique constraint, and transaction lock order. Finance verification currently locks payment before invoice; final-send must use a compatible deterministic order without weakening the reminder path.
4. Propagate payment metadata through queue insert/lookup/idempotency, claim SQL/DTO and final-send.
5. Under tenant-scoped locks, verify payment SUCCESS, payment↔invoice, invoice↔student and receipt↔payment consistency; reject failed/pending/reversed/partial-invalid states, cross-tenant references, mismatched receipt and stale recipient/guardian/consent.
6. Add PostgreSQL regression tests for duplicate payment/event, partial/reversed payment, receipt mismatch, cross-tenant IDs, guardian change and opt-out race.
7. Add only forward-only additive migration after schema preflight. No backfill or deletion without a separate reviewed plan.

## Verification
- Branch: `audit/continuous-bugfix-loop-2026-11`; head before docs update `109fdfb3ec5ea360eb3df04cb3727bb1b6434cbe`; 1,238 ahead / 0 behind `feat/phase-1-auth-access`; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Push CI run 49520820843 for exact head `109fdfb3ec5ea360eb3df04cb3727bb1b6434cbe`: completed success.
- Remote source reads and source blob IDs verified. No local Maven/PostgreSQL/frontend execution and no new application tests in this run.

## Status
Payment confirmation: **in progress / not verified**. Invoice reminder preflight: **implemented in source; preserve it**. Meta live connection, approved templates, live webhook registration and message delivery are not claimed. Official Meta webhook reference: https://developers.facebook.com/docs/graph-api/webhooks/getting-started/ (checked 2026-12-15).

## Safety
Documentation-only. No merge, rebase, force-push, destructive migration, production DB access, data deletion, secret modification, live Meta request, provider send or worker activation. Remote GitHub access does not modify local uncommitted work.
