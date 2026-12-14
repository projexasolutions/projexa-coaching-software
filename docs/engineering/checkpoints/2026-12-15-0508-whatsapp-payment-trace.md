# Engineering checkpoint — 2026-12-15 05:08 IST

## Repository state
- GitHub branch search confirms `audit/continuous-bugfix-loop-2026-11` exists.
- Comparison against `feat/phase-1-auth-access`: 1,224 commits ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- This run used read-only GitHub inspection plus this checkpoint file. No application source, tests, dependencies, or migrations were changed.

## WhatsApp payment-confirmation trace
Inspected the current branch versions of:
- `services/api/src/main/java/com/projexa/coaching/automation/service/AutomationExecutionService.java` (blob `5c71c314844febd17ba83576ca43460e0026a255`)
- `services/api/src/main/java/com/projexa/coaching/whatsapp/WhatsAppMessageQueueService.java` (blob `7efeb1aad3352981f999a2dc08b4750da2e00985`)
- `services/api/src/main/java/com/projexa/coaching/whatsapp/WhatsAppMessageClaimService.java` (blob `5d8b4e5f28e38d49f40fd4ef5fbbb0806368e757`)
- `services/api/src/main/java/com/projexa/coaching/whatsapp/WhatsAppDispatchWorker.java` (blob `1766dda530ae9bbfa8f85ae4ace4549c5d89bf00`)
- `services/api/src/main/java/com/projexa/coaching/whatsapp/FinanceInvoiceReminderFinalSendService.java` (blob `6faf82fc00f78f8a4fa878dbf2fb2bd4cb5b0b8e`)
- `services/api/src/main/java/com/projexa/coaching/finance/reminders/FinanceInvoiceReminderQueueGuard.java` (blob `073f834d8dea060aaae6f75d818bc058d4feadb4`)
- `services/api/src/test/java/com/projexa/coaching/whatsapp/WhatsAppMessageQueueServiceTest.java`

### Confirmed gap
- `AutomationExecutionService.enqueueWhatsAppTemplate()` extracts `ReminderMetadata` (DUE/OVERDUE) and `AssignmentMetadata` (homework), then builds an `EnqueueRequest` with invoice/reminder and homework linkage only.
- `WhatsAppMessageQueueService.EnqueueRequest`, INSERT/LOOKUP SQL, and idempotency comparison carry invoice/reminder, recipient-owner, and homework fields; no payment or receipt identity.
- `WhatsAppMessageClaimService.CLAIM_SQL` and `ClaimedMessage` likewise propagate invoice/reminder and homework fields only.
- `FinanceInvoiceReminderFinalSendService.sendAny()` is the shared final-send boundary. It locks tenant, settings, template, consent, optional invoice, homework lifecycle, and queue claim; there is no payment/receipt-specific lock/revalidation path.
- Queue tests cover invoice and homework metadata/idempotency but no payment/receipt contract.
- This is a missing typed integration contract. It is not evidence that an incorrect payment receipt was sent.

### Important non-defect clarification
`FinanceInvoiceReminderQueueGuard.assertQueueAllowed(payload)` is called before enqueue, but the guard only blocks payloads whose `reminderKind` is `DUE` or `OVERDUE`. It does not by itself block a payment-confirmation event that carries no reminderKind. Do not report this guard as a blanket WhatsApp block.

## Safe implementation sequence
1. Confirm the authoritative payment-confirmed event payload and receipt lookup semantics at the same pinned branch head.
2. Introduce a strict immutable payment/receipt metadata contract. Require payment ID, invoice ID, student ID, receipt number, and exact amount; resolve receipt ID from authoritative tenant-scoped storage if the event does not contain it. Reject incomplete linkage and mixed payment/reminder/homework linkage.
3. Verify recipient student/guardian identity against the event student.
4. Extend migration, queue INSERT/LOOKUP/idempotency, claim SQL/DTO, and all constructors/call sites atomically.
5. Extend the shared final-send transaction to lock and re-read payment, invoice, student and receipt under tenant scope; require successful payment, exact receipt/payment relationship, exact amount and current recipient/consent/template authorization. Establish lock order against Finance payment writers before implementation.
6. Add PostgreSQL tests for duplicate outbox events, same idempotency key with a different payment, partial/failed/reversed payment, receipt mismatch, cross-tenant tuple, changed guardian and consent revocation.
7. Run Maven/PostgreSQL tests and exact-SHA push/PR CI before marking the milestone verified.

## Existing protections to preserve
- Worker is disabled by default (`app.whatsapp.dispatch.enabled:false`).
- Ambiguous provider outcomes go to manual review/dead-letter; never blindly retry.
- Existing invoice and homework final-send checks, recipient consent advisory lock, template approval, tenant/settings locks, claim fencing, and rate-limit reservation remain in force.
- `FinanceInvoiceReminderQueueGuard` continues to fail closed for DUE/OVERDUE reminders until their balance revalidation path is implemented.

## Verification and limitations
- Source files above were fetched from the target branch; blob SHAs recorded for reproducibility.
- Branch comparison is exact: 1,224 ahead / 0 behind.
- No tests/build/CI were run in this read-only implementation diagnosis.
- No live Meta credentials, approved templates, webhook registration, or delivery were verified.
- Meta's current webhook guidance requires validating `X-Hub-Signature-256` as HMAC-SHA256 over the raw payload and handling retries/duplicates. Reference: https://developers.facebook.com/docs/graph-api/webhooks/getting-started/ (accessed 2026-12-15).

## Safety
No merge, rebase, force-push, base mutation, destructive migration, production database access, data deletion, secret modification, live Meta request, provider send, or worker activation. Remote GitHub operations do not access local checkout or local uncommitted changes.
