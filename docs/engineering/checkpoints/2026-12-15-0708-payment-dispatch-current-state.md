# Payment-confirmation dispatch audit — 2026-12-15 07:08 IST

## Scope and repository state

- Target branch: `audit/continuous-bugfix-loop-2026-11`
- Base: `feat/phase-1-auth-access`
- GitHub compare re-run during this checkpoint: 1,227 commits ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- The branch exists. The current comparison response did not expose the branch-head SHA; no commit SHA is inferred from prior assistant messages.
- No original/base branch changes, merges, rebases, force updates, production data, secrets, migrations, or worker configuration were touched.

## Fresh source evidence

Fetched from the target branch:

- `AutomationExecutionService.java` blob `5c71c314844febd17ba83576ca43460e0026a255`
- `WhatsAppMessageQueueService.java` blob `7efeb1aad3352981f999a2dc08b4750da2e00985`
- `WhatsAppDispatchWorker.java` blob `1766dda530ae9bbfa8f85ae4ace4549c5d89bf00`
- `FinanceInvoiceReminderFinalSendService.java` blob `6faf82fc00f78f8a4fa878dbf2fb2bd4cb5b0b8e`
- `docs/engineering/FINANCE_WHATSAPP_DISPATCH_BOUNDARY.md` blob `816194cd95d891dd6c35b1f7f17ba8c6e1ab421d`
- `docs/engineering/WHATSAPP_ROADMAP.md` blob `ef83c902308afa46245b34274866c860d4142c63`

The WhatsApp queue service is under package `com.projexa.coaching.whatsapp`, not a `whatsapp/service` subdirectory. Earlier path assumptions using that subdirectory are invalid.

## Confirmed contract gap

1. `AutomationExecutionService.enqueueWhatsAppTemplate` extracts only:
   - `ReminderMetadata` when `reminderKind` is present and is DUE/OVERDUE;
   - `AssignmentMetadata` when `assignmentId` is present.
2. It constructs `EnqueueRequest` with invoice reminder fields and homework assignment fields. There is no payment/receipt metadata type or extraction path.
3. `WhatsAppMessageQueueService.EnqueueRequest`, INSERT_SQL, LOOKUP_SQL and `matches` include invoice/reminder, recipient ownership and homework linkage, but no payment ID, receipt ID/number, or verified amount.
4. `WhatsAppMessageClaimService.ClaimedMessage` and claim SQL likewise carry invoice/reminder and homework linkage only.
5. `FinanceInvoiceReminderFinalSendService.sendLocked` locks tenant, settings, template, recipient consent, optional invoice, optional homework assignment, claim and recipient ownership. Its comment explicitly makes invoice linkage optional for general WhatsApp actions. There is no payment/receipt-specific lock or authoritative payment-to-invoice-to-student-to-receipt verification.
6. Consequently, a generic SEND_WHATSAPP_TEMPLATE action can render payment/receipt values from event parameter mappings, but those values are not independently bound to an authoritative payment record at final-send. Do not treat rendered text as proof of payment.

This is a missing authorization/integrity contract, not evidence that a false receipt was actually sent.

## Important existing behavior

- Production worker is gated by `app.whatsapp.dispatch.enabled:false`.
- The production worker routes claims through `FinanceInvoiceReminderFinalSendService.sendAny`.
- That boundary uses a bounded transaction, row/advisory locks, fresh preparation, claim fencing and rate reservation before the provider call.
- Invoice-linked reminder synchronization is already implemented. Do not alter its queue guard or weaken its locking.
- Ambiguous provider outcomes are not blindly retried.
- The existing queue request supports invoice/reminder and homework linkage; payment linkage must be a separate typed contract, not overloaded into reminder metadata.

## Implementation requirements before marking verified

- Add immutable payment-confirmation metadata with payment ID, invoice ID, student ID, receipt identity and expected paid amount; derive/validate these from the trusted Finance event, not user-editable template text.
- Extend queue schema, insert/lookup/idempotency, claim SQL and claimed record consistently. Keep tenant composite keys and forward-only migration semantics.
- Add a payment-specific final-send branch that locks in deterministic order and verifies tenant/payment/invoice/student/receipt relationships and successful payment state from authoritative rows. Reconcile exact partial-payment/receipt semantics from the actual Finance schema and writers first.
- Ensure the payment-confirmation action does not accidentally pass invoice ID through the DUE/OVERDUE reminder validator.
- Preserve consent, settings, approved-template, recipient ownership, claim fencing, rate limits and ambiguous-outcome handling.
- Add PostgreSQL tests for duplicate event/idempotency collision, partial payment, failed/reversed payment, receipt mismatch, wrong-tenant linkage, payment/invoice/student mismatch, guardian change, opt-out race, stale claim and provider ambiguity.
- Audit frontend message history and status rendering after the backend contract is stable.

## Verification and limitations

- Branch comparison and source retrieval succeeded.
- This run did not modify application code, migration, tests, settings, credentials, or worker state.
- Maven/PostgreSQL/frontend tests and exact-head CI were not run because no code changed and the branch-head SHA was not exposed by the compare response.
- The main `BUGFIX_AUDIT.md` already has a large historical append-only log. This checkpoint is a focused supplemental record; it does not replace that log or claim the milestone complete.
- Status: **IN PROGRESS / NOT VERIFIED**.
