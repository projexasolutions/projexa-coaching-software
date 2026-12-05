# WhatsApp Homework Due-Soon Reminder — Controlled Pilot Runbook

**Status:** Implemented behind default-disabled gates. No production migration, live Meta send, approved-template verification or tenant pilot is claimed.

## 1. Preconditions

Before enabling any tenant:

- Apply V55 only through the normal reviewed release/migration process in a staging environment first. V55 is additive; it creates a reminder idempotency ledger and tenant-safe foreign keys. Do not run migrations manually against production.
- Complete Meta Business verification and WhatsApp Business Account (WABA) setup.
- Register and verify the business phone number; obtain the phone-number ID and a production-grade system-user access token with the minimum required WhatsApp permissions.
- Configure the Meta app webhook callback, verify token and app secret. Validate webhook signatures before accepting delivery status updates.
- Create and obtain Meta approval for the exact template name, language and category used by the automation. Verify each placeholder and language against the provider-approved template.
- Configure the tenant's encrypted WhatsApp credentials through the WhatsApp Settings UI. Never put access tokens, app secrets, verify tokens or encryption keys in source control, issue comments, screenshots or logs.
- Publish the applicable privacy notice and obtain explicit, recorded WhatsApp opt-in from the intended student or guardian. Store opt-in timestamp and source. Respect revocation immediately; do not infer consent from an existing phone number or general account registration.
- Verify the recipient phone is valid E.164 and belongs to the selected student or current primary guardian.

## 2. Feature gates

The following defaults are intentionally false:

- WHATSAPP_DISPATCH_ENABLED=false — global outbound worker gate.
- HOMEWORK_REMINDERS_ENABLED=false — homework scheduler gate.
- HOMEWORK_REMINDERS_POLL_MS=300000 — five-minute poll interval.
- HOMEWORK_REMINDERS_LEAD_TIME_MINUTES=1440 — 24-hour lead time.

The scheduler requires both enable flags and an active tenant-scoped automation rule containing SEND_WHATSAPP_TEMPLATE. It does not create or activate rules. Enabling these flags is a production change and requires an approved release and pilot authorization.

## 3. Tenant-scoped rule configuration

In Automation Center, create a rule for the pilot tenant:

- Trigger event: homework.assignment.due_soon
- Action: SEND_WHATSAPP_TEMPLATE
- Student ID payload path: studentId
- Recipient mode: PRIMARY_GUARDIAN_PHONE only when the primary guardian has opted in; otherwise use STUDENT_PHONE only when the student has opted in.
- Template name and language: exact values matching the provider-approved Meta template.
- Example logical variable mapping:
  {
    "student_name": "student.name",
    "due_at": "dueAt"
  }

Do not activate a rule until the approved template, recipient ownership and consent are verified. The event payload deliberately contains no phone number or marks/grades.

## 4. Scheduler and final-send behavior

- Polls active tenants every five minutes.
- Uses each tenant's IANA timezone and the tenant-local wall-clock assignment dueAt.
- Default lead time is 1,440 minutes (24 hours).
- Enqueues only from 09:00 inclusive to 20:00 exclusive in the tenant's local time.
- Processes at most 500 pending student/assignment candidates per tenant per tick.
- Requires an active batch, active student and active enrollment.
- Skips students whose submission is SUBMITTED, GRADED or LATE; PENDING remains eligible.
- A durable V55 ledger deduplicates tenant/assignment/batch/student/offset/dueAt snapshots.
- The shared final-send transaction rechecks tenant/settings, approved template, consent, current recipient ownership/contact, assignment/batch/dueAt, active enrollment and submission status. It cancels stale, already-submitted or past-due messages before provider send.
- DueAt is a tenant-local wall-clock TIMESTAMP. Nonexistent DST spring-gap times that are already past are skipped. Repeated scheduler ticks are deduplicated by the ledger.

## 5. Staging verification

Before a pilot, verify:

1. V55 migrates cleanly from the current schema and all composite FKs/indexes exist.
2. Both feature flags remain false during baseline tests.
3. A mock-provider run creates exactly one message per eligible student and assignment snapshot.
4. Duplicate scheduler ticks/outbox deliveries do not duplicate messages.
5. Submission-first suppresses the message.
6. Dispatch-first holds the assignment lock; a concurrent submission waits until the bounded provider request finishes.
7. Due-date change, batch move, assignment deletion, inactive enrollment, inactive student, guardian replacement, phone change and opt-out all suppress stale sends.
8. Invalid number/template, paused/rejected template, tenant suspension, settings disable, provider timeout and rate-limit conditions fail closed.
9. Delivery/read/failure webhooks are signature-validated, tenant-mapped and deduplicated.
10. Browser UI loading, empty, error, retry, preview, test and activation controls are checked with a non-production tenant.

The current CI verifies PostgreSQL migration, ledger/outbox behavior, mock queue integration, recipient ownership, consent and final-send concurrency. It does not prove a live Meta connection, template approval or delivery.

## 6. Controlled pilot and rollback

- Start with one explicitly approved staging/pilot tenant. Other tenants have no active due-soon rule, so the scheduler will not emit for them.
- Monitor outbox lag, queue age, cancellations, consent denials, provider failures, rate limits and webhook status transitions.
- To stop new homework reminder events, set HOMEWORK_REMINDERS_ENABLED=false.
- To stop all outbound WhatsApp worker sends, set WHATSAPP_DISPATCH_ENABLED=false.
- Deactivate the pilot rule using the supported UI. Do not delete ledger rows, message history or production data. Use a supported cancellation workflow for already queued messages.
- Keep finance DUE/OVERDUE reminder queueing fail-closed until its separate guard is explicitly reviewed.

## 7. Outstanding external evidence

- Meta Business/WABA verification and production phone-number registration.
- Production system-user token and app-secret configuration in the secret manager.
- Provider-approved template and language confirmation.
- Live connection test and a controlled, consented delivery test.
- Production migration approval and deployment record for V55.


## Template synchronization safety

A successful complete provider sync is authoritative for previously approved local templates. If a previously APPROVED template is not returned, or its returned component metadata is invalid, local status is changed to PAUSED so final-send fails closed. A local PENDING_SYNC template that has not yet been created in Meta remains PENDING_SYNC. If the provider request fails or pagination is incomplete, local template statuses are not changed.

