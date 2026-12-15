# Engineering audit checkpoint — 2026-12-15 08:08 IST

## Repository state
- Target: `audit/continuous-bugfix-loop-2026-11`
- Base: `feat/phase-1-auth-access`
- Verified branch head before this checkpoint: `f85e3bab7493effcbdcbd0287abfaa33b4042b05`
- Compare: 1,228 ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Branch is not protected according to the branch API response. No branch protection changes were made.
- Original/base branch and local checkout were not accessed. No merge, rebase, force update, secret, production data, migration or worker setting was changed.

## Correct source paths and fresh evidence
The WhatsApp package files are directly under `com/projexa/coaching/whatsapp/`, not a `whatsapp/service` or `whatsapp/worker` subdirectory.

Fetched at the verified head:
- `AutomationExecutionService.java` — blob `5c71c314844febd17ba83576ca43460e0026a255`
- `WhatsAppMessageQueueService.java` — blob `7efeb1aad3352981f999a2dc08b4750da2e00985`
- `WhatsAppMessageClaimService.java` — blob `5d8b4e5f28e38d49f40fd4ef5fbbb0806368e757`
- `WhatsAppDispatchWorker.java` — blob `1766dda530ae9bbfa8f85ae4ace4549c5d89bf00`
- `FinanceInvoiceReminderFinalSendService.java` — blob `6faf82fc00f78f8a4fa878dbf2fb2bd4cb5b0b8e`
- `FinanceController.java` — fetched and inspected at this head.
- `WhatsAppMessageQueueServiceTest.java` — blob `17ac88b9071d55bdac6e0cfac070f442086b5361`
- `WhatsAppMessagesPanel.tsx` — blob `cb8783bdd46f43a31a61227d59554287938a7315`
- `WhatsAppTemplatesPanel.tsx` — blob `258c232e1e6463a1a6ee62569f9139b1ece16683`
- `whatsapp-settings.spec.ts` — blob `af267cebc5cdb72424e073b79e294f99dce87f57`
- `SettingsController.java` — blob `4613e4fb1899668c0eb55d3b0b7cb59877cb4ff8`

## Confirmed payment-confirmation gap
- FinanceController's successful verification path creates/ensures a receipt and publishes `finance.payment.confirmed` with paymentId, invoiceId, studentId, amount, receiptNumber, paidAmount, remainingBalance, invoiceStatus and verifiedAt.
- `AutomationExecutionService.enqueueWhatsAppTemplate` extracts `ReminderMetadata` (DUE/OVERDUE) and `AssignmentMetadata` only. It does not extract payment/receipt identity.
- `WhatsAppMessageQueueService.EnqueueRequest`, INSERT/LOOKUP SQL, validation and idempotency comparison persist reminder, recipient-owner and assignment metadata, but no paymentId, receipt identity or verified amount.
- `WhatsAppMessageClaimService.CLAIM_SQL` and `ClaimedMessage` propagate those same existing metadata groups only.
- `FinanceInvoiceReminderFinalSendService.sendAny` is the shared production final-send boundary. It locks tenant/settings/template/consent, optional invoice, homework linkage, claim and recipient ownership, then prepares and sends. It has no payment-specific authoritative relationship check.
- Thus receipt text can be mapped from event parameters without final-send proving the exact successful payment-to-invoice-to-student-to-receipt relationship. This is an integrity gap; it is not evidence of an actual false receipt being sent.
- Keep payment confirmation separate from DUE/OVERDUE reminder metadata and do not weaken the invoice reminder guard.

## Additional frontend coverage found
- Message history panel implements tenant request fencing, loading/error/empty states, retry, refresh and cancellation only for pre-processing statuses. It intentionally hides recipient numbers and template payloads.
- Template panel implements tenant request fencing, provider sync, local metadata registration, variable mapping, preview and explicit messaging that the panel does not send.
- Playwright `whatsapp-settings.spec.ts` covers unauthenticated redirect, owner access and mocked API responses. Full test execution is not proven by source inspection alone.

## Migration inventory
The current tree contains migrations through V62. V51/V52 cover finance invoice reminder and WhatsApp invoice reminder metadata; V53 recipient-owner linkage; V54 homework assignment linkage; V55 homework reminder events; V56-V61 webhook/template/phone signals; V62 Attendance uniqueness. No V63 payment receipt dispatch migration exists in this tree snapshot. Do not reserve a migration number until current inventory is fetched again at implementation time.

## CI verification for pre-checkpoint head
GitHub Actions returned completed successful runs for exact commit `f85e3bab7493effcbdcbd0287abfaa33b4042b05`:
- Push: Projexa CI run #2228, https://github.com/projexasolutions/projexa-coaching-software/actions/runs/49440126336
- Pull request: Projexa CI run #2229, https://github.com/projexasolutions/projexa-coaching-software/actions/runs/49440133671
These runs validate that exact pre-checkpoint head, not the documentation-only commit created by this checkpoint. The workflow job details and actual test matrix were not inspected here.

## Official Meta webhook requirements rechecked
Meta's current Webhooks documentation states:
- GET subscription verification must validate the configured verify token and echo the challenge.
- POST event notifications carry `X-Hub-Signature-256`, computed with SHA-256 and the app secret over the payload; Meta recommends validating it.
- Notifications may be retried; handlers should deduplicate and return HTTPS 200 for accepted notifications.
Source: https://developers.facebook.com/docs/graph-api/webhooks/getting-started (accessed 2026-12-15).

## Status and next milestone
- Finance event producer: inspected.
- Automation/queue/claim/final-send: inspected; payment identity contract missing.
- WhatsApp settings/templates/history UI: source inspected; Playwright source inspected.
- Exact-head CI: push and PR runs succeeded for pre-checkpoint head.
- Payment receipt dispatch: **IN PROGRESS / NOT VERIFIED**.
- No application code or migration was changed in this run.

Next milestone: inspect all Finance payment/receipt writers and authoritative schema; design immutable typed payment metadata; propagate through queue, idempotency and claim; add a payment-specific final-send lock/revalidation branch; add PostgreSQL tests for partial/failed/reversed payments, duplicate/idempotency collision, receipt mismatch, wrong-tenant relationships, student/guardian changes and opt-out race; then audit history UI and run CI on the resulting application commit.
