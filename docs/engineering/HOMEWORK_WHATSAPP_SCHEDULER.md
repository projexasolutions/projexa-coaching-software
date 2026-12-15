# Homework WhatsApp Due-Soon Scheduler — Engineering Design

**Status:** Implemented behind default-disabled gates; scheduler push/PR CI passed; UI helper PR CI passed.  
**Scope:** Outbound homework due-soon reminders only. No inbox/conversation work.

## 1. Existing infrastructure

The implementation should reuse, not duplicate:

- FinanceInvoiceReminderScheduler for the tenant-aware scheduled-tick pattern and injected Clock tests.
- FinanceInvoiceReminderEventService for transactional ledger insertion plus domain event publication.
- JdbcDomainEventPublisher for inserting outbox_events in the caller's transaction.
- OutboxPublisher for RabbitMQ confirms, claim fencing, retry/backoff and stale-claim recovery.
- AutomationExecutionService and the existing SEND_WHATSAPP_TEMPLATE action.
- V54 assignment linkage and the shared final-send revalidation boundary.

The existing scheduler scans active tenants, resolves each tenant's IANA timezone, and uses an idempotent event service. The outbox publisher already provides durable publication/retry behavior.

## 2. Proposed event contract

Event type: homework.assignment.due_soon

One event per active student/enrollment, with payload:

- assignmentId
- batchId
- studentId
- dueAt (tenant-local wall-clock snapshot from the assignment row)
- reminderOffsetMinutes
- scheduledAt (tenant-local scheduler time)

Do not include marks, submission content, private teacher notes or unnecessary student data.

The existing automation rule selects STUDENT_PHONE or PRIMARY_GUARDIAN_PHONE and maps approved template variables. The event's assignment/student IDs must be carried into the queue as V54 linkage; final-send independently revalidates the assignment, active batch, active student/enrollment, current contact, consent, tenant/settings and approved template.

## 3. Scheduler behavior

- Poll on the existing five-minute scheduled-tick cadence.
- Iterate only ACTIVE tenants and parse their IANA timezone; skip and log invalid zones without stopping other tenants.
- Use an injected Clock for deterministic tests.
- Default lead time proposal: 1,440 tenant-local minutes (24 hours), configurable per tenant only after settings validation is implemented.
- Candidate assignments must be in an ACTIVE batch, have a future dueAt, and be within the configured lead-time window.
- Fan out only to students with ACTIVE enrollment in that tenant/batch and ACTIVE student status.
- Use a tenant-local send window (proposed 09:00–20:00). If an assignment becomes due before the next permitted window, skip rather than send after the due time.
- Scheduler reads are advisory; final-send row locks and snapshot comparisons are authoritative.

Assignment dueAt is currently stored as a timestamp without time zone and is treated as tenant-local wall time. Offset arithmetic must remain in that local-time domain. DST gap/overlap behavior must be explicitly documented and tested for non-India tenant zones before enabling multi-region use.

## 4. Durable idempotency ledger

Proposed forward-only V55 table: homework_reminder_events.

Fields:

- event_id (UUID primary key)
- tenant_id
- assignment_id snapshot
- batch_id snapshot
- student_id
- reminder_offset_minutes
- assignment_due_at snapshot
- created_at

Unique key: (tenant_id, assignment_id, batch_id, student_id, reminder_offset_minutes, assignment_due_at).

Add tenant/student integrity and suitable batch integrity without deleting historical event evidence. The assignment ID/batch/dueAt values are immutable event snapshots; final-send's V54 FK linkage is the live lifecycle guard.

The event service must, in one transaction:
1. Validate tenant, assignment/student/batch snapshot.
2. Confirm an active automation rule exists for the event type.
3. Insert the unique ledger row with ON CONFLICT DO NOTHING.
4. If inserted, publish the domain event through JdbcDomainEventPublisher.
5. Roll back the ledger if outbox insertion fails.

No direct RabbitMQ publish and no provider call from the scheduler.

## 5. Reschedule, cancellation and stale state

- Due-date change: a new dueAt snapshot produces a new ledger key/event. Old queued messages fail V54 dueAt comparison and are cancelled.
- Batch move: V54's BEFORE UPDATE trigger clears queued assignment linkage; old messages are cancelled. The new batch/student fan-out gets a different ledger key.
- Assignment deletion: V54 FK clears assignment/batch IDs; retained dueAt snapshot causes final-send to reject the old message.
- Student deactivation or enrollment removal/reassignment: final-send returns HOMEWORK_ENROLLMENT_INACTIVE.
- Consent revocation, tenant suspension, settings disable or template rejection: existing final-send policy denies the send.
- Queue/outbox failure: source ledger and outbox write share a transaction; failed publication remains subject to the existing outbox retry policy.

## 6. Required tests before activation

- Tenant timezone and send-window boundaries.
- Invalid tenant timezone isolation.
- Offset window, delayed scheduler tick and dueAt already passed.
- Multiple students in a batch, inactive student/enrollment exclusion, and already-submitted homework suppression.
- Duplicate scheduler ticks and duplicate outbox delivery.
- Ledger rollback when outbox insertion fails.
- Due-date change creates a new snapshot; old queued message is suppressed.
- Submission-before-dispatch suppression and submission-vs-provider-send lock ordering.
- A queued reminder whose assignment due time has already passed is cancelled before provider dispatch.
- Batch move/deletion and V54 FK/trigger behavior.
- Payment/attendance events unaffected by homework metadata discriminator.
- Student/guardian consent, phone change and owner linkage revalidated at final-send.
- Provider failure, rate limit, queue retry and disabled rule.
- Frontend automation builder preview/activate/loading/error states.

## 7. Rollout gates

- Add V55 only after a reviewed schema/constraint design and fresh PostgreSQL migration tests.
- Add scheduler behind a default-disabled feature flag.
- Add event rule examples to the UI only after scheduler tests pass.
- Keep the WhatsApp worker default-disabled and finance reminder guard fail-closed until the global tenant/settings/template/consent/recipient safety matrix is complete.
- Live Meta verification requires an approved Meta Business account, WABA, phone number ID, access token, approved template and a controlled recipient test. Never store or print secrets in documentation.


## 8. Implementation checkpoint — 2026-12-02

- V55 implements the durable ledger described above. Assignment identity is intentionally retained as a snapshot without an assignment FK; the service and V54 final-send boundary validate live assignment state.
- HOMEWORK_REMINDERS_ENABLED and WHATSAPP_DISPATCH_ENABLED must both be true before the scheduler accesses the database. Both default false.
- The scheduler only emits when an active automation rule contains SEND_WHATSAPP_TEMPLATE; it never creates or activates rules.
- The event service validates and locks the current assignment/batch and student/enrollment before ledger insertion. Ledger plus outbox publication share one transaction.
- CI verification is pending. No production migration or provider send has occurred.


## 9. Submission and deadline safety correction — 2026-12-02

- Candidate selection and the transactional reminder event service exclude students whose assignment submission is SUBMITTED, GRADED or LATE. PENDING remains eligible.
- The shared final-send boundary rechecks the submission row under FOR SHARE after locking the student and active enrollment. A completed submission is denied as HOMEWORK_ALREADY_SUBMITTED before rate reservation/provider call.
- Existing Portal submission and teacher grading paths lock the assignment first. The final-send path also locks assignment first, then owner/enrollment and submission, preserving the source lock order. A submission insert racing with a provider request waits behind the assignment lock; submission-first is observed and suppresses the reminder.
- Final-send now also rejects a queued due-soon reminder after the assignment dueAt has passed in the tenant's IANA timezone. A null dueAt remains valid for non-deadline assignment notifications.
- PostgreSQL tests cover submitted suppression, past-due suppression and submission-insert-vs-provider-send serialization.


## 10. CI and rollout checkpoint — 2026-12-02

- Scheduler, V55 and event service: push CI #46838892957 and PR CI #46838902665 passed all three jobs.
- Final-send submission/deadline safety tests are included in those passing API/PostgreSQL jobs.
- Automation Center trigger/mapping helper update: PR CI #46839035496 passed all jobs. Push CI #46839027125 had API still running at last check.
- Use WHATSAPP_HOMEWORK_REMINDER_RUNBOOK.md for prerequisites and controlled rollout. All feature flags remain default-disabled.

