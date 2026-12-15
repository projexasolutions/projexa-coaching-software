# Projexa Coaching OS — WhatsApp automation roadmap

## Current implementation snapshot — 2026-12-13

- **M1 settings/provider foundation:** tenant-scoped settings, encrypted credentials, restricted access, official Meta Cloud API abstraction and mocked connection checks are implemented and CI-verified. Live Meta account setup and provider delivery remain external blockers.
- **M2 outbound dispatch:** persisted queue, claim fencing, idempotency, retry/backoff, rate limits, cancellation, dead-letter handling and shared final-send transaction are implemented. The worker remains default-disabled.
- **M3 templates/consent:** tenant-scoped template sync, provider approval/variable validation, component parsing, explicit opt-in/revocation and final-send consent synchronization are implemented.
- **M4 webhooks:** V56 delivery receipts, V57 inbound STOP/UNSUBSCRIBE and V58 monotonic template-status callbacks are verified in CI #1285/#1286, #1303 and #1326/#1327 respectively.
- **M5 automation action:** SEND_WHATSAPP_TEMPLATE uses the existing Automation Engine and durable queue. Homework assignment and results publication events have been exercised through a mocked queue; no live provider send is claimed.
- **M6 attendance/finance:** attendance and finance source events are mapped. Finance payment-confirmation WhatsApp message linkage and live receipt/balance preflight remain pending.
- **M7 finance due/overdue:** tenant-local producer/outbox is implemented and verified, but the finance DUE/OVERDUE queue guard remains fail-closed.
- **M7b shared final-send:** tenant, settings, template, consent, invoice-reminder payment/balance suppression, claim, recipient owner, guardian relationship, homework assignment/batch, active enrollment and submission state are revalidated under bounded locks. This is not payment-confirmation receipt dispatch; typed payment/receipt queue linkage and receipt ownership/amount preflight remain pending. V53–V55 and due-soon ledger/scheduler are CI-verified behind default-false gates.
- **M7b-12 template status:** V58 webhook event ledger, provider timestamp watermark, stale callback rejection, dedupe and final-send-compatible template locking are verified by push/PR CI #1326/#1327.
- **M7b-13 shared callback and tenant settings lifecycle:** verified in CI #1373/#1378; 436 API tests passed with no failures. New /api/v1/whatsapp/webhook/meta validates the original raw-body signature against candidate encrypted tenant Meta App Secrets, routes message events by WABA + phone ID, fans out WABA-level template events only to matching active tenants, and uses V59 to enforce unique phone ownership within a WABA.
- **Operational state:** WhatsApp worker, HOMEWORK_REMINDERS_ENABLED and WHATSAPP_DISPATCH_ENABLED remain false by default. No production migration, live Meta registration, approved live template or delivery is claimed.
- **Latest UI checkpoint:** M7b-14 tenant-safe settings/template/message lifecycle verified in CI #1396/#1397; later frontend/backend authenticated browser CI is tracked separately below.
- **M7b-20 template quality/category:** verified in push/PR CI #1524/#1525; V60 remains unapplied to production.
- **M7b-21a phone throughput:** V61 backend signal ledger verified in CI #1562/#1563. The Settings field-name correction for `providerMessagingLimitTier` was verified by push/PR CI #1579/#1580. These signals are operational metadata only and do not represent account restrictions.
- **M7b-21b WABA account lifecycle:** contract refinement only; implementation is not verified. Meta documents `account_update` / `ban_info.waba_ban_state` values `FLAGGED`, `DISABLE`, `REINSTATE` and `waba_ban_date`; no expiry semantics are inferred. V62 has since been allocated to the forward-only Attendance nullable-subject uniqueness correction. WABA account-state schema/parser/final-send enforcement therefore move to the next unused migration version (currently planned as V63), still gated on Meta-owned signed fixtures and deterministic ordering tests.
- **Attendance uniqueness correction:** V62 adds PostgreSQL 15+ `NULLS NOT DISTINCT` enforcement for nullable-subject attendance slots, with a duplicate preflight that aborts rather than deleting or rewriting historical rows. Controller duplicate detection now uses `IS NOT DISTINCT FROM`. Migration and controller regression assertion are committed; Maven/PostgreSQL execution and exact-head CI are pending.
- **Next:** resolve WABA event identity, scope and ordering from Meta-owned fixtures before V63; execute V62 against a dedicated PostgreSQL 17 test database, add deterministic Attendance transaction-order/outbox rollback tests, and complete Finance mounted-component race coverage.

**Branch:** audit/continuous-bugfix-loop-2026-11  
**Status date:** 2026-12-12  
**Provider:** official Meta WhatsApp Business Platform / Cloud API only



## Scheduled engineering checkpoint — 2026-12-09 07:08 IST

- Re-read the current branch and this roadmap before changing status. The shared Meta callback and V56–V59 webhook foundations are already implemented; do not repeat discovery or label them unimplemented. M7b-21b remains contract-limited, not verified.
- Reconciled the exact previous documentation head `a0145c45dffaa352e781df87f68957829e1c21bb`: push CI #1927 (run 48193013704) and PR CI #1928 (run 48193023256) each completed all four jobs successfully (API/PostgreSQL, static, web unit + Playwright + production build, and backend-authenticated browser tenant isolation).
- Branch comparison against `feat/phase-1-auth-access`: 1,075 ahead / 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR #10 remains open, draft and unmerged.
- Attendance remains a focused regression-coverage gap: stream lifecycle uses tenant-qualified pessimistic locking and session creation separately locks the optional stream row; the outstanding evidence is deterministic independent-transaction PostgreSQL coverage for both lock orders plus session-close outbox rollback/commit. Do not change the established lock order without a failing test.
- Finance payment verification, final-send, homework/results event foundations and webhook processing already have substantial PostgreSQL coverage. Avoid duplicating those suites. The remaining Finance integration gate is the complete `finance.payment.confirmed` → Automation Engine → WhatsApp queue → final-send path, including receipt/live-balance linkage and consent revalidation.
- V62 remains blocked on Meta-owned signed fixtures for account-event identity, scope, ordering and restriction semantics. Do not infer expiry from `waba_ban_date`; V61 throughput metadata is not an account-restriction ledger. Keep worker and production dispatch gates disabled.
- This checkpoint is documentation and remote-CI reconciliation only; no new application defect was reproduced. No application source, tests, dependencies, schema or migrations changed. No live Meta request or provider send.

## Architecture contracts verified (M0 discovery)

- Domain events are written transactionally through JdbcDomainEventPublisher to the existing outbox_events table and then published through RabbitMQ with correlated publisher confirms and mandatory routing.
- The outbox envelope exposes id, tenantId, eventType and payload; event ID deduplication is maintained across consumer and action layers.
- Verified source events include attendance.session.closed, attendance.absent, attendance.late, finance.invoice.created, finance.payment.confirmed, homework.assignment.assigned, homework.assignment.due_soon and results.published. Source-event availability does not imply production WhatsApp activation.
- SEND_WHATSAPP_TEMPLATE is implemented as an asynchronous queue action integrated with the existing Automation Engine. Provider network calls do not run inside domain-event transactions.
- Retry foundation includes persisted event/action snapshots, per-action execution ledger, bounded retry, stale-claim recovery, tenant/rule disable checks and idempotent queue insertion.
- Shared final-send revalidates tenant, settings, template approval, consent, invoice/payment state when linked, claim fencing, recipient ownership/contact, and homework assignment/enrollment/submission state. The provider request remains bounded; ambiguous outcomes are not blindly retried.
- V56–V59 webhook processing includes tenant-scoped delivery/inbound/template event handling and the shared Meta callback route `/api/v1/whatsapp/webhook/meta`. It validates the original raw-body signature against candidate encrypted tenant Meta App Secrets, routes message events by WABA + phone ID, routes WABA-level template events only to matching active tenants, and enforces unique phone ownership within a WABA. Reverify against the exact CI head before extending the contract.

## Security / privacy requirements

- Never use WhatsApp Web, unofficial browser automation or scraping.
- Keep access tokens encrypted at rest using a managed key/rotation strategy; never return them in API responses or logs.
- Separate credential-management permission from message/template management; scope every resource and query by tenant.
- Validate normalized E.164 recipient numbers, template approval and language, variables, policy window/template rules.
- Persist explicit opt-in source and timestamp, revocation, and suppression state; recheck consent immediately before dispatch and never send after opt-out.
- Limit stored message payloads and PII; provide retention/erasure policy hooks and auditable access. Review India DPDP Act and applicable WhatsApp/Meta policies before production.
- Provider failures must not roll back unrelated domain operations; use transactional outbox and asynchronous dispatch.

## Planned test matrix

Tenant isolation; credential masking/encryption; invalid configuration; consent/opt-out and revocation races; invalid E.164; unapproved template/language/variables; duplicate events; duplicate provider/webhook IDs; webhook verification/signature/replay; dispatch timeout/NACK/rate limit/backoff/dead-letter; disabled tenant/rule; partial payment and paid balance suppression; cancellation; status transition validation; queue recovery; UI loading/error/retry.

## Meta setup blocker

Production integration requires a Meta Business account, WhatsApp Business Account, registered phone number, Cloud API app configuration, approved message templates where required, and credentials/webhook configuration. These are not present or verified. Build and test mock/provider interfaces until user-controlled setup is available; do not fabricate live integration evidence.


## CI verification update — 2026-11-30

The fail-closed placeholder guard and its regression test passed GitHub Actions runs #518 and #519. The roadmap/tracker updates passed #520 and #521. Each run completed static checks, API Maven/PostgreSQL tests, and frontend build successfully. This verifies the placeholder guard only; it does not verify live Meta integration or WhatsApp delivery.


## Automation retry foundation — CI verified (2026-11-30)

V39 immutable event/action snapshots, action completion ledger, bounded retry, stale-claim recovery and tenant/rule disable checks passed CI run #527 (static checks, API/PostgreSQL tests, frontend build). Follow-up fail-closed snapshot decoding and per-claimed-run error isolation are in progress and pending CI. Meta settings/provider and outbound dispatch remain not started.

## Retry foundation migration verification — complete (2026-11-30)

V39 applied and validated in CI run #527. Fresh-schema assertions verify the retry payload/action snapshot columns, retry timestamp, action ledger table, and due-retry index.

## Retry foundation verification and snapshot hardening (2026-11-30)

- GitHub Actions [#527](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46375619871) verified the retry foundation revision across static checks, API/PostgreSQL tests, and frontend build.
- Follow-up source audit found snapshot-decoding fail-open behavior. Strict snapshot shape validation and per-claimed-run error isolation are being added; this follow-up is pending CI.
- WhatsApp M1/M2 remain unimplemented; retry verification alone does not authorize provider dispatch. Consent, provider security, idempotency for non-database side effects, and integration tests are still exit criteria.


## Automation retry and dispatch audit update — 2026-11-30

- Snapshot validation/batch isolation is verified in CI #532.
- Fail-closed handling of unimplemented automation action types is verified in CI #533–#535.
- Transient database failure during tenant-scoped rule-active lookup is verified in CI #536–#538; missing-rule cancellation is distinct from retryable data-access errors.
- Retry foundation is now CI-verified through V39, bounded attempts, action ledger, stale-claim recovery, strict snapshots, per-run batch isolation, unsupported-action failure, and transient rule-state retry handling.
- The 10-minute stale-claim lease has no heartbeat. Do not add provider/network work to synchronous rule action processing; WhatsApp dispatch must be durable asynchronous outbox/queue work and revalidate tenant/rule enablement, consent, recipient, template approval, balance/event state, and provider idempotency before sending.
- M1 settings/provider scaffolding remains **not started**; M2 dispatch, template/consent, webhooks, UI and live Meta verification remain not started. No credential, approval or delivery evidence is fabricated.


## Additional automation dispatch hardening — 2026-11-30

- Source audit found the generic `SEND_*` dispatch branch could accept unknown action types from persisted/retry snapshots despite creation-time enum validation.
- The dispatcher now checks `AutomationEnums.Action` before dispatch; unknown values fail terminally and cannot create generic notifications or completion-ledger rows. Regression coverage was added.
- CI verification for this follow-up is pending. This guard does not constitute a provider integration. M1–M7 remain unimplemented or blocked by their stated prerequisites.


## Automation action retry integrity follow-up — 2026-11-30

- Unknown `SEND_*` action types now fail closed against the enum instead of entering the generic notification path; regression coverage is pending CI.
- Student-to-user lookup for notifications now treats only a missing row as no association. Transient database errors propagate to bounded retry, avoiding false completion without a notification; regression coverage is pending CI.
- These are dispatch/retry hardening changes, not WhatsApp integration. M1 settings, M2 dispatch, templates/consent, webhook, UI and provider delivery remain unimplemented.


## CI verification — automation dispatch follow-up (2026-11-30)

- CI #545 verified the student-user lookup retry fix across static checks, API/PostgreSQL tests and web build.
- CI #547 verified the unknown action enum guard and the corrected transient student-user lookup regression test across all three jobs. #548/#549 verified the documentation updates.
- #546 exposed a test-fixture escaping error corrected in `c6654fe9`; #547 is the passing verification. #541–#544 encountered a Rollup tarball 404 during npm install, while later #545/#547 installs and builds passed. This was not treated as a code/dependency change.
- Provider settings and dispatch milestones remain not started; no live Meta integration or delivery is verified.


## Worker lease review — 2026-11-30

- The automation run lease has no claim-generation fencing; status transitions currently depend on status=RUNNING. A paused worker that outlives the lease may overlap a reclaimed worker. Existing action-ledger/database transaction safeguards are not a multi-worker lease proof.
- The outbox publisher likewise has a timestamp lease but no distinct owner token in its status updates. Default publisher-confirm timeout is shorter than the default lease; an extended process stall remains untested.
- This is a source-review risk/coverage gap, not a reproduced defect. Next milestone is a controlled PostgreSQL concurrency test with two workers, then ownership fencing or heartbeat based on test evidence.
- M1 settings and M2 WhatsApp dispatch remain not started. Provider delivery must be asynchronous and use its own durable idempotency key, cancellation and dispatch-time revalidation rather than relying on automation run locking alone.


## Worker claim fencing prerequisite — implementation update (2026-11-30)

- V40 introduces UUID claim tokens for automation runs and outbox publishers. Automation action transactions verify the current token while locking the RUNNING row; run-state transitions and publisher state transitions are token-fenced.
- Mock regression and PostgreSQL migration assertions were added. CI verification is pending; no live stalled multi-process test has been run.
- Outbox duplicate publication after an external publish succeeds but state persistence loses its lease remains possible; downstream consumers must deduplicate by event ID. Rolling deployments must drain older publisher/executor instances before relying on fencing.
- M1 tenant WhatsApp settings and Meta provider scaffolding remain not started. Provider calls must use their own durable idempotency/cancellation/consent/template checks and remain asynchronous.


## Worker claim-token fencing — CI verified (2026-11-30)

- GitHub Actions run #567 [passed](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46422141080): static/migration checks, API Maven tests against PostgreSQL 17 (156 tests), and frontend build.
- V40 and both claim-token columns were verified by the PostgreSQL migration test. Mock regression confirms an automation action aborts before database side effects when the current claim token differs; outbox unit assertions verify token-fenced state updates.
- No live two-process stalled-worker/barrier test has been run. Outbox duplicate delivery remains possible after a successful publish followed by loss of claim before persistence; consumer event-ID deduplication is required.
- The claim-fencing prerequisite is verified for this code revision. WhatsApp M1 settings/provider foundation remains **not started**; M2–M7 and live Meta integration/delivery remain not started or blocked by external setup.


## M1 implementation — 2026-11-30

- V41 adds a tenant-scoped settings row for phone-number ID, WABA ID, Graph API version, encrypted access/app/webhook credentials, enabled/connection state and test metadata.
- Settings API and UI are restricted to `whatsapp.settings.manage`; V41 grants the permission to institute owner/admin role codes and custom-role delegation excludes this credential permission.
- AES-256-GCM credential cipher uses tenant ID as authenticated data and a server-provided Base64 32-byte key. No secret is returned from the API.
- Provider foundation performs a bounded, read-only Meta Graph API phone-number connection check, verifies returned phone ID and sanitizes failures; no message is sent.
- Tests and migration assertions were added; CI verification is pending. Live Meta credentials/account and supported API version are not supplied or verified.
- M1 remains **in progress** until CI passes and operational key setup/rotation and UI access behavior are reviewed. M2 outbound dispatch is not started.


### M1 verification — 2026-11-30

- GitHub Actions run [#572](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46432364656) passed static, API/PostgreSQL and web-build jobs. The API suite reported **163 tests, 0 failures/errors**.
- New M1 tests passed: credential cipher tenant-binding/round-trip (2), Meta client request/phone-ID checks (2), settings service validation/encrypted-storage/connection-check (3), and fresh PostgreSQL migration assertion for V41 and permission/table (1).
- A missing test import and TypeScript implicit-any error in the first revisions were corrected; the final run #572 verifies those corrections.
- M1 is verified as mock/testable settings and connection-check scaffolding. No live Meta credentials, connection, approved template, or message delivery were exercised. M2 outbound dispatch remains not started.


### M1 hardening and Graph API version review — 2026-11-30

- CI [#574](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46432916409) passed static, API and web jobs after the permission-aware UI, HTTPS-only base URL check and custom-role delegation test were added.
- The settings UI default is `v27.0`, which the Meta Graph API changelog currently lists as latest (verify the version supported by your Meta app before live use): https://developers.facebook.com/docs/graph-api/changelog/versions/ . This remains user-configurable.
- M1 remains verified as configuration and read-only mockable connection-test scaffolding; live credentials and a live connection are not present.


## M2a — durable message record and idempotent enqueue (2026-11-30)

- **Status:** implemented; CI verification pending. This is a queue-persistence slice, not provider dispatch.
- **V42:** adds tenant-owned `whatsapp_messages`, tenant/idempotency uniqueness, E.164/template/language/JSON validation, attempt and retry metadata, claim token fields, provider-message ID, and partial indexes for due work/claims. The migration is forward-only.
- **Service:** `WhatsAppMessageQueueService` only enqueues for a tenant whose settings are enabled and CONNECTED. Requests are validated and bounded (20 variables, 8 KiB JSON, 1,024 characters per value). Reusing an idempotency key with an identical payload returns the existing row; a payload collision is rejected.
- **Fail-closed state:** records start as `PENDING_POLICY`. There is no worker or provider send path in this slice; M3 consent/template validation must explicitly promote work before dispatch can be implemented. No WhatsApp message is sent.
- **Tests:** insert/idempotent replay/payload collision, disabled tenant, recipient and payload bounds; PostgreSQL migration assertion for V42/table/index/claim-token column.
- **Next:** implement policy gate (M3) and a durable dispatcher with claim fencing, bounded retry, rate limits, cancellation/disable checks, and terminal failure handling before any provider send.


## M2a encryption and migration follow-up — 2026-11-30

- **Status:** implementation in progress; final CI pending.
- V42 is the queue schema; its E.164 check was corrected to match a literal plus sign. V43 adds encrypted parameter and SHA-256 digest columns. V44 adds a stricter additive constraint requiring both fields to be null for legacy rows or both present with a valid digest.
- The enqueue service uses tenant-bound AES-GCM for parameter JSON and a SHA-256 digest for idempotency comparison. New queue records do not write variable JSON into the legacy JSONB column; that column remains for forward compatibility and defaults empty. Recipient numbers remain plaintext. Existing rows are not backfilled, and later dispatch must reject rows without encrypted payload/digest.
- Queue service remains internal and fail-closed: tenant settings must be enabled and CONNECTED, input is bounded, idempotency collisions are rejected, and new rows remain `PENDING_POLICY`. No provider send path is implemented.
- Tests cover ciphertext round-trip, digest, idempotent replay, collision, disabled tenant, validation and PostgreSQL migration assertions. CI #578 passed the V42 test-stub correction; final encrypted-payload revision is pending run #585. Earlier intermediate CI failures were corrected, not counted as successful final verification.
- **Next:** finish CI verification, then M3 consent/template approval and policy gates before a dispatcher can send.


## M2a CI verification and event-source recheck — 2026-11-30

- **Verified CI #585:** static checks, API/PostgreSQL 17 tests and frontend build passed; 169 API tests completed with 0 failures/errors. Queue-service tests and the fresh V42–V44 migration assertion passed.
- Attendance sources rechecked: `attendance.session.closed`, `attendance.absent`, `attendance.late`. Finance sources rechecked: `finance.invoice.created`, `finance.payment.confirmed` after verification. Both publish through the transactional outbox. No due/overdue scheduler source was found in the audited finance controller/service path.
- `SEND_WHATSAPP` remains intentionally fail-closed; the queue service is not wired to the Automation Engine.
- **Privacy limitation:** new template parameter payloads are tenant-bound AES-GCM ciphertext plus a SHA-256 digest; E.164 recipient remains plaintext. The legacy JSONB column remains but is not written by new enqueue requests. Legacy rows are not backfilled and must remain non-dispatchable until handled.
- **Next:** M3 consent and approved-template management, then dispatcher policy revalidation and delivery mechanics. M2a persistence is verified; M2 dispatch remains incomplete.


## M3a implementation — 2026-11-30

- Added V45 tenant-scoped template metadata, encrypted-recipient consent state, append-only consent events and separate consent/template permissions.
- Consent API records opt-in source/evidence reference and timestamps, supports revocation (including suppression without prior consent), masks recipients in status responses, and uses tenant-scoped HMAC fingerprints for lookup plus AES-GCM encryption for stored numbers.
- Template registration is tenant-scoped and status starts at `PENDING_SYNC`; approval cannot be manually asserted through the API.
- Added read-only policy evaluation for settings connection, template approval/variable count and consent/revocation. It is not yet called by a dispatcher.
- **Not verified:** Meta template sync, live approval, self-service recipient identity, outbound delivery or UI. Sending remains unavailable.
- **Next:** CI verification of V45 and M3a; provider template sync and policy revalidation when the durable dispatch worker is implemented.


## M3a CI verification — 2026-11-30

- **CI #597 passed:** static checks, API/PostgreSQL 17 tests and frontend build. API suite: 180 tests, 0 failures/errors.
- **Fresh PostgreSQL:** V45 migration applied; the migration test asserts version 45, tenant-scoped template/consent/event tables and permission catalog entries.
- Consent service, template registry and policy-evaluation tests passed. Recipient fingerprint is tenant-scoped; stored recipient is encrypted; API responses mask it.
- Earlier test/compile/migration-version corrections are recorded in the engineering audit; the final passing run #597 is the verification evidence.
- **M3 remains in progress:** provider template sync, UI manager, dispatch integration and live Meta approval are not verified. No message-sending worker is available.


## M3b provider template synchronization — implementation cycle (2026-11-30)

- Implemented read-only Meta Cloud API template listing with configured WABA ID, encrypted token, version, bounded cursor pagination and sanitized timeout/provider errors. Sync is capped at five pages of 100 and fails without applying a partial result when pagination exceeds the bound.
- Added tenant-scoped `POST /api/v1/whatsapp/templates/sync` behind `whatsapp.templates.manage`; requires the tenant integration enabled and CONNECTED. Provider metadata upserts existing rows by tenant/template/language; no deletions are performed.
- Template status mapping accepts APPROVED, REJECTED and PAUSED. Pending/unknown provider statuses map to PENDING_SYNC. Unsupported category, invalid identifiers/language or variable count over 20 are skipped. Variables are counted from text and URL placeholders in component fields; component-level variable mapping/preview is not persisted.
- Added UI sync/register/list states and regression tests for pagination, invalid WABA ID, provider error, tenant sync, disabled tenant, status mapping, variable bounds and duplicate templates. CI #1175 (push) and #1176 (PR) passed static, API/PostgreSQL and frontend unit/build.
- Live Meta credentials, account approval and provider sync remain unverified. This milestone is read-only template synchronization, not message delivery. Dispatch policy revalidation, consent checks at send time, webhook verification and queue worker are still required.


## M3b provider template synchronization — CI verified (2026-11-30)

- GitHub Actions [#602](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46465641310) passed static checks, API Maven/PostgreSQL 17 tests (187 tests, 0 failures/errors) and frontend build.
- Meta template listing is read-only, bounded to five pages of 100 templates, cursor-encoded, timeout-limited and failure-sanitized. Incomplete syncs fail without upserting partial provider data.
- Tenant-scoped sync endpoint requires the integration enabled and CONNECTED, uses server-side decrypted credentials and `whatsapp.templates.manage`, and upserts by tenant/name/language without deletion. Provider status unknown to the mapper remains `PENDING_SYNC`; unsupported/duplicate/over-limit records are skipped.
- The UI lists synced metadata/status, allows provider synchronization and registration of local pending metadata, and displays loading/retry/error states. Provider approval cannot be manually asserted.
- Component-specific mapping/preview, live Meta sync, dispatch-time consent recheck, worker, webhooks and message delivery remain unverified/incomplete.

## Next milestone — M2b dispatch worker groundwork

Build durable asynchronous claiming with claim-token fencing, bounded retry/backoff, cancellation/tenant/rule disable checks, provider rate-limit handling, failure/dead-letter state and idempotency. The worker must decrypt payloads, reject legacy plaintext/missing-digest rows, and re-evaluate connected settings, current consent/revocation, approved template/language/variables immediately before sending. Do not send until these gates and tests are wired. Provider failure must not roll back domain transactions.


## M3c — component metadata and preview (implementation cycle, 2026-11-30)

- V46 adds nullable JSONB component metadata with bounded array/size checks; no existing rows are backfilled or deleted.
- Template synchronization stores an allowlisted component representation and omits provider example data. Variable-slot discovery uses component-specific keys and deduplicates repeated placeholders within each component.
- Template UI previews stored component text with sample values and lists slot keys. This is a preview scaffold only: variable mapping is not persisted, and no sender is available.
- API-client tests and fresh-schema migration assertions were added. CI verification is pending.
- **Next:** implement component-mapping persistence and then M2b worker only with dispatch-time policy revalidation, claim-token fencing, bounded retry/backoff, rate-limit handling, cancellation and dead-letter safety. Sending must remain disabled until the policy gate and supported component mapping are connected.


## M3c component metadata and preview — verified (2026-11-30)

- GitHub Actions [#609](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46469877196) passed static checks, API/PostgreSQL 17 tests and web build. The API suite reported **189 tests, 0 failures/errors**.
- V46 adds nullable component JSONB with a 10-component and 16-KB bound; fresh-schema migration assertions passed. Existing rows remain nullable and are not backfilled.
- Meta template sync stores a sanitized component allowlist and omits provider example data. Variable slots are component-specific and repeated placeholders are deduplicated within a component. Unsupported/out-of-range slots fail the sync closed.
- UI previews and slot labels are sample-only. No mapping is persisted and no send path is available.
- Intermediate CI #604–#608 failures were corrected; only #609 is final passing evidence.
- **Next milestone M3d:** persist validated component mapping/schema and exact slot contracts, then integrate those contracts into dispatch-time policy. Do not start sending until M2b worker tests verify consent revocation, template approval, idempotency, rate limits, cancellation, retries and dead-letter safety.

## Automation module audit checkpoint — 2026-11-30

- Controller, execution service, condition engine, V39/V40 retry/ledger/claim-fencing migrations, frontend workspace and regression tests were reviewed together.
- Rule list, activate and preview endpoints are tenant-scoped. The execution service checks tenant membership of referenced resources before side effects; this is source-review evidence, not a live cross-tenant test.
- The UI currently creates drafts with empty conditions/actions and supports activation/listing; the full visual condition/action builder and WhatsApp recipient/variable mapping remain absent.
- Existing SEND_WHATSAPP remains fail-closed; SEND_WHATSAPP_TEMPLATE is not implemented. No live RabbitMQ/event or multi-worker race test was performed.


## M3d — component variable mapping persistence (implementation cycle, 2026-11-30)

- **Status:** implementation in progress; CI verification pending.
- V47 adds bounded tenant template logical-variable mapping JSON. The API derives supported slot keys from sanitized components and validates slot/value keys and expected count before persisting. Partial mappings remain non-dispatchable.
- The template UI persists per-slot logical identifiers, previews them, and resets saved mapping when synchronized component metadata changes.
- **Regression finding:** the prior frontend placeholder regex was over-escaped; fixed in a pure helper module. Four Node tests cover placeholder parsing, slot generation, mapping parsing and preview substitution.
- Local Node verification: 4/4 tests passed. API/PostgreSQL migration and frontend-build CI evidence remains pending; no live Meta sync or sending.
- **Next:** verify CI, then build M2b worker only with dispatch-time tenant/settings/template/mapping/consent checks, claim fencing, retry/backoff, cancellation, rate limits and dead-letter safety. The send path remains disabled.


## M3d implementation recheck — 2026-12-01

- V47 and the mapping endpoint/UI/helper files were re-read from the audit branch. The migration adds bounded JSONB mapping; the helper derives component slots and renders preview placeholders.
- Re-ran the four dependency-free Node tests against the fetched helper/test source in an isolated verification directory: **4/4 passed**. This is not a full repository checkout.
- The GitHub connector did not resolve workflow-run jobs for runs #609/#610 in this session. M3d API/Maven, fresh PostgreSQL migration, and full web-build CI remain **unverified here**; no CI pass is claimed.
- M3d remains implemented with verification pending; outbound delivery remains disabled. M2b dispatch-worker work is not started.


## M3d CI defect and migration correction — 2026-12-01

- CI run #630 surfaced a PostgreSQL 17 fresh-schema migration error: V47 used `jsonb_object_length(jsonb)`, which is not available in this environment. The API job failed before the mapping persistence regression could execute; web and static jobs passed.
- V47 was corrected in commit `53980621d0c610624836423ad7a822bb62f03b88` to use `jsonb_array_length(jsonb_path_query_array(variable_mapping_json, '$.*'))` for top-level object-entry counting, retaining the 20-slot and 8-KB bounds and object-shape constraint. This corrects the failed fresh-schema migration before application; no data was changed or removed.
- CI #631 is pending. M3d remains **implemented, verification pending** until fresh PostgreSQL migration, API tests and web/static jobs pass. Dispatch-worker work remains gated; no outbound send is enabled.


## M3d test-stub correction — 2026-12-01

- CI #631 confirmed the corrected V47 migration applies on fresh PostgreSQL 17 and Flyway reaches v47, but the API suite had one error in the positive mapping test: its Mockito varargs stub did not match the two-UUID query, so the test hit the tenant not-found guard. Negative tests with the same stub pattern could also be false positives.
- A first test-only correction using individual generic `any()` matchers caused overload ambiguity in CI #634 (API compile failure). The stubs now use typed `eq(tenant)` and `eq(template)` matchers to select the intended query varargs overload.
- **Commit:** `816edf7d8028856068ad10d1615f065a4ef4c567`. CI #635 is pending. V47 migration success is verified in #631, but the API regression test, M3d overall CI, and dispatch-worker milestone remain unverified/blocked.


## M3d verification follow-up — test-stub correction (2026-12-01)

- CI #635: static checks and web unit/build passed; API suite failed on one mapping test because its Mockito stub did not match the JdbcTemplate queryForList(String,Object[]) varargs overload.
- The mapping tests now explicitly stub the Object[] overload and assert the tenant/template UUID arguments in a shared helper, including validation and tenant-not-found cases. This avoids false-positive test paths.
- Commit: 449eee8e18a5c9182a26eb08907183e5fdd054d8. Verification of this correction is pending the new CI run. The V47 fresh PostgreSQL migration was verified in #631; overall M3d remains gated until the corrected API tests pass.
- No outbound sending or M2b implementation is enabled yet.


## M3d test helper correction — CI #639 (2026-12-01)

- CI #639 web unit/build and static checks passed; API tests failed in the shared Mockito helper because it cast an expanded varargs UUID argument to Object[] (ClassCastException).
- The helper now checks the full invocation argument list (SQL, tenant UUID, template UUID) and asserts the tenant/template pair directly. This is test-only and does not alter production mapping logic.
- Commit: 77e8c16321657e177d550718c39866649035f675. CI verification pending; M3d remains gated. M2b worker and outbound sending remain disabled.


## M2b source audit checkpoint — 2026-12-01

- Reviewed the queue/service/schema (V42–V44), policy scaffold, consent/controller, settings/controller, template sync/mapping/controller and UI as one connected unit. Enqueue validates recipient/template/language/parameters and enabled/CONNECTED tenant settings, encrypts parameter JSON with a tenant-bound cipher, hashes it, and rejects idempotency payload collisions. Queue rows remain PENDING_POLICY.
- No promotion/worker/claim loop exists; policy is not wired to dispatch and does not verify the persisted component mapping; consent is not serialized with a provider send; opt-out does not cancel queued records; E.164 recipient remains plaintext; there is no status-history/dead-letter worker/rate-limit/provider-send interface. Legacy rows without ciphertext/digest must fail closed.
- Source event readiness: Attendance session-closed and attendance.absent/attendance.late and Finance invoice-created/payment-confirmed are published via the transactional outbox. A due/overdue scheduler is not verified.
- M2b remains blocked until M3d CI is green. Planned gates: recipient encryption migration with legacy rows retained/non-dispatchable, fenced claims, dispatch-time tenant/settings/template/mapping/consent checks, cancellation, bounded retries/rate limits, ambiguous-timeout duplicate protection, failure/dead-letter handling and regression tests. Sending is still disabled.


## M3d CI #645 — regression test helper correction (2026-12-01)

- Static checks and frontend unit/build passed in #645; the API suite reported 193 tests with 3 failures and 1 error, all in the mapping tests, caused by the shared Mockito helper casting the expanded varargs tenant UUID to `Object[]`.
- The helper was corrected to direct stubbing using `anyString(), eq(tenant), eq(template)`, avoiding an answer callback and array cast. Commit `d74c5fbc2d166d2f3e078b6a5a409dafda1a2e23`.
- CI verification of this test-fixture correction is pending. Fresh V47 migration application had already passed in CI #631. M3d is not fully verified; M2b dispatch worker and outbound sending remain gated/disabled.


## M3d CI #649 query-overload follow-up (2026-12-01)

- CI #649 static and frontend jobs passed; API suite had one error in the mapping persistence test. The explicit-array service query did not match the direct tenant/template test stub shape.
- Restored the natural JdbcTemplate varargs call with `tenantId, templateId` in the mapping lookup; the tenant-scoped query and update predicates are unchanged.
- **Commit:** `ff461903bb8a1e6a06b3e7ee95fbc96b3b888590` (service); audit report revision follows.
- The corrected commit's CI is pending. M3d is not verified; M2b worker and live sending remain gated/disabled.


## M3d fixed-overload follow-up (2026-12-01)

- CI #651 static and frontend jobs passed; API tests still errored on the mapping lookup's tenant-not-found path. Repeated varargs Mockito stubs did not reliably match the invocation shape.
- The mapping lookup now uses the fixed JdbcTemplate `queryForList(String,Object[],int[])` overload with tenant/template UUIDs and `Types.OTHER`. Tests stub and capture the fixed arrays, asserting both tenant/template values and types. Mapping validation and tenant update predicates remain unchanged.
- **Commits:** service `1068c18b2c74fc18069c5e053d4bd0b1916566e7`; tests `6a9501e3b2bfcef3547f18aff938a00506e220bb`.
- CI verification remains pending. M3d is not verified; M2b dispatch worker and outbound delivery remain gated/disabled.


## M3d test-helper compile correction (2026-12-01)

- CI #658 failed during API test compilation because one mapping test still called the old helper signature. The remaining call was corrected to the new fixed-overload stub helper.
- **Commit:** `f7e8f0735500cd5a50ed7f88ff1e1ab14edd77c1`. Verification is pending; M3d remains unverified and outbound sending remains disabled.


## M3d CI #664 — JDBC stub mismatch follow-up (2026-12-01)

- CI #664 failed one API test: `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings` reached the tenant-scoped not-found guard because the test stub for the fixed `queryForList(String,Object[],int[])` overload still did not match in the CI mock invocation. Fresh V47 migration validation and the other 192 API tests passed; static and web jobs passed.
- **Conservative correction:** mapping lookup returns to the simpler `queryForList(String,Object...)` binding form with tenant/template UUIDs. The test helper now stubs that varargs-array overload, and the positive test captures/asserts the exact UUID array plus tenant predicate. The update predicate remains tenant/template scoped. No schema or data changes.
- **Verification:** pending CI on this correction. M3d remains unverified until the API test and complete workflow pass; M2b dispatch remains gated and sending disabled.


## M3d follow-up — explicit varargs-array query (2026-12-01)

- CI #665–#668 repeatedly failed the single mapping persistence test with a tenant-scoped not-found guard. The API suite otherwise completed 192 tests; static/web checks passed.
- The mapping query now passes an explicit two-element `Object[]` to the varargs overload so the service invocation matches the test's array stub/capture shape. Tenant-scoped SQL predicates and validation remain unchanged.
- **Verification:** pending CI #674–#676. M3d remains in progress, not verified; M2b worker and outbound sending remain gated/disabled.


## M3d verification blocker — Finance test compile correction (2026-12-01)

- CI #674–#676 failed before tests executed because the duplicate-invoice regression in FinanceControllerTest referenced Mockito `ArgumentCaptor` without an import. This was unrelated to WhatsApp mapping logic.
- Added the missing import in commit `e75893daf70fb8213b24f437d1c29f0596c103ad`. CI #678/#679 is pending.
- M3d remains **in progress, verification pending**; M2b worker and outbound sending remain gated.


## M3d direct-varargs matcher follow-up (2026-12-01)

- CI #678 confirmed the template-mapping persistence test still failed on the tenant-not-found guard despite the explicit-array matcher correction. The current source now uses the natural expanded tenant/template varargs call and direct typed matchers/captors in the helper/positive test. One negative-test helper call remained on the old signature and was corrected in commit `b08e9a75bf629a568c65fd2c06e2c4210f31f92a`.
- **Verification:** pending next CI; M3d remains unverified. No schema/data change; M2b and sending remain gated.


## M3d — replace repeated Mockito varargs failures with PostgreSQL integration tests (2026-12-01)

- CI #683–#685 each passed static and frontend checks but failed the API suite with the same single mapping test error: the mock `JdbcTemplate` lookup returned an empty list and the tenant-scoped not-found guard was reached (197 tests, one error per run).
- The mapping persistence tests depended on brittle Mockito varargs matching. They now run against PostgreSQL 17 in `WhatsAppTemplateMappingPostgresTest`; the mock-only service test no longer stubs this query.
- Integration coverage: valid mapping persisted/read back; unsupported slot and logical identifier rejected; provider slot-count mismatch rejected; tenant mismatch returns not-found and leaves persisted mapping unchanged.
- Test safety: dedicated `projexa_phase1` URL guard, Flyway clean disabled, unique test tenant/template IDs, exact-ID cleanup only.
- Commit: `dc2987bc3466feda44e041361005cb741210e538` (integration tests) and `d66fff9bb18d8bdc7c3304a5a11473c90f5baa45` (remove brittle tests).
- Status: CI pending. Do not start M2b or enable sending until this fresh API run is green and M3d is verified.


### CI #683 module recheck

- API logs confirmed FinanceControllerTest 10/10, AttendanceControllerTest 13/13, and AutomationControllerTest 8/8 passed. Overall CI #683 was still red solely on the mapping persistence mock path; the replacement PostgreSQL integration tests are awaiting a fresh run.


## Admissions/CRM event readiness — audit checkpoint (2026-12-01)

- Admissions controller and frontend source reviewed with tenant-scoped SQL, transactional lead conversion, follow-up/activity endpoints and validation. CI #683 reported AdmissionsControllerTest 9/9 passed.
- No transactional Admissions outbox event was verified for lead creation, stage changes, follow-ups or conversion. CRM WhatsApp automation is not wired; event publication will be considered after M2b dispatch is stable. The missing follow-up/activity UI is a tracked product-scope gap, not a confirmed bug.
- PostgreSQL mapping integration test safety was tightened: it requires both the dedicated `projexa_phase1` database name and a local host (`localhost`/ `127.0.0.1`), uses Flyway with clean disabled and removes only its uniquely created tenant.


## M3d CI #694 follow-up and timetable event readiness — 2026-12-01

- CI #694 on commit `8a57b766c24ed7b1d84bbb7fa4f3cb2f45d053d6` completed with static and web jobs green but the API job failed. The available GitHub connector exposes job status/steps but not the API test log text for this run; the exact failing test/message is not confirmed here. Do not infer it from earlier matcher failures. The PostgreSQL mapping integration-test revision remains **unverified** until the API job is green.
- Timetable source recheck: create/update/delete in `TimetableController` are direct JDBC writes and no transactional outbox event is published for timetable changes in this controller. M7 timetable/class-change automation is not wired and remains deferred. A future event contract should be added with the schedule mutation in the same transaction and should avoid leaking full timetable/recipient PII into the event payload.
- M2b worker and live outbound sending remain gated. No Meta credential, approved template, provider delivery or webhook integration is claimed.


## M3d JSONB assertion correction — 2026-12-01

- CI #694 and #699 both failed one integration-test assertion after the mapping had been persisted: the test searched the JSONB text for compact key/value strings, but PostgreSQL JSONB serialization includes spaces. The log confirmed 197 tests with one failure and no errors; the mapping test assertion was the only reported failure.
- Test-only correction in commit `2d39c578`: deserialize the JSONB result with Jackson into a map and assert slot values. The mapping service, tenant SQL, schema and persisted payload are unchanged.
- **Status:** M3d still awaits fresh CI on this correction. Do not start M2b or enable outbound sending until the API suite passes.


## Homework event readiness — audit checkpoint (2026-12-01)

- Homework controller writes assignments/submissions directly through JDBC and does not publish a transactional domain/outbox event for assignment creation, update, grading or deletion in the reviewed path. M7 homework-reminder wiring remains deferred until an event contract is added and outbound dispatch is stable.
- The homework delete path was hardened to preserve submitted work: transactional row lock plus a tenant-scoped submission count prevents cascade deletion when submissions exist; grading uses the assignment row lock to serialize against deletion. No data/migration changes.
- M3d test correction is pushed in commit `2d39c578`; CI #702/#703 and subsequent runs are pending. The exact CI #694/#699 failure was the JSONB text-spacing assertion, not a reported mapping write defect. Do not start M2b until the new API test run is green.


## M3d compile correction and homework submission-lock review — 2026-12-01

- CI #702–#713 showed the JSONB assertion correction still failed API test compilation because the Jackson readValue checked exception was undeclared. Commit `19259725` adds `throws Exception` to that test method. CI #714 static and web jobs passed; API remains in progress at this revision.
- Homework event-readiness source review also confirmed the portal submit path locks the assignment row before its upsert. The hardened grade/delete paths use the same row lock. This is source-level serialization review, not a PostgreSQL concurrency test.


## M3d verification complete — CI #721 (2026-12-01)

- CI #721 on commit `8f89687e` passed static checks, web unit/build and API: **204 tests, 0 failures/errors**. `WhatsAppTemplateMappingPostgresTest` ran against PostgreSQL 17 with 4/4 passing, including persisted mapping read-back, validation rejection and wrong-tenant isolation. M3d is **verified**.
- Web unit tests: 8/8 passed (template-slot tests plus timetable/homework load-state regressions); frontend build passed. CI #721 link: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46563489939
- M2b durable dispatch worker is now unblocked by M3d, but has not started in this cycle. Next implementation gate: queue claim/fencing, dispatch-time settings/template/consent checks, idempotency, rate-limit/retry/dead-letter and recovery tests. Sending remains disabled.

## Exam/results event readiness — M8 checkpoint (2026-12-01)

- Exam submit now rejects when exam status is no longer SCHEDULED/LIVE, and results generation/publication reject while attempts remain IN_PROGRESS. CI #721 passed the new lifecycle tests and the full API suite.
- No transactional exam/result outbox events were verified for submission, result generation or result publication. M8 result notifications are deferred pending event wiring and the outbound worker foundation.
- Existing V26 migration risk is documented in the engineering audit: it deletes duplicate submitted attempts and their answer rows during historical deduplication. This migration was not changed; production operators must back up and reconcile duplicates before applying it.


## M2b-1 recipient protection for new queued messages — 2026-12-01

- Migration V48 adds recipient ciphertext and tenant-bound fingerprint columns for new queue records, relaxes recipient_e164 to permit NULL, and enforces either legacy plaintext-only or protected ciphertext/hash storage. It does not backfill or delete existing records.
- New enqueue writes protected recipient data and leaves recipient_e164 NULL; idempotency comparison supports the protected hash and legacy plaintext fallback. Queue regression tests ran 6/6 in CI #727.
- CI #727 API failed only on the fresh migration smoke test's hardcoded schema version 47 (actual 48). Commit `92104d15` updates the test to version 48 and asserts the new columns/constraint; CI #728 is queued. M2b-1 remains in progress until that migration test passes.
- Existing legacy queue records remain plaintext; no migration to rewrite/delete them is planned without approval. No provider dispatch or outbound send is enabled.
- Next submilestone M2b-2: claim-token fenced dispatch worker, Meta template-send method, dispatch-time consent/settings/template/mapping checks, rate-limit reservation, retry/backoff, dead-letter and ambiguous transport-failure policy.


## M2b-1 verified — CI #728 (2026-12-01)

- CI #728 passed static, frontend unit/build and fresh PostgreSQL API migration tests: **205 API tests, 0 failures/errors**. Migration V48 was applied and the smoke test verified recipient protection columns/constraint. `WhatsAppMessageQueueServiceTest` 6/6 and `PhaseOnePostgresMigrationTest` 1/1 passed.
- M2b-1 recipient protection is **verified**. New queued recipients use tenant-bound ciphertext/hash; legacy plaintext rows remain unchanged.
- M2b-2 dispatch worker is the next milestone and has not started. No outbound send/provider delivery is enabled.


## M2b-2 integration-point review — dispatch worker not started (2026-12-01)

- Queue schema V42 already has statuses, `attempt_count` (max 5), `next_attempt_at`, `claimed_at`, `claim_token`, provider message ID, error text and due/stale indexes. A worker/claim routine is not present.
- Queue service currently enqueues only (`PENDING_POLICY`), and policy service rechecks enabled/connected settings, approved template, variable count and consent. It does not yet construct provider component payloads from the saved variable mapping.
- Meta API interface/client currently provides connection test and template sync only; template send is not implemented.
- M2b-2 implementation order: fenced `SKIP LOCKED` claim; dispatch-time tenant/settings/template/mapping/consent revalidation; build mapped Meta template payload; per-tenant rate-limit reservation; send result/status persistence guarded by claim token; retry/backoff for explicit retryable provider responses; dead-letter and manual-review for ambiguous transport outcomes to avoid blind duplicate sends; cancellation/disable checks and recovery tests.
- Meta Cloud API has no proven idempotency guarantee in this codebase; worker tests and docs must distinguish internal queue idempotency from possible provider duplicate delivery after an ambiguous response. Sending stays disabled until worker verification.


## M2b-2 policy guard follow-up — 2026-12-01

- The policy scaffold now validates the persisted component-slot mapping before returning `ELIGIBLE`: component-slot count must match template metadata; mapping keys must exactly cover the parsed slots; and the supplied parameter keys must equal the unique logical variables referenced by the mapping.
- Repeated component slots may intentionally reuse one logical parameter. Incomplete/corrupt mappings and mismatched logical parameter sets fail closed.
- Regression tests cover incomplete mappings and repeated slot-to-logical-variable reuse, alongside approval, consent and tenant checks.
- **Verification:** CI #734 passed static checks, web unit tests/build, and 207 API tests (0 failures/errors); the policy guard regression suite passed 7/7.
- **Status:** Policy-mapping guard is verified. Queue claiming/provider send is not implemented; M2b-2 remains in progress and outbound sending remains disabled.


## M2b-2 policy guard — verified (2026-12-01)

- The dispatch-policy scaffold now validates stored component-slot mappings and logical-variable sets before returning `ELIGIBLE`, including repeated-slot reuse and fail-closed incomplete/corrupt mappings.
- CI #734 verified static checks, web unit/build and 207 API tests; `WhatsAppDispatchPolicyServiceTest` 7/7.
- **Verified scope:** policy eligibility guard only. Durable queue claiming, provider template sending, delivery persistence, retry/backoff, rate limiting, cancellation and dead-letter worker remain unimplemented. Sending remains disabled.

## Communication audit — verified in CI #738 (2026-12-01)

- DIRECT conversation participant cardinality guard and stale list/error/retry-state correction verified by CI #738.
- API Maven tests, static/migration checks, web unit tests and frontend build passed.
- CI #738: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46570639794

## Next milestone: M2b-2 durable dispatch worker

- Implement claim-token fenced `SKIP LOCKED` claiming, dispatch-time settings/consent/approved-template/mapping checks, provider payload construction, per-tenant rate-limit reservation, guarded persistence, bounded retry/backoff for explicit retryable responses, dead-letter/manual-review for ambiguous transport outcomes and recovery tests.
- Meta provider idempotency remains unproven; do not blindly retry ambiguous sends or enable live dispatch before verification.



## M2b-2a — Meta template-send interface scaffold (2026-12-01)

- Added the provider abstraction method for sending a template with already-built components, plus a bounded HTTPS POST implementation against the Cloud API phone-number `/messages` endpoint.
- Provider response classification: successful response requires a usable provider message ID; explicit HTTP 429/5xx responses are marked retryable; transport exceptions and unconfirmed 2xx responses are marked ambiguous and **not automatically retryable**. Provider error bodies are not copied into stored error text.
- Regression tests cover the successful request shape, explicit rate-limit response, ambiguous transport outcome and invalid request rejection.
- **Status:** implementation and CI verification pending. This is only the provider-send interface/client submilestone. Queue claiming, policy revalidation at dispatch, component-mapping payload builder, rate-limit reservation, fenced persistence, retries/dead-letter recovery and live sending remain unimplemented and gated.


## M2b-2a — compile failure correction (2026-12-01)

- CI #46575512633 failed at test compilation: the newly appended send tests were outside the class closing brace, triggering unnamed-class/preview errors.
- The methods were moved into the existing test class and the class closing brace restored. Assertions were retained.
- **Status:** correction committed; CI verification pending.


## M2b-2a — test declaration syntax correction

- CI #46575770503 found two syntax errors in new test declarations caused by missing whitespace in `throws Exception`. Both declarations were corrected without removing or weakening tests.
- **Status:** correction committed; CI pending.


## M2b-2a — VERIFIED (CI #46575902795, 2026-12-01)

- Meta template-send provider interface/client and tests passed: `MetaWhatsAppCloudApiClientTest` 12/12.
- CI #46575902795: static checks passed; API 212/212; web unit tests 13/13; frontend build passed.
- **Verified scope:** bounded HTTPS POST method, request validation, success message-ID confirmation, 429/5xx explicit-response retry classification and ambiguous transport handling. It is not wired into the durable worker and does not enable outbound sending.
- Next: M2b-2b durable queue worker and its fencing, dispatch-time revalidation, component mapping, rate-limit reservation, status persistence and retry/dead-letter/recovery tests.
- CI: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46575902795


## Reports audit checkpoint — 2026-12-01

- Reports audit identified and corrected the attendance denominator/numerator inconsistency at source level: the report now uses marked records from closed sessions and treats late as attended, matching the attendance summary semantics.
- Frontend dashboard/attendance report loads, errors, retries and empty states are now independent. API and web regression tests are added; CI is pending.
- This checkpoint does **not** advance M2b-2 worker implementation. Durable queue claiming, dispatch-time policy checks, mapped payload construction, tenant rate-limit reservation, fenced persistence and safe retry/dead-letter recovery remain the next WhatsApp milestone.


## Reports CI compile correction (2026-12-01)

- Reports CI #747 failed at compile-time in the reflection-based permission annotation test because it did not declare `NoSuchMethodException`. The test method now declares `throws Exception`; no assertions or production code were weakened or changed for this correction.
- Correction commit `be9ec06797cc999c37c35d563d152720a9eedcf2`; fresh CI verification is pending. Reports remains unverified until all CI jobs pass.


## Reports verified — CI #748 (2026-12-01)

- Reports module regression fix is verified in CI #748: static checks, API 214/214, frontend unit tests and build passed.
- Reports is closed for this audit checkpoint; no migration was added. CI #750 also verified the follow-up documentation commit.
- **Next milestone:** M2b-2b durable dispatch worker. The queue claim/fencing, dispatch-time policy revalidation, mapped component construction, tenant rate reservation, guarded persistence, retry/backoff and ambiguous-send dead-letter behavior are not yet implemented. Keep the global send gate off until verified.


## M2b-2 claim/fencing submilestone — CI pending (2026-12-01)

- Added `WhatsAppMessageClaimService`: due-row claiming via `SKIP LOCKED`, attempt-limit/due-time filters, unique claim tokens and fenced result transitions.
- Stale PROCESSING claims go to DEAD_LETTER/manual review; they are not blindly requeued, since the provider outcome may be ambiguous.
- PostgreSQL regression tests cover claim separation, stale-token fencing, successful fenced status update, stale-claim reaping, due time and attempt limits.
- **Status:** code/tests pushed; CI pending. This is a claim/fencing submilestone only, not a sender or scheduled worker.
- **Remaining:** dispatch-time tenant settings/consent/template/mapping checks, Meta component construction, tenant rate reservation, provider send, explicit retry/backoff, ambiguous-send dead-letter handling and worker scheduling. Sending stays disabled.


## Finance event readiness — M6 integration checkpoint (2026-12-01)

- Source review confirmed transactional finance events: `finance.invoice.created` on invoice creation and `finance.payment.confirmed` after verified payment and live-balance recheck. The `JdbcDomainEventPublisher` stores them in the outbox; the existing publisher delivers them.
- Finance controller test coverage was verified in CI #748: `FinanceControllerTest` 10/10; full API suite 214/214.
- **Ready event:** payment-confirmation automation can later consume `finance.payment.confirmed`, but must revalidate consent/template/settings and ensure the payload is tenant-scoped and minimized.
- **Gap:** due/overdue reminders need a new reliable scheduled producer or outbox event and live balance revalidation; no such reminder event was verified in the FinanceController path. Partial payments must use current outstanding balance, and fully paid invoices suppress reminders.
- Do not wire financial WhatsApp actions until M2b durable dispatch is verified.


## M2b-2 claim/fencing primitive — verified by CI #752 (2026-12-01)

- CI #752 passed static, API and web jobs. API suite: **217 tests, 0 failures/errors**; `WhatsAppMessageClaimPostgresTest` 3/3 on fresh PostgreSQL migration state V48.
- Verified due-row claim SQL with `SKIP LOCKED`, attempt limit, claim-token fencing, guarded result transition and stale-claim dead-letter/manual-review behavior. No migration was added.
- **Not implemented:** dispatch-time policy revalidation, provider payload construction, tenant rate reservation, send/retry/dead-letter delivery worker and scheduling. Sending remains disabled.
- CI: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46600801238


## M2b-2c — dispatch preflight and component payload construction (2026-12-01)

- Added a preflight service that rejects legacy plaintext-only recipient/payload records, decrypts protected data, verifies the tenant recipient fingerprint and parameter SHA-256 digest, checks the current enabled/connected tenant configuration, decrypts the provider token internally, and re-evaluates the current approved template, exact mapping and consent/revocation policy before constructing any payload.
- Payload builder supports dynamic text HEADER/BODY parameters and a single dynamic URL variable per URL button; unsupported component shapes, missing slot mapping and logical-variable mismatch fail closed.
- Regression tests cover supported payload shape, mapping mismatch, legacy recipient suppression, digest mismatch, current-consent preflight and revoked-consent suppression.
- **Status:** code committed; CI verification pending. No local Maven test was run because the repository clone attempt could not resolve GitHub DNS. This preflight does not send, schedule, rate-limit or persist delivery state.
- **Next milestone:** rate-limit reservation and worker orchestration, with explicit retry classification and fenced persistence. Keep outbound sending disabled.


## M2b-2c CI compile correction (2026-12-01)

- CI #755 static checks and frontend unit/build passed, but API test compilation failed because the legacy-recipient test called the checked-exception digest helper without declaring `throws Exception`. The test declaration was corrected; no assertions were removed or weakened.
- **Verification:** correction committed; fresh CI pending. The API job stopped at test compilation before running the Maven suite.


## M2b-2c — CI #756 verified (2026-12-01)

- CI #756 verified the preflight/payload-construction milestone: API Maven suite **223/223**, `WhatsAppDispatchPreparationServiceTest` **6/6**, `WhatsAppMessageClaimPostgresTest` **3/3**, static checks, frontend unit tests and build all passed.
- CI #755's checked-exception test compilation defect was corrected and the complete run #756 succeeded.
- No live sending or delivery, worker orchestration, rate reservation, scheduled processing or delivery-status persistence is verified. Keep the outbound sending gate disabled.
- CI #756: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46607401200

## Preflight diagnostic redaction (2026-12-01)

- Source audit found the generated record `PreparedDispatch.toString()` could include bearer token, recipient phone and component payload contents.
- Override now redacts token/recipient and omits component values (count only). Regression test verifies those sensitive strings are not present.
- **Status:** implementation and test committed; fresh CI pending. Next: verify the redaction test, then proceed to worker orchestration/rate-limit reservation only with explicit ambiguity handling and fenced persistence.


## M2b-2c — CI verified (2026-12-01)

- CI #756 verified the preflight/payload-construction milestone: API **223/223**, static checks, web unit tests/build all passed.
- CI #757 verified diagnostic redaction production source; CI #758 verified the redaction regression test and the full API suite **224/224**. WhatsAppDispatchPreparationServiceTest passed **7/7**.
- PreparedDispatch diagnostic output now redacts bearer token and recipient, and omits component contents. No provider worker, rate reservation, scheduled sending or delivery persistence is enabled.
- CI #756: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46607401200
- CI #757: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619647276
- CI #758: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619674842

## Homework module source audit — reminder-event readiness (2026-12-01)

- Backend source review verified tenant-scoped assignment/submission access, active batch/teacher/enrollment checks, grading upsert and row-lock guards. No new backend defect was identified in this pass.
- Frontend submission-list state now clears stale rows and fences overlapping requests; Retry is available on failure. New helper tests and the web test-script inclusion are pending CI verification.
- Homework reminder event wiring is not implemented. The source event/outbox contract and dispatch-time student/batch/assignment state checks still need a separate implementation milestone before messages are sent.


## Homework reminder event readiness — audit checkpoint (2026-12-01)

- The Homework source audit found no new backend defect. The frontend stale-submission/race fix and its tests passed CI #767 (API **224**, web unit **24**, static checks/build all successful).
- This audit does not implement homework reminders or event publication. Assignment lifecycle events, eligible recipients/guardian mapping, consent and event-time assignment/batch checks remain required before wiring WhatsApp reminders.
- CI #767: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46620046200


## M2b-2d — tenant rate-limit reservation foundation (2026-12-01)

- Added migration V49: per-tenant 60-second rate-limit window and claim-token reservation ledger. New tables contain throttle metadata only; they do not duplicate recipient/message payloads.
- Added row-locked reservation service with a conservative default limit of 30 per tenant per minute, duplicate-token suppression, tenant isolation, and a throttled retry-at-window-end result. The limit can be constructor-tuned for focused tests/deployment review; no settings UI or external Meta tier discovery is present.
- PostgreSQL regression tests cover duplicate reservation, tenant isolation, window reset, limit exhaustion and concurrency. Fresh migration smoke checks now target V49.
- **Status:** implementation pushed; CI pending. Worker integration and provider sending remain disabled.
- **Operational limitation:** reservation records are indexed by timestamp but no retention/cleanup job is implemented yet; review retention before high-volume production.
- **Next:** worker orchestration (dispatch-time preflight, rate reservation, Meta send, fenced result persistence and explicit retry/dead-letter policy) after CI verification.


## M2b-2d — CI verified (run #770, 2026-12-01)

- CI #770 verified V49 and the tenant rate-limit reservation foundation: static checks, API Maven/PostgreSQL suite **227 tests, 0 failures/errors/skips**, web unit tests and build all passed.
- `WhatsAppTenantRateLimitPostgresTest` passed **3/3**, including concurrent reservations (the default test scenario uses a 3-slot limit and 8 concurrent claim tokens), duplicate-token suppression, tenant isolation and window reset. `PhaseOnePostgresMigrationTest` verified fresh migration state V49.
- **Verified scope:** rate reservation primitive only. No worker consumes it; sending, scheduling, delivery-state persistence and provider-result retries remain disabled/not implemented.
- CI #770: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46628127495
## M2b worker orchestration checkpoint (2026-12-01)

- **Implementation:** added the scheduled, one-record-per-tick dispatch worker behind `app.whatsapp.dispatch.enabled`, defaulting to false. A deployment must explicitly set `WHATSAPP_DISPATCH_ENABLED=true`; the poll interval is bounded by configuration (`WHATSAPP_DISPATCH_POLL_MS`, default 5 seconds).
- **Worker flow:** stale claims are sent to manual-review dead letter; claim → preflight → tenant-rate reservation → current consent/settings/template/mapping revalidation → claim-token check immediately before Meta call → fenced result persistence.
- **Outcomes:** successful responses persist a confirmed provider message ID; explicit retryable non-ambiguous failures use bounded exponential backoff; ambiguous transport/provider outcomes and duplicate rate reservations go to manual-review dead letter; non-retryable rejection is FAILED; settings/consent suppression is CANCELLED. Rate-limit deferral releases the claim without consuming provider attempt budget.
- **Rate ledger retention:** old per-tenant reservation-token records are pruned after two minutes to avoid unbounded token-ledger growth. Throttle metadata remains tenant-scoped.
- **Regression tests:** worker tests cover default-off gate, no queue record, consent suppression, throttle deferral, second preflight suppression, successful send, bounded retryable response, ambiguous outcome, duplicate reservation, and lost claim fencing. PostgreSQL tests cover claim fencing/rate-limit attempt release and reservation-ledger pruning.
- **Status:** implementation committed; fresh CI pending. This verifies mock/provider-interface orchestration only once CI passes; no live Meta account, template approval, credentials, provider delivery or runtime scheduling is claimed.
- **Limitations:** queued messages are not yet linked to Automation rule IDs/events and there is no message cancellation UI/API. The worker gate remains disabled by default. The queue is not yet wired into `SEND_WHATSAPP_TEMPLATE` actions or finance/attendance producers. Ambiguous provider outcomes are deliberately not retried.
- **Next milestone:** verify worker code and PostgreSQL tests in CI, then build a tenant-scoped message cancellation endpoint and automation action/queue wiring with reliable event deduplication. Keep live sending disabled until external setup and operational controls are reviewed.

## M2b worker CI #774 correction checkpoint (2026-12-01)

- CI #774 static checks and web unit/build jobs passed. API tests exposed two test-only defects: the retention test expired ledger timestamps but not the associated rate-window counter, so the new reservation was correctly throttled; the worker fencing test mixed Mockito matchers with a literal argument.
- Corrected the retention fixture to expire both ledger record and rate-window counter, and used `eq("SENT")` consistently in the Mockito verification. Production worker/rate-limit code and assertions were not weakened.
- Fresh CI pending. API #774 reported 239 tests with 1 failure and 1 error; no production code failure was reported.

## M2b worker orchestration — CI #775 verified (2026-12-01)

- CI #775 on commit `dba1e056d695468ccec3ee0659e6b1374e563767` passed static checks, API Maven/PostgreSQL tests, web unit tests and the production frontend build.
- API: **239 tests, 0 failures/errors/skips**. `WhatsAppDispatchWorkerTest` **10/10**, `WhatsAppTenantRateLimitPostgresTest` **4/4**, and `WhatsAppMessageClaimPostgresTest` **4/4**. Fresh PostgreSQL verified migrations V1–V49.
- Web: **26/26** unit tests and production build passed; static source/migration checks passed.
- CI #774 exposed two test fixture/matcher defects; both were corrected without changing production logic or weakening assertions. CI #775 is the passing verification.
- **Verified scope:** gated worker orchestration, claim/rate-limit/consent/template preflight, explicit retry classification, ambiguous-result dead-letter, fenced provider-result persistence, and rate-ledger retention. Sending is default-disabled; no live Meta credential/account/template or delivery evidence is claimed.
- CI #775: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46635001528


## M2b-2e and M5 action integration — implementation checkpoint (2026-12-01)

- Added V50 `whatsapp.messages.manage` and owner/admin grants.
- Tenant-scoped message history excludes recipient and parameter ciphertext/plaintext. Pending-policy, queued and retry-wait messages can be cancelled with a row lock. Processing/terminal records are not rewritten; processing cancellation is reported as too late because provider acceptance may already be in flight.
- The existing Automation Center UI had an actionless create payload, conflicting with the activation guard. It now builds `SEND_WHATSAPP_TEMPLATE` action configs with recipient path, template/language and logical variable path mappings.
- The existing Automation Execution Service now queues the action using bounded nested payload paths and stable run/action idempotency key. It remains an asynchronous queue action: no direct Meta call occurs in rule execution, and dispatch-time policy checks remain in the worker.
- Regression tests added for cancellation/tenant isolation/PII-free history, mapping resolution, missing-path failure, idempotency key shape and action-config validation.
- **Status:** implementation committed; CI pending. Event payload recipient enrichment, live attendance/finance action activation and live Meta delivery remain unverified. No user phone is copied into the history response.
- **Verification limitation:** the fresh-schema migration test was updated to assert V50 and the owner/admin message-management grants. The GitHub combined commit-status endpoint returned no status entries for the latest commit at this checkpoint; CI results therefore remain pending/unverified here.
- **Source-only structural check:** brace/parenthesis balance and public class/file naming checks passed for the changed Java main sources; brace/parenthesis balance also passed for the changed Java test files. This is not compilation or test execution.
- **Next:** CI verify the action/cancellation implementation; then wire attendance and payment-confirmation sources only after the source event payloads and tenant-safe recipient resolution are audited. Finance due/overdue reminders require their own scheduler and live outstanding-balance suppression.


## M6 recipient resolution — implementation checkpoint (2026-12-01)

- **Status: VERIFIED by CI #802.** WhatsApp automation actions now resolve recipient mode `PAYLOAD_PATH`, tenant-scoped `STUDENT_PHONE`, or `PRIMARY_GUARDIAN_PHONE` using the student ID in attendance/payment event payloads. Primary guardian resolution fails closed unless exactly one primary guardian phone is present. Raw phone numbers remain out of outbox events.
- Added bounded special parameter paths `student.name`, `student.firstName`, `student.lastName`, and `student.admissionNumber`; the tenant-scoped active-student lookup supplies these variables when the event payload lacks them. The UI configures recipient mode and student ID path.
- Added regression tests for primary-guardian/student-phone lookup, missing guardian suppression, tenant predicates, variable resolution and action-config validation. No migration was added.
- **Next:** CI verify the recipient resolver; then exercise the minimized attendance.absent/late and finance.payment.confirmed payloads in dry-run test rules, without enabling delivery. Finance due/overdue reminders require a separate reliable producer and current-balance suppression.


## M6 CI checkpoint and migration-fixture correction (2026-12-01)

- CI #801 verified the new recipient resolver tests: `AutomationExecutionServiceTest` **21/21** and `AutomationControllerTest` **12/12**; static checks and frontend unit/build passed.
- API overall failed only at the pre-existing fresh-migration test assertion requiring an `INSTITUTE_ADMIN` role grant. The bootstrap schema seeds `INSTITUTE_OWNER` only; the V50 admin grant is conditional when such a role exists.
- The incorrect assertion was removed from the fresh migration test; owner grant/version assertions remain. **Correction CI pending.**
- CI #801: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46658784276


- **Recipient-format limitation:** student/guardian phone records must already be E.164 (with country code). The automation resolver does not infer a country or rewrite contact records.


## M7 — due/overdue reminder event producer (implementation checkpoint, 2026-12-01)

- Migration V51 and a tenant-local 09:00 reminder producer were added. Due-date reminders are emitted on the due date; overdue reminders are emitted on days 1, 3 and 7. A unique ledger suppresses duplicate events across repeated polling.
- Active automation-rule gating avoids producing events when no subscriber rule is active. The outbox payload contains invoice/student IDs and balance metadata only—no phone numbers.
- Candidate query is tenant-scoped and filters active students, unpaid/partially-paid invoice status and positive outstanding balances. Invalid tenant timezones are skipped.
- **Verification:** CI #804 passed static checks, API **261/261**, frontend unit tests and production build. The fresh-PostgreSQL migration test verified V51 and the reminder ledger/index/constraint. This milestone does not implement queued-message invoice metadata or dispatch-time balance revalidation.
- **Next milestone (M7b):** link queued reminder messages to the invoice and revalidate invoice status, outstanding balance, reminder date and mapped balance variables at final provider preflight. Live sending remains default-disabled.



## M7 dispatch safety guard (2026-12-01)

- Finance DUE/OVERDUE reminder payloads are fail-closed in the Automation Engine: the WhatsApp action cannot queue them until M7b invoice-linked dispatch-time balance/date revalidation is implemented.
- This prevents snapshot-balance reminder delivery even if the worker send gate is manually enabled. CI verification pending.


## M7 scheduler resilience follow-up (2026-12-01)

- **Finding:** the producer's original 09:00–09:14 poll window could miss the current day's due/offset events if the application restarted or polling was delayed past 09:14.
- **Fix:** tenant-local polling now starts at 09:00 and continues through the rest of the local day. The idempotent reminder ledger remains the duplicate-suppression boundary; event offsets and eligibility were not broadened.
- **Regression tests:** 08:55 local is still skipped; a delayed 11:30 local poll emits a due candidate.
- **Status:** source/test commit pending CI verification. No provider dispatch is enabled.


## M7b-1 — invoice linkage foundation (implementation checkpoint, 2026-12-01)

- Forward-only migration V52 adds optional tenant-composite-FK invoice linkage and reminder kind/date/offset columns to WhatsApp queue records. Existing rows remain NULL and untouched; no backfill/deletion is performed.
- Queue requests validate metadata completeness and DUE/OVERDUE offsets and persist the linkage. Fenced claims now return the same metadata to the dispatch-preflight layer.
- Regression coverage added for metadata persistence/validation and claim mapping; fresh-schema migration smoke assertions advance to V52.
- **Status:** code pushed; fresh CI verification pending. Finance reminders remain fail-closed in the Automation Engine; this milestone does not yet link rule payloads to queue records or revalidate live invoice balances at provider preflight.
- **Next:** wire event payload metadata into queue actions, then implement live invoice status/balance/date validation and refresh reserved template variables before policy evaluation and provider payload construction. Keep the dispatch gate disabled until that work is verified.



## M7b-1 CI #824 fixture correction (2026-12-01)

- CI #824 static checks and frontend tests/build passed; API compilation failed in a test fixture because `Map.of` was used with more than ten key/value pairs.
- Replaced the fixture with explicit `LinkedHashMap` population in commit `285a93bd9454d1d157c3647b1a1ff49fe3e41aa0`. No production code or assertions were weakened.
- Fresh CI verification pending. M7b remains incomplete: event-to-queue invoice metadata wiring and dispatch-time live invoice/balance/date checks are not yet implemented. The finance reminder queue guard stays active and provider sending remains disabled.


## M7b-1 CI #830 verification and M7b-2 metadata wiring (2026-12-01)

- CI #830 passed all three jobs (static, API Maven/PostgreSQL, frontend unit/build), verifying the V52 invoice metadata migration and the corrected claim test fixture.
- M7b-2 code now extracts invoice ID, reminder kind, reminder date and days-overdue metadata from finance reminder payloads and passes it into the existing queue-request linkage fields. Tests cover valid linkage, incomplete/invalid offsets, and unrelated payloads.
- The finance queue guard remains fail-closed; extraction is not authorization, and no finance reminder queue insert/provider send is enabled. Fresh CI for the M7b-2 commits is pending.
- **Next:** live tenant-scoped invoice status/balance/date/timezone preflight and reserved template-variable refresh with PostgreSQL regression tests; do not lift the guard before verification.


## M7b-3 — live invoice preflight (implementation checkpoint, 2026-12-02)

- Dispatch preparation now invokes a tenant-scoped finance preflight before consent/template policy evaluation and provider component construction.
- Eligible invoice snapshots must be active-student, UNPAID or PARTIALLY_PAID, positive outstanding balance and internally consistent paid/status values.
- Tenant-local reminder date and DUE/OVERDUE offset are recalculated. Current student phone or a unique current primary-guardian phone must still match the recipient.
- Supported reserved invoice variables are refreshed from the current snapshot; unsupported variables suppress the message.
- Tests added for partial payments, paid suppression, missing invoice, stale date/offset, primary-guardian linkage and unsupported variables. Fresh CI pending.
- Queue guard remains fail-closed. The read-only preflight is not atomic with the external provider side effect, so the final payment race is not eliminated; a synchronization/outbox decision is required before lifting the guard.


## M7b-3 CI #837 verification (2026-12-02)

- CI #837 passed static checks, API Maven/PostgreSQL test job and frontend unit/build.
- Verified code-level preflight ordering and bounded invoice variable refresh. Unit tests use mocked JDBC; dedicated PostgreSQL SQL/tenant-boundary tests for this preflight remain outstanding.
- The queue guard remains fail-closed and the dispatch worker remains default-disabled. The preflight is not atomic with provider delivery, so payment race mitigation remains required.
- **Next M7b-4:** add PostgreSQL preflight tests and a reviewed synchronization/outbox design before enabling finance reminder queueing.


## Finance reminder producer atomicity checkpoint (2026-12-02)

- **Finding/fix:** the reminder dedupe-ledger insert and outbox publication were not in the same transaction. A publisher failure could leave a ledger entry that prevented retry. `FinanceInvoiceReminderEventService.publishReminder` now has `@Transactional` so both writes share the transaction when invoked through Spring.
- **Regression:** added an annotation-contract test; PostgreSQL rollback simulation remains outstanding. Fresh CI verification is pending.
- **M7b-4 race review:** FinanceController.verifyPayment locks the invoice during payment verification, but WhatsApp preflight is read-only and ends before the provider request; the worker's claim-token check fences queue ownership, not invoice/payment concurrency. A send/payment race is therefore still possible if finance reminder queueing is ever enabled.
- **Guard:** no change. Queueing of DUE/OVERDUE finance reminders remains blocked; worker sending remains default-disabled.
- **Next:** CI verification and PostgreSQL rollback test; then design and test an explicit shared synchronization/reservation boundary before lifting the guard. Avoid holding long database transactions across provider calls unless a reviewed operational design justifies it.


## CI #843 compile correction (2026-12-02)

- API compilation found a duplicate `@Transactional` import and duplicate annotation on `FinanceInvoiceReminderEventService.publishReminder`. The annotation is not repeatable.
- Removed the duplicate while retaining a single transactional boundary. Correction commit: `2d3429725287aa3fd01e3efab95103b01d81f01f`.
- Static and web jobs from #843 passed; API job failed at compilation. Fresh verification is pending.
- M7b-4 remains incomplete: PostgreSQL rollback coverage and payment-versus-dispatch synchronization are outstanding. Finance due/overdue reminders remain fail-closed; the worker remains default-disabled.


## Attendance source audit checkpoint (2026-12-02)

- Source review verified that closing an OPEN attendance session publishes `attendance.session.closed` and per-student `attendance.absent`/`attendance.late` events for active enrollments with explicit ABSENT/LATE records. Payloads include student IDs and attendance/session linkage, not phone numbers.
- The controller and V10 schema source audit found no new reproducible defect in this pass. Session/roster/batch queries remain tenant-scoped; recipient lookup belongs in the WhatsApp resolver.
- **Not verified:** end-to-end event→Automation rule→queue→dispatch integration, PostgreSQL concurrency tests for session close/marking, or live Meta delivery. The worker is default-disabled.


## M7b-4 — PostgreSQL rollback regression (implementation checkpoint, 2026-12-02)

- Added an isolated PostgreSQL regression test that exercises the `@Transactional` producer through a Spring transaction proxy: an injected publication failure must roll back the reminder dedupe ledger; a retry using the JDBC outbox publisher must commit both ledger and outbox event.
- Test commit: `1aea4b2b0acf9c35294baa74927095049555962d`.
- CI verification is pending; this test is not yet marked verified. No production migration or data change was added.
- Payment-versus-provider-send synchronization remains unresolved. Queueing for finance DUE/OVERDUE messages remains fail-closed and the worker is default-disabled.
- Next milestone: design and test a shared reservation/order boundary for payment verification and dispatch; avoid holding long database locks across external provider calls unless a reviewed operational design justifies it.


## Dispatch policy — inactive-tenant suppression (implementation checkpoint, 2026-12-02)

- Finding: the background dispatch policy did not check tenant lifecycle status. Queued messages could proceed for a tenant whose status had changed away from ACTIVE while WhatsApp settings remained enabled and CONNECTED.
- Fix: settings lookup joins the tenant and requires ACTIVE; the worker cancels inactive-tenant messages before rate reservation/provider send.
- Regression tests cover the policy denial and worker cancellation path.
- Commits: `59a7712319ba6c6bdef1ff737144792c296ecdc1`, `f967433dde02d21ea07c28478405afabf9489e98`, `fc50131ec0719820264dad102f67c3d4859f0490`, `33586327c1ed3ec5f06988d4a174da8384e9c746`.
- Verification pending CI; no live provider call occurred. Finance reminders remain guarded/default-disabled.


## M7b-4 rollback test — CI verification (2026-12-02)

- CI #855 passed all three jobs (static, API Maven/PostgreSQL, web unit/build) for the commit containing the PostgreSQL rollback regression.
- CI #859 also passed all three jobs on the branch checkpoint.
- The rollback contract is verified in CI: publication failure rolls back the dedupe ledger and retry can persist both ledger and outbox event.
- This does not eliminate the payment-versus-provider-send race. Finance reminders remain guarded and worker sending remains default-disabled.


## Inactive-tenant suppression — CI fixture correction (2026-12-02)

- CI #866 API tests failed in two dispatch-preparation cases because Mockito fixtures still matched the old settings SQL and omitted the tenant-status field. Static and web jobs passed.
- Updated those fixtures to match the tenant-joined settings query and return ACTIVE status. Commit: `749a71bb622fc7999fe4a0bcfa131eecb7d6f04c`.
- Fresh CI verification pending; inactive-tenant suppression remains in progress.


## Inactive-tenant suppression — CI verification (2026-12-02)

- CI #873 and #874 passed static checks, API Maven/PostgreSQL tests, and frontend unit/build.
- The dispatch policy now requires ACTIVE tenant status and the worker cancels inactive-tenant records before rate reservation/provider send; regression tests and dispatch-preparation fixture corrections are verified.
- No live provider send was performed. Finance reminder queueing remains guarded; payment-vs-send synchronization remains the next M7b-4 blocker.


## M7b-4 — bounded invoice-lock dispatch design (checkpoint, 2026-12-02)

- Added `docs/engineering/FINANCE_WHATSAPP_DISPATCH_BOUNDARY.md` (commit `82523c86f1c2a0efc82ca85495d117d0d1d28511`) documenting a candidate per-invoice lock boundary shared with `FinanceController.verifyPayment`.
- Candidate: separate Spring transaction service, invoice `FOR UPDATE`, final preflight/claim fence inside the lock, provider send bounded by the existing 10-second timeout, and PostgreSQL concurrency tests. Lock timeout should defer without send.
- **Design only:** no code/concurrency test implemented; finance reminder queueing remains guarded and worker default-disabled.
- This design does not eliminate opt-out, tenant suspension, settings-disable or template-change races.

## Cycle 12 — automation cooldown and consent boundary review (2026-12-02)

- CI #885 passed all three jobs on the audit branch.
- Source review confirms tenant-scoped automation rules, action validation, event idempotency, retry snapshots, per-action transactional fencing, WhatsApp queue idempotency and double policy preparation.
- Source finding: the non-zero cooldown check is not reserved transactionally with run creation; concurrent distinct event IDs can bypass cooldown. Implementation and PostgreSQL concurrency regression are the next focused milestone.
- Consent revocation remains a race after final policy read and before the external send; the worker's two checks narrow but do not serialize this interval.
- No live provider send or source-code change occurred in this cycle. Local checkout/test execution was blocked by unavailable DNS/network; CI remains the verification path for the next code change.


## Cycle 13 — Automation cooldown reservation (2026-12-02)

- **Implemented:** per-tenant/rule advisory transaction lock around final cooldown recheck and initial RUNNING insertion, using a five-second reservation transaction; action execution is outside the reservation.
- The cooldown query considers recent SUCCESS runs and active RUNNING reservations. Failed/RETRY_WAIT states do not create a success cooldown; zero cooldown still permits distinct events.
- PostgreSQL tests cover concurrent non-zero cooldown suppression, zero-cooldown concurrency, successful-run suppression, and retry after a failed run.
- **CI #889:** static, API Maven/PostgreSQL and web unit/build all passed. Commit 5521f88491905fa323fcb1812124a6f1114015e2.
- **Limitations:** no local/browser test or live WhatsApp send. Consent-revocation and finance payment/send races remain outstanding; finance reminders remain fail-closed and the dispatch worker default-disabled.


## M7b-5 — bounded invoice/payment final-send boundary (2026-12-02)

**Status: Verified in CI #925–#928; not enabled.**

- Added a separate proxied `FinanceInvoiceReminderFinalSendService` for invoice-linked claims. It sets a PostgreSQL lock timeout (default 2 seconds; configurable within 50–5000 ms), locks the tenant-scoped invoice and the PROCESSING queue row/claim token, reruns dispatch preparation after the invoice lock, reserves rate capacity, and invokes the Meta Cloud API while the invoice lock is held.
- The final transaction timeout is 12 seconds and the Meta request timeout remains 10 seconds. Lock contention returns a fenced 15-second deferral and restores the provider-attempt counter.
- The worker routes only claims with invoice linkage through this boundary. The final claim lock also matches persisted invoice ID, reminder kind/date and overdue offset to the claimed snapshot. Other WhatsApp actions retain the existing worker path.
- Added PostgreSQL concurrency tests for payment-first suppression, dispatch-first serialization, claim-token loss and lock timeout; added worker routing and claim-deferral regression tests.
- Commits: `8109f9a`, `46d2658`, `509b3d0`, `2b00632`, `1cba629`, `d0c9143`.
- **Verification:** CI #925 (push), #926 (PR), #927 (push including changed-invoice-linkage test) and #928 (PR) passed all three jobs: static checks, API Maven/PostgreSQL tests, frontend unit tests and production build. CI #919/#920 also passed after the constructor correction.
- **Guard remains closed:** `FinanceInvoiceReminderQueueGuard` still blocks DUE/OVERDUE reminder queueing; dispatch remains default-disabled. No live Meta send, credential, approved-template or delivery verification occurred.
- **Residual policy races:** invoice locking serializes payment updates only. Consent opt-out, tenant suspension, WhatsApp settings disable, template approval/mapping changes and student/guardian contact changes still need their own final-send synchronization or cancellation barrier. The current boundary must not be described as complete opt-out or tenant-disable protection.
- **Operational trade-off:** the provider request runs inside a bounded database transaction while the invoice row is locked. Review transaction/connection-pool impact and test timeouts under realistic load before any enablement.

### Next milestone M7b-6

1. Verify M7b-5 PostgreSQL concurrency tests in CI.
2. Define deterministic lock ordering for tenant, settings, consent, template, recipient linkage, invoice and message claim.
3. Coordinate consent opt-out and settings/tenant disable operations with the final-send boundary so a completed revocation/disable wins before any subsequent provider request.
4. Add PostgreSQL races for opt-out-first, dispatch-first, tenant suspension, settings disable and template pause/rejection.
5. Reassess the finance queue guard only after the payment and policy-state synchronization tests pass.


### M7b-5 CI correction checkpoint

- CI #911/#912 exposed a duplicate Java constructor signature in the new final-send service. The Spring-injected constructor and package-private test constructor had the same signature; compilation stopped before tests.
- Removed the duplicate constructor and retained a single public constructor with the bounded lock-timeout argument. Tests call that constructor directly.
- Correction commit: `de258f2d99892068438648d6f515907d5065c7cf`.
- CI #920 was queued for the corrected commit. No M7b-5 verification is claimed until the API/PostgreSQL job passes.


## Finance payment-confirmation linkage gap (2026-12-02)

- The existing `finance.payment.confirmed` domain event includes invoice ID, student ID, payment amount, paid amount, remaining balance and invoice status.
- The current automation queue helper only extracts invoice metadata when `reminderKind` is present. Payment-confirmation events do not carry DUE/OVERDUE reminder metadata, so their queued WhatsApp messages do not enter the new invoice-locked final-send path.
- **Status: Not implemented/verified.** A separate payment-confirmation linkage/preflight contract is needed; it must re-read the current invoice and payment/receipt state and define whether the message describes the just-confirmed payment versus the latest outstanding balance. Do not reuse DUE/OVERDUE reminder offsets for payment confirmations.
- This does not affect the M7b-5 due/overdue reminder boundary. Payment-confirmation automation remains source-event-ready only, not end-to-end verified.


## M7b-6a — consent serialization for finance reminders (2026-12-02)

**Status: Verified in CI #945/#946; finance queue guard remains closed.**

- Consent opt-in and opt-out now take a tenant/recipient-hash PostgreSQL transaction advisory lock.
- Invoice-linked finance final-send takes the same lock after the invoice and claim-row locks and before its final consent/policy read and provider request.
- This defines a clear ordering for finance reminders: a committed opt-out is observed and suppresses the send; an in-flight bounded finance send that acquired the lock first completes before the opt-out can commit.
- PostgreSQL tests cover opt-out-first suppression and opt-out waiting for an in-flight provider request.
- Commits: `44e7ffd`, `f52c10f`, `3c63fdf`, `eec4e50`.
- CI #941/#942 passed the lock changes; CI #945/#946 passed the complete API/PostgreSQL, static and frontend checks with the new tests. CI #943/#944 caught a missing `java.util.Map` test import; it was corrected and the fresh runs passed.
- **Scope limitation:** only invoice-linked finance reminder sends use this shared consent lock. Non-finance WhatsApp actions still use the older worker path; global opt-out serialization is not complete.
- Tenant suspension, settings disable, template state and student/guardian contact-linkage races remain.

### Next milestone M7b-6b — shared final-send boundary for all message types

1. Route non-finance WhatsApp claims through a final-send service that locks the queue claim and recipient consent before provider send.
2. Preserve finance invoice locking for invoice-linked reminders.
3. Add PostgreSQL opt-out-first and dispatch-first tests for non-finance actions.
4. Then add tenant/settings/template row-lock or advisory-lock coordination with deterministic lock ordering.
5. Keep worker default-disabled and finance queue guard closed until the remaining races and operational limits are verified.

## M7b-6b — shared final-send boundary for all WhatsApp message types (2026-12-02)

**Status: In progress — code committed, final CI verification pending. Dispatch remains disabled.**

- Production worker routes finance and non-finance messages through one proxied final-send transaction.
- Lock order: ACTIVE tenant FOR SHARE → enabled/CONNECTED settings FOR SHARE → APPROVED tenant/template/language FOR SHARE → shared tenant/recipient consent advisory lock → optional invoice FOR UPDATE → fenced message claim FOR UPDATE.
- Settings save/test-connection and template registration/mapping/provider-status writes use row locks compatible with that order. Provider template-list HTTP pagination stays outside DB locks; template status writes lock rows in a short transaction.
- Added PostgreSQL tests for non-finance opt-out, tenant suspension, settings disable and template pause races, plus suppression when tenant/settings/template state is already ineligible.
- Final-send lock timeout defaults to 2 seconds (50–5000 ms bound), supports app.whatsapp.dispatch.final-send-lock-timeout-ms with the previous finance property as fallback, and defers a fenced claim 15 seconds without consuming an attempt. Transaction timeout is 16 seconds; Meta send timeout is 10 seconds.
- Code/test commits: 372c825, 78a2d71, 2424846, 07b3452, b214f98, 3658a77, 26cbca4, e084f8d, 238fa04, c3b06c3, e029895, 6b7273e, a7bb5fd.
- CI #969 passed static checks while API and web jobs were still running at the last observation. A fresh CI run for the final timeout/provider-fetch commits is required; no full pass is claimed.
- Limitations: non-finance student/guardian contact-linkage changes are not serialized; Meta may change template status before the next sync; HTTP remains inside a bounded transaction; payment-confirmation linkage/preflight is not implemented.
- Finance reminder queue guard remains closed and worker default-disabled. No live Meta send, migration, secret change or production data mutation.

### Next milestone
1. Verify fresh CI for the final code head.
2. Add tenant-scoped recipient-owner/contact-linkage metadata and dispatch-time revalidation for attendance and other non-finance events.
3. Implement a separate payment-confirmation message linkage and live payment/receipt preflight.
4. Re-run PostgreSQL opt-out, tenant/settings/template, payment and claim-fencing races before any guard or worker enablement.

### M7b-6b CI correction checkpoint

- CI #969/#970 and the subsequent #971/#972 API jobs failed on one stale PostgreSQL test expectation in WhatsAppMessageClaimPostgresTest: the generalized deferral now stores FINAL_SEND_LOCK_TIMEOUT, while the old finance-specific assertion still expected FINANCE_INVOICE_LOCK_TIMEOUT. The API suite ran 303 tests; this was the only reported failure. Static and frontend jobs passed.
- Updated the regression assertion and renamed the test to reflect the generalized final-send boundary. No production code or assertions were weakened.
- Correction commit: 140ffca42243bec78069102a66860c1804d09421.
- CI #978 was queued for the corrected test commit; verification remains pending until API/PostgreSQL and frontend jobs complete.

### M7b-6b verification update — 2026-12-02

**Status: Verified in CI (code/test milestone only).** CI #978 (push) and #979 (PR) passed all three jobs: static checks, API Maven/PostgreSQL tests, and frontend unit tests/production build. The stale generalized-deferral expectation found in earlier runs was corrected in commit 140ffca42243bec78069102a66860c1804d09421; the fresh runs passed on the final shared-boundary code, including the 16-second transaction budget and provider template-fetch outside DB locks.

This verifies the shared local final-send boundary for finance and non-finance messages, including local tenant/settings/template state locks and recipient consent serialization. It does **not** verify live Meta delivery or eliminate external Meta template-status freshness and recipient owner/contact-linkage races. Finance DUE/OVERDUE queue guard remains fail-closed; worker remains default-disabled.

## Exam/results event readiness and dispatch boundary (2026-12-02)

The exam/result source audit found no transactional outbox publication from the current ExamEngineController submission path or ResultsAnalyticsController generation/publication path. Do not wire exam/result WhatsApp alerts or result notifications until explicit event contracts (attempt submitted, results published) are defined and published in the same transaction as their source state. The current results publication flow is not yet a WhatsApp delivery event source.

The next engineering milestone is to serialize exam submission with result generation/publication using a shared exam-row lock order, then add PostgreSQL concurrency coverage. WhatsApp result messaging remains not started; no synthetic event or live message is claimed.


## Exam/results engineering checkpoint — 2026-12-02

The exam submission/finalization race now has a code-level correction committed in `afcb2cd3cdff124cdbf9fe972730c862974c12a8`: submit uses the exam → attempt lock order, matching result generation/publication; attempt start locks active student/enrollment rows FOR SHARE. A PostgreSQL concurrency test covers submission waiting behind exam finalization. CI #1053/#1054 and the subsequent UI commit's CI were pending at this report revision.

The UI permission alignment is committed in `71f248fb295ab677bf77aa0fe12cf36e605b2959`: Exams/Results/QuestionBank route guards and write-action visibility now match API permissions, and ResultsPage fences stale requests. The question archive operation also shares the question row lock used by exam question selection.

No transactional outbox events are currently published by the exam submission or results publication paths. Do not wire exam-result WhatsApp alerts until explicit `exam.attempt.submitted` and `results.published` source events are published atomically with their source transactions. No WhatsApp result delivery is claimed.


### Exam/results implementation status — 2026-12-02

- **Exam submit/finalization lock order:** code and PostgreSQL concurrency test verified in CI #1053/#1054.
- **Exam start eligibility:** student and enrollment rows are locked FOR SHARE within the start transaction.
- **Read-only UI permissions:** Exams/Results/QuestionBank route guards and write-action visibility verified in CI #1055/#1056.
- **ResultsPage state:** request sequence fencing, stale result clearing, loading and empty states verified by frontend CI #1055/#1056.
- **Database error handling:** ExamManagementController/ResultsAnalyticsController catch narrowing and regression tests committed in `1d6bd0ffa1cfa93255509f68d2d8a2800225ca0e`; CI pending at this report revision.
- **WhatsApp event readiness:** no transactional exam-submitted or results-published outbox event is currently emitted. Do not wire exam/result WhatsApp alerts until the event contract is published with the source transaction.


## Recipient owner/contact linkage prerequisite — M7b-6c (2026-12-02)

**Status: NOT STARTED — design/source discovery only.**

- Rechecked `AutomationExecutionService.enqueueWhatsAppTemplate`, `WhatsAppMessageQueueService`, `WhatsAppMessageClaimService`, `WhatsAppDispatchPreparationService` and the shared `FinanceInvoiceReminderFinalSendService.sendAny` boundary.
- `STUDENT_PHONE` and `PRIMARY_GUARDIAN_PHONE` modes resolve an active student/current primary guardian at enqueue time, but the queue persists only the protected recipient fingerprint/ciphertext and template payload. The claim record has no student/guardian owner linkage.
- The shared final-send boundary locks tenant lifecycle, tenant WhatsApp settings, approved template state, recipient consent, optional invoice and the fenced message claim. It does not currently lock/revalidate the student phone or the student-to-primary-guardian relationship for non-finance messages. A changed phone, inactive student or changed primary guardian can therefore leave a queued message addressed to a stale contact even though consent exists for that old number.
- **Proposed forward-only schema milestone (V53, not created):** add constrained nullable recipient owner metadata (`STUDENT` or `PRIMARY_GUARDIAN`, student ID, and optional parent/contact ID); use tenant-composite foreign keys where the existing schema supports them; keep all three fields null for explicitly configured `PAYLOAD_PATH` recipients. Extend queue request, claim RETURNING/record, idempotency comparison and final-send preflight consistently.
- **Final-send behavior required:** lock the student and, for guardian mode, the exact current primary relationship and parent row in a deterministic order; revalidate student ACTIVE, current phone/parent identity and E.164 value against the decrypted recipient before provider send. On mismatch, cancel without provider call. Coordinate lock order with student/parent/enrollment update paths before implementation; do not assume row locks alone solve unreviewed reverse-order updates.
- **Tests required:** student deactivation, student phone change, guardian phone change, primary guardian replacement/removal, wrong tenant IDs, duplicate idempotency with different owner metadata, concurrent contact change vs dispatch, and payload-path messages with no owner metadata.
- **Homework event readiness:** PortalController.submitHomework has no transactional outbox publication. Do not create WhatsApp homework reminders from a synthetic or post-commit-only event. Define and insert a durable event in the same transaction as submission before wiring an automation trigger.
- **Current gates unchanged:** worker remains default-disabled; finance DUE/OVERDUE queue guard remains fail-closed; no Meta credentials/approval/live delivery verified.

### Next WhatsApp step

Complete the student/parent schema and update lock-order review, then implement the V53 recipient-owner metadata and final-send revalidation as a separate, test-gated milestone. Do not enable sends or start homework reminders in the same change.
## WhatsApp settings connection-check transaction boundary — 2026-12-02

**Status: implementation committed; CI verification pending.**

- The settings test-connection path previously held `tenant_whatsapp_settings FOR UPDATE` while calling Meta over HTTP (bounded 5-second connect and 10-second request timeouts). This could hold a tenant settings row lock for the entire network round trip and block configuration changes.
- Removed the network call from the database transaction/row-lock scope. The service now reads a configuration snapshot, calls the provider without a held row lock, then performs a conditional status update matching tenant, phone/WABA IDs, Graph version, all encrypted credential ciphertexts, enabled flag, connection status and prior last_checked_at.
- If configuration or enabled state changes while the provider call is in flight, the conditional update affects zero rows and the test returns a safe stale-configuration error instead of overwriting the newer settings or re-enabling a changed configuration.
- Regression tests verify no `FOR UPDATE` on the initial settings read, conditional update predicates, successful mocked connection check and rejection of stale provider results.
- Production commit `80f1ad454272e528e996564421c431b272c79b9f`; tests `119a1f7d363142c59048816d350adfabb7efcd94`.
- CI #1137 (push) and #1136 (PR) are running; static checks have passed, API and frontend jobs are still running.
- Tests use a mocked Meta provider. No live Meta credentials, WABA approval, connection verification or message send is claimed.
### Connection-check lock-scope verification — CI #1139/#1138 (2026-12-02)

- CI #1139 (push) and #1138 (PR) passed all three jobs: static, API Maven/PostgreSQL and frontend unit/build for production commit `80f1ad454272e528e996564421c431b272c79b9f` plus regression tests `119a1f7d363142c59048816d350adfabb7efcd94`.
- The earlier #1137/#1136 runs on the production-only commit failed because the existing success-path unit test had not yet stubbed the conditional update's affected-row count. The test commit adds the success-path update result and stale-result regression; both subsequent workflows passed. No assertions were weakened.
- The connection-check lock-scope hardening is verified at code/test/CI level. Meta provider behavior remains mocked; live connection/credentials/delivery are not verified.

## M7b-6c — Recipient owner/contact linkage

**Status: VERIFIED in CI #46809803760 (push) and #46809810016 (PR).**

V53 persists tenant-safe recipient ownership for student and primary-guardian recipients. The automation engine records owner type and IDs at enqueue; idempotency includes those fields. Final dispatch revalidates the active student and current phone, or the current primary-guardian relationship and parent phone, under row locks held through the bounded provider request. Finance payload-path reminders derive the invoice student and can only target the current student or current primary guardian.

Existing messages receive `LEGACY_UNVERIFIED` and are terminally suppressed rather than sent. The V53 migration aborts safely on cross-tenant student-parent relationships or duplicate primary guardians. Run the preflight SQL in `BUGFIX_AUDIT.md` before deployment. No records are deleted.

Tests cover stale student phone, inactive student, changed guardian, changed guardian phone, contact update waiting during send, cross-tenant relationship rejection, queue owner metadata and fresh-schema V53 verification. PostgreSQL 17.12 CI and frontend checks passed.

**Limitations:** no production migration or live Meta send was performed. Non-finance payload-path contacts remain explicitly unowned and rely on consent/policy checks. Worker remains default-disabled.

**Next:** add guardian-link concurrency and WhatsApp owner-FK regression tests, then audit and implement transactional homework/exam-results source events.

## M7b-6d — Guardian-link concurrency and owner-FK regressions (2026-12-02)

**Status: committed; CI pending.**

- Added a PostgreSQL concurrency test proving a primary-guardian replacement waits while the bounded provider request holds the current `student_parents` relationship row lock.
- Added PostgreSQL tests proving V53 WhatsApp message owner composite FKs reject a student or parent reference belonging to another tenant.
- Commit: `79d7d3b8c6b29110b1d95f9df25beaa11a50ae6e`.
- CI #1156 push: static passed; API Maven/PostgreSQL and web jobs were in progress at the last check.
- Current lock order for guardian sends is student `FOR SHARE`, current primary `student_parents` row `FOR SHARE`, then parent `FOR SHARE`. Any future guardian-link mutation service must be reviewed against this order and must not introduce reverse-order locking.
- The current repository source tree has no dedicated parent/student-parent management controller/service; the concurrency test changes the relationship directly in PostgreSQL. A future relationship API requires its own permission and tenant-scope audit.

## Homework and exam/results event source readiness (2026-12-02)

**Status: BLOCKED — source events do not yet exist.**

- Homework assignment create/update/grade and Portal homework submission currently do not publish a transactional domain event.
- Exam result generation/publication currently does not publish a transactional domain event. The publication transaction already locks the exam, updates PUBLISHED result rows and marks the exam COMPLETED, so per-student result events can be inserted in the same transaction after those updates.
- Reuse `DomainEventPublisher` and the existing outbox/Rabbit/AutomationExecutionService path. Do not create a second automation engine or emit events after commit.
- Next: implement Homework assignment source events with bounded student fan-out and transactional rollback tests; then implement per-student `results.published` events in the Results publication transaction. Due-soon homework reminders require a separately designed durable scheduler.
- No homework/exam WhatsApp automation is active or wired. The worker remains default-disabled and finance reminder guard remains fail-closed.

### M7b-6d verification update — 2026-12-02

- CI #1156 (push) and #1157 (PR) passed all three jobs for the initial guardian-link concurrency and owner-FK tests.
- Follow-up commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` strengthens the concurrency assertion by polling PostgreSQL `pg_stat_activity` and `pg_blocking_pids` for the tagged relationship UPDATE instead of relying only on a short sleep. CI for this stronger assertion is pending.
- Do not mark the hardened concurrency test verified until its new push and PR workflows pass.

### M7b-6d final verification checkpoint — 2026-12-02

- Hardened regression commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` passed push CI #1163, including PostgreSQL integration tests, static checks and frontend unit/build.
- The relationship test uses `pg_stat_activity` and `pg_blocking_pids` to prove the guardian-link UPDATE is blocked by the final-send row lock.
- PR CI #1164 completed successfully; static, API Maven/PostgreSQL and frontend unit/build jobs passed.
- Documentation CI #1165–#1169 passed. The M7b-6d code change is push-verified; keep PR verification status separate.


## M7b-7a — Homework assignment source event

**Status: Verified in CI #1173/#1174 and #1175/#1176.**

- `homework.assignment.assigned` is emitted per distinct ACTIVE enrolled student from the same transaction that creates the assignment.
- Payload includes assignmentId, studentId, batchId and optional teacherId/dueAt; contact data is resolved later by the existing tenant-scoped WhatsApp recipient resolver.
- Uses the existing transactional outbox and AutomationExecutionService. No duplicate engine or new migration.
- PostgreSQL coverage verifies active-student fan-out, inactive-student exclusion and rollback of the assignment plus already-inserted outbox rows if fan-out publication fails.
- Due-soon reminder scheduling is a separate, not-started milestone. Assignment update, grade and Portal submission events are not yet wired.
- Finance reminder guard remains fail-closed; WhatsApp worker remains default-disabled; no live Meta delivery is claimed.

### Next milestone — results.published source event
Publish one minimal event per student in the same transaction that changes DRAFT results to PUBLISHED and marks the exam COMPLETED. Add rollback, duplicate-publication and tenant-isolation PostgreSQL tests before wiring result WhatsApp automations.


### M7b-7a cooldown interaction correction (2026-12-02)

A source-level integration review found that per-student assignment events would otherwise share the existing rule-global cooldown and suppress later students in the same batch. Added an internal `_automationCooldownKey=studentId` to these events and scoped cooldown checks to that key when present. Unscoped events retain global rule cooldown behavior. PostgreSQL tests cover concurrent different-student delivery and same-student in-flight suppression. CI verification pending.


### M7b-7a final verification checkpoint (2026-12-02)

- `homework.assignment.assigned` is emitted once per distinct ACTIVE enrolled student in the assignment creation transaction.
- The internal per-student cooldown key prevents a non-zero rule cooldown from suppressing other students in the same assignment fan-out. Unscoped events preserve the original rule-global cooldown behavior.
- Commit `c1f642bc7005bae6ddd0d1ab7a4ef39d226f0524`: push CI #1173 and PR CI #1174 passed.
- Commit `ca78244409c1a476fe5f04466a52cdd06bc1e8bf`: push CI #1175 and PR CI #1176 passed.
- Tests cover active-student fan-out, inactive-student exclusion, transactional rollback on outbox failure, concurrent different-student cooldown independence and same-student in-flight suppression.
- This verifies the source event and mock/test automation path only. No rule activation, worker enablement, live Meta send or production migration.
- Next: add `results.published` per-student events in the same transaction that publishes results and completes the exam; add rollback, duplicate and tenant-isolation tests before wiring result automations.


## M7b-7b — Results publication source event

**Status: Verified in push CI #1183 and PR CI #1184.**

- `results.published` is emitted once per DRAFT result changed to PUBLISHED, after the exam is marked COMPLETED, inside the same transaction and while the existing exam row lock is held.
- Payload is minimal (resultId, examId, studentId, publishedAt) and uses a per-student cooldown key; no grades or contact PII are included.
- PostgreSQL tests cover commit, outbox failure rollback, duplicate publish suppression and event payload/tenant linkage.
- Uses the existing transactional outbox and automation consumer; no new schema or queue.
- Do not activate result WhatsApp automations until CI and mock-provider event-to-action verification pass. No live Meta delivery is claimed.


### M7b-7b verification correction (2026-12-02)

Initial CI #1179/#1180 failed at test compilation due to a missing Mockito `ArgumentCaptor` import in `ResultsAnalyticsControllerTest`. Added the import without changing production code or assertions. Await fresh API/PostgreSQL and frontend CI before marking this milestone verified.


A follow-up compile check also identified the checked `NoSuchMethodException` from the reflection assertion. The test now declares `throws Exception`; production code is unchanged. Fresh CI required.


### M7b-7b final verification (2026-12-02)

- Test-only compile corrections were applied in commits `43f43b643c4a64d8133dc3023c753dc4e9a25876` and `86da84bd89fbab1fead0736f56482ca962e6cadf`; production code and assertions were not weakened.
- Push CI #1183 and PR CI #1184 both passed static checks, API Maven/PostgreSQL tests, frontend unit tests and production build.
- PostgreSQL tests verify atomic result/exam/outbox commit, rollback of result/exam status when outbox publication fails, and no duplicate events after exam completion.
- No WhatsApp rule was activated; worker remains default-disabled. No live Meta send or production migration.


## M7b-7c — Mock-provider event-to-automation integration

**Status: Verified in push CI #1189 and PR CI #1190.**

- New PostgreSQL integration test exercises actual homework assignment and results publication outbox events, then passes persisted event payloads/IDs to the existing AutomationExecutionService.
- Uses a mocked WhatsApp queue boundary; verifies student/primary-guardian recipient resolution, variable mapping, event idempotency under simulated redelivery and successful automation runs.
- No real Meta API call. Production worker remains default-disabled; finance reminder guard remains fail-closed.
- Next: verify CI, then review durable due-soon homework scheduling and exam-results delivery policy separately.


### M7b-7c final verification (2026-12-02)

- Commit `09c9c66d7bd4d9c6ba409ed27d654f00eaabbd40` passed push CI #1189 and PR CI #1190: static, API/PostgreSQL, frontend unit and production-build jobs all succeeded.
- Actual persisted homework/results outbox payloads were passed to the existing AutomationExecutionService with a mocked WhatsApp queue.
- Verified recipient ownership mapping (primary guardian for homework, student for results), variable mapping, successful automation runs and duplicate event replay suppression.
- No Meta network call or real message delivery. Worker remains default-disabled; finance reminder guard remains fail-closed.


### Automation UI event examples

The Automation Center trigger examples now include `homework.assignment.assigned` and `results.published`, and its student-ID path guidance lists homework/results alongside attendance/finance. This only exposes the already-verified event names; it does not create or activate any rule.


## M7b-7d — Homework final-send lifecycle safety

**Status: Blocked / next implementation milestone.**

M7b-7a and M7b-7c verify the transactional source event and the event → AutomationExecutionService → mocked queue mapping. They do not yet make homework delivery activation-safe.

The current WhatsApp message schema/claim omits assignment linkage, and the shared final-send transaction does not lock/revalidate an assignment. A queued homework message could therefore outlive an assignment deletion, due-date edit or batch move.

Required before homework WhatsApp activation:
- Forward-only V54: tenant-scoped assignmentId, assignmentBatchId and assignmentDueAt metadata with composite FKs/indexes.
- Propagate metadata through EnqueueRequest, message idempotency, claim projection and final-send validation.
- Lock/revalidate assignment and active student enrollment through the bounded provider request.
- PostgreSQL races: delete-vs-send, due-date-change-vs-send, batch-move-vs-send; stale message must be cancelled with no provider call.

Only after M7b-7d passes should the due-soon scheduler be implemented. Scheduler design must use tenant-local date/time, a unique per-tenant/assignment/student/reminder-date ledger, assignment revalidation and safe handling of DST/reschedule/cancellation.

No homework WhatsApp rules should be activated; worker remains default-disabled.


## M7b-7d — Homework final-send lifecycle safety

**Status: VERIFIED — push CI #46835678484 and PR CI #46835687331 passed all jobs. Homework WhatsApp activation remains blocked pending enrollment/concurrency and scheduler milestones.**

- V54 adds nullable assignment_id, assignment_batch_id and assignment_due_at to WhatsApp messages, composite tenant-safe FK to assignments, assignment-to-batch tenant integrity and an index.
- Assignment deletion clears persisted assignment/batch IDs through the FK action; batch-key changes clear them through an BEFORE UPDATE trigger; due-at remains as a historical snapshot. A claimed message with the old snapshot is denied as stale.
- Queue request, persistence, idempotency comparison and claim projection carry assignment linkage.
- The Automation Engine accepts homework linkage only with a verified STUDENT or PRIMARY_GUARDIAN owner matching the event student; it rejects payload-path or invoice+homework combinations.
- Shared final-send locks the assignment snapshot and ACTIVE batch before the queue row, then verifies the student remains ACTIVE and enrolled in that batch. Assignment update/delete/batch move and due-date changes serialize against the bounded provider request.
- Worker maps stale assignment metadata and inactive enrollment to CANCELLED without provider send.
- Regression coverage includes queue metadata/idempotency/validation, fresh V54 migration assertions, event-to-automation propagation, stale assignment suppression and PostgreSQL lock-wait tests for delete, due-date update and batch move.
- No homework due-soon scheduler yet. No homework WhatsApp rule activated; worker remains default-disabled.
- Next: complete push/PR CI, add enrollment deactivation/reassignment race coverage, then design the tenant-local due-soon reminder ledger and scheduler separately.


V54 uses PostgreSQL-compatible ON DELETE SET NULL for assignment deletion and a tenant-scoped BEFORE UPDATE OF batch_id trigger for batch moves; the fresh migration test verifies the trigger. CI caught and corrected the unsupported ON UPDATE SET NULL syntax before any production migration.


The batch-move invalidation trigger runs BEFORE UPDATE OF batch_id. PostgreSQL CI verified that this clears the optional message reference before the composite FK checks the new key; the FK remains immediate and non-deferrable.


### M7b-7d verification result

Push CI #46835678484 and PR CI #46835687331 passed static, API Maven/PostgreSQL, frontend unit and production-build jobs. The API run reports 29/29 final-send PostgreSQL tests, 13/13 queue unit tests, 1/1 event integration test and 1/1 fresh migration test passed. PostgreSQL CI led to the final BEFORE UPDATE trigger ordering and inactive-enrollment fixture corrections. V54 remains un-applied in production; no homework rule or worker was enabled.


### M7b-7d — enrollment concurrency complete

- Added stale enrollment reassignment suppression before send.
- Added PostgreSQL concurrency tests proving enrollment deactivation and batch reassignment block behind the final-send enrollment row lock while the mocked provider request is active.
- Push CI #46836038934 and PR CI #46836045197 passed all three jobs. Test evidence: 32 final-send PostgreSQL tests, 13 queue unit tests, 1 homework/results event integration test, 27 AutomationExecutionService tests and 1 fresh migration test passed.
- M7b-7d verified. The next milestone is a tenant-local homework due-soon scheduler and idempotent reminder ledger; no scheduler or rule is enabled yet.


## M7b-8 — Tenant-local homework due-soon scheduler and idempotency ledger

**Status: Implemented; CI verification pending.**

- V55 adds homework_reminder_events with a unique tenant/assignment/batch/student/offset/due-at snapshot key, composite tenant FKs to students and batches, offset validation and an operational index. Assignment identity remains a historical snapshot rather than an FK so assignment deletion cannot erase the reminder ledger.
- HomeworkReminderEventService revalidates the current assignment and ACTIVE batch under FOR SHARE, then the ACTIVE student/enrollment under FOR SHARE; it inserts the ledger and homework.assignment.due_soon outbox event in one transaction. Duplicate ticks/redelivery are idempotent; outbox failure rolls back the ledger.
- HomeworkDueSoonScheduler polls every five minutes, defaults to 24-hour lead time, uses each ACTIVE tenant's IANA timezone, sends only 09:00–20:00 local time, catches up delayed ticks only while dueAt remains future, skips invalid zones and processes a bounded 500 candidates per tenant/tick.
- Requires both HOMEWORK_REMINDERS_ENABLED=true and WHATSAPP_DISPATCH_ENABLED=true; both default false. It only emits when an active rule contains SEND_WHATSAPP_TEMPLATE. No automation rule is created or activated.
- Assignment due-at is a tenant-local wall-clock TIMESTAMP; DST spring-gap times that are already past are skipped, and repeated fall-back ticks are deduplicated by the ledger.
- Tests: scheduler gate/window/timezone/delayed-tick/DST/invalid-offset; PostgreSQL ledger idempotency, assignment snapshot invalidation, inactive enrollment, minimal payload, and outbox-failure rollback/retry; fresh migration V55 assertions.
- **CI pending:** do not mark this milestone verified until push and PR workflows pass all static, API/PostgreSQL and frontend jobs.
- Production V55 migration, live Meta credentials/WABA/template approval/delivery, worker enablement and controlled recipient tests remain outstanding.



### M7b-8 safety correction — submission/deadline revalidation

- The first push workflow (#46837876234) passed static and frontend jobs but failed one API unit test because its DST-gap instant was 03:00 local, outside the configured 09:00–20:00 send window. The test now runs at 09:00 after the gap and verifies the local wall-clock query bounds.
- Candidate selection and the transactional event service now suppress students with SUBMITTED/GRADED/LATE homework submissions; PENDING remains eligible.
- The shared final-send boundary locks and revalidates assignment_submissions after owner/enrollment locks. Completed submissions are denied before rate reservation/provider send. A PostgreSQL test proves a new submission waits behind an in-flight provider request because both paths lock the assignment first.
- Final-send also suppresses due-soon messages after the assignment's dueAt in the tenant IANA timezone. Null dueAt remains valid for assignment-created notifications.
- New PostgreSQL regressions cover submission-before-send, submission insert vs provider request, and past-due final-send suppression. Fresh push/PR CI required before verification.


### M7b-8 — CI verification and safe rollout checkpoint

- V55 and the homework due-soon scheduler/event ledger passed push CI #46838892957 and PR CI #46838902665 (static, API/PostgreSQL, frontend all passed).
- Earlier #468378 failure was a DST test fixture outside the 09:00–20:00 send window; #468387 failure was a missing mock preparation result in a new final-send regression. Both test-only issues were corrected; the subsequent push/PR runs passed.
- Final-send now revalidates tenant-local dueAt and locks assignment_submissions after student/enrollment. SUBMITTED/GRADED/LATE are suppressed; PENDING remains eligible. A PostgreSQL race test verifies a new submission waits behind an in-flight provider request.
- Automation Center examples now include homework.assignment.due_soon and student_name/due_at mappings. PR CI #46839035496 passed; the corresponding push API job #46839027125 was still running at the last check.
- Pilot runbook added. Both HOMEWORK_REMINDERS_ENABLED and WHATSAPP_DISPATCH_ENABLED remain false by default. No production migration, live Meta connection, approved template or delivery is claimed.



## Template management — missing-provider-template fail-closed correction

- Template controller remains tenant-scoped and requires whatsapp.templates.manage. Registration remains PENDING_SYNC; variable mapping is constrained to provider component slots; final-send still requires provider APPROVED.
- Confirmed Meta listTemplates follows pagination and only returns success after all pages complete. Failed provider sync leaves local template state unchanged.
- Fixed a concrete stale-approval defect: after a successful complete provider sync, previously APPROVED local templates not present as valid provider templates are now PAUSED with a check timestamp/reason. New local PENDING_SYNC templates remain pending. Invalid returned component metadata also causes a prior approval to be paused.
- Added unit tests for missing approved templates and invalid provider components. CI pending. No live Meta sync or approval is claimed.



### Template sync tenant lifecycle

- Template sync now joins the tenant row and requires status ACTIVE before decrypting the tenant access token or calling Meta. Suspended/missing tenants cannot initiate external template sync.
- Added regression coverage for the missing/inactive tenant path. CI pending.



### WhatsApp connection-check tenant lifecycle

- Safe test connection now requires an ACTIVE tenant before decrypting credentials/calling Meta and rechecks tenant status in the conditional result update. A tenant suspended during the external call cannot have connection state overwritten.
- Regression coverage added for inactive/missing tenant; CI pending.



## WhatsApp template-sync snapshot finalization

**Status: Implemented; fresh push/PR CI pending.**

- The initial tenant guard blocks missing/suspended tenants before credential decryption and Meta requests. A further race remained: tenant suspension or WABA/token/settings changes could occur while the provider request was in flight, allowing a stale successful response to update local template approval state.
- Template sync now captures WABA ID, Graph API version, encrypted access-token snapshot, enabled state and connection status before calling Meta. The provider request stays outside a database transaction.
- A separate transactional apply step locks tenant -> WhatsApp settings -> template rows, requires the tenant to remain ACTIVE and the exact configuration snapshot to remain enabled/CONNECTED, then applies the complete provider result. Stale results are discarded without changing local templates.
- Tests: unit regressions for inactive tenant and changed settings; PostgreSQL 17 tests for suspension-after-request, changed WABA/settings, and successful unchanged snapshot.
- Prior active-tenant guard passed CI #46840642906 (all static, API/PostgreSQL and frontend jobs). New snapshot-finalization code is **not verified until fresh push and PR workflows pass**.
- No live Meta sync or production migration is claimed.


## WhatsApp provider template component validation

**Status: Implemented; fresh push/PR CI pending.**

- Meta list parsing previously converted missing/non-array `components` to an empty array, and local validation accepted empty arrays without checking that the provider-reported variable count matched the supported parsed slots. This could leave an incomplete provider response locally marked APPROVED.
- Provider parsing now requires a non-empty component array and exactly one non-blank BODY text component. Local sync validation independently verifies component JSON and requires parsed supported slot count to equal the provider-reported variable count.
- Invalid/empty components and slot-count mismatches are skipped. Previously APPROVED local templates absent from the valid complete result are PAUSED; provider request/pagination failures remain non-mutating.
- Tests: missing/empty component response from Meta, empty provider component metadata, mismatched variable count, and valid multi-page templates with BODY metadata.
- Template-sync snapshot finalization passed PR CI #46842883899 (static, API/PostgreSQL and web all passed) after a test-only missing import correction. This component-validation change is not verified until fresh CI passes.
- No live Meta sync or template approval is claimed.


## Meta Graph API egress restriction

**Status: Implemented; fresh CI pending.**

- The Meta Cloud API client previously accepted any HTTPS base URL while sending decrypted bearer tokens in Authorization headers. This allowed a misconfigured or malicious base URL to direct credentials to a non-Meta host or internal HTTPS endpoint.
- The client now permits only the official `https://graph.facebook.com` host, with no user-info, custom port, path prefix, query or fragment. Connection-check and template-list calls validate identifiers, non-blank tokens and supported Graph API versions before HTTP.
- Tests reject attacker domains, suffix lookalikes, loopback, custom ports, path/query overrides and malformed request inputs without invoking HttpClient.
- Provider component validation and template-sync snapshot finalization passed PR CI #46843607497 (all three jobs). This egress restriction is not verified until fresh CI passes.
- No live Meta request or credential was used.


## Template/provider security milestone — verified

**Status: Verified in PR CI #1251, #1265 and #1268.**

- Template sync captures WABA ID, Graph API version, encrypted token snapshot, enabled state and connection status before provider I/O; the transactional apply step locks tenant -> settings -> templates and discards stale results after suspension/configuration changes.
- Meta template parsing requires a non-empty components array with exactly one non-blank BODY text component. Local validation independently verifies component JSON and exact supported variable-slot count; invalid metadata is skipped and previously approved missing/invalid templates are PAUSED.
- Meta Graph API egress is restricted to `https://graph.facebook.com` with no alternate host, user-info, custom port, path prefix, query or fragment. Phone/WABA identifiers, bearer token presence and Graph API version are checked before HTTP requests.
- PR CI #1251 (run ID 46842883899), #1265 (run ID 46843607497) and #1268 (run ID 46843893357) passed static, API Maven/PostgreSQL and frontend unit/build jobs.
- Earlier test-only failures were corrected: #1249 missing ArgumentCaptor import -> commit `8825504ecfb34c5b6ebae1ab375b8bd7bd552b39`; #1263 over-escaped JSON fixtures -> commit `5a8419af29ed3f919ef968bb4f7b7058d887e1fc`. No assertions were weakened.
- No live Meta credentials, approved production template, production migration or delivery is claimed.

## Next milestone — webhook foundation

**Status: Not started.**

- Add tenant-scoped GET verification using the tenant's configured webhook verification token.
- Add POST signature validation with the configured Meta app secret and constant-time HMAC-SHA256 comparison.
- Add bounded request-body parsing, tenant mapping, webhook event deduplication and replay-safe processing.
- Normalize SENT/DELIVERED/READ/FAILED status updates with monotonic transition rules and tenant-safe provider-message lookup.
- Add forward-only webhook-event schema, indexes, retention policy and PostgreSQL signature/dedup/status tests.
- Keep inbound conversation matching and staff inbox Phase 2 until outbound delivery status foundations are stable.


## M7b-10 — tenant-scoped webhook verification and delivery status

**Status: Verified in push CI #1285 and PR CI #1286.**

### Implemented

- GET and POST callback route: /api/v1/whatsapp/webhook/{tenantId}. This route is public at the Spring Security layer but is protected by tenant-scoped Meta verification and signature validation.
- GET verification checks hub.mode=subscribe and the tenant's encrypted webhook verification token using constant-time comparison. The response is the exact hub.challenge as text/plain.
- POST validates X-Hub-Signature-256 using HMAC-SHA256 over the original raw bytes and the tenant's decrypted Meta app secret. Invalid signatures are rejected before JSON parsing.
- Request bodies are bounded to 256 KiB in the controller and service.
- The tenant must be ACTIVE. The tenant and WhatsApp settings rows are held with shared locks while the callback is mapped and processed. WABA ID and phone_number_id must match the tenant's configured values.
- The callback still accepts delivery receipts when outbound sending is disabled; this does not enable new dispatch.
- V56 adds provider_delivery_status and provider_delivery_status_at to whatsapp_messages and creates whatsapp_webhook_events with tenant-scoped event-key uniqueness, payload digest, recipient fingerprint, provider error code, bounded pending attempts and processing audit state.
- The event table does not cascade-delete with a tenant. Raw payloads, recipient numbers and inbound text are not stored.
- SENT, DELIVERED, READ and FAILED statuses are applied monotonically. READ and FAILED are terminal; stale or regressive events are retained as IGNORED.
- Duplicate callbacks are deduplicated. A callback that races the outbound transaction before provider_message_id commits is retained as RECEIVED and causes HTTP 503 with Retry-After 30 so Meta retries it. After ten unmatched attempts it is retained as IGNORED for review.
- WhatsApp message history now shows provider delivery state and its timestamp.

### Tests and CI

- Signature verifier: 3 unit tests.
- PostgreSQL webhook integration: 6 tests for verification token, invalid signature, tenant/WABA/phone mapping, recipient mismatch, duplicate delivery, pending retry, status progression and out-of-order events.
- Controller: 4 tests for challenge response, request-size bound, retry response and successful acknowledgement.
- Full API suite: 410 tests passed, zero failures/errors/skips.
- Push CI #1285: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46855134588
- PR CI #1286: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46855144866
- Both workflows passed static, API Maven/PostgreSQL and web unit/build jobs.

### Tenant setup and operational notes

For a tenant-owned Meta app, configure its callback URL as:

https://<api-host>/api/v1/whatsapp/webhook/<tenant-uuid>

Use that tenant's configured Meta app secret and webhook verification token. In Meta Webhooks, subscribe the WhatsApp Business Account to the messages field. The endpoint checks both the WABA ID and phone-number ID on every signed callback. Configure HTTPS, preserve X-Hub-Signature-256 at the reverse proxy, enforce a request-size limit there too, and redact hub.verify_token from access logs.

This callback path is per tenant because the current settings model stores app secrets and verification tokens per tenant. It does not claim support for one shared Meta app/callback with different tenant secrets.

### Not yet implemented / blocked

- Inbound message handling and STOP/UNSUBSCRIBE consent revocation are not implemented. The current endpoint acknowledges inbound-message payloads without storing or processing them. Production sending must remain disabled until inbound opt-out is implemented and tested.
- Template status-update webhook processing is implemented and verified in M7b-12; live Meta subscription and callback routing remain external setup blockers.
- No automatic webhook-event retention/purge job is present. No destructive purge migration was added.
- V56 is verified on fresh CI PostgreSQL only; it has not been applied to production.
- No live Meta webhook registration, app approval, credentials, approved live template or delivery is claimed.
- WhatsApp worker remains default-disabled; finance reminder queue remains fail-closed.

### Next milestone — M7b-11

Implement inbound STOP/UNSUBSCRIBE consent revocation first, with no raw message-body persistence, tenant-scoped sender fingerprint matching, webhook deduplication and PostgreSQL race tests against dispatch. Template status-update webhook handling follows as a separate milestone.## Milestones

| Milestone | Status | Exit criteria |
|---|---|---|
| M0 architecture discovery / integration mapping | **Verified** | Existing outbox, event, automation and tenant contracts documented |
| M1 tenant settings + Meta provider foundation | **Code and mock CI verified; live Meta blocked externally** | Tenant-scoped config, credential encryption, validation, restricted access and mock connection tests |
| M2 outbound queue/dispatch | **Implemented and CI-verified; operationally disabled** | Durable queue, idempotency, claim fencing, bounded retry, rate limit, cancellation, dead-letter and final-send checks |
| M3 templates + consent | **Core template/consent paths verified; inbound opt-out pending** | Approved template/component/variable validation, explicit opt-in/revocation and dispatch-time consent |
| M4 webhook processing | **Delivery-status webhook verified in CI #1285/#1286; inbound/template-status events pending** | Signature verification, tenant mapping, dedupe, replay handling and delivery/read/failure status |
| M5 automation action | **SEND_WHATSAPP_TEMPLATE verified with mocked queue** | Existing Automation Engine action ledger, cooldown, idempotency and async queue integration |
| M6 attendance/finance automation | **Source-event mapping partial; payment-confirmation linkage pending** | Attendance absent/late/session-close and payment confirmation with live balance/receipt preflight |
| M7 finance due/overdue producer | **Producer verified; queue guard fail-closed** | Tenant-local scheduler, offsets, idempotent outbox and active-rule gating |
| M7b shared final-send boundary | **Verified, including recipient ownership and homework lifecycle** | Tenant/settings/template/consent/invoice/claim/owner/assignment/enrollment/submission synchronization |
| M7b-7 homework/results source events | **Verified with PostgreSQL and mocked queue** | Transactional assignment/results events, per-student cooldown and event dedupe |
| M7b-8 homework due-soon scheduler | **Implemented and CI-verified behind default-false gates** | Tenant-local send window, durable reminder ledger, enrollment/submission checks and outbox rollback |
| M7b-10 delivery-status webhooks | **Verified in CI #1285/#1286** | V56 event audit, HMAC, tenant mapping, bounded retry, monotonic status transitions and UI status display |
| M7b-11 inbound STOP/UNSUBSCRIBE | **Not started** | Sender mapping, deduplication, no raw-body storage and opt-out/final-send race tests |
| M8 other automations | **Partially mapped** | Admissions/CRM, timetable, staff, homework/exams/support beyond verified source events |
| Phase 2 inbox/analytics | **Not started** | Inbound matching, staff assignment/reply, reporting and usage/cost controls after outbound foundation is stable |

## Security / privacy requirements

- Never use WhatsApp Web, unofficial browser automation or scraping.
- Keep access tokens encrypted at rest using a managed key/rotation strategy; never return them in API responses or logs.
- Separate credential-management permission from message/template management; scope every resource and query by tenant.
- Validate normalized E.164 recipient numbers, template approval and language, variables, policy window/template rules.
- Persist explicit opt-in source and timestamp, revocation, and suppression state; recheck consent immediately before dispatch and never send after opt-out.
- Limit stored message payloads and PII; provide retention/erasure policy hooks and auditable access. Review India DPDP Act and applicable WhatsApp/Meta policies before production.
- Provider failures must not roll back unrelated domain operations; use transactional outbox and asynchronous dispatch.

## Planned test matrix

Tenant isolation; credential masking/encryption; invalid configuration; consent/opt-out and revocation races; invalid E.164; unapproved template/language/variables; duplicate events; duplicate provider/webhook IDs; webhook verification/signature/replay; dispatch timeout/NACK/rate limit/backoff/dead-letter; disabled tenant/rule; partial payment and paid balance suppression; cancellation; status transition validation; queue recovery; UI loading/error/retry.

## Meta setup blocker

Production integration requires a Meta Business account, WhatsApp Business Account, registered phone number, Cloud API app configuration, approved message templates where required, and credentials/webhook configuration. These are not present or verified. Build and test mock/provider interfaces until user-controlled setup is available; do not fabricate live integration evidence.


## CI verification update — 2026-11-30

The fail-closed placeholder guard and its regression test passed GitHub Actions runs #518 and #519. The roadmap/tracker updates passed #520 and #521. Each run completed static checks, API Maven/PostgreSQL tests, and frontend build successfully. This verifies the placeholder guard only; it does not verify live Meta integration or WhatsApp delivery.


## Automation retry foundation — CI verified (2026-11-30)

V39 immutable event/action snapshots, action completion ledger, bounded retry, stale-claim recovery and tenant/rule disable checks passed CI run #527 (static checks, API/PostgreSQL tests, frontend build). Follow-up fail-closed snapshot decoding and per-claimed-run error isolation are in progress and pending CI. Meta settings/provider and outbound dispatch remain not started.

## Retry foundation migration verification — complete (2026-11-30)

V39 applied and validated in CI run #527. Fresh-schema assertions verify the retry payload/action snapshot columns, retry timestamp, action ledger table, and due-retry index.

## Retry foundation verification and snapshot hardening (2026-11-30)

- GitHub Actions [#527](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46375619871) verified the retry foundation revision across static checks, API/PostgreSQL tests, and frontend build.
- Follow-up source audit found snapshot-decoding fail-open behavior. Strict snapshot shape validation and per-claimed-run error isolation are being added; this follow-up is pending CI.
- WhatsApp M1/M2 remain unimplemented; retry verification alone does not authorize provider dispatch. Consent, provider security, idempotency for non-database side effects, and integration tests are still exit criteria.


## Automation retry and dispatch audit update — 2026-11-30

- Snapshot validation/batch isolation is verified in CI #532.
- Fail-closed handling of unimplemented automation action types is verified in CI #533–#535.
- Transient database failure during tenant-scoped rule-active lookup is verified in CI #536–#538; missing-rule cancellation is distinct from retryable data-access errors.
- Retry foundation is now CI-verified through V39, bounded attempts, action ledger, stale-claim recovery, strict snapshots, per-run batch isolation, unsupported-action failure, and transient rule-state retry handling.
- The 10-minute stale-claim lease has no heartbeat. Do not add provider/network work to synchronous rule action processing; WhatsApp dispatch must be durable asynchronous outbox/queue work and revalidate tenant/rule enablement, consent, recipient, template approval, balance/event state, and provider idempotency before sending.
- M1 settings/provider scaffolding remains **not started**; M2 dispatch, template/consent, webhooks, UI and live Meta verification remain not started. No credential, approval or delivery evidence is fabricated.


## Additional automation dispatch hardening — 2026-11-30

- Source audit found the generic `SEND_*` dispatch branch could accept unknown action types from persisted/retry snapshots despite creation-time enum validation.
- The dispatcher now checks `AutomationEnums.Action` before dispatch; unknown values fail terminally and cannot create generic notifications or completion-ledger rows. Regression coverage was added.
- CI verification for this follow-up is pending. This guard does not constitute a provider integration. M1–M7 remain unimplemented or blocked by their stated prerequisites.


## Automation action retry integrity follow-up — 2026-11-30

- Unknown `SEND_*` action types now fail closed against the enum instead of entering the generic notification path; regression coverage is pending CI.
- Student-to-user lookup for notifications now treats only a missing row as no association. Transient database errors propagate to bounded retry, avoiding false completion without a notification; regression coverage is pending CI.
- These are dispatch/retry hardening changes, not WhatsApp integration. M1 settings, M2 dispatch, templates/consent, webhook, UI and provider delivery remain unimplemented.


## CI verification — automation dispatch follow-up (2026-11-30)

- CI #545 verified the student-user lookup retry fix across static checks, API/PostgreSQL tests and web build.
- CI #547 verified the unknown action enum guard and the corrected transient student-user lookup regression test across all three jobs. #548/#549 verified the documentation updates.
- #546 exposed a test-fixture escaping error corrected in `c6654fe9`; #547 is the passing verification. #541–#544 encountered a Rollup tarball 404 during npm install, while later #545/#547 installs and builds passed. This was not treated as a code/dependency change.
- Provider settings and dispatch milestones remain not started; no live Meta integration or delivery is verified.


## Worker lease review — 2026-11-30

- The automation run lease has no claim-generation fencing; status transitions currently depend on status=RUNNING. A paused worker that outlives the lease may overlap a reclaimed worker. Existing action-ledger/database transaction safeguards are not a multi-worker lease proof.
- The outbox publisher likewise has a timestamp lease but no distinct owner token in its status updates. Default publisher-confirm timeout is shorter than the default lease; an extended process stall remains untested.
- This is a source-review risk/coverage gap, not a reproduced defect. Next milestone is a controlled PostgreSQL concurrency test with two workers, then ownership fencing or heartbeat based on test evidence.
- M1 settings and M2 WhatsApp dispatch remain not started. Provider delivery must be asynchronous and use its own durable idempotency key, cancellation and dispatch-time revalidation rather than relying on automation run locking alone.


## Worker claim fencing prerequisite — implementation update (2026-11-30)

- V40 introduces UUID claim tokens for automation runs and outbox publishers. Automation action transactions verify the current token while locking the RUNNING row; run-state transitions and publisher state transitions are token-fenced.
- Mock regression and PostgreSQL migration assertions were added. CI verification is pending; no live stalled multi-process test has been run.
- Outbox duplicate publication after an external publish succeeds but state persistence loses its lease remains possible; downstream consumers must deduplicate by event ID. Rolling deployments must drain older publisher/executor instances before relying on fencing.
- M1 tenant WhatsApp settings and Meta provider scaffolding remain not started. Provider calls must use their own durable idempotency/cancellation/consent/template checks and remain asynchronous.


## Worker claim-token fencing — CI verified (2026-11-30)

- GitHub Actions run #567 [passed](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46422141080): static/migration checks, API Maven tests against PostgreSQL 17 (156 tests), and frontend build.
- V40 and both claim-token columns were verified by the PostgreSQL migration test. Mock regression confirms an automation action aborts before database side effects when the current claim token differs; outbox unit assertions verify token-fenced state updates.
- No live two-process stalled-worker/barrier test has been run. Outbox duplicate delivery remains possible after a successful publish followed by loss of claim before persistence; consumer event-ID deduplication is required.
- The claim-fencing prerequisite is verified for this code revision. WhatsApp M1 settings/provider foundation remains **not started**; M2–M7 and live Meta integration/delivery remain not started or blocked by external setup.


## M1 implementation — 2026-11-30

- V41 adds a tenant-scoped settings row for phone-number ID, WABA ID, Graph API version, encrypted access/app/webhook credentials, enabled/connection state and test metadata.
- Settings API and UI are restricted to `whatsapp.settings.manage`; V41 grants the permission to institute owner/admin role codes and custom-role delegation excludes this credential permission.
- AES-256-GCM credential cipher uses tenant ID as authenticated data and a server-provided Base64 32-byte key. No secret is returned from the API.
- Provider foundation performs a bounded, read-only Meta Graph API phone-number connection check, verifies returned phone ID and sanitizes failures; no message is sent.
- Tests and migration assertions were added; CI verification is pending. Live Meta credentials/account and supported API version are not supplied or verified.
- M1 remains **in progress** until CI passes and operational key setup/rotation and UI access behavior are reviewed. M2 outbound dispatch is not started.


### M1 verification — 2026-11-30

- GitHub Actions run [#572](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46432364656) passed static, API/PostgreSQL and web-build jobs. The API suite reported **163 tests, 0 failures/errors**.
- New M1 tests passed: credential cipher tenant-binding/round-trip (2), Meta client request/phone-ID checks (2), settings service validation/encrypted-storage/connection-check (3), and fresh PostgreSQL migration assertion for V41 and permission/table (1).
- A missing test import and TypeScript implicit-any error in the first revisions were corrected; the final run #572 verifies those corrections.
- M1 is verified as mock/testable settings and connection-check scaffolding. No live Meta credentials, connection, approved template, or message delivery were exercised. M2 outbound dispatch remains not started.


### M1 hardening and Graph API version review — 2026-11-30

- CI [#574](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46432916409) passed static, API and web jobs after the permission-aware UI, HTTPS-only base URL check and custom-role delegation test were added.
- The settings UI default is `v27.0`, which the Meta Graph API changelog currently lists as latest (verify the version supported by your Meta app before live use): https://developers.facebook.com/docs/graph-api/changelog/versions/ . This remains user-configurable.
- M1 remains verified as configuration and read-only mockable connection-test scaffolding; live credentials and a live connection are not present.


## M2a — durable message record and idempotent enqueue (2026-11-30)

- **Status:** implemented; CI verification pending. This is a queue-persistence slice, not provider dispatch.
- **V42:** adds tenant-owned `whatsapp_messages`, tenant/idempotency uniqueness, E.164/template/language/JSON validation, attempt and retry metadata, claim token fields, provider-message ID, and partial indexes for due work/claims. The migration is forward-only.
- **Service:** `WhatsAppMessageQueueService` only enqueues for a tenant whose settings are enabled and CONNECTED. Requests are validated and bounded (20 variables, 8 KiB JSON, 1,024 characters per value). Reusing an idempotency key with an identical payload returns the existing row; a payload collision is rejected.
- **Fail-closed state:** records start as `PENDING_POLICY`. There is no worker or provider send path in this slice; M3 consent/template validation must explicitly promote work before dispatch can be implemented. No WhatsApp message is sent.
- **Tests:** insert/idempotent replay/payload collision, disabled tenant, recipient and payload bounds; PostgreSQL migration assertion for V42/table/index/claim-token column.
- **Next:** implement policy gate (M3) and a durable dispatcher with claim fencing, bounded retry, rate limits, cancellation/disable checks, and terminal failure handling before any provider send.


## M2a encryption and migration follow-up — 2026-11-30

- **Status:** implementation in progress; final CI pending.
- V42 is the queue schema; its E.164 check was corrected to match a literal plus sign. V43 adds encrypted parameter and SHA-256 digest columns. V44 adds a stricter additive constraint requiring both fields to be null for legacy rows or both present with a valid digest.
- The enqueue service uses tenant-bound AES-GCM for parameter JSON and a SHA-256 digest for idempotency comparison. New queue records do not write variable JSON into the legacy JSONB column; that column remains for forward compatibility and defaults empty. Recipient numbers remain plaintext. Existing rows are not backfilled, and later dispatch must reject rows without encrypted payload/digest.
- Queue service remains internal and fail-closed: tenant settings must be enabled and CONNECTED, input is bounded, idempotency collisions are rejected, and new rows remain `PENDING_POLICY`. No provider send path is implemented.
- Tests cover ciphertext round-trip, digest, idempotent replay, collision, disabled tenant, validation and PostgreSQL migration assertions. CI #578 passed the V42 test-stub correction; final encrypted-payload revision is pending run #585. Earlier intermediate CI failures were corrected, not counted as successful final verification.
- **Next:** finish CI verification, then M3 consent/template approval and policy gates before a dispatcher can send.


## M2a CI verification and event-source recheck — 2026-11-30

- **Verified CI #585:** static checks, API/PostgreSQL 17 tests and frontend build passed; 169 API tests completed with 0 failures/errors. Queue-service tests and the fresh V42–V44 migration assertion passed.
- Attendance sources rechecked: `attendance.session.closed`, `attendance.absent`, `attendance.late`. Finance sources rechecked: `finance.invoice.created`, `finance.payment.confirmed` after verification. Both publish through the transactional outbox. No due/overdue scheduler source was found in the audited finance controller/service path.
- `SEND_WHATSAPP` remains intentionally fail-closed; the queue service is not wired to the Automation Engine.
- **Privacy limitation:** new template parameter payloads are tenant-bound AES-GCM ciphertext plus a SHA-256 digest; E.164 recipient remains plaintext. The legacy JSONB column remains but is not written by new enqueue requests. Legacy rows are not backfilled and must remain non-dispatchable until handled.
- **Next:** M3 consent and approved-template management, then dispatcher policy revalidation and delivery mechanics. M2a persistence is verified; M2 dispatch remains incomplete.


## M3a implementation — 2026-11-30

- Added V45 tenant-scoped template metadata, encrypted-recipient consent state, append-only consent events and separate consent/template permissions.
- Consent API records opt-in source/evidence reference and timestamps, supports revocation (including suppression without prior consent), masks recipients in status responses, and uses tenant-scoped HMAC fingerprints for lookup plus AES-GCM encryption for stored numbers.
- Template registration is tenant-scoped and status starts at `PENDING_SYNC`; approval cannot be manually asserted through the API.
- Added read-only policy evaluation for settings connection, template approval/variable count and consent/revocation. It is not yet called by a dispatcher.
- **Not verified:** Meta template sync, live approval, self-service recipient identity, outbound delivery or UI. Sending remains unavailable.
- **Next:** CI verification of V45 and M3a; provider template sync and policy revalidation when the durable dispatch worker is implemented.


## M3a CI verification — 2026-11-30

- **CI #597 passed:** static checks, API/PostgreSQL 17 tests and frontend build. API suite: 180 tests, 0 failures/errors.
- **Fresh PostgreSQL:** V45 migration applied; the migration test asserts version 45, tenant-scoped template/consent/event tables and permission catalog entries.
- Consent service, template registry and policy-evaluation tests passed. Recipient fingerprint is tenant-scoped; stored recipient is encrypted; API responses mask it.
- Earlier test/compile/migration-version corrections are recorded in the engineering audit; the final passing run #597 is the verification evidence.
- **M3 remains in progress:** provider template sync, UI manager, dispatch integration and live Meta approval are not verified. No message-sending worker is available.


## M3b provider template synchronization — implementation cycle (2026-11-30)

- Implemented read-only Meta Cloud API template listing with configured WABA ID, encrypted token, version, bounded cursor pagination and sanitized timeout/provider errors. Sync is capped at five pages of 100 and fails without applying a partial result when pagination exceeds the bound.
- Added tenant-scoped `POST /api/v1/whatsapp/templates/sync` behind `whatsapp.templates.manage`; requires the tenant integration enabled and CONNECTED. Provider metadata upserts existing rows by tenant/template/language; no deletions are performed.
- Template status mapping accepts APPROVED, REJECTED and PAUSED. Pending/unknown provider statuses map to PENDING_SYNC. Unsupported category, invalid identifiers/language or variable count over 20 are skipped. Variables are counted from text and URL placeholders in component fields; component-level variable mapping/preview is not persisted.
- Added UI sync/register/list states and regression tests for pagination, invalid WABA ID, provider error, tenant sync, disabled tenant, status mapping, variable bounds and duplicate templates. CI #1175 (push) and #1176 (PR) passed static, API/PostgreSQL and frontend unit/build.
- Live Meta credentials, account approval and provider sync remain unverified. This milestone is read-only template synchronization, not message delivery. Dispatch policy revalidation, consent checks at send time, webhook verification and queue worker are still required.


## M3b provider template synchronization — CI verified (2026-11-30)

- GitHub Actions [#602](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46465641310) passed static checks, API Maven/PostgreSQL 17 tests (187 tests, 0 failures/errors) and frontend build.
- Meta template listing is read-only, bounded to five pages of 100 templates, cursor-encoded, timeout-limited and failure-sanitized. Incomplete syncs fail without upserting partial provider data.
- Tenant-scoped sync endpoint requires the integration enabled and CONNECTED, uses server-side decrypted credentials and `whatsapp.templates.manage`, and upserts by tenant/name/language without deletion. Provider status unknown to the mapper remains `PENDING_SYNC`; unsupported/duplicate/over-limit records are skipped.
- The UI lists synced metadata/status, allows provider synchronization and registration of local pending metadata, and displays loading/retry/error states. Provider approval cannot be manually asserted.
- Component-specific mapping/preview, live Meta sync, dispatch-time consent recheck, worker, webhooks and message delivery remain unverified/incomplete.

## Next milestone — M2b dispatch worker groundwork

Build durable asynchronous claiming with claim-token fencing, bounded retry/backoff, cancellation/tenant/rule disable checks, provider rate-limit handling, failure/dead-letter state and idempotency. The worker must decrypt payloads, reject legacy plaintext/missing-digest rows, and re-evaluate connected settings, current consent/revocation, approved template/language/variables immediately before sending. Do not send until these gates and tests are wired. Provider failure must not roll back domain transactions.


## M3c — component metadata and preview (implementation cycle, 2026-11-30)

- V46 adds nullable JSONB component metadata with bounded array/size checks; no existing rows are backfilled or deleted.
- Template synchronization stores an allowlisted component representation and omits provider example data. Variable-slot discovery uses component-specific keys and deduplicates repeated placeholders within each component.
- Template UI previews stored component text with sample values and lists slot keys. This is a preview scaffold only: variable mapping is not persisted, and no sender is available.
- API-client tests and fresh-schema migration assertions were added. CI verification is pending.
- **Next:** implement component-mapping persistence and then M2b worker only with dispatch-time policy revalidation, claim-token fencing, bounded retry/backoff, rate-limit handling, cancellation and dead-letter safety. Sending must remain disabled until the policy gate and supported component mapping are connected.


## M3c component metadata and preview — verified (2026-11-30)

- GitHub Actions [#609](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46469877196) passed static checks, API/PostgreSQL 17 tests and web build. The API suite reported **189 tests, 0 failures/errors**.
- V46 adds nullable component JSONB with a 10-component and 16-KB bound; fresh-schema migration assertions passed. Existing rows remain nullable and are not backfilled.
- Meta template sync stores a sanitized component allowlist and omits provider example data. Variable slots are component-specific and repeated placeholders are deduplicated within a component. Unsupported/out-of-range slots fail the sync closed.
- UI previews and slot labels are sample-only. No mapping is persisted and no send path is available.
- Intermediate CI #604–#608 failures were corrected; only #609 is final passing evidence.
- **Next milestone M3d:** persist validated component mapping/schema and exact slot contracts, then integrate those contracts into dispatch-time policy. Do not start sending until M2b worker tests verify consent revocation, template approval, idempotency, rate limits, cancellation, retries and dead-letter safety.

## Automation module audit checkpoint — 2026-11-30

- Controller, execution service, condition engine, V39/V40 retry/ledger/claim-fencing migrations, frontend workspace and regression tests were reviewed together.
- Rule list, activate and preview endpoints are tenant-scoped. The execution service checks tenant membership of referenced resources before side effects; this is source-review evidence, not a live cross-tenant test.
- The UI currently creates drafts with empty conditions/actions and supports activation/listing; the full visual condition/action builder and WhatsApp recipient/variable mapping remain absent.
- Existing SEND_WHATSAPP remains fail-closed; SEND_WHATSAPP_TEMPLATE is not implemented. No live RabbitMQ/event or multi-worker race test was performed.


## M3d — component variable mapping persistence (implementation cycle, 2026-11-30)

- **Status:** implementation in progress; CI verification pending.
- V47 adds bounded tenant template logical-variable mapping JSON. The API derives supported slot keys from sanitized components and validates slot/value keys and expected count before persisting. Partial mappings remain non-dispatchable.
- The template UI persists per-slot logical identifiers, previews them, and resets saved mapping when synchronized component metadata changes.
- **Regression finding:** the prior frontend placeholder regex was over-escaped; fixed in a pure helper module. Four Node tests cover placeholder parsing, slot generation, mapping parsing and preview substitution.
- Local Node verification: 4/4 tests passed. API/PostgreSQL migration and frontend-build CI evidence remains pending; no live Meta sync or sending.
- **Next:** verify CI, then build M2b worker only with dispatch-time tenant/settings/template/mapping/consent checks, claim fencing, retry/backoff, cancellation, rate limits and dead-letter safety. The send path remains disabled.


## M3d implementation recheck — 2026-12-01

- V47 and the mapping endpoint/UI/helper files were re-read from the audit branch. The migration adds bounded JSONB mapping; the helper derives component slots and renders preview placeholders.
- Re-ran the four dependency-free Node tests against the fetched helper/test source in an isolated verification directory: **4/4 passed**. This is not a full repository checkout.
- The GitHub connector did not resolve workflow-run jobs for runs #609/#610 in this session. M3d API/Maven, fresh PostgreSQL migration, and full web-build CI remain **unverified here**; no CI pass is claimed.
- M3d remains implemented with verification pending; outbound delivery remains disabled. M2b dispatch-worker work is not started.


## M3d CI defect and migration correction — 2026-12-01

- CI run #630 surfaced a PostgreSQL 17 fresh-schema migration error: V47 used `jsonb_object_length(jsonb)`, which is not available in this environment. The API job failed before the mapping persistence regression could execute; web and static jobs passed.
- V47 was corrected in commit `53980621d0c610624836423ad7a822bb62f03b88` to use `jsonb_array_length(jsonb_path_query_array(variable_mapping_json, '$.*'))` for top-level object-entry counting, retaining the 20-slot and 8-KB bounds and object-shape constraint. This corrects the failed fresh-schema migration before application; no data was changed or removed.
- CI #631 is pending. M3d remains **implemented, verification pending** until fresh PostgreSQL migration, API tests and web/static jobs pass. Dispatch-worker work remains gated; no outbound send is enabled.


## M3d test-stub correction — 2026-12-01

- CI #631 confirmed the corrected V47 migration applies on fresh PostgreSQL 17 and Flyway reaches v47, but the API suite had one error in the positive mapping test: its Mockito varargs stub did not match the two-UUID query, so the test hit the tenant not-found guard. Negative tests with the same stub pattern could also be false positives.
- A first test-only correction using individual generic `any()` matchers caused overload ambiguity in CI #634 (API compile failure). The stubs now use typed `eq(tenant)` and `eq(template)` matchers to select the intended query varargs overload.
- **Commit:** `816edf7d8028856068ad10d1615f065a4ef4c567`. CI #635 is pending. V47 migration success is verified in #631, but the API regression test, M3d overall CI, and dispatch-worker milestone remain unverified/blocked.


## M3d verification follow-up — test-stub correction (2026-12-01)

- CI #635: static checks and web unit/build passed; API suite failed on one mapping test because its Mockito stub did not match the JdbcTemplate queryForList(String,Object[]) varargs overload.
- The mapping tests now explicitly stub the Object[] overload and assert the tenant/template UUID arguments in a shared helper, including validation and tenant-not-found cases. This avoids false-positive test paths.
- Commit: 449eee8e18a5c9182a26eb08907183e5fdd054d8. Verification of this correction is pending the new CI run. The V47 fresh PostgreSQL migration was verified in #631; overall M3d remains gated until the corrected API tests pass.
- No outbound sending or M2b implementation is enabled yet.


## M3d test helper correction — CI #639 (2026-12-01)

- CI #639 web unit/build and static checks passed; API tests failed in the shared Mockito helper because it cast an expanded varargs UUID argument to Object[] (ClassCastException).
- The helper now checks the full invocation argument list (SQL, tenant UUID, template UUID) and asserts the tenant/template pair directly. This is test-only and does not alter production mapping logic.
- Commit: 77e8c16321657e177d550718c39866649035f675. CI verification pending; M3d remains gated. M2b worker and outbound sending remain disabled.


## M2b source audit checkpoint — 2026-12-01

- Reviewed the queue/service/schema (V42–V44), policy scaffold, consent/controller, settings/controller, template sync/mapping/controller and UI as one connected unit. Enqueue validates recipient/template/language/parameters and enabled/CONNECTED tenant settings, encrypts parameter JSON with a tenant-bound cipher, hashes it, and rejects idempotency payload collisions. Queue rows remain PENDING_POLICY.
- No promotion/worker/claim loop exists; policy is not wired to dispatch and does not verify the persisted component mapping; consent is not serialized with a provider send; opt-out does not cancel queued records; E.164 recipient remains plaintext; there is no status-history/dead-letter worker/rate-limit/provider-send interface. Legacy rows without ciphertext/digest must fail closed.
- Source event readiness: Attendance session-closed and attendance.absent/attendance.late and Finance invoice-created/payment-confirmed are published via the transactional outbox. A due/overdue scheduler is not verified.
- M2b remains blocked until M3d CI is green. Planned gates: recipient encryption migration with legacy rows retained/non-dispatchable, fenced claims, dispatch-time tenant/settings/template/mapping/consent checks, cancellation, bounded retries/rate limits, ambiguous-timeout duplicate protection, failure/dead-letter handling and regression tests. Sending is still disabled.


## M3d CI #645 — regression test helper correction (2026-12-01)

- Static checks and frontend unit/build passed in #645; the API suite reported 193 tests with 3 failures and 1 error, all in the mapping tests, caused by the shared Mockito helper casting the expanded varargs tenant UUID to `Object[]`.
- The helper was corrected to direct stubbing using `anyString(), eq(tenant), eq(template)`, avoiding an answer callback and array cast. Commit `d74c5fbc2d166d2f3e078b6a5a409dafda1a2e23`.
- CI verification of this test-fixture correction is pending. Fresh V47 migration application had already passed in CI #631. M3d is not fully verified; M2b dispatch worker and outbound sending remain gated/disabled.


## M3d CI #649 query-overload follow-up (2026-12-01)

- CI #649 static and frontend jobs passed; API suite had one error in the mapping persistence test. The explicit-array service query did not match the direct tenant/template test stub shape.
- Restored the natural JdbcTemplate varargs call with `tenantId, templateId` in the mapping lookup; the tenant-scoped query and update predicates are unchanged.
- **Commit:** `ff461903bb8a1e6a06b3e7ee95fbc96b3b888590` (service); audit report revision follows.
- The corrected commit's CI is pending. M3d is not verified; M2b worker and live sending remain gated/disabled.


## M3d fixed-overload follow-up (2026-12-01)

- CI #651 static and frontend jobs passed; API tests still errored on the mapping lookup's tenant-not-found path. Repeated varargs Mockito stubs did not reliably match the invocation shape.
- The mapping lookup now uses the fixed JdbcTemplate `queryForList(String,Object[],int[])` overload with tenant/template UUIDs and `Types.OTHER`. Tests stub and capture the fixed arrays, asserting both tenant/template values and types. Mapping validation and tenant update predicates remain unchanged.
- **Commits:** service `1068c18b2c74fc18069c5e053d4bd0b1916566e7`; tests `6a9501e3b2bfcef3547f18aff938a00506e220bb`.
- CI verification remains pending. M3d is not verified; M2b dispatch worker and outbound delivery remain gated/disabled.


## M3d test-helper compile correction (2026-12-01)

- CI #658 failed during API test compilation because one mapping test still called the old helper signature. The remaining call was corrected to the new fixed-overload stub helper.
- **Commit:** `f7e8f0735500cd5a50ed7f88ff1e1ab14edd77c1`. Verification is pending; M3d remains unverified and outbound sending remains disabled.


## M3d CI #664 — JDBC stub mismatch follow-up (2026-12-01)

- CI #664 failed one API test: `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings` reached the tenant-scoped not-found guard because the test stub for the fixed `queryForList(String,Object[],int[])` overload still did not match in the CI mock invocation. Fresh V47 migration validation and the other 192 API tests passed; static and web jobs passed.
- **Conservative correction:** mapping lookup returns to the simpler `queryForList(String,Object...)` binding form with tenant/template UUIDs. The test helper now stubs that varargs-array overload, and the positive test captures/asserts the exact UUID array plus tenant predicate. The update predicate remains tenant/template scoped. No schema or data changes.
- **Verification:** pending CI on this correction. M3d remains unverified until the API test and complete workflow pass; M2b dispatch remains gated and sending disabled.


## M3d follow-up — explicit varargs-array query (2026-12-01)

- CI #665–#668 repeatedly failed the single mapping persistence test with a tenant-scoped not-found guard. The API suite otherwise completed 192 tests; static/web checks passed.
- The mapping query now passes an explicit two-element `Object[]` to the varargs overload so the service invocation matches the test's array stub/capture shape. Tenant-scoped SQL predicates and validation remain unchanged.
- **Verification:** pending CI #674–#676. M3d remains in progress, not verified; M2b worker and outbound sending remain gated/disabled.


## M3d verification blocker — Finance test compile correction (2026-12-01)

- CI #674–#676 failed before tests executed because the duplicate-invoice regression in FinanceControllerTest referenced Mockito `ArgumentCaptor` without an import. This was unrelated to WhatsApp mapping logic.
- Added the missing import in commit `e75893daf70fb8213b24f437d1c29f0596c103ad`. CI #678/#679 is pending.
- M3d remains **in progress, verification pending**; M2b worker and outbound sending remain gated.


## M3d direct-varargs matcher follow-up (2026-12-01)

- CI #678 confirmed the template-mapping persistence test still failed on the tenant-not-found guard despite the explicit-array matcher correction. The current source now uses the natural expanded tenant/template varargs call and direct typed matchers/captors in the helper/positive test. One negative-test helper call remained on the old signature and was corrected in commit `b08e9a75bf629a568c65fd2c06e2c4210f31f92a`.
- **Verification:** pending next CI; M3d remains unverified. No schema/data change; M2b and sending remain gated.


## M3d — replace repeated Mockito varargs failures with PostgreSQL integration tests (2026-12-01)

- CI #683–#685 each passed static and frontend checks but failed the API suite with the same single mapping test error: the mock `JdbcTemplate` lookup returned an empty list and the tenant-scoped not-found guard was reached (197 tests, one error per run).
- The mapping persistence tests depended on brittle Mockito varargs matching. They now run against PostgreSQL 17 in `WhatsAppTemplateMappingPostgresTest`; the mock-only service test no longer stubs this query.
- Integration coverage: valid mapping persisted/read back; unsupported slot and logical identifier rejected; provider slot-count mismatch rejected; tenant mismatch returns not-found and leaves persisted mapping unchanged.
- Test safety: dedicated `projexa_phase1` URL guard, Flyway clean disabled, unique test tenant/template IDs, exact-ID cleanup only.
- Commit: `dc2987bc3466feda44e041361005cb741210e538` (integration tests) and `d66fff9bb18d8bdc7c3304a5a11473c90f5baa45` (remove brittle tests).
- Status: CI pending. Do not start M2b or enable sending until this fresh API run is green and M3d is verified.


### CI #683 module recheck

- API logs confirmed FinanceControllerTest 10/10, AttendanceControllerTest 13/13, and AutomationControllerTest 8/8 passed. Overall CI #683 was still red solely on the mapping persistence mock path; the replacement PostgreSQL integration tests are awaiting a fresh run.


## Admissions/CRM event readiness — audit checkpoint (2026-12-01)

- Admissions controller and frontend source reviewed with tenant-scoped SQL, transactional lead conversion, follow-up/activity endpoints and validation. CI #683 reported AdmissionsControllerTest 9/9 passed.
- No transactional Admissions outbox event was verified for lead creation, stage changes, follow-ups or conversion. CRM WhatsApp automation is not wired; event publication will be considered after M2b dispatch is stable. The missing follow-up/activity UI is a tracked product-scope gap, not a confirmed bug.
- PostgreSQL mapping integration test safety was tightened: it requires both the dedicated `projexa_phase1` database name and a local host (`localhost`/ `127.0.0.1`), uses Flyway with clean disabled and removes only its uniquely created tenant.


## M3d CI #694 follow-up and timetable event readiness — 2026-12-01

- CI #694 on commit `8a57b766c24ed7b1d84bbb7fa4f3cb2f45d053d6` completed with static and web jobs green but the API job failed. The available GitHub connector exposes job status/steps but not the API test log text for this run; the exact failing test/message is not confirmed here. Do not infer it from earlier matcher failures. The PostgreSQL mapping integration-test revision remains **unverified** until the API job is green.
- Timetable source recheck: create/update/delete in `TimetableController` are direct JDBC writes and no transactional outbox event is published for timetable changes in this controller. M7 timetable/class-change automation is not wired and remains deferred. A future event contract should be added with the schedule mutation in the same transaction and should avoid leaking full timetable/recipient PII into the event payload.
- M2b worker and live outbound sending remain gated. No Meta credential, approved template, provider delivery or webhook integration is claimed.


## M3d JSONB assertion correction — 2026-12-01

- CI #694 and #699 both failed one integration-test assertion after the mapping had been persisted: the test searched the JSONB text for compact key/value strings, but PostgreSQL JSONB serialization includes spaces. The log confirmed 197 tests with one failure and no errors; the mapping test assertion was the only reported failure.
- Test-only correction in commit `2d39c578`: deserialize the JSONB result with Jackson into a map and assert slot values. The mapping service, tenant SQL, schema and persisted payload are unchanged.
- **Status:** M3d still awaits fresh CI on this correction. Do not start M2b or enable outbound sending until the API suite passes.


## Homework event readiness — audit checkpoint (2026-12-01)

- Homework controller writes assignments/submissions directly through JDBC and does not publish a transactional domain/outbox event for assignment creation, update, grading or deletion in the reviewed path. M7 homework-reminder wiring remains deferred until an event contract is added and outbound dispatch is stable.
- The homework delete path was hardened to preserve submitted work: transactional row lock plus a tenant-scoped submission count prevents cascade deletion when submissions exist; grading uses the assignment row lock to serialize against deletion. No data/migration changes.
- M3d test correction is pushed in commit `2d39c578`; CI #702/#703 and subsequent runs are pending. The exact CI #694/#699 failure was the JSONB text-spacing assertion, not a reported mapping write defect. Do not start M2b until the new API test run is green.


## M3d compile correction and homework submission-lock review — 2026-12-01

- CI #702–#713 showed the JSONB assertion correction still failed API test compilation because the Jackson readValue checked exception was undeclared. Commit `19259725` adds `throws Exception` to that test method. CI #714 static and web jobs passed; API remains in progress at this revision.
- Homework event-readiness source review also confirmed the portal submit path locks the assignment row before its upsert. The hardened grade/delete paths use the same row lock. This is source-level serialization review, not a PostgreSQL concurrency test.


## M3d verification complete — CI #721 (2026-12-01)

- CI #721 on commit `8f89687e` passed static checks, web unit/build and API: **204 tests, 0 failures/errors**. `WhatsAppTemplateMappingPostgresTest` ran against PostgreSQL 17 with 4/4 passing, including persisted mapping read-back, validation rejection and wrong-tenant isolation. M3d is **verified**.
- Web unit tests: 8/8 passed (template-slot tests plus timetable/homework load-state regressions); frontend build passed. CI #721 link: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46563489939
- M2b durable dispatch worker is now unblocked by M3d, but has not started in this cycle. Next implementation gate: queue claim/fencing, dispatch-time settings/template/consent checks, idempotency, rate-limit/retry/dead-letter and recovery tests. Sending remains disabled.

## Exam/results event readiness — M8 checkpoint (2026-12-01)

- Exam submit now rejects when exam status is no longer SCHEDULED/LIVE, and results generation/publication reject while attempts remain IN_PROGRESS. CI #721 passed the new lifecycle tests and the full API suite.
- No transactional exam/result outbox events were verified for submission, result generation or result publication. M8 result notifications are deferred pending event wiring and the outbound worker foundation.
- Existing V26 migration risk is documented in the engineering audit: it deletes duplicate submitted attempts and their answer rows during historical deduplication. This migration was not changed; production operators must back up and reconcile duplicates before applying it.


## M2b-1 recipient protection for new queued messages — 2026-12-01

- Migration V48 adds recipient ciphertext and tenant-bound fingerprint columns for new queue records, relaxes recipient_e164 to permit NULL, and enforces either legacy plaintext-only or protected ciphertext/hash storage. It does not backfill or delete existing records.
- New enqueue writes protected recipient data and leaves recipient_e164 NULL; idempotency comparison supports the protected hash and legacy plaintext fallback. Queue regression tests ran 6/6 in CI #727.
- CI #727 API failed only on the fresh migration smoke test's hardcoded schema version 47 (actual 48). Commit `92104d15` updates the test to version 48 and asserts the new columns/constraint; CI #728 is queued. M2b-1 remains in progress until that migration test passes.
- Existing legacy queue records remain plaintext; no migration to rewrite/delete them is planned without approval. No provider dispatch or outbound send is enabled.
- Next submilestone M2b-2: claim-token fenced dispatch worker, Meta template-send method, dispatch-time consent/settings/template/mapping checks, rate-limit reservation, retry/backoff, dead-letter and ambiguous transport-failure policy.


## M2b-1 verified — CI #728 (2026-12-01)

- CI #728 passed static, frontend unit/build and fresh PostgreSQL API migration tests: **205 API tests, 0 failures/errors**. Migration V48 was applied and the smoke test verified recipient protection columns/constraint. `WhatsAppMessageQueueServiceTest` 6/6 and `PhaseOnePostgresMigrationTest` 1/1 passed.
- M2b-1 recipient protection is **verified**. New queued recipients use tenant-bound ciphertext/hash; legacy plaintext rows remain unchanged.
- M2b-2 dispatch worker is the next milestone and has not started. No outbound send/provider delivery is enabled.


## M2b-2 integration-point review — dispatch worker not started (2026-12-01)

- Queue schema V42 already has statuses, `attempt_count` (max 5), `next_attempt_at`, `claimed_at`, `claim_token`, provider message ID, error text and due/stale indexes. A worker/claim routine is not present.
- Queue service currently enqueues only (`PENDING_POLICY`), and policy service rechecks enabled/connected settings, approved template, variable count and consent. It does not yet construct provider component payloads from the saved variable mapping.
- Meta API interface/client currently provides connection test and template sync only; template send is not implemented.
- M2b-2 implementation order: fenced `SKIP LOCKED` claim; dispatch-time tenant/settings/template/mapping/consent revalidation; build mapped Meta template payload; per-tenant rate-limit reservation; send result/status persistence guarded by claim token; retry/backoff for explicit retryable provider responses; dead-letter and manual-review for ambiguous transport outcomes to avoid blind duplicate sends; cancellation/disable checks and recovery tests.
- Meta Cloud API has no proven idempotency guarantee in this codebase; worker tests and docs must distinguish internal queue idempotency from possible provider duplicate delivery after an ambiguous response. Sending stays disabled until worker verification.


## M2b-2 policy guard follow-up — 2026-12-01

- The policy scaffold now validates the persisted component-slot mapping before returning `ELIGIBLE`: component-slot count must match template metadata; mapping keys must exactly cover the parsed slots; and the supplied parameter keys must equal the unique logical variables referenced by the mapping.
- Repeated component slots may intentionally reuse one logical parameter. Incomplete/corrupt mappings and mismatched logical parameter sets fail closed.
- Regression tests cover incomplete mappings and repeated slot-to-logical-variable reuse, alongside approval, consent and tenant checks.
- **Verification:** CI #734 passed static checks, web unit tests/build, and 207 API tests (0 failures/errors); the policy guard regression suite passed 7/7.
- **Status:** Policy-mapping guard is verified. Queue claiming/provider send is not implemented; M2b-2 remains in progress and outbound sending remains disabled.


## M2b-2 policy guard — verified (2026-12-01)

- The dispatch-policy scaffold now validates stored component-slot mappings and logical-variable sets before returning `ELIGIBLE`, including repeated-slot reuse and fail-closed incomplete/corrupt mappings.
- CI #734 verified static checks, web unit/build and 207 API tests; `WhatsAppDispatchPolicyServiceTest` 7/7.
- **Verified scope:** policy eligibility guard only. Durable queue claiming, provider template sending, delivery persistence, retry/backoff, rate limiting, cancellation and dead-letter worker remain unimplemented. Sending remains disabled.

## Communication audit — verified in CI #738 (2026-12-01)

- DIRECT conversation participant cardinality guard and stale list/error/retry-state correction verified by CI #738.
- API Maven tests, static/migration checks, web unit tests and frontend build passed.
- CI #738: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46570639794

## Next milestone: M2b-2 durable dispatch worker

- Implement claim-token fenced `SKIP LOCKED` claiming, dispatch-time settings/consent/approved-template/mapping checks, provider payload construction, per-tenant rate-limit reservation, guarded persistence, bounded retry/backoff for explicit retryable responses, dead-letter/manual-review for ambiguous transport outcomes and recovery tests.
- Meta provider idempotency remains unproven; do not blindly retry ambiguous sends or enable live dispatch before verification.



## M2b-2a — Meta template-send interface scaffold (2026-12-01)

- Added the provider abstraction method for sending a template with already-built components, plus a bounded HTTPS POST implementation against the Cloud API phone-number `/messages` endpoint.
- Provider response classification: successful response requires a usable provider message ID; explicit HTTP 429/5xx responses are marked retryable; transport exceptions and unconfirmed 2xx responses are marked ambiguous and **not automatically retryable**. Provider error bodies are not copied into stored error text.
- Regression tests cover the successful request shape, explicit rate-limit response, ambiguous transport outcome and invalid request rejection.
- **Status:** implementation and CI verification pending. This is only the provider-send interface/client submilestone. Queue claiming, policy revalidation at dispatch, component-mapping payload builder, rate-limit reservation, fenced persistence, retries/dead-letter recovery and live sending remain unimplemented and gated.


## M2b-2a — compile failure correction (2026-12-01)

- CI #46575512633 failed at test compilation: the newly appended send tests were outside the class closing brace, triggering unnamed-class/preview errors.
- The methods were moved into the existing test class and the class closing brace restored. Assertions were retained.
- **Status:** correction committed; CI verification pending.


## M2b-2a — test declaration syntax correction

- CI #46575770503 found two syntax errors in new test declarations caused by missing whitespace in `throws Exception`. Both declarations were corrected without removing or weakening tests.
- **Status:** correction committed; CI pending.


## M2b-2a — VERIFIED (CI #46575902795, 2026-12-01)

- Meta template-send provider interface/client and tests passed: `MetaWhatsAppCloudApiClientTest` 12/12.
- CI #46575902795: static checks passed; API 212/212; web unit tests 13/13; frontend build passed.
- **Verified scope:** bounded HTTPS POST method, request validation, success message-ID confirmation, 429/5xx explicit-response retry classification and ambiguous transport handling. It is not wired into the durable worker and does not enable outbound sending.
- Next: M2b-2b durable queue worker and its fencing, dispatch-time revalidation, component mapping, rate-limit reservation, status persistence and retry/dead-letter/recovery tests.
- CI: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46575902795


## Reports audit checkpoint — 2026-12-01

- Reports audit identified and corrected the attendance denominator/numerator inconsistency at source level: the report now uses marked records from closed sessions and treats late as attended, matching the attendance summary semantics.
- Frontend dashboard/attendance report loads, errors, retries and empty states are now independent. API and web regression tests are added; CI is pending.
- This checkpoint does **not** advance M2b-2 worker implementation. Durable queue claiming, dispatch-time policy checks, mapped payload construction, tenant rate-limit reservation, fenced persistence and safe retry/dead-letter recovery remain the next WhatsApp milestone.


## Reports CI compile correction (2026-12-01)

- Reports CI #747 failed at compile-time in the reflection-based permission annotation test because it did not declare `NoSuchMethodException`. The test method now declares `throws Exception`; no assertions or production code were weakened or changed for this correction.
- Correction commit `be9ec06797cc999c37c35d563d152720a9eedcf2`; fresh CI verification is pending. Reports remains unverified until all CI jobs pass.


## Reports verified — CI #748 (2026-12-01)

- Reports module regression fix is verified in CI #748: static checks, API 214/214, frontend unit tests and build passed.
- Reports is closed for this audit checkpoint; no migration was added. CI #750 also verified the follow-up documentation commit.
- **Next milestone:** M2b-2b durable dispatch worker. The queue claim/fencing, dispatch-time policy revalidation, mapped component construction, tenant rate reservation, guarded persistence, retry/backoff and ambiguous-send dead-letter behavior are not yet implemented. Keep the global send gate off until verified.


## M2b-2 claim/fencing submilestone — CI pending (2026-12-01)

- Added `WhatsAppMessageClaimService`: due-row claiming via `SKIP LOCKED`, attempt-limit/due-time filters, unique claim tokens and fenced result transitions.
- Stale PROCESSING claims go to DEAD_LETTER/manual review; they are not blindly requeued, since the provider outcome may be ambiguous.
- PostgreSQL regression tests cover claim separation, stale-token fencing, successful fenced status update, stale-claim reaping, due time and attempt limits.
- **Status:** code/tests pushed; CI pending. This is a claim/fencing submilestone only, not a sender or scheduled worker.
- **Remaining:** dispatch-time tenant settings/consent/template/mapping checks, Meta component construction, tenant rate reservation, provider send, explicit retry/backoff, ambiguous-send dead-letter handling and worker scheduling. Sending stays disabled.


## Finance event readiness — M6 integration checkpoint (2026-12-01)

- Source review confirmed transactional finance events: `finance.invoice.created` on invoice creation and `finance.payment.confirmed` after verified payment and live-balance recheck. The `JdbcDomainEventPublisher` stores them in the outbox; the existing publisher delivers them.
- Finance controller test coverage was verified in CI #748: `FinanceControllerTest` 10/10; full API suite 214/214.
- **Ready event:** payment-confirmation automation can later consume `finance.payment.confirmed`, but must revalidate consent/template/settings and ensure the payload is tenant-scoped and minimized.
- **Gap:** due/overdue reminders need a new reliable scheduled producer or outbox event and live balance revalidation; no such reminder event was verified in the FinanceController path. Partial payments must use current outstanding balance, and fully paid invoices suppress reminders.
- Do not wire financial WhatsApp actions until M2b durable dispatch is verified.


## M2b-2 claim/fencing primitive — verified by CI #752 (2026-12-01)

- CI #752 passed static, API and web jobs. API suite: **217 tests, 0 failures/errors**; `WhatsAppMessageClaimPostgresTest` 3/3 on fresh PostgreSQL migration state V48.
- Verified due-row claim SQL with `SKIP LOCKED`, attempt limit, claim-token fencing, guarded result transition and stale-claim dead-letter/manual-review behavior. No migration was added.
- **Not implemented:** dispatch-time policy revalidation, provider payload construction, tenant rate reservation, send/retry/dead-letter delivery worker and scheduling. Sending remains disabled.
- CI: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46600801238


## M2b-2c — dispatch preflight and component payload construction (2026-12-01)

- Added a preflight service that rejects legacy plaintext-only recipient/payload records, decrypts protected data, verifies the tenant recipient fingerprint and parameter SHA-256 digest, checks the current enabled/connected tenant configuration, decrypts the provider token internally, and re-evaluates the current approved template, exact mapping and consent/revocation policy before constructing any payload.
- Payload builder supports dynamic text HEADER/BODY parameters and a single dynamic URL variable per URL button; unsupported component shapes, missing slot mapping and logical-variable mismatch fail closed.
- Regression tests cover supported payload shape, mapping mismatch, legacy recipient suppression, digest mismatch, current-consent preflight and revoked-consent suppression.
- **Status:** code committed; CI verification pending. No local Maven test was run because the repository clone attempt could not resolve GitHub DNS. This preflight does not send, schedule, rate-limit or persist delivery state.
- **Next milestone:** rate-limit reservation and worker orchestration, with explicit retry classification and fenced persistence. Keep outbound sending disabled.


## M2b-2c CI compile correction (2026-12-01)

- CI #755 static checks and frontend unit/build passed, but API test compilation failed because the legacy-recipient test called the checked-exception digest helper without declaring `throws Exception`. The test declaration was corrected; no assertions were removed or weakened.
- **Verification:** correction committed; fresh CI pending. The API job stopped at test compilation before running the Maven suite.


## M2b-2c — CI #756 verified (2026-12-01)

- CI #756 verified the preflight/payload-construction milestone: API Maven suite **223/223**, `WhatsAppDispatchPreparationServiceTest` **6/6**, `WhatsAppMessageClaimPostgresTest` **3/3**, static checks, frontend unit tests and build all passed.
- CI #755's checked-exception test compilation defect was corrected and the complete run #756 succeeded.
- No live sending or delivery, worker orchestration, rate reservation, scheduled processing or delivery-status persistence is verified. Keep the outbound sending gate disabled.
- CI #756: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46607401200

## Preflight diagnostic redaction (2026-12-01)

- Source audit found the generated record `PreparedDispatch.toString()` could include bearer token, recipient phone and component payload contents.
- Override now redacts token/recipient and omits component values (count only). Regression test verifies those sensitive strings are not present.
- **Status:** implementation and test committed; fresh CI pending. Next: verify the redaction test, then proceed to worker orchestration/rate-limit reservation only with explicit ambiguity handling and fenced persistence.


## M2b-2c — CI verified (2026-12-01)

- CI #756 verified the preflight/payload-construction milestone: API **223/223**, static checks, web unit tests/build all passed.
- CI #757 verified diagnostic redaction production source; CI #758 verified the redaction regression test and the full API suite **224/224**. WhatsAppDispatchPreparationServiceTest passed **7/7**.
- PreparedDispatch diagnostic output now redacts bearer token and recipient, and omits component contents. No provider worker, rate reservation, scheduled sending or delivery persistence is enabled.
- CI #756: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46607401200
- CI #757: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619647276
- CI #758: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619674842

## Homework module source audit — reminder-event readiness (2026-12-01)

- Backend source review verified tenant-scoped assignment/submission access, active batch/teacher/enrollment checks, grading upsert and row-lock guards. No new backend defect was identified in this pass.
- Frontend submission-list state now clears stale rows and fences overlapping requests; Retry is available on failure. New helper tests and the web test-script inclusion are pending CI verification.
- Homework reminder event wiring is not implemented. The source event/outbox contract and dispatch-time student/batch/assignment state checks still need a separate implementation milestone before messages are sent.


## Homework reminder event readiness — audit checkpoint (2026-12-01)

- The Homework source audit found no new backend defect. The frontend stale-submission/race fix and its tests passed CI #767 (API **224**, web unit **24**, static checks/build all successful).
- This audit does not implement homework reminders or event publication. Assignment lifecycle events, eligible recipients/guardian mapping, consent and event-time assignment/batch checks remain required before wiring WhatsApp reminders.
- CI #767: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46620046200


## M2b-2d — tenant rate-limit reservation foundation (2026-12-01)

- Added migration V49: per-tenant 60-second rate-limit window and claim-token reservation ledger. New tables contain throttle metadata only; they do not duplicate recipient/message payloads.
- Added row-locked reservation service with a conservative default limit of 30 per tenant per minute, duplicate-token suppression, tenant isolation, and a throttled retry-at-window-end result. The limit can be constructor-tuned for focused tests/deployment review; no settings UI or external Meta tier discovery is present.
- PostgreSQL regression tests cover duplicate reservation, tenant isolation, window reset, limit exhaustion and concurrency. Fresh migration smoke checks now target V49.
- **Status:** implementation pushed; CI pending. Worker integration and provider sending remain disabled.
- **Operational limitation:** reservation records are indexed by timestamp but no retention/cleanup job is implemented yet; review retention before high-volume production.
- **Next:** worker orchestration (dispatch-time preflight, rate reservation, Meta send, fenced result persistence and explicit retry/dead-letter policy) after CI verification.


## M2b-2d — CI verified (run #770, 2026-12-01)

- CI #770 verified V49 and the tenant rate-limit reservation foundation: static checks, API Maven/PostgreSQL suite **227 tests, 0 failures/errors/skips**, web unit tests and build all passed.
- `WhatsAppTenantRateLimitPostgresTest` passed **3/3**, including concurrent reservations (the default test scenario uses a 3-slot limit and 8 concurrent claim tokens), duplicate-token suppression, tenant isolation and window reset. `PhaseOnePostgresMigrationTest` verified fresh migration state V49.
- **Verified scope:** rate reservation primitive only. No worker consumes it; sending, scheduling, delivery-state persistence and provider-result retries remain disabled/not implemented.
- CI #770: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46628127495
## M2b worker orchestration checkpoint (2026-12-01)

- **Implementation:** added the scheduled, one-record-per-tick dispatch worker behind `app.whatsapp.dispatch.enabled`, defaulting to false. A deployment must explicitly set `WHATSAPP_DISPATCH_ENABLED=true`; the poll interval is bounded by configuration (`WHATSAPP_DISPATCH_POLL_MS`, default 5 seconds).
- **Worker flow:** stale claims are sent to manual-review dead letter; claim → preflight → tenant-rate reservation → current consent/settings/template/mapping revalidation → claim-token check immediately before Meta call → fenced result persistence.
- **Outcomes:** successful responses persist a confirmed provider message ID; explicit retryable non-ambiguous failures use bounded exponential backoff; ambiguous transport/provider outcomes and duplicate rate reservations go to manual-review dead letter; non-retryable rejection is FAILED; settings/consent suppression is CANCELLED. Rate-limit deferral releases the claim without consuming provider attempt budget.
- **Rate ledger retention:** old per-tenant reservation-token records are pruned after two minutes to avoid unbounded token-ledger growth. Throttle metadata remains tenant-scoped.
- **Regression tests:** worker tests cover default-off gate, no queue record, consent suppression, throttle deferral, second preflight suppression, successful send, bounded retryable response, ambiguous outcome, duplicate reservation, and lost claim fencing. PostgreSQL tests cover claim fencing/rate-limit attempt release and reservation-ledger pruning.
- **Status:** implementation committed; fresh CI pending. This verifies mock/provider-interface orchestration only once CI passes; no live Meta account, template approval, credentials, provider delivery or runtime scheduling is claimed.
- **Limitations:** queued messages are not yet linked to Automation rule IDs/events and there is no message cancellation UI/API. The worker gate remains disabled by default. The queue is not yet wired into `SEND_WHATSAPP_TEMPLATE` actions or finance/attendance producers. Ambiguous provider outcomes are deliberately not retried.
- **Next milestone:** verify worker code and PostgreSQL tests in CI, then build a tenant-scoped message cancellation endpoint and automation action/queue wiring with reliable event deduplication. Keep live sending disabled until external setup and operational controls are reviewed.

## M2b worker CI #774 correction checkpoint (2026-12-01)

- CI #774 static checks and web unit/build jobs passed. API tests exposed two test-only defects: the retention test expired ledger timestamps but not the associated rate-window counter, so the new reservation was correctly throttled; the worker fencing test mixed Mockito matchers with a literal argument.
- Corrected the retention fixture to expire both ledger record and rate-window counter, and used `eq("SENT")` consistently in the Mockito verification. Production worker/rate-limit code and assertions were not weakened.
- Fresh CI pending. API #774 reported 239 tests with 1 failure and 1 error; no production code failure was reported.

## M2b worker orchestration — CI #775 verified (2026-12-01)

- CI #775 on commit `dba1e056d695468ccec3ee0659e6b1374e563767` passed static checks, API Maven/PostgreSQL tests, web unit tests and the production frontend build.
- API: **239 tests, 0 failures/errors/skips**. `WhatsAppDispatchWorkerTest` **10/10**, `WhatsAppTenantRateLimitPostgresTest` **4/4**, and `WhatsAppMessageClaimPostgresTest` **4/4**. Fresh PostgreSQL verified migrations V1–V49.
- Web: **26/26** unit tests and production build passed; static source/migration checks passed.
- CI #774 exposed two test fixture/matcher defects; both were corrected without changing production logic or weakening assertions. CI #775 is the passing verification.
- **Verified scope:** gated worker orchestration, claim/rate-limit/consent/template preflight, explicit retry classification, ambiguous-result dead-letter, fenced provider-result persistence, and rate-ledger retention. Sending is default-disabled; no live Meta credential/account/template or delivery evidence is claimed.
- CI #775: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46635001528


## M2b-2e and M5 action integration — implementation checkpoint (2026-12-01)

- Added V50 `whatsapp.messages.manage` and owner/admin grants.
- Tenant-scoped message history excludes recipient and parameter ciphertext/plaintext. Pending-policy, queued and retry-wait messages can be cancelled with a row lock. Processing/terminal records are not rewritten; processing cancellation is reported as too late because provider acceptance may already be in flight.
- The existing Automation Center UI had an actionless create payload, conflicting with the activation guard. It now builds `SEND_WHATSAPP_TEMPLATE` action configs with recipient path, template/language and logical variable path mappings.
- The existing Automation Execution Service now queues the action using bounded nested payload paths and stable run/action idempotency key. It remains an asynchronous queue action: no direct Meta call occurs in rule execution, and dispatch-time policy checks remain in the worker.
- Regression tests added for cancellation/tenant isolation/PII-free history, mapping resolution, missing-path failure, idempotency key shape and action-config validation.
- **Status:** implementation committed; CI pending. Event payload recipient enrichment, live attendance/finance action activation and live Meta delivery remain unverified. No user phone is copied into the history response.
- **Verification limitation:** the fresh-schema migration test was updated to assert V50 and the owner/admin message-management grants. The GitHub combined commit-status endpoint returned no status entries for the latest commit at this checkpoint; CI results therefore remain pending/unverified here.
- **Source-only structural check:** brace/parenthesis balance and public class/file naming checks passed for the changed Java main sources; brace/parenthesis balance also passed for the changed Java test files. This is not compilation or test execution.
- **Next:** CI verify the action/cancellation implementation; then wire attendance and payment-confirmation sources only after the source event payloads and tenant-safe recipient resolution are audited. Finance due/overdue reminders require their own scheduler and live outstanding-balance suppression.


## M6 recipient resolution — implementation checkpoint (2026-12-01)

- **Status: VERIFIED by CI #802.** WhatsApp automation actions now resolve recipient mode `PAYLOAD_PATH`, tenant-scoped `STUDENT_PHONE`, or `PRIMARY_GUARDIAN_PHONE` using the student ID in attendance/payment event payloads. Primary guardian resolution fails closed unless exactly one primary guardian phone is present. Raw phone numbers remain out of outbox events.
- Added bounded special parameter paths `student.name`, `student.firstName`, `student.lastName`, and `student.admissionNumber`; the tenant-scoped active-student lookup supplies these variables when the event payload lacks them. The UI configures recipient mode and student ID path.
- Added regression tests for primary-guardian/student-phone lookup, missing guardian suppression, tenant predicates, variable resolution and action-config validation. No migration was added.
- **Next:** CI verify the recipient resolver; then exercise the minimized attendance.absent/late and finance.payment.confirmed payloads in dry-run test rules, without enabling delivery. Finance due/overdue reminders require a separate reliable producer and current-balance suppression.


## M6 CI checkpoint and migration-fixture correction (2026-12-01)

- CI #801 verified the new recipient resolver tests: `AutomationExecutionServiceTest` **21/21** and `AutomationControllerTest` **12/12**; static checks and frontend unit/build passed.
- API overall failed only at the pre-existing fresh-migration test assertion requiring an `INSTITUTE_ADMIN` role grant. The bootstrap schema seeds `INSTITUTE_OWNER` only; the V50 admin grant is conditional when such a role exists.
- The incorrect assertion was removed from the fresh migration test; owner grant/version assertions remain. **Correction CI pending.**
- CI #801: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46658784276


- **Recipient-format limitation:** student/guardian phone records must already be E.164 (with country code). The automation resolver does not infer a country or rewrite contact records.


## M7 — due/overdue reminder event producer (implementation checkpoint, 2026-12-01)

- Migration V51 and a tenant-local 09:00 reminder producer were added. Due-date reminders are emitted on the due date; overdue reminders are emitted on days 1, 3 and 7. A unique ledger suppresses duplicate events across repeated polling.
- Active automation-rule gating avoids producing events when no subscriber rule is active. The outbox payload contains invoice/student IDs and balance metadata only—no phone numbers.
- Candidate query is tenant-scoped and filters active students, unpaid/partially-paid invoice status and positive outstanding balances. Invalid tenant timezones are skipped.
- **Verification:** CI #804 passed static checks, API **261/261**, frontend unit tests and production build. The fresh-PostgreSQL migration test verified V51 and the reminder ledger/index/constraint. This milestone does not implement queued-message invoice metadata or dispatch-time balance revalidation.
- **Next milestone (M7b):** link queued reminder messages to the invoice and revalidate invoice status, outstanding balance, reminder date and mapped balance variables at final provider preflight. Live sending remains default-disabled.



## M7 dispatch safety guard (2026-12-01)

- Finance DUE/OVERDUE reminder payloads are fail-closed in the Automation Engine: the WhatsApp action cannot queue them until M7b invoice-linked dispatch-time balance/date revalidation is implemented.
- This prevents snapshot-balance reminder delivery even if the worker send gate is manually enabled. CI verification pending.


## M7 scheduler resilience follow-up (2026-12-01)

- **Finding:** the producer's original 09:00–09:14 poll window could miss the current day's due/offset events if the application restarted or polling was delayed past 09:14.
- **Fix:** tenant-local polling now starts at 09:00 and continues through the rest of the local day. The idempotent reminder ledger remains the duplicate-suppression boundary; event offsets and eligibility were not broadened.
- **Regression tests:** 08:55 local is still skipped; a delayed 11:30 local poll emits a due candidate.
- **Status:** source/test commit pending CI verification. No provider dispatch is enabled.


## M7b-1 — invoice linkage foundation (implementation checkpoint, 2026-12-01)

- Forward-only migration V52 adds optional tenant-composite-FK invoice linkage and reminder kind/date/offset columns to WhatsApp queue records. Existing rows remain NULL and untouched; no backfill/deletion is performed.
- Queue requests validate metadata completeness and DUE/OVERDUE offsets and persist the linkage. Fenced claims now return the same metadata to the dispatch-preflight layer.
- Regression coverage added for metadata persistence/validation and claim mapping; fresh-schema migration smoke assertions advance to V52.
- **Status:** code pushed; fresh CI verification pending. Finance reminders remain fail-closed in the Automation Engine; this milestone does not yet link rule payloads to queue records or revalidate live invoice balances at provider preflight.
- **Next:** wire event payload metadata into queue actions, then implement live invoice status/balance/date validation and refresh reserved template variables before policy evaluation and provider payload construction. Keep the dispatch gate disabled until that work is verified.



## M7b-1 CI #824 fixture correction (2026-12-01)

- CI #824 static checks and frontend tests/build passed; API compilation failed in a test fixture because `Map.of` was used with more than ten key/value pairs.
- Replaced the fixture with explicit `LinkedHashMap` population in commit `285a93bd9454d1d157c3647b1a1ff49fe3e41aa0`. No production code or assertions were weakened.
- Fresh CI verification pending. M7b remains incomplete: event-to-queue invoice metadata wiring and dispatch-time live invoice/balance/date checks are not yet implemented. The finance reminder queue guard stays active and provider sending remains disabled.


## M7b-1 CI #830 verification and M7b-2 metadata wiring (2026-12-01)

- CI #830 passed all three jobs (static, API Maven/PostgreSQL, frontend unit/build), verifying the V52 invoice metadata migration and the corrected claim test fixture.
- M7b-2 code now extracts invoice ID, reminder kind, reminder date and days-overdue metadata from finance reminder payloads and passes it into the existing queue-request linkage fields. Tests cover valid linkage, incomplete/invalid offsets, and unrelated payloads.
- The finance queue guard remains fail-closed; extraction is not authorization, and no finance reminder queue insert/provider send is enabled. Fresh CI for the M7b-2 commits is pending.
- **Next:** live tenant-scoped invoice status/balance/date/timezone preflight and reserved template-variable refresh with PostgreSQL regression tests; do not lift the guard before verification.


## M7b-3 — live invoice preflight (implementation checkpoint, 2026-12-02)

- Dispatch preparation now invokes a tenant-scoped finance preflight before consent/template policy evaluation and provider component construction.
- Eligible invoice snapshots must be active-student, UNPAID or PARTIALLY_PAID, positive outstanding balance and internally consistent paid/status values.
- Tenant-local reminder date and DUE/OVERDUE offset are recalculated. Current student phone or a unique current primary-guardian phone must still match the recipient.
- Supported reserved invoice variables are refreshed from the current snapshot; unsupported variables suppress the message.
- Tests added for partial payments, paid suppression, missing invoice, stale date/offset, primary-guardian linkage and unsupported variables. Fresh CI pending.
- Queue guard remains fail-closed. The read-only preflight is not atomic with the external provider side effect, so the final payment race is not eliminated; a synchronization/outbox decision is required before lifting the guard.


## M7b-3 CI #837 verification (2026-12-02)

- CI #837 passed static checks, API Maven/PostgreSQL test job and frontend unit/build.
- Verified code-level preflight ordering and bounded invoice variable refresh. Unit tests use mocked JDBC; dedicated PostgreSQL SQL/tenant-boundary tests for this preflight remain outstanding.
- The queue guard remains fail-closed and the dispatch worker remains default-disabled. The preflight is not atomic with provider delivery, so payment race mitigation remains required.
- **Next M7b-4:** add PostgreSQL preflight tests and a reviewed synchronization/outbox design before enabling finance reminder queueing.


## Finance reminder producer atomicity checkpoint (2026-12-02)

- **Finding/fix:** the reminder dedupe-ledger insert and outbox publication were not in the same transaction. A publisher failure could leave a ledger entry that prevented retry. `FinanceInvoiceReminderEventService.publishReminder` now has `@Transactional` so both writes share the transaction when invoked through Spring.
- **Regression:** added an annotation-contract test; PostgreSQL rollback simulation remains outstanding. Fresh CI verification is pending.
- **M7b-4 race review:** FinanceController.verifyPayment locks the invoice during payment verification, but WhatsApp preflight is read-only and ends before the provider request; the worker's claim-token check fences queue ownership, not invoice/payment concurrency. A send/payment race is therefore still possible if finance reminder queueing is ever enabled.
- **Guard:** no change. Queueing of DUE/OVERDUE finance reminders remains blocked; worker sending remains default-disabled.
- **Next:** CI verification and PostgreSQL rollback test; then design and test an explicit shared synchronization/reservation boundary before lifting the guard. Avoid holding long database transactions across provider calls unless a reviewed operational design justifies it.


## CI #843 compile correction (2026-12-02)

- API compilation found a duplicate `@Transactional` import and duplicate annotation on `FinanceInvoiceReminderEventService.publishReminder`. The annotation is not repeatable.
- Removed the duplicate while retaining a single transactional boundary. Correction commit: `2d3429725287aa3fd01e3efab95103b01d81f01f`.
- Static and web jobs from #843 passed; API job failed at compilation. Fresh verification is pending.
- M7b-4 remains incomplete: PostgreSQL rollback coverage and payment-versus-dispatch synchronization are outstanding. Finance due/overdue reminders remain fail-closed; the worker remains default-disabled.


## Attendance source audit checkpoint (2026-12-02)

- Source review verified that closing an OPEN attendance session publishes `attendance.session.closed` and per-student `attendance.absent`/`attendance.late` events for active enrollments with explicit ABSENT/LATE records. Payloads include student IDs and attendance/session linkage, not phone numbers.
- The controller and V10 schema source audit found no new reproducible defect in this pass. Session/roster/batch queries remain tenant-scoped; recipient lookup belongs in the WhatsApp resolver.
- **Not verified:** end-to-end event→Automation rule→queue→dispatch integration, PostgreSQL concurrency tests for session close/marking, or live Meta delivery. The worker is default-disabled.


## M7b-4 — PostgreSQL rollback regression (implementation checkpoint, 2026-12-02)

- Added an isolated PostgreSQL regression test that exercises the `@Transactional` producer through a Spring transaction proxy: an injected publication failure must roll back the reminder dedupe ledger; a retry using the JDBC outbox publisher must commit both ledger and outbox event.
- Test commit: `1aea4b2b0acf9c35294baa74927095049555962d`.
- CI verification is pending; this test is not yet marked verified. No production migration or data change was added.
- Payment-versus-provider-send synchronization remains unresolved. Queueing for finance DUE/OVERDUE messages remains fail-closed and the worker is default-disabled.
- Next milestone: design and test a shared reservation/order boundary for payment verification and dispatch; avoid holding long database locks across external provider calls unless a reviewed operational design justifies it.


## Dispatch policy — inactive-tenant suppression (implementation checkpoint, 2026-12-02)

- Finding: the background dispatch policy did not check tenant lifecycle status. Queued messages could proceed for a tenant whose status had changed away from ACTIVE while WhatsApp settings remained enabled and CONNECTED.
- Fix: settings lookup joins the tenant and requires ACTIVE; the worker cancels inactive-tenant messages before rate reservation/provider send.
- Regression tests cover the policy denial and worker cancellation path.
- Commits: `59a7712319ba6c6bdef1ff737144792c296ecdc1`, `f967433dde02d21ea07c28478405afabf9489e98`, `fc50131ec0719820264dad102f67c3d4859f0490`, `33586327c1ed3ec5f06988d4a174da8384e9c746`.
- Verification pending CI; no live provider call occurred. Finance reminders remain guarded/default-disabled.


## M7b-4 rollback test — CI verification (2026-12-02)

- CI #855 passed all three jobs (static, API Maven/PostgreSQL, web unit/build) for the commit containing the PostgreSQL rollback regression.
- CI #859 also passed all three jobs on the branch checkpoint.
- The rollback contract is verified in CI: publication failure rolls back the dedupe ledger and retry can persist both ledger and outbox event.
- This does not eliminate the payment-versus-provider-send race. Finance reminders remain guarded and worker sending remains default-disabled.


## Inactive-tenant suppression — CI fixture correction (2026-12-02)

- CI #866 API tests failed in two dispatch-preparation cases because Mockito fixtures still matched the old settings SQL and omitted the tenant-status field. Static and web jobs passed.
- Updated those fixtures to match the tenant-joined settings query and return ACTIVE status. Commit: `749a71bb622fc7999fe4a0bcfa131eecb7d6f04c`.
- Fresh CI verification pending; inactive-tenant suppression remains in progress.


## Inactive-tenant suppression — CI verification (2026-12-02)

- CI #873 and #874 passed static checks, API Maven/PostgreSQL tests, and frontend unit/build.
- The dispatch policy now requires ACTIVE tenant status and the worker cancels inactive-tenant records before rate reservation/provider send; regression tests and dispatch-preparation fixture corrections are verified.
- No live provider send was performed. Finance reminder queueing remains guarded; payment-vs-send synchronization remains the next M7b-4 blocker.


## M7b-4 — bounded invoice-lock dispatch design (checkpoint, 2026-12-02)

- Added `docs/engineering/FINANCE_WHATSAPP_DISPATCH_BOUNDARY.md` (commit `82523c86f1c2a0efc82ca85495d117d0d1d28511`) documenting a candidate per-invoice lock boundary shared with `FinanceController.verifyPayment`.
- Candidate: separate Spring transaction service, invoice `FOR UPDATE`, final preflight/claim fence inside the lock, provider send bounded by the existing 10-second timeout, and PostgreSQL concurrency tests. Lock timeout should defer without send.
- **Design only:** no code/concurrency test implemented; finance reminder queueing remains guarded and worker default-disabled.
- This design does not eliminate opt-out, tenant suspension, settings-disable or template-change races.

## Cycle 12 — automation cooldown and consent boundary review (2026-12-02)

- CI #885 passed all three jobs on the audit branch.
- Source review confirms tenant-scoped automation rules, action validation, event idempotency, retry snapshots, per-action transactional fencing, WhatsApp queue idempotency and double policy preparation.
- Source finding: the non-zero cooldown check is not reserved transactionally with run creation; concurrent distinct event IDs can bypass cooldown. Implementation and PostgreSQL concurrency regression are the next focused milestone.
- Consent revocation remains a race after final policy read and before the external send; the worker's two checks narrow but do not serialize this interval.
- No live provider send or source-code change occurred in this cycle. Local checkout/test execution was blocked by unavailable DNS/network; CI remains the verification path for the next code change.


## Cycle 13 — Automation cooldown reservation (2026-12-02)

- **Implemented:** per-tenant/rule advisory transaction lock around final cooldown recheck and initial RUNNING insertion, using a five-second reservation transaction; action execution is outside the reservation.
- The cooldown query considers recent SUCCESS runs and active RUNNING reservations. Failed/RETRY_WAIT states do not create a success cooldown; zero cooldown still permits distinct events.
- PostgreSQL tests cover concurrent non-zero cooldown suppression, zero-cooldown concurrency, successful-run suppression, and retry after a failed run.
- **CI #889:** static, API Maven/PostgreSQL and web unit/build all passed. Commit 5521f88491905fa323fcb1812124a6f1114015e2.
- **Limitations:** no local/browser test or live WhatsApp send. Consent-revocation and finance payment/send races remain outstanding; finance reminders remain fail-closed and the dispatch worker default-disabled.


## M7b-5 — bounded invoice/payment final-send boundary (2026-12-02)

**Status: Verified in CI #925–#928; not enabled.**

- Added a separate proxied `FinanceInvoiceReminderFinalSendService` for invoice-linked claims. It sets a PostgreSQL lock timeout (default 2 seconds; configurable within 50–5000 ms), locks the tenant-scoped invoice and the PROCESSING queue row/claim token, reruns dispatch preparation after the invoice lock, reserves rate capacity, and invokes the Meta Cloud API while the invoice lock is held.
- The final transaction timeout is 12 seconds and the Meta request timeout remains 10 seconds. Lock contention returns a fenced 15-second deferral and restores the provider-attempt counter.
- The worker routes only claims with invoice linkage through this boundary. The final claim lock also matches persisted invoice ID, reminder kind/date and overdue offset to the claimed snapshot. Other WhatsApp actions retain the existing worker path.
- Added PostgreSQL concurrency tests for payment-first suppression, dispatch-first serialization, claim-token loss and lock timeout; added worker routing and claim-deferral regression tests.
- Commits: `8109f9a`, `46d2658`, `509b3d0`, `2b00632`, `1cba629`, `d0c9143`.
- **Verification:** CI #925 (push), #926 (PR), #927 (push including changed-invoice-linkage test) and #928 (PR) passed all three jobs: static checks, API Maven/PostgreSQL tests, frontend unit tests and production build. CI #919/#920 also passed after the constructor correction.
- **Guard remains closed:** `FinanceInvoiceReminderQueueGuard` still blocks DUE/OVERDUE reminder queueing; dispatch remains default-disabled. No live Meta send, credential, approved-template or delivery verification occurred.
- **Residual policy races:** invoice locking serializes payment updates only. Consent opt-out, tenant suspension, WhatsApp settings disable, template approval/mapping changes and student/guardian contact changes still need their own final-send synchronization or cancellation barrier. The current boundary must not be described as complete opt-out or tenant-disable protection.
- **Operational trade-off:** the provider request runs inside a bounded database transaction while the invoice row is locked. Review transaction/connection-pool impact and test timeouts under realistic load before any enablement.

### Next milestone M7b-6

1. Verify M7b-5 PostgreSQL concurrency tests in CI.
2. Define deterministic lock ordering for tenant, settings, consent, template, recipient linkage, invoice and message claim.
3. Coordinate consent opt-out and settings/tenant disable operations with the final-send boundary so a completed revocation/disable wins before any subsequent provider request.
4. Add PostgreSQL races for opt-out-first, dispatch-first, tenant suspension, settings disable and template pause/rejection.
5. Reassess the finance queue guard only after the payment and policy-state synchronization tests pass.


### M7b-5 CI correction checkpoint

- CI #911/#912 exposed a duplicate Java constructor signature in the new final-send service. The Spring-injected constructor and package-private test constructor had the same signature; compilation stopped before tests.
- Removed the duplicate constructor and retained a single public constructor with the bounded lock-timeout argument. Tests call that constructor directly.
- Correction commit: `de258f2d99892068438648d6f515907d5065c7cf`.
- CI #920 was queued for the corrected commit. No M7b-5 verification is claimed until the API/PostgreSQL job passes.


## Finance payment-confirmation linkage gap (2026-12-02)

- The existing `finance.payment.confirmed` domain event includes invoice ID, student ID, payment amount, paid amount, remaining balance and invoice status.
- The current automation queue helper only extracts invoice metadata when `reminderKind` is present. Payment-confirmation events do not carry DUE/OVERDUE reminder metadata, so their queued WhatsApp messages do not enter the new invoice-locked final-send path.
- **Status: Not implemented/verified.** A separate payment-confirmation linkage/preflight contract is needed; it must re-read the current invoice and payment/receipt state and define whether the message describes the just-confirmed payment versus the latest outstanding balance. Do not reuse DUE/OVERDUE reminder offsets for payment confirmations.
- This does not affect the M7b-5 due/overdue reminder boundary. Payment-confirmation automation remains source-event-ready only, not end-to-end verified.


## M7b-6a — consent serialization for finance reminders (2026-12-02)

**Status: Verified in CI #945/#946; finance queue guard remains closed.**

- Consent opt-in and opt-out now take a tenant/recipient-hash PostgreSQL transaction advisory lock.
- Invoice-linked finance final-send takes the same lock after the invoice and claim-row locks and before its final consent/policy read and provider request.
- This defines a clear ordering for finance reminders: a committed opt-out is observed and suppresses the send; an in-flight bounded finance send that acquired the lock first completes before the opt-out can commit.
- PostgreSQL tests cover opt-out-first suppression and opt-out waiting for an in-flight provider request.
- Commits: `44e7ffd`, `f52c10f`, `3c63fdf`, `eec4e50`.
- CI #941/#942 passed the lock changes; CI #945/#946 passed the complete API/PostgreSQL, static and frontend checks with the new tests. CI #943/#944 caught a missing `java.util.Map` test import; it was corrected and the fresh runs passed.
- **Scope limitation:** only invoice-linked finance reminder sends use this shared consent lock. Non-finance WhatsApp actions still use the older worker path; global opt-out serialization is not complete.
- Tenant suspension, settings disable, template state and student/guardian contact-linkage races remain.

### Next milestone M7b-6b — shared final-send boundary for all message types

1. Route non-finance WhatsApp claims through a final-send service that locks the queue claim and recipient consent before provider send.
2. Preserve finance invoice locking for invoice-linked reminders.
3. Add PostgreSQL opt-out-first and dispatch-first tests for non-finance actions.
4. Then add tenant/settings/template row-lock or advisory-lock coordination with deterministic lock ordering.
5. Keep worker default-disabled and finance queue guard closed until the remaining races and operational limits are verified.

## M7b-6b — shared final-send boundary for all WhatsApp message types (2026-12-02)

**Status: In progress — code committed, final CI verification pending. Dispatch remains disabled.**

- Production worker routes finance and non-finance messages through one proxied final-send transaction.
- Lock order: ACTIVE tenant FOR SHARE → enabled/CONNECTED settings FOR SHARE → APPROVED tenant/template/language FOR SHARE → shared tenant/recipient consent advisory lock → optional invoice FOR UPDATE → fenced message claim FOR UPDATE.
- Settings save/test-connection and template registration/mapping/provider-status writes use row locks compatible with that order. Provider template-list HTTP pagination stays outside DB locks; template status writes lock rows in a short transaction.
- Added PostgreSQL tests for non-finance opt-out, tenant suspension, settings disable and template pause races, plus suppression when tenant/settings/template state is already ineligible.
- Final-send lock timeout defaults to 2 seconds (50–5000 ms bound), supports app.whatsapp.dispatch.final-send-lock-timeout-ms with the previous finance property as fallback, and defers a fenced claim 15 seconds without consuming an attempt. Transaction timeout is 16 seconds; Meta send timeout is 10 seconds.
- Code/test commits: 372c825, 78a2d71, 2424846, 07b3452, b214f98, 3658a77, 26cbca4, e084f8d, 238fa04, c3b06c3, e029895, 6b7273e, a7bb5fd.
- CI #969 passed static checks while API and web jobs were still running at the last observation. A fresh CI run for the final timeout/provider-fetch commits is required; no full pass is claimed.
- Limitations: non-finance student/guardian contact-linkage changes are not serialized; Meta may change template status before the next sync; HTTP remains inside a bounded transaction; payment-confirmation linkage/preflight is not implemented.
- Finance reminder queue guard remains closed and worker default-disabled. No live Meta send, migration, secret change or production data mutation.

### Next milestone
1. Verify fresh CI for the final code head.
2. Add tenant-scoped recipient-owner/contact-linkage metadata and dispatch-time revalidation for attendance and other non-finance events.
3. Implement a separate payment-confirmation message linkage and live payment/receipt preflight.
4. Re-run PostgreSQL opt-out, tenant/settings/template, payment and claim-fencing races before any guard or worker enablement.

### M7b-6b CI correction checkpoint

- CI #969/#970 and the subsequent #971/#972 API jobs failed on one stale PostgreSQL test expectation in WhatsAppMessageClaimPostgresTest: the generalized deferral now stores FINAL_SEND_LOCK_TIMEOUT, while the old finance-specific assertion still expected FINANCE_INVOICE_LOCK_TIMEOUT. The API suite ran 303 tests; this was the only reported failure. Static and frontend jobs passed.
- Updated the regression assertion and renamed the test to reflect the generalized final-send boundary. No production code or assertions were weakened.
- Correction commit: 140ffca42243bec78069102a66860c1804d09421.
- CI #978 was queued for the corrected test commit; verification remains pending until API/PostgreSQL and frontend jobs complete.

### M7b-6b verification update — 2026-12-02

**Status: Verified in CI (code/test milestone only).** CI #978 (push) and #979 (PR) passed all three jobs: static checks, API Maven/PostgreSQL tests, and frontend unit tests/production build. The stale generalized-deferral expectation found in earlier runs was corrected in commit 140ffca42243bec78069102a66860c1804d09421; the fresh runs passed on the final shared-boundary code, including the 16-second transaction budget and provider template-fetch outside DB locks.

This verifies the shared local final-send boundary for finance and non-finance messages, including local tenant/settings/template state locks and recipient consent serialization. It does **not** verify live Meta delivery or eliminate external Meta template-status freshness and recipient owner/contact-linkage races. Finance DUE/OVERDUE queue guard remains fail-closed; worker remains default-disabled.

## Exam/results event readiness and dispatch boundary (2026-12-02)

The exam/result source audit found no transactional outbox publication from the current ExamEngineController submission path or ResultsAnalyticsController generation/publication path. Do not wire exam/result WhatsApp alerts or result notifications until explicit event contracts (attempt submitted, results published) are defined and published in the same transaction as their source state. The current results publication flow is not yet a WhatsApp delivery event source.

The next engineering milestone is to serialize exam submission with result generation/publication using a shared exam-row lock order, then add PostgreSQL concurrency coverage. WhatsApp result messaging remains not started; no synthetic event or live message is claimed.


## Exam/results engineering checkpoint — 2026-12-02

The exam submission/finalization race now has a code-level correction committed in `afcb2cd3cdff124cdbf9fe972730c862974c12a8`: submit uses the exam → attempt lock order, matching result generation/publication; attempt start locks active student/enrollment rows FOR SHARE. A PostgreSQL concurrency test covers submission waiting behind exam finalization. CI #1053/#1054 and the subsequent UI commit's CI were pending at this report revision.

The UI permission alignment is committed in `71f248fb295ab677bf77aa0fe12cf36e605b2959`: Exams/Results/QuestionBank route guards and write-action visibility now match API permissions, and ResultsPage fences stale requests. The question archive operation also shares the question row lock used by exam question selection.

No transactional outbox events are currently published by the exam submission or results publication paths. Do not wire exam-result WhatsApp alerts until explicit `exam.attempt.submitted` and `results.published` source events are published atomically with their source transactions. No WhatsApp result delivery is claimed.


### Exam/results implementation status — 2026-12-02

- **Exam submit/finalization lock order:** code and PostgreSQL concurrency test verified in CI #1053/#1054.
- **Exam start eligibility:** student and enrollment rows are locked FOR SHARE within the start transaction.
- **Read-only UI permissions:** Exams/Results/QuestionBank route guards and write-action visibility verified in CI #1055/#1056.
- **ResultsPage state:** request sequence fencing, stale result clearing, loading and empty states verified by frontend CI #1055/#1056.
- **Database error handling:** ExamManagementController/ResultsAnalyticsController catch narrowing and regression tests committed in `1d6bd0ffa1cfa93255509f68d2d8a2800225ca0e`; CI pending at this report revision.
- **WhatsApp event readiness:** no transactional exam-submitted or results-published outbox event is currently emitted. Do not wire exam/result WhatsApp alerts until the event contract is published with the source transaction.


## Recipient owner/contact linkage prerequisite — M7b-6c (2026-12-02)

**Status: NOT STARTED — design/source discovery only.**

- Rechecked `AutomationExecutionService.enqueueWhatsAppTemplate`, `WhatsAppMessageQueueService`, `WhatsAppMessageClaimService`, `WhatsAppDispatchPreparationService` and the shared `FinanceInvoiceReminderFinalSendService.sendAny` boundary.
- `STUDENT_PHONE` and `PRIMARY_GUARDIAN_PHONE` modes resolve an active student/current primary guardian at enqueue time, but the queue persists only the protected recipient fingerprint/ciphertext and template payload. The claim record has no student/guardian owner linkage.
- The shared final-send boundary locks tenant lifecycle, tenant WhatsApp settings, approved template state, recipient consent, optional invoice and the fenced message claim. It does not currently lock/revalidate the student phone or the student-to-primary-guardian relationship for non-finance messages. A changed phone, inactive student or changed primary guardian can therefore leave a queued message addressed to a stale contact even though consent exists for that old number.
- **Proposed forward-only schema milestone (V53, not created):** add constrained nullable recipient owner metadata (`STUDENT` or `PRIMARY_GUARDIAN`, student ID, and optional parent/contact ID); use tenant-composite foreign keys where the existing schema supports them; keep all three fields null for explicitly configured `PAYLOAD_PATH` recipients. Extend queue request, claim RETURNING/record, idempotency comparison and final-send preflight consistently.
- **Final-send behavior required:** lock the student and, for guardian mode, the exact current primary relationship and parent row in a deterministic order; revalidate student ACTIVE, current phone/parent identity and E.164 value against the decrypted recipient before provider send. On mismatch, cancel without provider call. Coordinate lock order with student/parent/enrollment update paths before implementation; do not assume row locks alone solve unreviewed reverse-order updates.
- **Tests required:** student deactivation, student phone change, guardian phone change, primary guardian replacement/removal, wrong tenant IDs, duplicate idempotency with different owner metadata, concurrent contact change vs dispatch, and payload-path messages with no owner metadata.
- **Homework event readiness:** PortalController.submitHomework has no transactional outbox publication. Do not create WhatsApp homework reminders from a synthetic or post-commit-only event. Define and insert a durable event in the same transaction as submission before wiring an automation trigger.
- **Current gates unchanged:** worker remains default-disabled; finance DUE/OVERDUE queue guard remains fail-closed; no Meta credentials/approval/live delivery verified.

### Next WhatsApp step

Complete the student/parent schema and update lock-order review, then implement the V53 recipient-owner metadata and final-send revalidation as a separate, test-gated milestone. Do not enable sends or start homework reminders in the same change.
## WhatsApp settings connection-check transaction boundary — 2026-12-02

**Status: implementation committed; CI verification pending.**

- The settings test-connection path previously held `tenant_whatsapp_settings FOR UPDATE` while calling Meta over HTTP (bounded 5-second connect and 10-second request timeouts). This could hold a tenant settings row lock for the entire network round trip and block configuration changes.
- Removed the network call from the database transaction/row-lock scope. The service now reads a configuration snapshot, calls the provider without a held row lock, then performs a conditional status update matching tenant, phone/WABA IDs, Graph version, all encrypted credential ciphertexts, enabled flag, connection status and prior last_checked_at.
- If configuration or enabled state changes while the provider call is in flight, the conditional update affects zero rows and the test returns a safe stale-configuration error instead of overwriting the newer settings or re-enabling a changed configuration.
- Regression tests verify no `FOR UPDATE` on the initial settings read, conditional update predicates, successful mocked connection check and rejection of stale provider results.
- Production commit `80f1ad454272e528e996564421c431b272c79b9f`; tests `119a1f7d363142c59048816d350adfabb7efcd94`.
- CI #1137 (push) and #1136 (PR) are running; static checks have passed, API and frontend jobs are still running.
- Tests use a mocked Meta provider. No live Meta credentials, WABA approval, connection verification or message send is claimed.
### Connection-check lock-scope verification — CI #1139/#1138 (2026-12-02)

- CI #1139 (push) and #1138 (PR) passed all three jobs: static, API Maven/PostgreSQL and frontend unit/build for production commit `80f1ad454272e528e996564421c431b272c79b9f` plus regression tests `119a1f7d363142c59048816d350adfabb7efcd94`.
- The earlier #1137/#1136 runs on the production-only commit failed because the existing success-path unit test had not yet stubbed the conditional update's affected-row count. The test commit adds the success-path update result and stale-result regression; both subsequent workflows passed. No assertions were weakened.
- The connection-check lock-scope hardening is verified at code/test/CI level. Meta provider behavior remains mocked; live connection/credentials/delivery are not verified.

## M7b-6c — Recipient owner/contact linkage

**Status: VERIFIED in CI #46809803760 (push) and #46809810016 (PR).**

V53 persists tenant-safe recipient ownership for student and primary-guardian recipients. The automation engine records owner type and IDs at enqueue; idempotency includes those fields. Final dispatch revalidates the active student and current phone, or the current primary-guardian relationship and parent phone, under row locks held through the bounded provider request. Finance payload-path reminders derive the invoice student and can only target the current student or current primary guardian.

Existing messages receive `LEGACY_UNVERIFIED` and are terminally suppressed rather than sent. The V53 migration aborts safely on cross-tenant student-parent relationships or duplicate primary guardians. Run the preflight SQL in `BUGFIX_AUDIT.md` before deployment. No records are deleted.

Tests cover stale student phone, inactive student, changed guardian, changed guardian phone, contact update waiting during send, cross-tenant relationship rejection, queue owner metadata and fresh-schema V53 verification. PostgreSQL 17.12 CI and frontend checks passed.

**Limitations:** no production migration or live Meta send was performed. Non-finance payload-path contacts remain explicitly unowned and rely on consent/policy checks. Worker remains default-disabled.

**Next:** add guardian-link concurrency and WhatsApp owner-FK regression tests, then audit and implement transactional homework/exam-results source events.

## M7b-6d — Guardian-link concurrency and owner-FK regressions (2026-12-02)

**Status: committed; CI pending.**

- Added a PostgreSQL concurrency test proving a primary-guardian replacement waits while the bounded provider request holds the current `student_parents` relationship row lock.
- Added PostgreSQL tests proving V53 WhatsApp message owner composite FKs reject a student or parent reference belonging to another tenant.
- Commit: `79d7d3b8c6b29110b1d95f9df25beaa11a50ae6e`.
- CI #1156 push: static passed; API Maven/PostgreSQL and web jobs were in progress at the last check.
- Current lock order for guardian sends is student `FOR SHARE`, current primary `student_parents` row `FOR SHARE`, then parent `FOR SHARE`. Any future guardian-link mutation service must be reviewed against this order and must not introduce reverse-order locking.
- The current repository source tree has no dedicated parent/student-parent management controller/service; the concurrency test changes the relationship directly in PostgreSQL. A future relationship API requires its own permission and tenant-scope audit.

## Homework and exam/results event source readiness (2026-12-02)

**Status: BLOCKED — source events do not yet exist.**

- Homework assignment create/update/grade and Portal homework submission currently do not publish a transactional domain event.
- Exam result generation/publication currently does not publish a transactional domain event. The publication transaction already locks the exam, updates PUBLISHED result rows and marks the exam COMPLETED, so per-student result events can be inserted in the same transaction after those updates.
- Reuse `DomainEventPublisher` and the existing outbox/Rabbit/AutomationExecutionService path. Do not create a second automation engine or emit events after commit.
- Next: implement Homework assignment source events with bounded student fan-out and transactional rollback tests; then implement per-student `results.published` events in the Results publication transaction. Due-soon homework reminders require a separately designed durable scheduler.
- No homework/exam WhatsApp automation is active or wired. The worker remains default-disabled and finance reminder guard remains fail-closed.

### M7b-6d verification update — 2026-12-02

- CI #1156 (push) and #1157 (PR) passed all three jobs for the initial guardian-link concurrency and owner-FK tests.
- Follow-up commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` strengthens the concurrency assertion by polling PostgreSQL `pg_stat_activity` and `pg_blocking_pids` for the tagged relationship UPDATE instead of relying only on a short sleep. CI for this stronger assertion is pending.
- Do not mark the hardened concurrency test verified until its new push and PR workflows pass.

### M7b-6d final verification checkpoint — 2026-12-02

- Hardened regression commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` passed push CI #1163, including PostgreSQL integration tests, static checks and frontend unit/build.
- The relationship test uses `pg_stat_activity` and `pg_blocking_pids` to prove the guardian-link UPDATE is blocked by the final-send row lock.
- PR CI #1164 completed successfully; static, API Maven/PostgreSQL and frontend unit/build jobs passed.
- Documentation CI #1165–#1169 passed. The M7b-6d code change is push-verified; keep PR verification status separate.


## M7b-7a — Homework assignment source event

**Status: Verified in CI #1173/#1174 and #1175/#1176.**

- `homework.assignment.assigned` is emitted per distinct ACTIVE enrolled student from the same transaction that creates the assignment.
- Payload includes assignmentId, studentId, batchId and optional teacherId/dueAt; contact data is resolved later by the existing tenant-scoped WhatsApp recipient resolver.
- Uses the existing transactional outbox and AutomationExecutionService. No duplicate engine or new migration.
- PostgreSQL coverage verifies active-student fan-out, inactive-student exclusion and rollback of the assignment plus already-inserted outbox rows if fan-out publication fails.
- Due-soon reminder scheduling is a separate, not-started milestone. Assignment update, grade and Portal submission events are not yet wired.
- Finance reminder guard remains fail-closed; WhatsApp worker remains default-disabled; no live Meta delivery is claimed.

### Next milestone — results.published source event
Publish one minimal event per student in the same transaction that changes DRAFT results to PUBLISHED and marks the exam COMPLETED. Add rollback, duplicate-publication and tenant-isolation PostgreSQL tests before wiring result WhatsApp automations.


### M7b-7a cooldown interaction correction (2026-12-02)

A source-level integration review found that per-student assignment events would otherwise share the existing rule-global cooldown and suppress later students in the same batch. Added an internal `_automationCooldownKey=studentId` to these events and scoped cooldown checks to that key when present. Unscoped events retain global rule cooldown behavior. PostgreSQL tests cover concurrent different-student delivery and same-student in-flight suppression. CI verification pending.


### M7b-7a final verification checkpoint (2026-12-02)

- `homework.assignment.assigned` is emitted once per distinct ACTIVE enrolled student in the assignment creation transaction.
- The internal per-student cooldown key prevents a non-zero rule cooldown from suppressing other students in the same assignment fan-out. Unscoped events preserve the original rule-global cooldown behavior.
- Commit `c1f642bc7005bae6ddd0d1ab7a4ef39d226f0524`: push CI #1173 and PR CI #1174 passed.
- Commit `ca78244409c1a476fe5f04466a52cdd06bc1e8bf`: push CI #1175 and PR CI #1176 passed.
- Tests cover active-student fan-out, inactive-student exclusion, transactional rollback on outbox failure, concurrent different-student cooldown independence and same-student in-flight suppression.
- This verifies the source event and mock/test automation path only. No rule activation, worker enablement, live Meta send or production migration.
- Next: add `results.published` per-student events in the same transaction that publishes results and completes the exam; add rollback, duplicate and tenant-isolation tests before wiring result automations.


## M7b-7b — Results publication source event

**Status: Verified in push CI #1183 and PR CI #1184.**

- `results.published` is emitted once per DRAFT result changed to PUBLISHED, after the exam is marked COMPLETED, inside the same transaction and while the existing exam row lock is held.
- Payload is minimal (resultId, examId, studentId, publishedAt) and uses a per-student cooldown key; no grades or contact PII are included.
- PostgreSQL tests cover commit, outbox failure rollback, duplicate publish suppression and event payload/tenant linkage.
- Uses the existing transactional outbox and automation consumer; no new schema or queue.
- Do not activate result WhatsApp automations until CI and mock-provider event-to-action verification pass. No live Meta delivery is claimed.


### M7b-7b verification correction (2026-12-02)

Initial CI #1179/#1180 failed at test compilation due to a missing Mockito `ArgumentCaptor` import in `ResultsAnalyticsControllerTest`. Added the import without changing production code or assertions. Await fresh API/PostgreSQL and frontend CI before marking this milestone verified.


A follow-up compile check also identified the checked `NoSuchMethodException` from the reflection assertion. The test now declares `throws Exception`; production code is unchanged. Fresh CI required.


### M7b-7b final verification (2026-12-02)

- Test-only compile corrections were applied in commits `43f43b643c4a64d8133dc3023c753dc4e9a25876` and `86da84bd89fbab1fead0736f56482ca962e6cadf`; production code and assertions were not weakened.
- Push CI #1183 and PR CI #1184 both passed static checks, API Maven/PostgreSQL tests, frontend unit tests and production build.
- PostgreSQL tests verify atomic result/exam/outbox commit, rollback of result/exam status when outbox publication fails, and no duplicate events after exam completion.
- No WhatsApp rule was activated; worker remains default-disabled. No live Meta send or production migration.


## M7b-7c — Mock-provider event-to-automation integration

**Status: Verified in push CI #1189 and PR CI #1190.**

- New PostgreSQL integration test exercises actual homework assignment and results publication outbox events, then passes persisted event payloads/IDs to the existing AutomationExecutionService.
- Uses a mocked WhatsApp queue boundary; verifies student/primary-guardian recipient resolution, variable mapping, event idempotency under simulated redelivery and successful automation runs.
- No real Meta API call. Production worker remains default-disabled; finance reminder guard remains fail-closed.
- Next: verify CI, then review durable due-soon homework scheduling and exam-results delivery policy separately.


### M7b-7c final verification (2026-12-02)

- Commit `09c9c66d7bd4d9c6ba409ed27d654f00eaabbd40` passed push CI #1189 and PR CI #1190: static, API/PostgreSQL, frontend unit and production-build jobs all succeeded.
- Actual persisted homework/results outbox payloads were passed to the existing AutomationExecutionService with a mocked WhatsApp queue.
- Verified recipient ownership mapping (primary guardian for homework, student for results), variable mapping, successful automation runs and duplicate event replay suppression.
- No Meta network call or real message delivery. Worker remains default-disabled; finance reminder guard remains fail-closed.


### Automation UI event examples

The Automation Center trigger examples now include `homework.assignment.assigned` and `results.published`, and its student-ID path guidance lists homework/results alongside attendance/finance. This only exposes the already-verified event names; it does not create or activate any rule.


## M7b-7d — Homework final-send lifecycle safety

**Status: Blocked / next implementation milestone.**

M7b-7a and M7b-7c verify the transactional source event and the event → AutomationExecutionService → mocked queue mapping. They do not yet make homework delivery activation-safe.

The current WhatsApp message schema/claim omits assignment linkage, and the shared final-send transaction does not lock/revalidate an assignment. A queued homework message could therefore outlive an assignment deletion, due-date edit or batch move.

Required before homework WhatsApp activation:
- Forward-only V54: tenant-scoped assignmentId, assignmentBatchId and assignmentDueAt metadata with composite FKs/indexes.
- Propagate metadata through EnqueueRequest, message idempotency, claim projection and final-send validation.
- Lock/revalidate assignment and active student enrollment through the bounded provider request.
- PostgreSQL races: delete-vs-send, due-date-change-vs-send, batch-move-vs-send; stale message must be cancelled with no provider call.

Only after M7b-7d passes should the due-soon scheduler be implemented. Scheduler design must use tenant-local date/time, a unique per-tenant/assignment/student/reminder-date ledger, assignment revalidation and safe handling of DST/reschedule/cancellation.

No homework WhatsApp rules should be activated; worker remains default-disabled.


## M7b-7d — Homework final-send lifecycle safety

**Status: VERIFIED — push CI #46835678484 and PR CI #46835687331 passed all jobs. Homework WhatsApp activation remains blocked pending enrollment/concurrency and scheduler milestones.**

- V54 adds nullable assignment_id, assignment_batch_id and assignment_due_at to WhatsApp messages, composite tenant-safe FK to assignments, assignment-to-batch tenant integrity and an index.
- Assignment deletion clears persisted assignment/batch IDs through the FK action; batch-key changes clear them through an BEFORE UPDATE trigger; due-at remains as a historical snapshot. A claimed message with the old snapshot is denied as stale.
- Queue request, persistence, idempotency comparison and claim projection carry assignment linkage.
- The Automation Engine accepts homework linkage only with a verified STUDENT or PRIMARY_GUARDIAN owner matching the event student; it rejects payload-path or invoice+homework combinations.
- Shared final-send locks the assignment snapshot and ACTIVE batch before the queue row, then verifies the student remains ACTIVE and enrolled in that batch. Assignment update/delete/batch move and due-date changes serialize against the bounded provider request.
- Worker maps stale assignment metadata and inactive enrollment to CANCELLED without provider send.
- Regression coverage includes queue metadata/idempotency/validation, fresh V54 migration assertions, event-to-automation propagation, stale assignment suppression and PostgreSQL lock-wait tests for delete, due-date update and batch move.
- No homework due-soon scheduler yet. No homework WhatsApp rule activated; worker remains default-disabled.
- Next: complete push/PR CI, add enrollment deactivation/reassignment race coverage, then design the tenant-local due-soon reminder ledger and scheduler separately.


V54 uses PostgreSQL-compatible ON DELETE SET NULL for assignment deletion and a tenant-scoped BEFORE UPDATE OF batch_id trigger for batch moves; the fresh migration test verifies the trigger. CI caught and corrected the unsupported ON UPDATE SET NULL syntax before any production migration.


The batch-move invalidation trigger runs BEFORE UPDATE OF batch_id. PostgreSQL CI verified that this clears the optional message reference before the composite FK checks the new key; the FK remains immediate and non-deferrable.


### M7b-7d verification result

Push CI #46835678484 and PR CI #46835687331 passed static, API Maven/PostgreSQL, frontend unit and production-build jobs. The API run reports 29/29 final-send PostgreSQL tests, 13/13 queue unit tests, 1/1 event integration test and 1/1 fresh migration test passed. PostgreSQL CI led to the final BEFORE UPDATE trigger ordering and inactive-enrollment fixture corrections. V54 remains un-applied in production; no homework rule or worker was enabled.


### M7b-7d — enrollment concurrency complete

- Added stale enrollment reassignment suppression before send.
- Added PostgreSQL concurrency tests proving enrollment deactivation and batch reassignment block behind the final-send enrollment row lock while the mocked provider request is active.
- Push CI #46836038934 and PR CI #46836045197 passed all three jobs. Test evidence: 32 final-send PostgreSQL tests, 13 queue unit tests, 1 homework/results event integration test, 27 AutomationExecutionService tests and 1 fresh migration test passed.
- M7b-7d verified. The next milestone is a tenant-local homework due-soon scheduler and idempotent reminder ledger; no scheduler or rule is enabled yet.


## M7b-8 — Tenant-local homework due-soon scheduler and idempotency ledger

**Status: Implemented; CI verification pending.**

- V55 adds homework_reminder_events with a unique tenant/assignment/batch/student/offset/due-at snapshot key, composite tenant FKs to students and batches, offset validation and an operational index. Assignment identity remains a historical snapshot rather than an FK so assignment deletion cannot erase the reminder ledger.
- HomeworkReminderEventService revalidates the current assignment and ACTIVE batch under FOR SHARE, then the ACTIVE student/enrollment under FOR SHARE; it inserts the ledger and homework.assignment.due_soon outbox event in one transaction. Duplicate ticks/redelivery are idempotent; outbox failure rolls back the ledger.
- HomeworkDueSoonScheduler polls every five minutes, defaults to 24-hour lead time, uses each ACTIVE tenant's IANA timezone, sends only 09:00–20:00 local time, catches up delayed ticks only while dueAt remains future, skips invalid zones and processes a bounded 500 candidates per tenant/tick.
- Requires both HOMEWORK_REMINDERS_ENABLED=true and WHATSAPP_DISPATCH_ENABLED=true; both default false. It only emits when an active rule contains SEND_WHATSAPP_TEMPLATE. No automation rule is created or activated.
- Assignment due-at is a tenant-local wall-clock TIMESTAMP; DST spring-gap times that are already past are skipped, and repeated fall-back ticks are deduplicated by the ledger.
- Tests: scheduler gate/window/timezone/delayed-tick/DST/invalid-offset; PostgreSQL ledger idempotency, assignment snapshot invalidation, inactive enrollment, minimal payload, and outbox-failure rollback/retry; fresh migration V55 assertions.
- **CI pending:** do not mark this milestone verified until push and PR workflows pass all static, API/PostgreSQL and frontend jobs.
- Production V55 migration, live Meta credentials/WABA/template approval/delivery, worker enablement and controlled recipient tests remain outstanding.



### M7b-8 safety correction — submission/deadline revalidation

- The first push workflow (#46837876234) passed static and frontend jobs but failed one API unit test because its DST-gap instant was 03:00 local, outside the configured 09:00–20:00 send window. The test now runs at 09:00 after the gap and verifies the local wall-clock query bounds.
- Candidate selection and the transactional event service now suppress students with SUBMITTED/GRADED/LATE homework submissions; PENDING remains eligible.
- The shared final-send boundary locks and revalidates assignment_submissions after owner/enrollment locks. Completed submissions are denied before rate reservation/provider send. A PostgreSQL test proves a new submission waits behind an in-flight provider request because both paths lock the assignment first.
- Final-send also suppresses due-soon messages after the assignment's dueAt in the tenant IANA timezone. Null dueAt remains valid for assignment-created notifications.
- New PostgreSQL regressions cover submission-before-send, submission insert vs provider request, and past-due final-send suppression. Fresh push/PR CI required before verification.


### M7b-8 — CI verification and safe rollout checkpoint

- V55 and the homework due-soon scheduler/event ledger passed push CI #46838892957 and PR CI #46838902665 (static, API/PostgreSQL, frontend all passed).
- Earlier #468378 failure was a DST test fixture outside the 09:00–20:00 send window; #468387 failure was a missing mock preparation result in a new final-send regression. Both test-only issues were corrected; the subsequent push/PR runs passed.
- Final-send now revalidates tenant-local dueAt and locks assignment_submissions after student/enrollment. SUBMITTED/GRADED/LATE are suppressed; PENDING remains eligible. A PostgreSQL race test verifies a new submission waits behind an in-flight provider request.
- Automation Center examples now include homework.assignment.due_soon and student_name/due_at mappings. PR CI #46839035496 passed; the corresponding push API job #46839027125 was still running at the last check.
- Pilot runbook added. Both HOMEWORK_REMINDERS_ENABLED and WHATSAPP_DISPATCH_ENABLED remain false by default. No production migration, live Meta connection, approved template or delivery is claimed.



## Template management — missing-provider-template fail-closed correction

- Template controller remains tenant-scoped and requires whatsapp.templates.manage. Registration remains PENDING_SYNC; variable mapping is constrained to provider component slots; final-send still requires provider APPROVED.
- Confirmed Meta listTemplates follows pagination and only returns success after all pages complete. Failed provider sync leaves local template state unchanged.
- Fixed a concrete stale-approval defect: after a successful complete provider sync, previously APPROVED local templates not present as valid provider templates are now PAUSED with a check timestamp/reason. New local PENDING_SYNC templates remain pending. Invalid returned component metadata also causes a prior approval to be paused.
- Added unit tests for missing approved templates and invalid provider components. CI pending. No live Meta sync or approval is claimed.



### Template sync tenant lifecycle

- Template sync now joins the tenant row and requires status ACTIVE before decrypting the tenant access token or calling Meta. Suspended/missing tenants cannot initiate external template sync.
- Added regression coverage for the missing/inactive tenant path. CI pending.



### WhatsApp connection-check tenant lifecycle

- Safe test connection now requires an ACTIVE tenant before decrypting credentials/calling Meta and rechecks tenant status in the conditional result update. A tenant suspended during the external call cannot have connection state overwritten.
- Regression coverage added for inactive/missing tenant; CI pending.



## WhatsApp template-sync snapshot finalization

**Status: Implemented; fresh push/PR CI pending.**

- The initial tenant guard blocks missing/suspended tenants before credential decryption and Meta requests. A further race remained: tenant suspension or WABA/token/settings changes could occur while the provider request was in flight, allowing a stale successful response to update local template approval state.
- Template sync now captures WABA ID, Graph API version, encrypted access-token snapshot, enabled state and connection status before calling Meta. The provider request stays outside a database transaction.
- A separate transactional apply step locks tenant -> WhatsApp settings -> template rows, requires the tenant to remain ACTIVE and the exact configuration snapshot to remain enabled/CONNECTED, then applies the complete provider result. Stale results are discarded without changing local templates.
- Tests: unit regressions for inactive tenant and changed settings; PostgreSQL 17 tests for suspension-after-request, changed WABA/settings, and successful unchanged snapshot.
- Prior active-tenant guard passed CI #46840642906 (all static, API/PostgreSQL and frontend jobs). New snapshot-finalization code is **not verified until fresh push and PR workflows pass**.
- No live Meta sync or production migration is claimed.


## WhatsApp provider template component validation

**Status: Implemented; fresh push/PR CI pending.**

- Meta list parsing previously converted missing/non-array `components` to an empty array, and local validation accepted empty arrays without checking that the provider-reported variable count matched the supported parsed slots. This could leave an incomplete provider response locally marked APPROVED.
- Provider parsing now requires a non-empty component array and exactly one non-blank BODY text component. Local sync validation independently verifies component JSON and requires parsed supported slot count to equal the provider-reported variable count.
- Invalid/empty components and slot-count mismatches are skipped. Previously APPROVED local templates absent from the valid complete result are PAUSED; provider request/pagination failures remain non-mutating.
- Tests: missing/empty component response from Meta, empty provider component metadata, mismatched variable count, and valid multi-page templates with BODY metadata.
- Template-sync snapshot finalization passed PR CI #46842883899 (static, API/PostgreSQL and web all passed) after a test-only missing import correction. This component-validation change is not verified until fresh CI passes.
- No live Meta sync or template approval is claimed.


## Meta Graph API egress restriction

**Status: Implemented; fresh CI pending.**

- The Meta Cloud API client previously accepted any HTTPS base URL while sending decrypted bearer tokens in Authorization headers. This allowed a misconfigured or malicious base URL to direct credentials to a non-Meta host or internal HTTPS endpoint.
- The client now permits only the official `https://graph.facebook.com` host, with no user-info, custom port, path prefix, query or fragment. Connection-check and template-list calls validate identifiers, non-blank tokens and supported Graph API versions before HTTP.
- Tests reject attacker domains, suffix lookalikes, loopback, custom ports, path/query overrides and malformed request inputs without invoking HttpClient.
- Provider component validation and template-sync snapshot finalization passed PR CI #46843607497 (all three jobs). This egress restriction is not verified until fresh CI passes.
- No live Meta request or credential was used.


## Template/provider security milestone — verified

**Status: Verified in PR CI #1251, #1265 and #1268.**

- Template sync captures WABA ID, Graph API version, encrypted token snapshot, enabled state and connection status before provider I/O; the transactional apply step locks tenant -> settings -> templates and discards stale results after suspension/configuration changes.
- Meta template parsing requires a non-empty components array with exactly one non-blank BODY text component. Local validation independently verifies component JSON and exact supported variable-slot count; invalid metadata is skipped and previously approved missing/invalid templates are PAUSED.
- Meta Graph API egress is restricted to `https://graph.facebook.com` with no alternate host, user-info, custom port, path prefix, query or fragment. Phone/WABA identifiers, bearer token presence and Graph API version are checked before HTTP requests.
- PR CI #1251 (run ID 46842883899), #1265 (run ID 46843607497) and #1268 (run ID 46843893357) passed static, API Maven/PostgreSQL and frontend unit/build jobs.
- Earlier test-only failures were corrected: #1249 missing ArgumentCaptor import -> commit `8825504ecfb34c5b6ebae1ab375b8bd7bd552b39`; #1263 over-escaped JSON fixtures -> commit `5a8419af29ed3f919ef968bb4f7b7058d887e1fc`. No assertions were weakened.
- No live Meta credentials, approved production template, production migration or delivery is claimed.

## Next milestone — webhook foundation

**Status: Not started.**

- Add tenant-scoped GET verification using the tenant's configured webhook verification token.
- Add POST signature validation with the configured Meta app secret and constant-time HMAC-SHA256 comparison.
- Add bounded request-body parsing, tenant mapping, webhook event deduplication and replay-safe processing.
- Normalize SENT/DELIVERED/READ/FAILED status updates with monotonic transition rules and tenant-safe provider-message lookup.
- Add forward-only webhook-event schema, indexes, retention policy and PostgreSQL signature/dedup/status tests.
- Keep inbound conversation matching and staff inbox Phase 2 until outbound delivery status foundations are stable.


## M7b-10 — tenant-scoped webhook verification and delivery status

**Status: Verified in push CI #1285 and PR CI #1286.**

### Implemented

- GET and POST callback route: /api/v1/whatsapp/webhook/{tenantId}. This route is public at the Spring Security layer but is protected by tenant-scoped Meta verification and signature validation.
- GET verification checks hub.mode=subscribe and the tenant's encrypted webhook verification token using constant-time comparison. The response is the exact hub.challenge as text/plain.
- POST validates X-Hub-Signature-256 using HMAC-SHA256 over the original raw bytes and the tenant's decrypted Meta app secret. Invalid signatures are rejected before JSON parsing.
- Request bodies are bounded to 256 KiB in the controller and service.
- The tenant must be ACTIVE. The tenant and WhatsApp settings rows are held with shared locks while the callback is mapped and processed. WABA ID and phone_number_id must match the tenant's configured values.
- The callback still accepts delivery receipts when outbound sending is disabled; this does not enable new dispatch.
- V56 adds provider_delivery_status and provider_delivery_status_at to whatsapp_messages and creates whatsapp_webhook_events with tenant-scoped event-key uniqueness, payload digest, recipient fingerprint, provider error code, bounded pending attempts and processing audit state.
- The event table does not cascade-delete with a tenant. Raw payloads, recipient numbers and inbound text are not stored.
- SENT, DELIVERED, READ and FAILED statuses are applied monotonically. READ and FAILED are terminal; stale or regressive events are retained as IGNORED.
- Duplicate callbacks are deduplicated. A callback that races the outbound transaction before provider_message_id commits is retained as RECEIVED and causes HTTP 503 with Retry-After 30 so Meta retries it. After ten unmatched attempts it is retained as IGNORED for review.
- WhatsApp message history now shows provider delivery state and its timestamp.

### Tests and CI

- Signature verifier: 3 unit tests.
- PostgreSQL webhook integration: 6 tests for verification token, invalid signature, tenant/WABA/phone mapping, recipient mismatch, duplicate delivery, pending retry, status progression and out-of-order events.
- Controller: 4 tests for challenge response, request-size bound, retry response and successful acknowledgement.
- Full API suite: 410 tests passed, zero failures/errors/skips.
- Push CI #1285: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46855134588
- PR CI #1286: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46855144866
- Both workflows passed static, API Maven/PostgreSQL and web unit/build jobs.

### Tenant setup and operational notes

For a tenant-owned Meta app, configure its callback URL as:

https://<api-host>/api/v1/whatsapp/webhook/<tenant-uuid>

Use that tenant's configured Meta app secret and webhook verification token. In Meta Webhooks, subscribe the WhatsApp Business Account to the messages field. The endpoint checks both the WABA ID and phone-number ID on every signed callback. Configure HTTPS, preserve X-Hub-Signature-256 at the reverse proxy, enforce a request-size limit there too, and redact hub.verify_token from access logs.

This callback path is per tenant because the current settings model stores app secrets and verification tokens per tenant. It does not claim support for one shared Meta app/callback with different tenant secrets.

### Not yet implemented / blocked

- Inbound message handling and STOP/UNSUBSCRIBE consent revocation are not implemented. The current endpoint acknowledges inbound-message payloads without storing or processing them. Production sending must remain disabled until inbound opt-out is implemented and tested.
- Template status-update webhook fields are not processed yet.
- No automatic webhook-event retention/purge job is present. No destructive purge migration was added.
- V56 is verified on fresh CI PostgreSQL only; it has not been applied to production.
- No live Meta webhook registration, app approval, credentials, approved live template or delivery is claimed.
- WhatsApp worker remains default-disabled; finance reminder queue remains fail-closed.

### Next milestone — M7b-11

Implement inbound STOP/UNSUBSCRIBE consent revocation first, with no raw message-body persistence, tenant-scoped sender fingerprint matching, webhook deduplication and PostgreSQL race tests against dispatch. Template status-update webhook handling follows as a separate milestone.


## M7b-11 — inbound opt-out and consent revocation

**Status: Verified in PR CI #1303 (run ID 46858399787).**

- Added inbound text STOP, STOP ALL, UNSUBSCRIBE, CANCEL, END and QUIT handling to the existing signed tenant webhook. No separate webhook pipeline or automation engine was introduced.
- V57 persists only deduplicated opt-out evidence: tenant, provider message ID, tenant-keyed sender fingerprint, normalized keyword, provider timestamp, canonical payload digest and hashed consent source reference. Raw sender E.164 and message body are not persisted.
- Inbound event insertion and consent revocation are one transaction. The same tenant/recipient advisory lock is used by final dispatch and inbound opt-out, giving deterministic opt-out-first suppression and dispatch-first serialization.
- Added conflict detection when an existing provider message ID is reused with a different sender, keyword, event key or timestamp digest; conflicting reuse returns 409.
- Added a 500-total-inbound-message cap across the webhook payload. Over-limit callbacks return 413 and roll back earlier events/consent writes in that callback.
- Tests: `WhatsAppWebhookPostgresTest` 12/12 and `FinanceInvoiceReminderFinalSendPostgresTest` 37/37; full API suite 418 tests, 0 failures/errors/skips. The tests cover duplicate inbound delivery, conflicting provider IDs, unknown senders, no message-body persistence, excessive batch rollback, opt-out-first send suppression and inbound STOP waiting behind an in-flight provider request.
- PR CI #1303 (run ID 46858399787) passed static, API Maven/PostgreSQL and web unit/build jobs.
- No live Meta registration or delivery, production migration, credential change or worker enablement is claimed.

**Remaining limitations:** non-text inbound messages and conversations are not processed; template-status webhooks are pending; tenant-specific callback configuration is required; no automatic webhook-event retention/purge job exists. V57 remains fresh-CI-only and has not been applied to production. Worker remains default-disabled; finance DUE/OVERDUE remains fail-closed.

## M7b-12 — Meta template-status webhook

**Status: Verified in push CI #1326 (run 46867392617) and PR CI #1327 (run 46867407053).**

- V58 persists normalized, tenant-scoped provider status callback metadata, event-key and provider-template/timestamp deduplication, processing state and provider timestamp watermarks. No raw callback or rejection prose is stored.
- The existing signed tenant webhook handles the WABA-level `message_template_status_update` field after HMAC verification and WABA match.
- Exact duplicates are idempotent; conflicting reuse of the same provider template/timestamp returns 409.
- Tenant -> settings -> template lock order matches final dispatch. Older provider timestamps cannot overwrite a later pause/rejection. Unknown events fail closed to PAUSED; only APPROVED/REINSTATED can map to APPROVED.
- Meta Graph API template sync requests and persists `last_updated_time`; stale sync snapshots do not overwrite newer webhook status.
- UI shows provider event timestamp separately from local sync time.
- Regression coverage includes approval, duplicate, stale approval after rejection, newer reinstatement, unknown status, same-timestamp conflict, wrong-tenant template lookup and PostgreSQL lock contention behind the final-send template read lock. Meta timestamp parsing and sync persistence are tested.
- Full API suite: 426 tests, 0 failures/errors/skips; Maven BUILD SUCCESS. Push CI #1326 and PR CI #1327 passed static, API and frontend jobs.

**Limitations:** no live Meta subscription, WABA callback registration or delivery verified. Current callback is tenant-specific and requires that tenant's own Meta app default callback to target `/api/v1/whatsapp/webhook/{tenantId}`. A single shared Meta app callback needs a WABA-to-tenant dispatcher and shared app-secret handling, not implemented here. Category/quality update webhooks are pending. V58 is fresh-CI-only, not applied to production. Worker remains default-disabled; finance DUE/OVERDUE queue remains fail-closed.

### Next milestone — M7b-13

Verify the app-level callback/subscription topology, implement template category lifecycle updates where supported, and complete tenant/setup deployment-readiness checks. Do not enable sending until Meta app approval, WABA subscription, approved templates, consent and production operational controls are verified.


## M7b-13 — shared Meta app-level callback and tenant settings lifecycle

**Status: verified in push/PR CI #1373 (run 46873978762) and #1378 (run 46874312754).**

- Shared /api/v1/whatsapp/webhook/meta callback routes multiple WABAs/Meta Apps using original raw-body HMAC-SHA256 verification. Tenant App Secrets remain encrypted; message events route by WABA + Phone Number ID and WABA-level template-status events fan out only to active tenants matching the verified App Secret.
- V59 enforces unique (business_account_id, phone_number_id) ownership and aborts on existing duplicates without modifying rows.
- WhatsAppSettingsService.save() now locks the tenant lifecycle row before settings, rejects missing/inactive tenants and follows the same tenant → settings lock order as final dispatch.
- PostgreSQL concurrency test proves a settings save waits behind a tenant suspension and rejects after the suspension commits. Unit tests cover inactive-tenant rejection.
- A TypeScript declaration was added for the shared JS tenant request fence.
- CI #1366 initially caught the stale V58 migration assertion, colliding static WABA/phone fixtures and missing JS declaration. These were corrected without weakening V59 or changing production behavior.
- CI #1373: 434 API tests passed; CI #1378: **436 API tests passed**, both with 0 failures/errors/skips. Both workflows passed static checks, API/PostgreSQL and frontend unit/build jobs.

### Shared callback setup

- Set WHATSAPP_META_SHARED_WEBHOOK_VERIFY_TOKEN in the API runtime secret manager; use the same high-entropy verify token in each Meta App Dashboard that targets the shared route.
- Configure the callback as https://<api-host>/api/v1/whatsapp/webhook/meta.
- Keep each tenant's Meta App Secret encrypted in its tenant settings.
- Preserve raw body and X-Hub-Signature-256 through the reverse proxy; enforce HTTPS and request-size limits; redact hub.verify_token from logs.
- Confirm unique WABA + phone-number ownership before applying V59.

### Limitations

- V59 has not been applied to production. No live Meta app registration, WABA subscription, credentials, approved production template or delivery is verified.
- WhatsApp worker remains default-disabled; finance DUE/OVERDUE remains fail-closed.
- Category/quality/account webhook fields are not implemented until their exact provider payload contracts are verified.

### Next milestone

M7b-14: browser-level tenant-switch and role-permission tests for WhatsApp settings/template manager, followed by verified category/quality/account webhook lifecycle support.


## M7b-14 — tenant-safe settings and WhatsApp UI request lifecycle

**Status: verified in push CI #1396 (run 46875183014) and PR CI #1397 (run 46875204012).**

- SettingsPage remounts tenant-owned state when tenant ID changes. Existing request fences invalidate pending reads/writes during cleanup.
- Institute settings cannot be edited or saved until GET /settings succeeds. Failed reads keep the form unavailable and expose Retry; save is disabled during load and concurrent save. This prevents a premature empty-object PUT from overwriting tenant preferences.
- settingsCanSave centralizes the save preconditions and is unit-tested.
- WhatsAppTemplatesPanel suppresses stale rows during tenant changes and fences asynchronous template operations.
- WhatsAppMessagesPanel now fences list and cancellation requests by tenant, load sequence and mutation sequence; tenant switch/unmount clears all view state and stale responses are ignored.
- tenantRequestFence.test.js is included in npm run test:unit. Frontend unit suite: **38/38 passed**; TypeScript and Vite production builds passed.
- Push CI #1396 and PR CI #1397 passed static checks, API Maven/PostgreSQL and frontend unit/build. API suite: **436 tests, 0 failures/errors/skips; BUILD SUCCESS**.

### Limitations

- No browser automation package or authenticated browser E2E harness exists in apps/web. The new protections have unit/build verification but not real-browser tenant-switch/role-flow verification.
- No production migration or live Meta integration/delivery is claimed. Worker remains default-disabled; finance DUE/OVERDUE queue remains fail-closed.

### Next milestone

M7b-15: add/enable an authenticated browser test harness for the WhatsApp settings/template/message screens and verify the role/tenant matrix. Then implement Meta category/quality/account webhook fields only after verifying the current Graph API payload contracts.


## M7b-15 — browser authorization matrix and Settings API read protection

**Status: Verified in PR CI #1411 (run 46879197876); matching push CI #1410 (run 46879186818) was still running when this documentation commit was prepared.**

- SettingsController GET now requires INSTITUTE_OWNER or settings.manage, matching PUT. Previously GET was authenticated-only and could expose the full tenant settings JSON to any tenant user. The GET and PUT method-security expressions are covered by SettingsControllerTest.
- Settings route/sidebar now require INSTITUTE_OWNER or one of settings.manage / whatsapp.settings.manage / whatsapp.templates.manage / whatsapp.messages.manage. General institute settings are fetched/rendered only for owner/settings.manage; WhatsApp settings, templates and message history are fetched only for their corresponding permission.
- The owner-role fallback is explicit in both route and page access, matching the backend expression even when a legacy owner session omits settings.manage.
- Added pinned @playwright/test 1.65.1, Chromium Playwright config, npm run test:e2e and CI browser installation/execution.
- 11 Chromium tests cover anonymous redirect, owner and admin permissions, owner fallback, per-feature permission isolation, no-permission navigation, settings failure/retry, no premature save, credential non-disclosure and logout/login from tenant A to tenant B without prior-tenant data appearing.
- Browser tests use representative persisted sessions and deterministic mocked API responses. They verify real browser rendering/navigation but are not a live Spring authentication or Meta provider test.
- Frontend unit tests: 38/38 passed. Playwright: 11/11 passed. TypeScript and Vite production build passed. API suite: 437 tests, zero failures/errors/skips.
- PR CI #1411 (run 46879197876) passed all static, API/PostgreSQL and frontend jobs.
- Earlier E2E attempts #1404–#1409 caught React StrictMode duplicate effect requests and ambiguous repeated heading text. The tests were corrected to tolerate StrictMode request replay and target the intended heading; no production checks were relaxed.

### Limitations and next steps

- A real backend-backed browser login/tenant fixture and MockMvc method-security integration test remain outstanding. The current browser suite stubs API responses.
- Meta category/quality/account webhook contracts still require exact provider payload verification before implementation.
- No production V59 migration, live Meta callback registration, approved production template or delivery is claimed. WhatsApp worker remains default-disabled; finance DUE/OVERDUE queue remains fail-closed.

### Next milestone — M7b-16

Build an isolated CI PostgreSQL browser fixture that creates real test tenants and owner/admin/denied users, logs in through the actual API, and verifies server-side authorization plus cross-tenant settings/template/message isolation. Then resume Meta category/quality/account webhook lifecycle review.


## M7b-16 — adjacent Institute Setup hardening

No WhatsApp dispatch/provider behavior changed in this milestone. The Institute Setup Center route, read-only role behavior, tenant request fencing and transactional onboarding writes were hardened because setup permissions and tenant lifecycle are prerequisites for safe institute administration.

- Push CI #1440 (run 46881179084) passed static, API/PostgreSQL and frontend jobs.
- API suite: 443 tests, zero failures/errors/skips. Frontend unit: 38 passed. Chromium browser suite: 16 passed. TypeScript/Vite build passed.
- PR CI #1441 (run 46881194866) had static/API passed and frontend job running at documentation time.
- WhatsApp worker remains default-disabled; finance DUE/OVERDUE queue remains fail-closed. No live Meta registration or delivery is claimed.
- Next WhatsApp-specific work remains the exact-contract review for Meta category, quality and account webhook events, after M7b-17 finishes platform setup and backend-backed browser authorization.

## M7b-17 — adjacent platform institute setup hardening (2026-12-02)

- **Status:** verified.
- Removed the setup-profile insert from the platform setup GET endpoint; the read now uses a tenant-to-profile LEFT JOIN. Explicit transactional writes still create the profile when needed.
- Platform setup UI now fences requests and saves by institute ID, clears prior-institute state during route changes, and exposes retry without showing editable empty data after a failed initial load.
- Platform institute list now has loading/error/empty states, retry, client-side name/slug checks and mutation busy states.
- Both platform pages hide create/status/profile/progress controls unless the session includes platform.institutes.manage; platform.institutes.read remains read-only.
- Added a controller regression using mocked JdbcTemplate to ensure overview performs no writes, plus browser tests for read-only access, retry, A→B late response and empty list.
- No WhatsApp provider/dispatch behavior changed; no migration, production Meta call or message delivery was performed.
- **Next:** backend-authenticated browser fixture with actual Spring Security test users and isolated PostgreSQL tenants; then category/quality/account webhook payload contract audit.
### M7b-17 follow-up — read authority and Playwright fixture correction

- Added explicit platform.institutes.read gating to platform institute list/setup screens so platform-role users without read authority do not mount data requests. platform.institutes.manage remains separately required for writes.
- The first CI run passed static and 444 API tests but exposed only Playwright test-harness issues: React StrictMode's duplicate initial GET needed two mocked failures, and the Go Live locator needed exact matching to avoid the Review & Go Live step navigation control.
- Follow-up browser verification is pending; no WhatsApp provider or dispatch behavior changed.
### M7b-17 verification

- Push CI #1447 (run 46890883628) and PR CI #1448 (run 46890895054) both passed static, API/PostgreSQL and frontend jobs.
- API: 444 tests, zero failures/errors/skips. Frontend unit: 38/38. Chromium Playwright: 21/21. TypeScript/Vite production build passed.
- The first push attempt #1446 exposed two test-harness issues (StrictMode duplicate initial GET and a non-exact Go Live locator); both were corrected. The final push and PR workflows passed.
- No WhatsApp provider, dispatch, consent or webhook code changed in M7b-17.
## M7b-18 — Go-live state transition enforcement

- **Status:** finding confirmed; implementation next.
- Source review found that tenant and platform progress endpoints enforce readiness counts but do not require the persisted setup state to be READY_FOR_REVIEW before accepting GO_LIVE.
- Next: lock the setup profile row, require READY_FOR_REVIEW (while allowing idempotent already-GO_LIVE retries), retain readiness checks, and add controller/browser regression coverage.
- No WhatsApp behavior or production data changed.

## M7b-18 — adjacent Institute Setup state-machine prerequisite

**Status: implementation committed; code CI in progress. No WhatsApp provider/dispatch behavior changed.**

- Tenant and platform setup progress endpoints now require persisted READY_FOR_REVIEW before the first GO_LIVE transition.
- Both endpoints lock the setup profile row before evaluating or changing progress. Profile writes use the same row lock so institute identity/type changes serialize with readiness evaluation.
- Repeated GO_LIVE requests are idempotent and do not rewrite go_live_at. A live setup cannot be downgraded through the progress endpoint.
- Tenant setup overview GET no longer inserts a setup profile; it uses a tenant LEFT JOIN. Explicit write paths retain transactional profile creation.
- Platform Go Live UI now requires READY_FOR_REVIEW in addition to completed prior steps. Tenant UI already had the status gate.
- Added tenant/platform controller regression tests and two platform Playwright tests. The unit tests verify the FOR UPDATE query is used; a dedicated PostgreSQL concurrency test remains outstanding.
- No WhatsApp code, credentials, worker flags, production migration or live Meta delivery changed.
- CI #1460 (run 46906951421): static passed; API/PostgreSQL and web jobs were in progress at documentation time. Final CI pass is not claimed.

### Next milestone
Complete CI #1460; add PostgreSQL lock-contention coverage for setup profile update versus GO_LIVE; build a real Spring-authenticated browser fixture. After setup lifecycle is verified, resume exact-contract review of Meta category, quality and account webhook events. Keep the WhatsApp worker default-disabled and finance DUE/OVERDUE queue fail-closed.


### M7b-18 concurrency verification follow-up

- Added a PostgreSQL integration test for the tenant setup state transition. It holds a setup-profile row lock in one transaction, starts the controller's GO_LIVE request in another transaction, confirms the actual database lock wait, then releases the lock and verifies the controller rejects the committed CONFIGURING state without setting go_live_at.
- Test class: `InstituteSetupStateTransitionPostgresTest`.
- Commit: `11599e4f579f4f1760729759d3de15f40dafdcc8`.
- CI verification for this new test is pending; it is not yet marked passed.
- No WhatsApp code or runtime gate changed.


### M7b-18 CI follow-up
- CI #1460 (run 46906951421) passed static, API/PostgreSQL and web jobs for the Go Live guards, platform UI gate and browser regression cases.
- CI #1465 (run 46907242096) includes the real PostgreSQL lock-contention test: static and API/PostgreSQL jobs passed; web Playwright job was still running at the time of this update. Overall workflow completion remains pending.


### M7b-18 final verification — verified

CI #1465 (run 46907242096) completed successfully:
- Static checks passed.
- API/PostgreSQL: 453 tests passed, zero failures/errors/skips; Maven BUILD SUCCESS.
- `InstituteSetupStateTransitionPostgresTest`: 1/1 passed, confirming real PostgreSQL setup-profile lock contention and rejection of a committed CONFIGURING state.
- Frontend unit tests: 38/38 passed.
- Chromium Playwright: 23/23 passed.
- TypeScript/Vite production build passed.

No WhatsApp dispatch, credentials, worker flags, webhook behavior or production data changed in this adjacent setup milestone.

Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46907242096


## M7b-19 — real backend-authenticated browser verification

**Status: architecture audit in progress; implementation not started.**

The next WhatsApp UI verification layer will use real Spring login/JWT authentication rather than only mocked localStorage sessions. Source review confirmed that `AuthRateLimitFilter` depends on Redis and fails closed when Redis is unavailable; the CI fixture must therefore provide Redis instead of bypassing the filter. The application also requires ephemeral test-only JWT and WhatsApp encryption keys. Dispatch and homework reminder workers remain disabled; no Meta credentials are needed.

Planned fixture: two isolated PostgreSQL tenants, real owner/admin/denied users, seeded role/permission joins, real browser login, tenant-specific setup/WhatsApp API reads, and cross-tenant denial assertions. Cleanup is restricted to unique CI fixture rows. No production database or secrets are used.

CI #1465 passed (453 API tests, 38 frontend unit tests, 23 Playwright tests and production build). Documentation CI #1474 was still running its web job at the time of this note.


### M7b-18 additional concurrency regression — pending CI

Added a second PostgreSQL test proving setup profile writes wait behind the same setup-profile row lock used by GO_LIVE evaluation. This complements the verified GO_LIVE lock test. Commit `a3917d5b7aed1efd41f8eb5ab5d8cf6a5e18702b`. CI #1479 (run 46908365488) had static passed, with API/PostgreSQL and web jobs still in progress at the last check. Do not count this additional case as verified until CI completes. No WhatsApp runtime behavior changed.


### M7b-18 additional profile-write concurrency — verified

CI #1479 (run 46908365488) passed all three jobs. API/PostgreSQL: 454/454 tests; `InstituteSetupStateTransitionPostgresTest` 2/2, including both GO_LIVE row-lock waiting and profile-update serialization. Frontend unit: 38/38; Chromium Playwright: 23/23; TypeScript/Vite production build passed. No WhatsApp runtime behavior changed.

Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46908365488

## M7b-19 — backend-authenticated browser verification

**Status: in progress; dedicated CI result pending.**

- Added an isolated browser job with PostgreSQL 17, Redis 7 and RabbitMQ 4 so the real Spring application can start without bypassing the Redis-backed authentication rate limiter.
- The API receives ephemeral JWT and WhatsApp encryption keys at runtime. WhatsApp dispatch, homework reminders and demo accounts are explicitly disabled.
- Disposable fixture tenants include owner, admin and dashboard-only teacher users with real BCrypt password hashes and database role/permission joins.
- The browser submits the real login form to POST /api/v1/auth/login; protected API assertions use the issued JWT and actual Spring Security/JWT filters.
- The test covers /auth/me, institute settings, institute setup, WhatsApp settings, template listing, message history, role denial, tenant-filtered results and cross-tenant message cancellation returning 404.
- One pending message and one pending-sync template are seeded per test tenant. They are not provider-approved and cannot be dispatched because workers remain disabled.
- The fixture database is disposable CI service state. No production database, production secret, Meta credential or real phone-number recipient is used.
- Do not mark M7b-19 verified until the new backend-browser job passes on push and PR workflows.

No production Meta delivery is claimed. Next: verify CI, then continue account/category/quality webhook contract review and authenticated browser checks for consent/settings mutations.


### M7b-19 CI service hardening

The backend-browser job provisions a dedicated non-guest RabbitMQ user for the API connection. This avoids the default guest user's loopback-only access restriction through service-container port mapping. Credentials are test-only and confined to the disposable CI service.


### M7b-19 startup blocker discovered

The first real Spring Boot startup exposed a constructor-selection defect in FinanceInvoiceReminderPreflightService: the production JdbcTemplate constructor and the package-private fixed-Clock test constructor were both present without an @Autowired selection. Spring attempted to instantiate a nonexistent default constructor and stopped application startup. A targeted Spring context wiring regression test and explicit production-constructor annotation have been committed. Do not mark M7b-19 verified until the API starts and the authenticated browser suite passes.


A second full-context startup pass exposed the same constructor-selection defect in WhatsAppTenantRateLimitService (production JdbcTemplate constructor plus test-only limit override constructor). The production constructor is now explicitly selected with @Autowired and a focused Spring context wiring regression test has been added. M7b-19 remains in progress until the complete API context starts and the browser assertions pass.


A third constructor-selection defect was found by source review before the next full-context run: MetaWhatsAppCloudApiClient had an @Value production constructor and a package-private HTTP-client test constructor without explicit injection selection. The production constructor is now annotated and a focused Spring context wiring test verifies bean creation without making a network request. M7b-19 remains in progress until full application startup and authenticated browser assertions pass.


### M7b-19 SecurityFilterChain correction

Full application startup exposed an invalid custom-filter anchor: the rate limiter was inserted before the custom JwtAuthenticationFilter, which has no registered Spring Security order. SecurityConfig now inserts the rate limiter before the standard SecurityContextHolderFilter and JWT authentication after it. Disabled FilterRegistrationBean instances prevent Boot from registering either custom filter again outside the security chain. A focused registration test and a real-browser Redis throttling assertion were added. M7b-19 remains in progress until the full API starts and the backend-authenticated browser suite passes.


The auth rate-limit filter is positioned after the standard CorsFilter (so 429 responses retain CORS headers) and before the username/password authentication filter. JWT authentication remains after SecurityContextHolderFilter. The backend browser test checks the 21st login attempt returns an observable 429.


Final auth filter order uses standard anchors only: CorsFilter, then AuthRateLimitFilter, then JwtAuthenticationFilter before UsernamePasswordAuthenticationFilter. This preserves CORS headers on throttled responses and ensures JWT processing runs after CORS and SecurityContextHolder setup. Container-level registration remains disabled for both custom filters.


The backend-browser readiness probe accepts HTTP 200 or 503 only as proof that the API HTTP stack is listening. Real Spring login, protected endpoint, and Redis throttling assertions remain mandatory; an unavailable authentication dependency therefore still fails the job. A 503 warning is recorded without dumping health details or environment values.


## M7b-19 — real Spring-authenticated browser verification — VERIFIED

Push CI #1502 (run 46916028799) and PR CI #1503 (run 46916043847) both passed all four jobs, including the dedicated backend-authenticated browser job.

- API: 459 tests, zero failures/errors/skips; Maven BUILD SUCCESS.
- Backend-authenticated Chromium: 1 scenario passed on push and PR.
- Frontend unit, existing mocked browser tests, TypeScript and Vite build passed.
- Disposable PostgreSQL 17, Redis 7 and RabbitMQ 4; ephemeral JWT/encryption keys; real Spring login, BCrypt users, actual JWT filters and protected API checks.
- Two-tenant owner/admin/teacher matrix; tenant-scoped template/message reads; cross-tenant message cancellation returns 404; Redis login throttling returns 429.
- Unrelated dashboard widgets are mocked; actual login and protected API assertions are not.
- All WhatsApp workers and demo accounts remain disabled. No Meta request is made.

This supersedes earlier M7b-19 pending notes in this roadmap.

## M7b-20 — template category and quality webhook contracts — IN PROGRESS

Official Meta webhook references were reviewed on 2026-12-02.

### Template quality

message_template_quality_update carries previous_quality_score, new_quality_score (GREEN, YELLOW, RED or UNKNOWN), message_template_id, message_template_name and message_template_language; entry.time is the provider event timestamp. Store it as template quality metadata with a monotonic watermark. Do not equate it with phone-number throughput or automatically infer template approval from a quality score.

### Template category

template_category_update has two forms:
- Impending change: correct_category, new_category (still-current category) and category_update_timestamp. Store a pending category; do not change the active category early.
- Completed change: previous_category and new_category. Apply only if the provider timestamp is newer and the current category is consistent with the event or an authoritative provider sync confirms the result.

An older Graph API sync must not overwrite a newer category webhook observation.

### Phone-number throughput versus quality

phone_number_quality_update reports a phone-number throughput/messaging-limit change, not the template quality score. It uses display_phone_number, event and max_daily_conversations_per_business. Meta's current reference says current_limit and old_limit were scheduled for removal in February 2026; implementation must not depend on those deprecated fields.

### Account and alert signals

account_update is WABA-level and includes restrictions, violations, deletion/disable, partner install/uninstall, reconnection and other account lifecycle events. account_alerts includes severity/status/type plus free-text alert_description. Raw alert descriptions, remediation prose and rejection reasons must not be stored; normalize supported codes only.

### Current code gap

The shared router and tenant processor currently handle message_template_status_update and messages, while category, quality and account/phone fields are ignored. No code change for these additional fields is claimed yet.

### Planned sequence

1. V60: template quality/category watermarks, pending category metadata and normalized event ledger.
2. Shared routing and strict category/quality parsers.
3. PostgreSQL replay, stale-event, shared-WABA and wrong-tenant tests.
4. V61: WABA account and phone operational-state events, with phone display-number mapping that must be unique; account restrictions are separate from technical connection state.
5. Dispatch gating only for explicitly documented message-sending restrictions and disabled-account states.

Official Meta references:
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/message_template_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/template_category_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/phone_number_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts

No V60/V61 migration or live Meta callback has been applied. Production delivery remains blocked and the worker remains default-disabled.


## M7b-20 — template quality/category webhooks — IMPLEMENTED; VERIFICATION PENDING

Code is committed on the dedicated audit branch, but this milestone is not marked verified until full CI runs against the current head.

### Implemented

- V60 adds `provider_quality_score`, quality event timestamp/key, pending category/scheduled timestamp, category event timestamp/key, provider category-sync timestamp and a normalized tenant-scoped event ledger.
- Shared and tenant webhook paths now process `message_template_quality_update` and `template_category_update`.
- Quality scores accepted: GREEN, YELLOW, RED, UNKNOWN. Quality remains separate from approval and phone-number throughput.
- Impending category event stores `correct_category` as pending while `new_category` remains the active category. Completed event applies `previous_category` → `new_category` after monotonic and state checks.
- Event dedupe/conflict protection uses tenant + provider template + timestamp + event type. Conflicting reuse returns 409.
- Shared WABA routing fans out only after raw-body HMAC validation selects the verified Meta App Secret.
- Graph API sync uses provider `last_updated_time` to avoid stale category overwrite and does not apply a scheduled change while a newer snapshot still reports the old active category.
- Template manager shows quality and pending category as separate metadata.

### Commits

`15800b6f`, `0c3d6143`, `d804535b`, `e7f3d905`, `8caca9ba`, `adef38ad`.

### Tests authored

`WhatsAppTemplateSignalWebhookPostgresTest` — seven PostgreSQL cases for quality, duplicate/stale callbacks, unknown score rejection, pending/completed category lifecycle, shared-WABA quality/category tenant routing and Graph API snapshot ordering.

`PhaseOnePostgresMigrationTest` now asserts Flyway version 60 and the new schema objects.

### Verification limitation

Only source-level delimiter checks, schema presence checks and SQL placeholder-count checks were completed in this run. Maven/PostgreSQL tests, frontend tests/build and Playwright have not been run for this head. GitHub Actions currently has no run associated with `8caca9ba`; earlier successful runs are from the prior commit and are not evidence for V60. Keep this milestone IN PROGRESS until a full push and PR workflow passes.

### Safety

No production migration, Meta credential change, live callback, provider send, worker activation or production data mutation. WhatsApp dispatch remains default-disabled and finance reminders remain fail-closed.

### Next milestone

First verify V60 in full CI. Then M7b-21: phone-number throughput signals using `max_daily_conversations_per_business` (not deprecated `current_limit`) and WABA account lifecycle restrictions/alerts, with normalized metadata and explicit final-dispatch policy.

### M7b-20 CI compile correction — pending rerun

Push CI #1517 and PR CI #1518 reached static and frontend success, but API and backend-browser jobs failed at test compilation before executing the V60 PostgreSQL tests or browser assertions. The cause was a misplaced duplicate provider-sync assertion block inside the pending-category lifecycle test, referencing undeclared local variables. The dedicated provider-sync ordering test already contains the intended assertions. Removed the misplaced block and unused import in commit `ddd6b565deaf2fffcfca6b00f17bdde19b513061`. No production code or migration changed. M7b-20 remains IN PROGRESS until a full post-fix API/PostgreSQL, frontend and browser CI run passes; earlier static/frontend results do not verify the backend milestone.


### M7b-20 additional replay-conflict regression

Added `conflictingSignalReusingProviderTemplateTimestampIsRejected` in commit `6afaf4e6916774d7c786a5a2350e1fec02369b9b`. It verifies that conflicting content reusing a tenant/template/provider timestamp is rejected with HTTP 409 and cannot replace the first quality event. Seven PostgreSQL scenarios are now authored. They remain unexecuted on the current head; M7b-20 stays IN PROGRESS pending full post-fix CI.


## M7b-20 post-correction verification checkpoint — 2026-12-02 23:39 IST

- Current inspected PR head before this documentation checkpoint: `6776c7e58086a260d5aacd9418e76300231a7255`.
- The test-source correction `ddd6b565deaf2fffcfca6b00f17bdde19b513061` and replay-conflict regression `6afaf4e6916774d7c786a5a2350e1fec02369b9b` are confirmed in the head's commit ancestry.
- The misplaced duplicate sync assertion block is absent from `WhatsAppTemplateSignalWebhookPostgresTest`; the dedicated provider-sync ordering scenario and same-timestamp HTTP 409 regression remain.
- Current-head push and pull-request workflow lookup returned no runs. Pre-correction #1517/#1518 are not evidence for this code.
- This documentation commit is intended to trigger the configured `audit/**` push and PR checks. M7b-20 remains **IN PROGRESS** until the complete fresh CI run verifies V60 on PostgreSQL 17, all seven signal regression scenarios, Maven API tests, frontend tests/build, mocked browser suite and real Spring-authenticated browser suite.
- V60 has not been applied to production. Meta callbacks, credentials, provider sends and WhatsApp worker activation remain disabled/unclaimed.

Next: verify the new full CI run before beginning M7b-21 (phone-number throughput and WABA account lifecycle events).


## M7b-20 — VERIFIED by full push and PR CI (2026-12-02)

The corrected V60 implementation and seven-scenario signal regression suite passed on code head `6776c7e58086a260d5aacd9418e76300231a7255`:

- Push CI #1524: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46934285256 — all four jobs passed.
- PR CI #1525: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46935866913 — all four jobs passed.
- API Maven/PostgreSQL suite: 466 tests, 0 failures, 0 errors, 0 skipped; `BUILD SUCCESS`.
- `WhatsAppTemplateSignalWebhookPostgresTest`: 7/7 passed, including the conflicting same-timestamp HTTP 409 regression.
- `PhaseOnePostgresMigrationTest`: passed against fresh CI PostgreSQL 17 with V60.
- Frontend unit job passed; Chromium UI suite: 23/23 passed; Vite production build completed.
- Dedicated backend-authenticated browser tenant-isolation scenario: 1/1 passed.
- Static source/migration checks passed.

The earlier #1517/#1518 test-compilation failure was corrected by removing only the misplaced duplicate assertion block and unused import in `ddd6b565deaf2fffcfca6b00f17bdde19b513061`. The added conflict regression is in `6afaf4e6916774d7c786a5a2350e1fec02369b9b`.

The latest documentation-only push runs #1526/#1527 were still executing their backend-browser/API jobs at the time of this checkpoint; they are not needed to establish code verification because #1524/#1525 ran the same application/test code at the verified code head. Any subsequent application-code change must receive its own full CI run.

M7b-20 is now **VERIFIED**. M7b-21 may begin. V60 remains unapplied to production; no live Meta callback, credential, provider delivery or worker activation is claimed.


## M7b-21a — phone-number throughput webhook contract and tenant mapping audit (in progress)

Official Meta contract checked on 2026-12-02:
- `phone_number_quality_update` reports a business phone number throughput-level change.
- Payload includes `display_phone_number`, `event`, and the current documented `max_daily_conversations_per_business` tier field.
- `event` values documented by Meta: `ONBOARDING` and `THROUGHPUT_UPGRADE`.
- Tier values include `TIER_50`, `TIER_250`, `TIER_2K`, `TIER_10K`, `TIER_100K`, `TIER_NOT_SET`, and `TIER_UNLIMITED`.
- Meta states legacy `old_limit` and `current_limit` fields were to be removed in February 2026. New code must not depend on them.
- The webhook does not include `phone_number_id`; it identifies the number with `display_phone_number`. Therefore a shared WABA callback must not fan this event out to every tenant mapped to that WABA.

Verified integration point:
- `WhatsAppSettingsService.testConnection()` already calls the official Graph API phone-number endpoint for `id,display_phone_number,verified_name` and persists the returned `display_phone_number` in `tenant_whatsapp_settings.verified_phone_number`.
- This verified display number can be normalized to digits and used to resolve the phone-level webhook to exactly one tenant within the WABA.
- The current V59 uniqueness constraint covers WABA + phone_number_id, not WABA + verified display number. A new forward-only migration must preflight normalized display-number duplicates and add a unique expression index; duplicate mappings must abort without changing data.
- Tenant-specific callbacks must also require the payload display number to match the saved verified number. If the setting has not been successfully tested and no verified display number exists, fail closed.
- Throughput tier is operational metadata, not template quality and not an account restriction. It must not automatically disable or enable dispatch.

Next implementation slice:
1. V61: normalized WABA/display-number uniqueness preflight/index; phone signal columns and deduplicated event ledger.
2. Parse only documented `ONBOARDING` / `THROUGHPUT_UPGRADE` events and current `max_daily_conversations_per_business` tier; ignore deprecated fields.
3. Shared callback routes by WABA + normalized verified display number to exactly one tenant; no WABA-wide fan-out.
4. Add stale/duplicate/conflicting timestamp tests and cross-tenant routing tests.
5. Expose the stored throughput event/tier separately from technical connection status in Settings UI.
6. Do not change final-send policy based on throughput tier alone.

Official Meta references:
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/phone_number_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/throughput
- https://developers.facebook.com/documentation/business-messaging/whatsapp/messaging-limits

## M7b-21b — WABA account lifecycle contract (planned after 21a)

- `account_update` includes `ACCOUNT_RESTRICTION`, `ACCOUNT_VIOLATION`, `DISABLED_UPDATE`, `ACCOUNT_DELETED`, partner install/uninstall, account offboard/reconnect and other business lifecycle events.
- `ACCOUNT_RESTRICTION` may contain multiple restriction types and expirations. Only explicitly messaging-restricting types should block business-initiated messaging; unrelated calling/phone-number-management restrictions must not be treated as a messaging ban.
- `DISABLED_UPDATE` uses `ban_info.waba_ban_state` values `DISABLE`, `REINSTATE`, and `SCHEDULE_FOR_DISABLE`; these need monotonic state handling.
- `account_alerts` includes entity type/id and normalized severity/status/type. Raw `alert_description` is provider prose and must not be persisted.
- Keep Meta account operational state separate from local connection_status and tenant enabled settings. Partner app uninstall/offboarding must fail closed for sends without deleting tenant configuration or credentials.
- Phone-specific events must resolve using the documented display phone number when present; account-level events remain WABA-scoped. Ambiguous phone mappings are rejected.

M7b-21a is **IN PROGRESS**. No V61 migration or throughput handler has been committed yet. V60 remains verified by push CI #1524/#1526 and PR CI #1525/#1527; all four jobs passed on both code and documentation checkpoints. No production migration, live Meta callback, credential, send or worker activation is claimed.


## M7b-21a — Phone-number messaging-limit / throughput signals

**Status: VERIFIED — push and PR CI passed.**

Meta contract verified from the official `phone_number_quality_update` reference on 2026-12-03:
- `display_phone_number` identifies the phone number; this callback does not provide `phone_number_id`.
- `event` is `ONBOARDING` or `THROUGHPUT_UPGRADE`.
- The current field is `max_daily_conversations_per_business`; legacy `old_limit` and `current_limit` were scheduled for removal in February 2026.
- The field describes the owning business portfolio's messaging-limit/throughput tier. Projexa presents it as operational metadata, separate from template quality and local connection state.

Implementation:
- V61 preflights duplicate/invalid existing display-number mappings, then creates a unique index on WABA + normalized verified display number. It never auto-reassigns or deletes duplicate mappings.
- New `whatsapp_phone_signal_webhook_events` ledger stores only a tenant/WABA-bound HMAC phone fingerprint, normalized event/tier, provider timestamp, digest and processing state. Raw phone numbers and callback bodies are not stored.
- Shared Meta callbacks route by WABA + normalized `verified_phone_number` to exactly one tenant; tenant-specific callbacks also verify the display number.
- Per-phone advisory transaction locking, duplicate comparison, stale timestamp suppression and conflicting same-timestamp HTTP 409 handling are implemented.
- Settings API/UI expose the latest processed business messaging limit tier independently of technical connection status. This tier alone does not alter final-send eligibility.

Regression tests added:
- Valid/duplicate/stale signal processing.
- Invalid event/tier rejection.
- Conflicting same-timestamp replay.
- Shared WABA routing to exactly one tenant.
- Missing/mismatched verified-number rejection.
- Normalized duplicate ownership index.
- Settings summary and keyed HMAC fingerprint verification.

Commits:
- V61 migration `e4c4e088`
- HMAC/normalization utility `f8519363`
- Tenant webhook `4f9c1a5b`
- Shared routing `e9436112`
- Settings summary `b388214b`
- UI `09cce93f`
- PostgreSQL tests `7c422871`
- Migration test `2fe4d287`
- Settings static-check correction `1082ba6e`

**Verification:** Push CI #1562 (`46958408523`) and PR CI #1563 (`46958420814`) passed all four jobs. API 472/472 passed; V61 fresh migration and schema assertions passed on PostgreSQL 17.12; frontend unit 38/38; Playwright 23/23; real backend-authenticated browser tenant isolation 1/1; TypeScript/Vite build passed. Initial static-brace and two API test-expectation issues were corrected before the final runs. Vite still reports a non-blocking 842.65 kB main-bundle warning and existing MUI directive warnings.

Official Meta reference:
https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/phone_number_quality_update

Next milestone: M7b-21b WABA account restrictions, disabled/reinstated lifecycle, partner app installation/offboarding and normalized account alerts. Raw alert descriptions/remediation prose remain excluded.


## M7b-21b — WABA account lifecycle and account-alert contract audit

**Status: IN PROGRESS — contract review complete; implementation not started.**

Official Meta references checked 2026-12-03:
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts

Contract findings:
- `account_update` includes WABA restriction, violation, disable/reinstate, deleted, offboarded/reconnected and partner lifecycle events. `ACCOUNT_RESTRICTION.restriction_info` is an array; never store its free-text `remediation`.
- `DISABLED_UPDATE` uses `waba_ban_state` = `DISABLE`, `REINSTATE`, or `SCHEDULE_FOR_DISABLE`.
- `ACCOUNT_VIOLATION` supplies a normalized violation type but is not itself proof of an active messaging restriction.
- Phone-specific account events may include `phone_number`; route by WABA + normalized verified display number.
- Partner events may contain `waba_info.waba_id` different from `entry.id`. Current candidate-secret lookup by entry WABA is insufficient to safely route those events. Add explicit Meta App ID / partner WABA mapping before processing PARTNER_* events.
- `account_alerts` entity types: BUSINESS, PHONE_NUMBER, CURRENT_STATUS_ID. BUSINESS entity IDs are business portfolio IDs; phone entities use phone_number_id. Route with the correct ownership key.
- Store normalized severity/status/type, entity fingerprint, timestamp and digest only. Never store `alert_description` or remediation prose.

Safety policy:
- Block only the documented messaging restrictions that apply to the outbound action. Calling-only/add-phone restrictions must not block messaging.
- DISABLE, account deletion/offboarding, confirmed app uninstall/removal and RESTRICTED_BIZ_INITIATED_MESSAGING require fail-closed send checks.
- REINSTATE / ACCOUNT_RECONNECTED / PARTNER_APP_INSTALLED do not auto-enable the local worker; require safe connection revalidation and explicit tenant enablement.
- Utility-only restrictions are category-specific; they must not globally block unrelated template categories.
- ACCOUNT_VIOLATION and account alerts are operational warnings unless a separate active messaging restriction is present.

**Current status:** shared/tenant processors currently ignore account_update/account_alerts; no V62 code/migration has been committed. Partner-event mapping is a blocker that must be designed before PARTNER_* handling. Next implementation: V62 normalized event ledger + tenant/WABA operational state, then final-send restriction checks and PostgreSQL regressions.


## M7b-21b — implementation preflight (2026-12-03)

Status: IN PROGRESS; implementation not started.

Direct branch source inspection confirms:
- Shared router supports template status, template quality/category, phone throughput and messages. `account_update` and `account_alerts` currently fall through as ignored fields.
- Tenant processor has no account restriction/alert ledger branch or final-send account restriction check.
- Shared candidate Meta App Secret selection uses `entry.id`; partner events can identify a distinct customer WABA in `waba_info.waba_id`. Do not implement PARTNER_* fan-out until explicit Meta App ID ↔ partner WABA ↔ tenant mapping is persisted and signature selection is verified.
- Existing phone throughput routing is by WABA + normalized provider-verified display number. Reuse only for account payloads that actually provide a display number. PHONE_NUMBER account-alert entity IDs are phone_number_id and must use that exact existing ownership mapping.
- Local tenant enabled, local connection status, provider WABA lifecycle state and phone-specific restrictions must remain separate dimensions.

V62 implementation sequence:
1. Add normalized account event ledger and account operational state using forward-only migration with duplicate/ownership preflight; never delete or rewrite ambiguous existing settings.
2. Implement WABA-level `account_update` events first, with strict event/restriction parsing, provider timestamp watermarks, exact duplicate idempotency and conflicting same-timestamp rejection.
3. Store normalized restriction codes and expiry only. Never persist raw `remediation`, `alert_description`, raw callback JSON or unnecessary business/phone identifiers.
4. Integrate the existing final-send preflight with active account state. Only documented outbound-messaging restrictions block the corresponding action; calling/add-phone restrictions must not disable messaging. Utility-only restrictions must be template-category-specific.
5. Treat violations and alerts as warnings unless an explicit messaging restriction exists. REINSTATE/reconnect/partner install never auto-enable dispatch.
6. Add PHONE_NUMBER and BUSINESS account-alert routing with exact entity ownership and cross-tenant tests.
7. Partner events remain blocked pending explicit app/WABA mapping and payload-specific signature candidate verification.

Tests required before verification: disable/reinstate monotonicity; duplicate and conflicting replay; account deletion/offboarding; messaging restriction blocks proactive sends; calling-only restriction does not block messaging; utility-only restriction blocks only incompatible template category; violation/alert warning does not itself block; phone/business entity mapping; wrong tenant and ambiguous ownership; provider failure does not roll back domain operations.

Current evidence: source inspection only; no V62 migration/code/test/CI has been created or claimed. Keep WhatsApp worker default-disabled and finance DUE/OVERDUE fail-closed until account-state final-send checks are implemented and verified.


## M7b-21b — account webhook contract re-audit (2026-12-03)

**Status: contract audit complete; V62 implementation not started.**

- Reverified current code head `286738abd778318896bd08f109e0cce807f37eaf`: push CI #1571 and PR CI #1572 both passed all four jobs. API 472/472, frontend unit 38/38, Playwright 23/23, backend-authenticated browser 1/1, TypeScript/Vite build passed.
- The current processors ignore `account_update` and `account_alerts`; the final-send policy has no provider account restriction state.
- Meta account_update reference: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update
- Meta account_alerts reference: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts
- Contract inventory and semantics are recorded in `BUGFIX_AUDIT.md`. In particular, restrictions are capability/scope-specific; calling-only, add-phone, customer-initiated and utility-template-creation restrictions must not be converted into a blanket proactive-template ban.
- Partner events require explicit App ID + partner-business ownership mapping. For PARTNER_ADDED/PARTNER_REMOVED, `waba_info.waba_id` identifies the customer Messaging account while the outer entry can identify the partner-side account. Do not route by entry.id alone.
- Account alerts with BUSINESS or CURRENT_STATUS_ID entities remain unmapped until the corresponding verified ownership identifiers exist. PHONE_NUMBER alerts may be routed only through the provider-verified phone-number mapping. Free-text alert descriptions and restriction remediation text are excluded from persistence.
- V62 will first implement authenticated/mappable WABA account events, a normalized scoped restriction ledger, monotonic event processing, and final-send checks for only applicable proactive-messaging restrictions. REINSTATE will never auto-enable the local worker. Partner routing and ambiguous alert entities remain blocked pending verified mappings.

No V62 migration or account-event code was added in this run. No production migration, live Meta callback/delivery, secret change or worker activation is claimed.


## M7b-21a — throughput summary UI correction (2026-12-03)

**Status: implementation committed; CI pending.**

- Found a field-name mismatch: V61 settings API exposes `providerMessagingLimitTier`, while the Settings page tested `providerPhoneLimitTier`. The Meta messaging-limit row was consequently never rendered.
- Corrected the guard and added a Playwright regression using the real API response field names, including tier, event type and provider timestamp.
- Commit: `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`.
- This is display-only; it does not alter dispatch policy or infer provider approval/restriction.
- Mark verified only after the current head's frontend E2E and production build pass.



## Verification and account-lifecycle gate — 2026-12-03

- V61 phone-throughput metadata remains CI-verified by push/PR CI #1562/#1563 (API 472 tests, PostgreSQL migration/tests, frontend unit 38/38, Playwright 23/23 and real backend-authenticated browser).
- Settings API/UI field contract fix for `providerMessagingLimitTier` is committed as `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`. Push #1579 (46973260605) and PR #1580 (46973268745) passed all four jobs. This verifies UI rendering, not live Meta account state or delivery.
- Re-audit of current source confirms account_update/account_alerts are not yet processed and the existing final-send policy does not yet evaluate normalized Meta account restrictions. V62 is therefore **not started** and must be implemented before production readiness.
- V62 must model restriction scope (WABA/business vs phone), preserve distinctions between messaging and calling restrictions, and avoid treating generic violations/alerts as blanket bans. DISABLE/REINSTATE updates must be monotonic; REINSTATE must not auto-enable the tenant worker.
- Partner events remain blocked until a verified Meta App ID → partner WABA → customer WABA/tenant mapping exists. Never route partner events solely by outer `entry.id`.
- Persist normalized codes/timestamps/digests only; do not store raw callback bodies, free-text alert descriptions or remediation prose.
- Next: implement V62 forward-only migration and account event ledger, wire applicable restrictions into the existing final-send policy, add PostgreSQL replay/concurrency/cross-tenant tests, and verify full push/PR CI. Worker remains default-disabled.


## Scheduled implementation gate re-verification — 2026-12-03 04:40 IST

- Source reinspection confirms `WhatsAppDispatchPolicyService.evaluate` still has no Meta account operational-state lookup. Its existing checks cover active tenant, enabled/connected settings, approved tenant template, complete variable mapping and consent. Do not represent account restriction enforcement as implemented.
- `WhatsAppSharedWebhookService` still has no `account_update` or `account_alerts` branch. These event families must not be treated as processed merely because unknown fields are counted as ignored.
- The V61 throughput summary contract remains `providerMessagingLimitTier`; the Settings UI correction at `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a` was verified by push #1579 and PR #1580, each with all four jobs passed.
- Docs-only push #1582 (run `46986225979`) and PR #1583 (run `46986233314`) both completed successfully. They are not a substitute for V62 application-code CI.
- V62 remains **NOT STARTED**. No schema or handler should be added until restriction scope and exact account/phone ownership are modeled. Partner events remain blocked pending verified App ID/partner-WABA/customer-WABA/tenant mapping.
- Keep worker default-disabled, finance DUE/OVERDUE fail-closed, and raw Meta alert/remediation prose out of persistence. No live Meta integration verification is claimed.


## Scheduled account-state implementation gate — 2026-12-03 05:40 IST

- Current-source reinspection confirms the dispatch policy still has no Meta account operational-state lookup and the shared callback still ignores `account_update`/`account_alerts`; V62 is not implemented.
- V61 display-number mapping and throughput event ledger remain in place. Duplicate/invalid existing ownership aborts V61; provider tier is operational metadata only and must not be treated as an account restriction.
- V62 must add a forward-only normalized ledger with WABA-vs-phone scope, provider timestamp ordering, duplicate idempotency and conflicting same-time rejection. Apply only documented messaging restrictions at the existing final-send boundary; calling/add-phone restrictions must not block messaging, generic violations/alerts are not automatic bans, and REINSTATE never auto-enables the local worker.
- Partner event handling remains blocked until explicit Meta App ID / partner WABA / customer WABA / tenant mapping and signature-candidate selection are verified. Do not route by outer `entry.id` alone.
- CI evidence retained: V61 application code push #1579 and PR #1580 passed; docs checkpoint push #1582 and PR #1586 passed. These are historical verification points, not V62 verification.
- No V62 code/migration or live Meta integration was added in this checkpoint. Worker remains default-disabled; finance DUE/OVERDUE remains fail-closed.


## 2026-12-03 checkpoint — V62 remains gated

- **Source-confirmed V61:** shared callback routing resolves phone throughput by the verified normalized display number and rejects missing/ambiguous ownership; V61 stores a tenant-bound keyed phone fingerprint and provider event watermark.
- **Account events:** `account_update` and `account_alerts` are not yet implemented in the shared router. Unknown callback fields are ignored.
- **Dispatch:** the current policy evaluator checks tenant/settings/template/variable mapping/consent but contains no Meta account restriction lookup. Do not treat its read-only eligibility result as final-send proof.
- **Next milestone:** trace the actual queue claim and final-send transaction, including lock order and phone/WABA ownership, before adding V62 state. Test scoped DISABLE/REINSTATE ordering, scheduled disable, replay/conflict, stale callbacks, WABA vs phone restrictions, and alert entity ownership. Partner routing remains blocked until an explicit verified Meta App ID/partner-WABA/customer-WABA/tenant mapping exists.
- **Status:** V61 previously verified; V62 not started. This checkpoint was source inspection only; no code, migration, or test execution occurred in this run. No new CI pass or live Meta integration is claimed.


## V62 transaction integration detail — 2026-12-03

The production worker delegates to `FinanceInvoiceReminderFinalSendService.sendAny` (transaction timeout 16 seconds). The final-send transaction currently validates/locks tenant, settings, approved template, consent advisory key, optional invoice, homework assignment/batch/submission, fenced queue claim, current recipient ownership and rate reservation before calling Meta. Account restrictions must be loaded and locked in this same transaction before the external send, with webhook updates serialized against the same entity-state rows. Preserve the established lock order and distinguish WABA- and phone-scoped restrictions. This is source-traced design only; V62 code and tests remain not started.


## Scheduled checkpoint — 2026-12-03 07:53 IST

- Revalidated exact current PR head `390599cbc3933ca75e2e8c6fb044e1f2a0436817`; push run 47012810987 and PR run 47012816652 both completed successfully. These are verification of the existing head, not V62.
- Re-fetched final-send source. The production `sendAny` transaction locks tenant → settings → template → recipient consent → optional invoice → homework state → fenced message claim → recipient ownership → rate reservation, then calls Meta before transaction completion (16-second transaction timeout; configurable short PostgreSQL lock timeout).
- V62 must read/lock the normalized provider operational state in that same final-send transaction before the provider side effect. Account webhook writes must use the same entity-row serialization. Preserve the established lock order and bounded transaction; never perform a second policy engine or infer phone restrictions from WABA status.
- V62 remains NOT STARTED: account webhook branches and account-state final-send checks are absent. Partner events remain blocked pending verified App ID/partner-WABA/customer-WABA/tenant mapping.
- First implementation slice: WABA-level restriction ledger and processor, monotonic DISABLE/SCHEDULE_FOR_DISABLE/REINSTATE handling, duplicate/conflict/stale event tests and final-send suppression. Add phone-scoped restrictions and account-alert entity types only after ownership mapping tests pass.
- No application code, migration or tests changed in this checkpoint. No production migration, secret/data change, merge, local checkout change or live Meta delivery.


## Scheduled verification checkpoint — 2026-12-03 08:50 IST

**V61 verified; V62 not started.** Current branch head `3f2eb1768fb6532bf436462ad0316cf82d7e3c62` has successful push CI #1597 (47019360003) and PR CI #1598 (47019363757). Both ran static checks, Maven/PostgreSQL API tests, frontend unit + Playwright + production build, and real Spring-authenticated browser tenant-isolation checks.

Source re-audit confirms the final-send transaction is `FinanceInvoiceReminderFinalSendService.sendAny → sendLocked`; tenant/settings/template/consent, optional invoice, homework, fenced claim, recipient ownership and rate reservation are revalidated before Meta. The current dispatch policy does not query Meta account operational state, and the shared webhook router does not process `account_update` or `account_alerts`. Therefore V62 remains NOT STARTED.

V62 must add scoped normalized state and webhook ledger, monotonic DISABLE/SCHEDULE_FOR_DISABLE/REINSTATE processing, then serialize final-send reads with webhook updates at the same entity state. Partner events remain blocked pending verified App ID → partner WABA → customer WABA → tenant mapping. No V62 code/migration or live Meta verification is claimed.


## Scheduled checkpoint — 2026-12-03 09:36 IST

- Re-audited the live audit-branch source for dispatch policy and shared webhook routing. The current policy enforces tenant lifecycle, enabled/connected settings, approved template, exact variable mapping and explicit consent; it does not yet consult Meta account operational state.
- The shared webhook currently routes template status/quality/category, phone-number throughput and message events. `account_update` and `account_alerts` are not implemented; do not mark these event families complete.
- Final-send enforcement must occur in the existing transactional `sendLocked` path before the external Meta request, with webhook state writes serialized against the same WABA/phone state rows. Preserve existing lock order and bounded transaction duration.
- **Status:** V61 previously CI-verified; V62 NOT STARTED. This checkpoint was source inspection only; no V62 code, migration, or tests were created and no new CI result is claimed.
- **Partner routing blocker:** do not fan out partner callbacks until explicit verified Meta App ID, partner WABA, customer WABA and tenant mapping is available. Ambiguous or unmapped ownership must fail closed.
- Next milestone: WABA-level account event ledger + monotonic disable/scheduled-disable/reinstate processing + final-send suppression + PostgreSQL duplicate/stale/conflict/concurrency tests. Keep the WhatsApp worker disabled by default.


## Scheduled checkpoint — 2026-12-03 11:05 IST

**V61 remains previously verified; V62 remains NOT STARTED.** The current source files were re-fetched from `services/api/src/main/java/com/projexa/coaching/whatsapp`.

- `WhatsAppDispatchPolicyService.evaluate` performs preliminary tenant/settings/template/variable/consent checks but does not read Meta account operational state. It is read-only and cannot replace final-send authorization.
- `FinanceInvoiceReminderFinalSendService.sendAny → sendLocked` is the production transaction boundary (16-second transaction timeout). Existing locks cover tenant, settings, template, consent, optional invoice, homework, fenced queue claim, recipient ownership and rate reservation before the provider request. V62 must add a scoped state lock/read here, serialize webhook updates against it, and keep lock acquisition bounded.
- `WhatsAppSharedWebhookService` currently routes template status/quality/category, phone throughput and messages; account_update/account_alerts are not handled. V61's migration is only phone-throughput identity/deduplication and must not be repurposed as an account-restriction ledger.
- Provider calls must not be moved to a separate unbounded operation under account locks. Do not persist raw callback bodies, free-text alert/remediation descriptions, or infer entity scope from outer callback IDs. A phone restriction must not disable sibling numbers; REINSTATE must not enable the tenant worker.
- Push CI for docs commit `33556195b125ef5cc3190e0de8e4a60e63cf7cf0` completed successfully (run `47032777861`). This is documentation verification only; no V62 implementation/test/CI is claimed.

**Next:** implement WABA-scoped normalized event ledger + monotonic/replay-safe processor + PostgreSQL tests as one slice. Then add same-transaction final-send enforcement and concurrency tests. Phone-specific alerts and partner routing remain gated on verified ownership mappings.


## Scheduled checkpoint — 2026-12-03 12:18 IST — account webhook contract re-audit

- Re-fetched the live audit-branch `WhatsAppSharedWebhookService`, `FinanceInvoiceReminderFinalSendService` and V61 migration. The shared router routes template status/quality/category, phone throughput and message callbacks. Unrecognized fields currently increment the ignored count; `account_update` and `account_alerts` are not implemented.
- V61 only establishes unique normalized verified display-number ownership per WABA and a tenant-bound phone-throughput signal ledger. Do not repurpose its throughput table or tier as account restriction state.
- Final-send currently locks tenant → settings → template → consent → optional invoice → homework → fenced message claim → recipient owner → rate reservation, then calls the provider. Add any account state read/lock in this existing transaction, with a matching webhook-writer serialization rule and bounded lock timeout. No network lookup may be added under the transaction.
- Meta's WhatsApp Business Platform Postman collection confirms the generic webhook envelope (`entry.id`, `entry.time`, `changes[].field/value`) and shows event-specific `account_update` data such as `DISABLED_UPDATE` with `ban_info.waba_ban_state` (`DISABLE` / `REINSTATE`). Reference: https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components . The current application does not parse this field.
- Model `ACCOUNT_RESTRICTION` as typed restrictions with validated expiration, not a blanket account-disabled flag. Keep scheduled disable distinct from effective disable. Unknown restriction codes must not silently become broad bans; fail closed only for the affected capability when its semantics are documented. Never persist raw remediation prose.
- `account_alerts` remains blocked pending an exact payload fixture and verified mapping to a unique tenant/phone identity. Partner events remain separately blocked until App ID → partner WABA → customer WABA → tenant ownership is proven; do not route by outer `entry.id` alone.
- **Status:** V61 previously verified; V62 NOT STARTED. No V62 code/migration/tests or new CI verification in this checkpoint. Worker remains default-disabled; finance DUE/OVERDUE remains fail-closed; no production migration or live provider send.
- **Next milestone:** WABA-level account_update event ledger + schema-validated event processor + PostgreSQL duplicate/stale/conflicting-event tests; then final-send state serialization and suppression tests. Add account_alerts only after the payload/ownership contract is established.


## Scheduled audit checkpoint — 2026-12-03 13:00 IST

### Account webhook contract — revalidated, implementation still pending

- Current shared webhook source routes template status, quality/category signals, phone throughput and message callbacks. It does not process `account_update` or `account_alerts`; these are still ignored.
- V61 is a phone-throughput migration, not an account operational-state model. Do not reuse its `limit_tier` or phone fingerprint as a ban/restriction representation.
- Account update processing must branch on `value.event`. For `ACCOUNT_RESTRICTION`, preserve each restriction type and expiration independently. For `DISABLED_UPDATE`, model `SCHEDULE_FOR_DISABLE`, `DISABLE` and `REINSTATE` as distinct ordered states. Do not equate a scheduled disable with an active disable.
- Capability mapping must be explicit: business-initiated messaging, customer-initiated messaging, utility-template operations, adding phone numbers, calling and Direct Send are not interchangeable. Unknown restrictions fail closed only for the affected capability until classified; do not blanket-disable all message types based on an unrecognized string.
- Partner events are not part of this first WABA enforcement slice. Require verified `waba_info.waba_id`/partner ownership mapping before routing partner lifecycle events.
- The existing `FinanceInvoiceReminderFinalSendService.sendLocked()` remains the only final-send enforcement insertion point. Webhook updates and final-send reads need a documented, shared lock order and bounded lock timeout.
- **Status:** account-event ledger — not started; account parser — not started; final-send enforcement — not started; account-health UI — not started; partner mapping — blocked pending verified ownership contract; live Meta verification — blocked pending approved Meta app/WABA setup.
- **This checkpoint did not change application code or migrations and did not run tests/CI.** Next: V62 schema + normalized account-event service + PostgreSQL dedupe/order tests, followed by transactional send enforcement.


## Verification checkpoint — 2026-12-03 13:59 IST

- Re-inspected the shared webhook router, final-send transaction, dispatch policy, V61 migration, and shared-webhook PostgreSQL test fixture on `audit/continuous-bugfix-loop-2026-11`.
- The shared router currently authenticates the original raw body against tenant-encrypted app secrets, then acquires active tenant/settings locks in deterministic tenant order. Explicit account restriction event processing is still absent from the inspected routing branches.
- The final-send transaction revalidates tenant lifecycle, settings, approved template, consent, optional invoice, homework, fenced claim, recipient ownership and rate capacity before calling the Meta provider. Account operational-state enforcement is not yet present.
- Push CI for commit `0fb0a87a78164d637f0322e3d65bf07192b1fcf6` completed successfully as run #1613; static, API, web (unit/E2E/build), and backend-authenticated browser tenant-isolation jobs all passed. This is repository CI evidence only, not live Meta verification.
- **V62 status: not started.** No account restriction migration or production sending activation is claimed. Next milestone remains an isolated WABA/phone account-event ledger with replay/order/expiry tests, followed by transactionally serialized final-send enforcement.


## Scheduled engineering audit checkpoint — 2026-12-03 15:05 IST

### M7b-21b — WABA account restrictions and account alerts

**Status: NOT STARTED.** Fresh source inspection confirms the implementation gap and narrows the safe insertion points:

- Shared router source `WhatsAppSharedWebhookService.java` (blob `f26e3eab`) explicitly routes template status/quality/category and `phone_number_quality_update`; unsupported fields increment the ignored count. `account_update` and `account_alerts` are not routed.
- `WhatsAppSharedWebhookPostgresTest.java` (blob `e8844af4`) has no account restriction tests for replay, event ordering, expiry, scheduled disable, disable or reinstate.
- `FinanceInvoiceReminderFinalSendService.sendLocked()` (blob `6faf82fc`, lines 84–170) locks tenant, settings, template, consent and relevant domain/claim/recipient rows, reserves rate capacity, then calls the provider. It does not read account operational state.
- V61 is strictly phone-throughput metadata and normalized display-number ownership. Do not overload its throughput tier or event type with account restrictions.

**Implementation constraints:** model WABA and phone-number scopes separately; normalize only documented restriction codes; distinguish scheduled from effective disable; track expiry; preserve unrelated capabilities (e.g. a calling-only restriction must not be treated as a messaging ban); apply unknown restrictions conservatively to the affected capability rather than globally; make reinstatement require a fresh verified state; serialize webhook writers and final-send readers with one documented lock order and bounded lock timeout. Do not persist raw account-alert descriptions/remediation prose.

**Verification:** push workflow #1616 for roadmap commit `937ded194164742536a15174fe5a3f9b54831b47` completed successfully. This checkpoint is documentation/source inspection only; no V62 code, migration, tests or live Meta verification were performed.

**Next milestone:** verify exact current Meta account webhook field/value contracts, then add a forward-only V62 account-event ledger and PostgreSQL tests for exact duplicates, conflicting same-timestamp events, stale events, expiry, scheduled disable, effective disable, reinstatement, wrong WABA/phone and concurrent webhook/send ordering. Only after those pass should `sendLocked()` enforce the capability state. Keep the dispatch worker default-disabled.


## Scheduled implementation checkpoint — 2026-12-03 15:59 IST

**V62 account restrictions: NOT STARTED.** The live source re-audit confirms the shared callback authenticates raw-body HMAC with tenant-encrypted app secrets and routes template status/quality/category, phone throughput and messages. Other fields are currently counted as ignored; `account_update` and `account_alerts` have no explicit processing. The PostgreSQL shared-webhook fixture has no account restriction replay/order/expiry/disable/reinstate coverage.

The production `sendLocked` transaction (16-second timeout) revalidates tenant, settings, template, consent, optional invoice, homework, claim, recipient ownership and rate capacity before Meta; it does not check account operational state. Add the account-state read/lock there, not to the preliminary read-only dispatch policy. Serialize webhook writers and final-send readers with a shared documented lock order and bounded lock timeout.

V61 is only phone-throughput metadata plus verified display-number ownership. Do not overload its tier or event table. The V62 contract must preserve WABA/phone and capability scope, effective/expiry timestamps, idempotency, monotonic provider ordering and conflicting same-time rejection. Scheduled disable is distinct from effective disable; calling/add-phone restrictions are not messaging bans; reinstatement must not enable local dispatch automatically. Do not infer restrictions from free-text alerts or persist raw alert/remediation prose.

**Status:** WABA account ledger — not started; account parser — not started; final-send enforcement — not started; PostgreSQL regression tests — not started; account-health UI — not started; partner webhook routing — blocked pending verified App ID/partner-WABA/customer-WABA/tenant mapping; live Meta verification — blocked pending approved Meta setup.

**This checkpoint:** repository comparison 913 ahead / 0 behind; source inspection only; no V62 code, migration, tests, new CI pass or live Meta delivery. Next: verify exact account event fixtures, implement a forward-only scoped ledger, add replay/order/expiry/tenant/concurrency PostgreSQL tests, then integrate into `sendLocked`. Keep dispatch default-disabled.


## 2026-12-03 checkpoint — shared webhook and final-send re-audit

- **Verified source:** shared webhook authenticates the raw body, resolves active tenant settings by WABA, validates a unique matching Meta app secret, then acquires deterministic tenant/settings share locks. Message callbacks route by exact phone-number ID; phone quality callbacks route by normalized verified display number; WABA template events fan out to authorized tenants sharing that WABA.
- **Confirmed gap:** unsupported fields currently increment `unroutedIgnored` and are returned in the processing summary. `account_update` and `account_alerts` are not durably processed. No account operational-state check exists in the production `sendLocked()` path.
- **V61 boundary:** V61 stores phone throughput signals only. Account restriction state must use a separate WABA/phone-scoped model and must not reuse throughput tiers.
- **Tests inspected:** current PostgreSQL shared-webhook tests cover multi-WABA message routing, WABA template fanout, mixed app-secret rejection and V59 phone uniqueness; account restriction, event replay/expiry and concurrent account-update/send tests are absent.
- **Status:** V62 **not started**; implementation is blocked on verified Meta account-event payload contract/fixtures. No guessed schema or blanket account-disable behavior will be introduced.
- **Next milestone:** verify event envelope/discriminator/restriction/expiry semantics; add forward-only ledger + idempotency/ordering tests; implement webhook processing; add capability-aware final-send enforcement with a compatible lock order; run concurrency/API/frontend CI; then expose account health in settings. Keep outbound worker default-disabled.
- **Verification limitation:** this checkpoint was source inspection only; no application code, migration, live Meta request, or new test run was performed.


## 2026-12-03 17:57 IST — source and CI checkpoint

- Current audit PR head before this documentation update: `0be042c3ec895c6742ce73fe4f8780f4001a3359`; push workflow #47091571151 completed successfully for that exact head.
- Revalidated the shared webhook router: account_update/account_alerts remain unhandled and enter the generic ignored-field counter. Existing raw-body HMAC and tenant/app-secret routing remain in place.
- Revalidated final-send: tenant/settings/template/consent/domain/claim/recipient checks and rate reservation occur before the provider call, but account operational state is not checked.
- V61 remains a throughput/verified-phone-ownership migration only. Existing PostgreSQL webhook tests do not cover account restriction replay, ordering, expiry, disable or reinstatement.
- **V62 remains not started.** Next: verify exact official Meta account-event contracts; implement a separate forward-only WABA/phone ledger and parser; add PostgreSQL duplicate/stale/conflicting-event/expiry/tenant/concurrency tests; integrate capability-aware state enforcement into the existing final-send transaction; then add account-health UI.
- Do not infer account restrictions from free-text alerts, apply calling-only restrictions to messaging, treat scheduled disable as effective disable, or auto-enable local dispatch on reinstatement. Keep dispatch default-disabled pending verification.
- Partner event routing and live Meta validation remain blocked pending verified ownership mapping and approved Meta setup. No application code, migration or production data was changed in this checkpoint.


## Scheduled checkpoint — 2026-12-03 18:55 IST

- **Reverified source:** shared callback signature verification and tenant routing remain implemented for messages, template status/quality/category and phone-number quality. Existing webhook test source covers signed multi-WABA delivery routing and WABA-level template fan-out.
- **Account events remain unimplemented:** `account_update` and `account_alerts` are not explicitly routed or durably recorded; the shared router increments its unsupported-field counter. Do not report account webhook support as complete.
- **Final-send gap:** the shared final-send transaction serializes tenant, settings, template, consent, invoice/homework, claim, recipient and rate checks before the provider request, but does not check WABA/phone operational restrictions.
- **Status:** V61 throughput signals are not an account restriction ledger. V62 account operational-state ledger is **not started**; discovery/contract verification is the current prerequisite. No V62 migration, parser, tests or UI is claimed.
- **Prior verification:** push CI #1629 passed for commit `dc37ba39dd066543df2279933db7fd00e1435410`; this does not verify account-event processing or live Meta delivery.
- **Next milestone:** verify Meta account-event payload contracts, then implement WABA/phone scoped event persistence, dedupe and ordering, expiry/disable/reinstate semantics, final-send enforcement and PostgreSQL concurrency tests. Keep worker and production activation gates disabled until end-to-end security verification.


## 2026-12-03 20:06 IST — account webhook and attendance lifecycle checkpoint

- Revalidated current source: shared webhook still authenticates raw-body HMAC and routes supported message/template/phone-quality events, but unsupported account callbacks are counted as ignored. Final-send still has no WABA/phone operational-state check. V61 remains throughput metadata, not account restrictions.
- **V62:** not started. Contract/fixture verification remains the prerequisite; no guessed Meta payload schema, migration, parser or live delivery is claimed. Keep worker default-disabled.
- **Adjacent module finding:** Attendance session creation checks stream activity through a LEFT JOIN but locks only batch, academic year and class. The nullable stream row is not locked, so concurrent stream deactivation can race with session creation. Fix and PostgreSQL concurrency test are pending; inspect stream lifecycle writer and establish lock order first.
- **Next:** close the Attendance stream lifecycle race with regression coverage, then resume V62 contract verification and scoped ledger design. No application code or migration changed in this checkpoint; source inspection only.


## 2026-12-03 21:26 IST — Attendance and account-state checkpoint

- Reconfirmed the branch comparison: 923 ahead / 0 behind, with the original merge base unchanged.
- Attendance source audit reconfirmed a concurrency gap: session creation checks an active optional stream through a LEFT JOIN but locks only batch, academic year and class. The existing unit test verifies the active-stream predicate but does not verify serialization against stream deactivation.
- Do not add the stream to the current `FOR UPDATE OF` list: it is on the nullable side of a LEFT JOIN. First locate the backend stream update writer and establish a consistent lock order; then use a separate tenant-scoped stream lock and a PostgreSQL concurrency regression.
- Frontend route is `/owner/attendance` -> `LiveAttendancePage`; the stream editor is part of `LiveAcademicsPage` / `AcademicResource`. Full Attendance frontend state review remains pending.
- WhatsApp account callbacks remain unsupported by the shared router; final-send has no WABA/phone operational-state gate. V61 is not an account restriction ledger. V62 remains not started pending official Meta payload fixtures and restriction semantics.
- No code, migration, test or CI result is claimed in this checkpoint. Worker remains default-disabled; no live Meta delivery.
- Next: inspect stream lifecycle writer/lock order, add Attendance concurrency regression, finish UI state audit, then proceed with V62 ledger and final-send enforcement.


## 2026-12-03 21:58 IST — adjacent Attendance security fix; WhatsApp status unchanged

- Repository audit confirmed the dedicated branch is 925 commits ahead / 0 behind its base at the start of this checkpoint.
- Attendance stream lifecycle now uses a tenant-scoped pessimistic repository lock for update/delete; attendance session creation separately locks the optional active stream row after batch/academic rows. This avoids locking a nullable LEFT JOIN side and serializes the inspected stream writers with session creation.
- **WhatsApp V62 status remains NOT STARTED.** `WhatsAppSharedWebhookService` still has no explicit `account_update` or `account_alerts` processing. `FinanceInvoiceReminderFinalSendService.sendLocked()` still lacks WABA/phone operational-state enforcement. V61 remains phone-throughput metadata, not an account restriction ledger.
- Do not interpret a scheduled disable as an effective disable, apply calling-only restrictions to messaging, infer restriction scope from free-text alert descriptions, or auto-enable local dispatch after REINSTATE.
- **No WhatsApp code, migration, provider request or credential change in this checkpoint.** Keep outbound dispatch default-disabled. Live Meta verification remains gated on approved app/WABA setup and exact payload fixtures.
- **Next WhatsApp milestone:** verify official account-event fixtures, then implement a separate forward-only WABA/phone restriction ledger with idempotency, monotonic ordering, expiry, capability scope and PostgreSQL replay/concurrency tests. Integrate into the existing final-send transaction only after the ledger tests pass.


## 2026-12-03 — Account restriction milestone status

- V62 WABA/phone operational-state ledger remains **not started / blocked on verified Meta account-event contract**.
- Existing shared webhook signature verification, WABA tenant mapping, template and phone-quality routing remain implemented; account_update/account_alerts are not yet durably processed.
- Final-send account operational-state enforcement remains outstanding. Keep dispatch default-disabled.
- No Meta payload schema, restriction expiry behavior or partner ownership mapping is to be inferred. Require verified provider fixtures before parser/migration implementation.
- Next milestone: verified account event contract → forward-only ledger migration → dedupe/order/expiry tests → final-send enforcement → concurrency tests → account-health UI.


## Verification checkpoint — 2026-12-04

- Attendance stream-locking change's full push CI #1651 passed all four jobs (API, web unit/E2E/build, static checks, authenticated tenant-isolation browser tests): https://github.com/projexasolutions/projexa-coaching-software/actions/runs/47160255146
- This is application CI evidence for the Attendance change, not evidence of live Meta connectivity or WhatsApp delivery.
- WABA/phone account restriction ledger and final-send operational-state enforcement remain outstanding. Do not enable production dispatch based on this unrelated CI result.
- Next WhatsApp milestone remains contract-verified account event ingestion, followed by forward-only schema, replay/order/expiry tests and enforcement in the final-send transaction. Unknown/unverified Meta payloads must remain safely unprocessed rather than inferred.


## Scheduled checkpoint — 2026-12-04 02:36 IST

- Revalidated repository base relationship: audit branch is 936 commits ahead / 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Attendance stream locking is present and push CI #1651 passed, but the dedicated PostgreSQL two-transaction deactivation-versus-session-creation race test is still outstanding. This does not change WhatsApp readiness.
- The next WhatsApp milestone remains V62 account operational-state ingestion and final-send enforcement. Current verified checkpoint still has no durable `account_update` / `account_alerts` processing and no WABA/phone operational-state check in the finance final-send transaction.
- **V62 status: NOT STARTED / contract-blocked.** No payload fields, restriction scope, expiry, scheduled-disable or reinstatement semantics are inferred. V61 throughput metadata is not an account restriction ledger.
- Keep the dispatch worker and production activation disabled. Partner-app routing remains blocked pending verified ownership mapping; live Meta verification remains blocked pending approved Meta app/WABA setup and real signed fixtures.
- No V62 code, migration, test, provider request, credential change or live delivery was performed in this checkpoint.
- Next: obtain authoritative account-event fixtures and field semantics; only then design the forward-only tenant-safe ledger, dedupe/order/expiry tests, compatible writer/final-send lock order, capability-aware dispatch suppression and account-health UI.


## 2026-12-04 — M7b-21b account lifecycle contract recheck

- Re-read the shared webhook parser, final-send transaction, settings lifecycle and V61 schema at audit head `2d5cb0dd6d0131f4b9008cef322580404dad2464`.
- Confirmed the parser currently counts unhandled account fields as ignored; it has no durable account lifecycle/restriction event handler. `FinanceInvoiceReminderFinalSendService.sendLocked()` locks tenant/settings/template/consent/domain/claim/recipient/rate state but does not consult WABA or phone account operational state.
- Official Meta WhatsApp Business Platform Postman collection describes `account_update` with event values including `DISABLED_UPDATE` and `VERIFIED_ACCOUNT`, and `ban_info.waba_ban_state` values `FLAGGED`, `DISABLE`, and `REINSTATE`; it also lists the `account_alerts` subscription field. Reference: https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components
- The currently surfaced official Meta Postman contract is not sufficient to safely infer a complete normalized restriction model, exact per-capability scope, effective/expiry semantics, or whether all `account_alerts` variants are actionable. Partner documentation contains additional `restriction_info[]` examples, but it is not an authoritative substitute for Meta-owned fixtures. Reference (secondary only): https://partner-docs.gupshup.io/docs/events
- **Decision:** M7b-21b remains **IN PROGRESS / contract-limited**. Do not parse partner-only restriction shapes as Meta guarantees, do not infer disable timing from human-readable dates, and do not equate `FLAGGED` with messaging disabled. V61 throughput tier remains separate from account enforcement.
- **Implementation gate:** obtain Meta-owned signed example payloads (or captured callbacks from a Meta-controlled test WABA) for every supported `account_update` / `account_alerts` event, including event time, ban state, violation/alert discriminator, restriction scope and expiry. Then design a normalized append-only ledger, deterministic duplicate/conflict handling and final-send lock ordering. Unknown events must be durably quarantined/ignored without enabling dispatch.
- No code, migration, provider request, credential, production data or worker setting changed in this contract review. Keep dispatch default-disabled.


## M7b-21b contract refinement — 2026-12-05

Official Meta documentation now provides a bounded starting contract for WABA account lifecycle events:

- The WhatsApp Business Platform webhook collection documents the `account_update` field and `ban_info.waba_ban_state` values `FLAGGED`, `DISABLE`, and `REINSTATE`, together with `waba_ban_date`.
- The Graph API WABA reference separately exposes WABA `status` (default ACTIVE) and `health_status` describing whether the WABA, Business and App can send. These must not be conflated with local tenant configuration or operator dispatch enablement.
- Official references: [Meta Postman webhook components](https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components), [Meta Graph API WABA reference](https://developers.facebook.com/docs/graph-api/reference/whats-app-business-account/), [Meta Webhooks reference](https://developers.facebook.com/docs/graph-api/webhooks/reference).

**Implementation status: IN PROGRESS / not verified.** V62 should add a forward-only, tenant/WABA-scoped signal ledger, exact enum/date validation, deduplication, per-WABA serialization and stale/conflicting event protection. FLAGGED is an alert only; DISABLE is an explicit provider restriction; REINSTATE may clear only the provider restriction and must never override tenant suspension, settings disable, operator kill switch, consent, template approval or recipient/payment checks. `waba_ban_date` is not treated as an expiry timestamp. Partner app installation/offboarding semantics remain out of scope until separately documented by Meta.

Required PostgreSQL cases: FLAGGED no-send-state mutation, DISABLE final-send block, REINSTATE preserving independent disable gates, duplicate replay, stale event, conflicting same-time event, multi-tenant WABA fan-out restricted to the verified app-secret set, mixed-secret rejection and unknown-state fail-closed handling. No migration/parser/final-send behavior is claimed until those tests pass CI. Worker remains default-disabled.


## Scheduled contract checkpoint — 2026-12-07 06:23 IST

- Reconciled the opening implementation snapshot date with the latest scheduled audit. Historical milestone entries remain unchanged.
- The official Meta references cited in the M7b-21b refinement establish a bounded vocabulary for `account_update` and `ban_info.waba_ban_state` (`FLAGGED`, `DISABLE`, `REINSTATE`). They do **not**, by themselves, establish a complete operational contract for every account alert, restriction scope/capability, expiry, partner offboarding, or event ordering.
- V62 remains **contract-limited / not implementation-verified**. Do not treat the documentation vocabulary as a substitute for Meta-owned signed fixtures or captured callbacks from a Meta-controlled test WABA. Keep unknown or ambiguous account events from enabling dispatch.
- Before V62 code: obtain fixtures with event identity, WABA scope, event timestamp/order, restriction discriminator and any expiry semantics; then add append-only tenant/WABA persistence, duplicate/stale/conflict tests, multi-tenant routing tests, and final-send enforcement. REINSTATE may clear only provider restriction and must preserve tenant/operator disablement, consent, approved template, recipient ownership and Finance checks.
- Attendance PostgreSQL lock-order and outbox atomicity tests, plus Finance provider-call lock-duration and payment-confirmation receipt/balance linkage checks, remain open.
- No application source, migration, provider configuration or worker state changed in this contract/documentation reconciliation. No live Meta delivery is claimed.


## Scheduled verification update — 2026-12-08

- Audit checkpoint `ea5c5741e60da0465ca57bb3f89df557c7f7f2b3` passed exact-head push CI #1877 (run 47944659404) and PR CI #1878 (run 47944668085), four jobs each: API/PostgreSQL, static checks, web unit/Playwright/build, and backend-authenticated browser tenant isolation.
- This verifies the checkpoint only; it does not close Finance payment-confirmation message linkage/live balance preflight, Attendance PostgreSQL lock-order tests, Communication authenticated negative API tests, or V62 account-lifecycle contract work.
- Worker and feature flags remain default-disabled. Finance DUE/OVERDUE remains fail-closed. Live Meta account setup, webhook registration, approved live templates and provider delivery are not verified.
