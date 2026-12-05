# Projexa Coaching OS — Continuous Engineering Audit

**Date:** 2026-12-05  
**Audit branch:** `audit/continuous-bugfix-loop-2026-11`  
**Base:** `feat/phase-1-auth-access`


## Authoritative checkpoint — 2026-12-05 12:22 IST

### Repository/PR state reconciliation

- Revalidated the dedicated branch exists: `audit/continuous-bugfix-loop-2026-11`.
- Re-read draft PR #10's current implementation record. It remains open, draft and unmerged, based on `feat/phase-1-auth-access`; no base-branch update or merge is authorized.
- The PR's latest implementation summary is more current than several older historical snapshot paragraphs below. For WhatsApp status, use the explicit M7b-20/M7b-21 sections and this checkpoint rather than older references to M7b-13 or V59.

### Latest evidenced WhatsApp implementation boundary

- **M7b-20 template quality/category:** verified by push/PR CI #1524/#1525. The PR records API/PostgreSQL 466 tests, V60 PostgreSQL webhook tests 7/7, frontend unit 38/38, Chromium 23/23, production build and backend-authenticated browser coverage.
- **M7b-21a phone throughput routing:** verified by push/PR CI #1562/#1563. The PR records API/PostgreSQL 472 tests with zero failures/errors/skips, V61 fresh migration on PostgreSQL 17.12, frontend unit 38/38, Playwright 23/23 and backend-authenticated tenant-isolation 1/1. V61 uses the provider-verified display number, normalized WABA/phone uniqueness, tenant/WABA-bound HMAC fingerprints, idempotency and stale/conflicting timestamp handling. The throughput tier is informational and does not itself enable or disable dispatch.
- **M7b-21b account restrictions/lifecycle:** not implemented and still blocked on authoritative current Meta-owned payload fixtures or signed callbacks from a Meta-controlled test WABA. Do not infer account restriction scope, expiry, scheduled/effective disable, reinstatement or partner offboarding semantics from V61 throughput signals or secondary-provider examples. No V62 schema/parser is claimed.
- Existing safety gates remain: WhatsApp dispatch default-disabled; finance DUE/OVERDUE and homework reminder gates fail-closed/default-disabled. No live Meta delivery, production migration, production approval or credential validation is claimed.

### Remaining engineering audit gates

- **Attendance:** the source review records tenant-scoped queries, permission checks, active enrollment/student validation, session/batch/stream locks and transactional event publication. Existing controller/Mockito tests do not prove PostgreSQL lock contention. The two independent-transaction scenarios remain open: (1) stream deactivation commits first and session creation rejects; (2) session creation holds the required locks first and deactivation waits. Add deterministic barriers/latches and assert committed outcomes; do not rely on sleeps alone or alter correct locking code without a failing reproduction.
- **Finance frontend:** `apps/web/package.json` pins React/React DOM 18.3.1, Vite 7.1.9, TypeScript 5.9.3 and Node's built-in `node:test`; there is no mounted React component test harness. Existing request-sequencing helper tests do not prove component lifecycle behavior. Review lockfile/CI Node compatibility before adding a test-only DOM renderer. Required cases: invoice/summary/pending-payment request ordering, stale success and failure suppression, loading ownership, retry and unmount cleanup.
- **Finance/WhatsApp final-send:** PR #10 records remaining limits in the shared final-send boundary: recipient ownership/contact-linkage revalidation is not yet locked for every non-finance message; provider-side template approval can change before synchronization; external provider HTTP currently occurs inside a bounded transaction; payment-confirmation invoice/payment/receipt linkage remains incomplete. Treat these as explicit gaps; do not claim universal final-send completion.

### Work performed in this checkpoint

- Reconciled the full current audit document against PR #10's latest implementation summary and corrected the authoritative status above without rewriting historical entries.
- Rechecked the actual frontend dependency manifest and API Maven configuration. Surefire includes `**/*IT.java`; Testcontainers JUnit/PostgreSQL dependencies are test-scoped. The earlier fresh PostgreSQL migration test remains a historical verified checkpoint; no new test execution is claimed in this documentation-only checkpoint.
- No new reproducible application defect was established in this pass, so no application source, test, dependency or migration was changed.

### Next sequence

1. Implement Attendance's two deterministic PostgreSQL lock-order integration tests as a focused application change, after deriving fixture setup from the exact current schema and transaction boundaries.
2. Select the smallest compatible React DOM test harness and add Finance mounted-component request lifecycle tests in a separate change.
3. Obtain authoritative Meta account lifecycle fixtures before implementing V62 ledger, replay/order handling, expiry semantics or final-send enforcement.
4. Run the full CI matrix on each application-code head and record executed-versus-skipped counts. Keep PR #10 draft and unmerged.

### Safety

Remote GitHub inspection/documentation only. The remote connector does not expose the user's local checkout or uncommitted local changes. No merge, base-branch mutation, destructive migration, production database access, data deletion, secret alteration, live Meta request, provider send or worker activation.

## Current audit snapshot — 2026-12-05

- **Latest verified WhatsApp checkpoint:** M7b-13 shared Meta app-level callback routing and V59 unique WABA/phone ownership. Push/PR CI #1373/#1378 passed; API suite reached 436 tests with zero failures/errors/skips.
- **Latest UI hardening:** M7b-14 tenant-safe settings/template/message state. Push/PR CI #1396/#1397 passed; frontend unit suite 38/38 and TypeScript/Vite builds passed. Settings cannot save before the tenant settings read completes; WhatsApp message/template requests are tenant-fenced.
- **Recent vertical slices:** Authentication/Phase 1; Students; Attendance; Finance; Timetable; Faculty; Homework; Exams/Results; Admissions; Communication/Notifications/Video; Support; Portal; Reports; Institute Settings; Automation; WhatsApp templates, dispatch, consent, recipient ownership and webhooks.
- **Homework/Results event integration:** homework.assignment.assigned, homework.assignment.due_soon and results.published use the existing transactional outbox and Automation Engine. Per-student cooldown and mock-queue integration are verified. Homework due-soon scheduling and assignment-aware final-send checks remain behind default-false gates.
- **WhatsApp final-send boundary:** tenant lifecycle, settings, approved template, consent, invoice/payment state, queue claim, current student/guardian ownership, homework assignment/batch/enrollment/submission state and provider status are revalidated under bounded locks.
- **Webhook coverage:** V56 delivery status and tenant-specific HMAC verification; V57 inbound STOP/UNSUBSCRIBE with consent/dispatch serialization; V58 monotonic template-status callbacks. M7b-13 adds the shared app-level router without removing the tenant-specific endpoint.
- **Operational safety:** WhatsApp worker remains default-disabled; finance DUE/OVERDUE queue guard remains fail-closed; homework reminder/dispatch gates remain false by default. V56–V59 have not been applied to production.
- **Repository integrity:** changes remain on the dedicated audit branch and draft PR #10. Base branch is unchanged; no merge, production migration, data deletion or secret modification occurred. Remote GitHub operations did not touch the user's local checkout or uncommitted local work.
- **Next:** M7b-15 browser-level tenant/role matrix for settings, templates and message history when an authenticated browser test harness is available; then implement only those Meta category/quality/account webhook fields whose payload contracts are verified. Keep production sending disabled until Meta app/WABA setup, approved templates, consent and operational controls are verified.

Historical entries below remain chronological; this snapshot and the latest dated milestone sections are authoritative where earlier status notes differ.


## Authentication — login stuck state

- **Finding:** Persisted Zustand state could restore transient `loading=true` after a page refresh and leave the sign-in button disabled.
- **Fix:** Persist only the session, version the persisted state, and force `loading=false` during hydration.
- **Commit:** `2684fed0f8ad5a145954567909dde9d9ec39371a`
- **Verification:** Source reviewed. The audit-branch CI API tests and frontend build passed in run #373; browser/runtime reproduction on the user's machine remains unverified.

## Authentication — request resilience

- **Fixes previously committed:** 15-second Axios timeout, guarded refresh retry, auth endpoints excluded from auto-refresh, response validation, duplicate-submit guard, and clearer network/timeout error messaging.
- **Verification:** Source review and CI build/tests. No local browser session was available.

## Dashboard — retry action after load failure

- **Finding:** An early error-state return could remove the dashboard refresh action after the summary request failed.
- **Fix:** Keep the dashboard header and refresh action visible while displaying the error in the content state.
- **Commit:** `17dd0a891fd74974f2c0c60f43bf1022d6b3be2b`
- **Verification:** Source reviewed; CI runs #373–#375 completed successfully (static checks, API Maven tests and frontend build).

## CI branch coverage

- **Fix:** Include `audit/**` in the CI push branch list.
- **Commit:** `b55ad3adfa47e03b3cccf0fe0c231d4182871770`
- **Verification:** Runs #371–#375 completed successfully. The workflow executes source/migration checks, Maven tests and the web build.

## Students — CSV import validation and normalization

- **Finding 1:** Status values were validated case-insensitively but written as supplied. Lowercase values could diverge from the uppercase values used by the UI and other workflows.
- **Fix 1:** Normalize nonblank status values to uppercase during CSV canonicalization, so the preview and committed import agree.
- **Finding 2:** CSV import accepted future dates of birth, while the student service rejects future dates.
- **Fix 2:** Reject future dates during CSV preview validation.
- **Finding 3:** Unterminated quoted fields were silently accepted by the CSV parser, potentially merging cells/rows and producing misleading previews.
- **Fix 3:** Fail fast with a validation error for an unterminated quoted field.
- **Regression tests:** Added `StudentImportControllerTest` for status normalization, future DOB rejection, and malformed quoted CSV.
- **Commits:** `189607620e5e937000ba7b593f737c94ed60afe0` (controller); `4d0002ed55456f677f2bbb6d22fc96601f7d4b75` (tests); `7be4a774079e66440146edbdb437995f9aaa8263` (date-parse cleanup).
- **Verification:** Source review complete. CI runs #376–#378 completed successfully (static checks, API Maven tests, and frontend build). No local Maven/browser run was performed.

- **Report revision CI:** Run #379 (this report revision) is in progress; its static job passed, with API and web jobs still running at the last check.

## Limitations

- Repository changes are on the dedicated audit branch only; base branch has not been merged or altered.
- CI is the available automated verification. Browser, live database and real CSV upload tests have not been performed in this run.
- Existing user-local changes cannot be inspected through the remote GitHub connector.

## Student enrollment — permission mismatch

- **Finding:** The enrollment endpoint's method-security expression allowed `settings.manage` and `students.update`, but omitted `students.manage`. The permission is explicitly catalogued as managing student records and enrollment and is granted by the student-permission repair migrations; roles relying on `students.manage` alone could use the student-management screens but receive a 403 when enrolling.
- **Fix:** Added `students.manage` to the enrollment endpoint's authorization expression without removing the existing permissions.
- **Regression test:** Added `StudentEnrollmentAuthorizationTest` to assert the endpoint policy includes all three supported permissions.
- **Verification:** GitHub CI runs #381 (controller fix), #382 (fix plus regression test), and #383 (audit report) all completed successfully; static checks, API tests, and frontend build passed. Source review only for the live permission scenario—no live authorization/browser test or dedicated database integration test was run here.

## Student module progression

The inactive-resource, capacity guard, tenant-bound relationship, and enrollment permission checks are now covered in the Student Management completion section below.


## Signup and institute verification — audit pass (2026-11-29)

- **Whole-flow scope reviewed:** `/auth/signup` and `/auth/verify-institute` controllers/payloads; `InstituteSignupService`; tenant/user/role/permission creation; verification-token hash, expiry and consumption; migrations V1 and V31; security `permitAll` and Redis IP throttling; frontend signup and verification pages; API interceptor/error handling; SMTP, database, password encoder and frontend-link configuration dependencies.
- **Coverage checklist:** required-field/length validation, slug normalization/format, email and slug duplicate checks, pending account states, owner-role provisioning, mail failure/availability, token expiry/replay, user/tenant activation consistency, loading/error/success states, and CI/integration coverage.
- **Finding — validation errors reported as 500:** the global handler's generic exception handler could catch bean-validation failures and return `INTERNAL_ERROR`. Added a dedicated `MethodArgumentNotValidException` handler returning HTTP 400 and field-level validation messages, with a regression test.
- **Finding — service slug minimum length:** the service's slug regex allowed a one-character slug even though the API contract requires 3–60. Added the explicit length guard and a unit regression test; frontend now normalizes slug to lowercase and checks the same length/format before submitting.
- **Finding — owner activation consistency:** verification previously ignored the affected-row count for activating the owner. If the owner was no longer pending, the tenant could still be activated and the token consumed. Verification now requires exactly one pending owner row to be activated before tenant activation; a PostgreSQL regression test covers expired tokens and an inactive owner.
- **Previously committed fixes reverified by source:** auth persistence excludes transient loading and hydration forces `loading=false`; dashboard header and refresh action remain visible while the failed summary request shows an error. These were source rechecks, not browser reproductions.
- **Verification:** CI run #385 (`858e085`) passed all three jobs: static/migration checks, PostgreSQL-backed Maven tests (including the new expiry/inactive-owner regression), and the frontend build. Local browser/email delivery has not been exercised in this environment.
- **Local live-test prerequisite:** the checked-in `.env.example` leaves `MAIL_HOST` blank; public signup intentionally returns 503 until SMTP is configured. Set mail credentials and `SIGNUP_VERIFICATION_URL` in local environment only—never commit secrets.
- **Unresolved risk:** the signup service checks global email uniqueness, but the database's user-email uniqueness index is tenant-scoped. Concurrent signups using the same email across different tenants can race past the application check; a global constraint requires an existing-data inventory and policy confirmation, so no migration was added.

## Next module plan — Attendance

Audit Attendance as a complete module: session creation and lifecycle/status transitions; batch and active-enrollment/student eligibility; subject/teacher association; bulk attendance marking and idempotency; summary/percentage calculations; close-session rules and correction paths; tenant/role authorization; migrations and indexes; frontend list/session/record states, errors, empty states and retry; edge cases and regression tests.

## Student enrollment — inactive-resource lifecycle checks (2026-11-29)

- **Finding:** Enrollment verified tenant ownership and batch status, but it did not reject an inactive student, an archived academic year, inactive class/stream resources, or an inactive program. These states are already represented by the existing `students.status`, `academic_years.status`, `classes.active`, `streams.active`, and `programs.active` fields and are used by the respective archive/configuration services.
- **Fix:** Enrollment now requires an `ACTIVE` student and academic year, active class/stream/program flags, and tenant ownership of the effective program ID (including when the program is inherited from the batch). Eligibility rows are read with `FOR SHARE` inside the enrollment transaction to avoid state changes between validation and enrollment writes. The existing batch lock and capacity check are preserved.
- **Regression tests:** Added `StudentEnrollmentLifecycleTest` for inactive student, archived year, inactive class, inactive stream, and inactive program inherited from a batch; the tests assert the request fails before enrollment writes.
- **Verification:** CI run #389 (commit `a42cbb39`) passed all three jobs: static checks, API Maven tests, and frontend build. The API tests run against the CI PostgreSQL service. No live browser/manual test was performed.
- **Next:** Audit enrollment-dialog UX and data filtering (active resources, selected year/class/stream matching, request/loading/error states and duplicate-submit prevention), then student-profile/CRUD error handling and remaining tenant-scoped integration paths.

## Student management — enrollment dialog, profile, CRUD and import integrity (2026-11-29)

- **Enrollment-dialog UX:** Enrollment option lists now load only while the dialog is open; inactive years/classes/streams/programs and inactive batches are excluded; batches are filtered to match the selected year, class and stream; changing upstream selections clears stale dependent selections. Option-loading errors expose retry, and save is guarded against duplicate submissions. Students with non-active status cannot start enrollment from the list UI.
- **Student-profile error handling:** The profile and fee-ledger requests are separated so a finance API failure no longer mislabels the student as missing. Errors are surfaced separately and canceled/stale profile requests do not overwrite a newer route's data.
- **CRUD validation:** Student service now enforces existing database column lengths and flushes writes to catch admission-number uniqueness races, returning a domain conflict instead of a generic database error. Regression tests cover overlong fields and duplicate-constraint handling.
- **CSV import integrity:** Preview rejects overlong fields and rows with column-count mismatches rather than silently ignoring excess cells. Regression tests cover malformed row widths and overlong phone data; the import dialog now displays row-specific validation details.
- **Verification:** CI runs #394 and #395 passed for the student service/import and initial frontend changes. Runs #396–#399 failed on JSX parsing introduced during list/profile rendering; that syntax was corrected and run #400 passed. Runs #401 and #402 also passed. Run #403 (enrollment option filtering/retry refinements) and run #404 (this audit report revision) were still running at this report revision. No live browser or production-data test was performed.
- **Next:** This partial review is superseded by the Student Management whole-module completion section below.


## Student Management — whole-module audit completion (2026-11-29)

- **Scope checklist completed from source and migration review:** student list/operational route, CRUD/archive, profile, search and status lifecycle; repository/entity and tenant scoping; enrollment/re-enrollment/upsert and batch capacity lock; class/stream/year/program/batch integrity and inactive-resource rules; CSV parsing/mapping/preview/commit/import-run records; permissions and tenant boundaries; frontend dialog/profile/import states; finance ledger integration; migrations V3, V21–V22, V27 and V29.
- **Enrollment integrity:** active student, academic year, class, stream and program are required; program ownership is tenant-checked; batch/class/year/stream consistency and class-stream mapping are checked; the batch is locked before the capacity check and enrollment write. Re-enrollment updates the unique enrollment record and preserves the program/year key. Regression tests cover inactive dependencies and capacity rejection; the capacity test uses mocked JDBC rather than a concurrent PostgreSQL scenario.
- **Student CRUD:** service validates required fields and database column limits; write flush catches admission-number uniqueness races and maps them to a domain error. Archive remains a status change to INACTIVE. Existing active enrollment history is not automatically deactivated on archive; this behavior was not changed because the lifecycle policy for existing attendance/history references requires confirmation.
- **Import integrity:** CSV preview normalizes status, rejects future or malformed dates, duplicate admissions, invalid status, unterminated quotes, column-count mismatch and overlong database-bound fields. Import is transactional and persists import-run metadata. The UI now displays row-level validation details.
- **Frontend:** empty/search states and archive errors are surfaced; all supported student statuses are available; non-active students cannot start enrollment from the list. Enrollment options are fetched only when the dialog opens, filtered to active and matching year/class/stream resources, stale batch selections are cleared, option failures expose retry, and saving is guarded. Student profile and fee-ledger requests are independent, so invoice failure does not falsely hide the student record.
- **Finance integration/tenant review:** `GET /finance/invoices?studentId=...` requires tenant-scoped resource access. `ResourceAccess.canAccessStudent` checks staff tenant membership or student/parent/teacher linkage; invoice query is constrained by tenant and student ID.
- **Regression tests:** `StudentEnrollmentAuthorizationTest`; `StudentEnrollmentLifecycleTest` (inactive student/year/class/stream/program and capacity); `StudentServiceTest` (field limits and duplicate race); `StudentImportControllerTest` (status normalization, future DOB, malformed quotes, row width and overlong phone).
- **Verification:** CI #394 and #395 passed before the final frontend edits. CI #396–#399 failed on JSX parsing introduced in the list/profile rendering edits; that syntax was corrected in commit `e7fe135`, and CI #400 passed. CI #401 (lazy option loading/retry) and #402 (capacity regression test) also passed. CI #403 (refined enrollment option filtering and loading/error states) and #404 (this report) were pending. CI is remote; no local browser or live-user/production database test was performed.
- **Limitations:** the student list loads the full tenant dataset and search is client-side; pagination/performance at large institute scale remains untested. Capacity concurrency was not tested with parallel PostgreSQL transactions. No manual browser, import-file, archive or enrollment session was exercised.
- **Next module:** Attendance, with scope described above.

## Attendance — initial audit and conservative fixes (2026-11-29)

- **Finding — check-in SQL argument mismatch:** The self-check-in insert omitted the session ID argument. The endpoint now writes the session ID explicitly and the regression test captures the inserted values.
- **Finding — status normalization:** Bulk marking accepted case/whitespace variants but persisted the raw status. Status is now normalized to uppercase before persistence.
- **Finding — session close/mark race:** Bulk marking and self-check-in now lock the session row with `FOR UPDATE`; check-in and close are transactional, preventing a marking transaction from racing a close transition.
- **Finding — duplicate general-session race:** Session creation locks the active batch row, serializing slot creation even when subject is null (the existing unique index alone does not enforce null-subject uniqueness).
- **Tenant-safe records:** Attendance roster joins and conflict-upserts are tenant-guarded; a conflicting row from another tenant is not overwritten.
- **Eligibility consistency:** Session creation validates subject-to-class/year mapping and teacher-to-batch and teacher-to-subject assignments.
- **Regression tests:** Added `AttendanceControllerTest` for lowercase normalization, check-in session ID, tenant-guarded upserts, batch/session locks, and invalid subject/teacher mappings.
- **Verification:** CI runs #409, #411, #412 and #413 passed. Run #410 failed only from Mockito matcher misuse in the new test; corrected in #411. Static checks, API tests and frontend build passed on the successful runs. No live browser or concurrent PostgreSQL test was performed.
- **Tenant authorization hardening:** `ResourceAccess` now requires parent/student and teacher/student/batch relationships to match the active tenant; the portal child-list join also matches parent and student tenant IDs. Regression tests were added. CI #406–#408 passed.
- **Remaining Attendance scope:** The roster and marking endpoints still need a policy check for archived/inactive students whose enrollment row remains ACTIVE; session creation also needs archived academic-year/class/stream eligibility review. Summary calculations and frontend loading/error/empty states remain under audit.
- **Next:** Finish attendance lifecycle eligibility and summaries, then run a live/manual test checklist for session creation, roster loading, bulk marking, check-in restriction and closing.


## Attendance — whole-module audit completion (2026-11-29)

- **Scope checklist:** session routes (list/create/records/summary/batch summary/close/bulk/self-check-in); controller SQL, transactions and locks; student/batch/year/class/stream eligibility; subject and teacher mapping; tenant-bound session/record reads and upserts; role/permission gates; migration V1, V3, V4 and V10 schema/index/status hardening; portal attendance history; frontend attendance workspace, loading/error/empty states and stale-request protection; fee-restriction dependency; regression coverage.
- **Session and marking integrity:** batch/year/class eligibility is checked and locked during session creation; subject/class/year and teacher/batch/subject mappings are checked. Duplicate slot creation is serialized by the batch lock and normalized unique-slot index. Session marking, self-check-in and closing serialize on the session row. Bulk status normalization, duplicate payload rejection and tenant-guarded upserts are covered by tests.
- **Eligibility:** roster and bulk/check-in paths reject inactive students even if an enrollment row remains active. The roster filters active students. Summary was inconsistent with that roster and counted inactive students; the session summary now filters active student status as well.
- **Finding — self-check-in could overwrite a staff mark:** self-check-in used an unrestricted upsert, allowing a student's own check-in to change an existing ABSENT/LATE/LEAVE record to PRESENT. The upsert now only updates an existing same-tenant row when its status is UNMARKED or PRESENT; other records are not overwritten. A rejected update returns a generic check-in rejection rather than suggesting a tenant mismatch.
- **Finding — batch summary empty-state and denominator:** the grouped aggregate returned no row for a batch with no sessions, causing `queryForMap` to throw. It also divided present/late by only recorded rows, overstating attendance when marks were missing, and counted inactive students. The aggregate now returns a row even with no sessions, includes only active enrolled students, counts student-session opportunities (including unmarked/missing records) as the percentage denominator, and reports zeroes for an empty batch. Requested day range remains clamped to 1–366.
- **Frontend:** the latest source recheck confirms the attendance workspace loads roster and summary for the selected session with cancellation of stale roster requests; it has loading/error retry, empty session/roster states, saving guards, and active-batch/subject filtering. Commit `62a5c5f` corrected stale roster display on selection/reload; CI #419 passed all jobs for that commit.
- **Regression tests:** `AttendanceControllerTest` now also asserts the self-check-in status guard, active-student filtering in session summary, and aggregate/no-group-by behavior, active student-session denominator, and day-range clamp for batch summary. Existing tests cover check-in session ID and tenant-safe upsert, status normalization, session/batch lock SQL, invalid subject/teacher mapping, inactive academic resources and inactive students.
- **Verification:** the code and tests were committed to the audit branch; CI for these latest controller/test commits is pending at the time of this report update. CI #419 passed for the preceding frontend fix. No local Maven run or live browser session was performed. No concurrent PostgreSQL stress test or live fee-restriction configuration test was performed.
- **Limitations:** self-check-in is an API endpoint and is not exposed as a student-facing action in the current PortalPage. Attendance percentage is computed from active student-session opportunities. No production data was read or changed.
- **Next module plan — Timetable:** audit timetable CRUD/list, batch/class/year/stream eligibility, subject and teacher assignments, classroom association, overlap detection for batch/teacher/classroom, validation and lifecycle, tenant and permission checks, V11 schema/index constraints, frontend dialog/list/error/empty/loading states, and regression tests. Review its dependency on active batches, teachers, subjects and classrooms before making fixes.


### Attendance audit — final verification update

- **Frontend race finding:** when the batch/date selection changed quickly, a slower earlier `/attendance/sessions` request could overwrite the newer list and selection. The list request now uses a sequence guard and verifies the captured batch/date before applying results or clearing loading state. Session creation/closing refreshes also avoid refreshing a changed selection. This is separate from the stale roster cancellation fix in commit `62a5c5f`.
- **CI:** run #420 passed the attendance controller changes. Run #424 passed static checks, API tests (including the added attendance summary/check-in regressions), and frontend build. Run #425 passed all three jobs for the session-list race fix. Earlier test-only CI failures (#421/#423) were caused by test-source typos (method signature and missing Locale reference); both were corrected and the subsequent runs passed.
- **Final status:** Attendance scope is complete for this audit pass. No live browser, manual fee-restriction, or concurrent PostgreSQL stress test was performed; the frontend selection-race fix has build verification but no automated UI test because the web package has no test runner configured.


## Timetable — whole-module audit completion (2026-11-29)

- **Scope reviewed:** timetable GET/list/week/resources, create/update/delete; tenant-scoped SQL and method permissions; V11 indexes and day/time constraints; V3 batch, class/year/stream, class-subject, teacher-batch and teacher-subject links; V12 faculty/classroom lifecycle and assignments; frontend route/page, filter/list/dialog state, loading/error/empty states and save/delete behavior.
- **Finding — inactive academic dependencies:** creation and update accepted a batch whose academic year, class or stream had become inactive, and did not require the batch stream to be configured for the class/year.
- **Fix:** batch eligibility now locks the batch, academic year and class rows, then locks and verifies the stream and class-stream mapping when a stream is configured. Active status and tenant checks are required.
- **Finding — subject and teacher eligibility:** timetable entries did not require the subject to be configured for the batch's class/year or the teacher to be assigned to the batch. Teacher/subject linkage also needed explicit tenant and active-resource checks.
- **Fix:** validation now requires a class/year subject mapping, an active teacher-batch assignment, and (when both teacher and subject are selected) an active tenant-bound teacher-subject mapping. Active classroom validation is retained.
- **Finding — conflict-check race:** overlapping batch, teacher or classroom entries could be created concurrently after both requests passed the check-before-insert query.
- **Fix:** transactional create/update now acquire deterministic, tenant/resource-scoped PostgreSQL transaction advisory locks for the batch and optional teacher/classroom resources before checking overlaps. Update locks the existing entry first. No migration was required; the existing V11 indexes remain in place.
- **Finding — stale frontend filter requests and UX:** rapid batch/day filter changes could let an older response overwrite newer entries; the page displayed a false empty state during loading or failed loads, and the save button did not guard duplicate submissions.
- **Fix:** a request sequence guard protects the selected filter result, loading and error state are explicit with retry, add is disabled while loading or without batches, and save is guarded/disabled while pending.
- **Regression tests:** TimetableControllerTest covers rejection of subject/class-year mismatch, unassigned teacher-to-batch, inactive batch academic resources, and advisory-lock calls for the batch, teacher and classroom before overlap checks.
- **Verification:** CI #427 passed all three jobs for the controller resource eligibility/conflict-lock changes (static, Maven API tests and frontend build). CI #428 passed all three jobs including the new timetable regression tests. CI #429 completed successfully for the frontend loading/race and save UX changes; all three jobs (static, API and web build) passed. The tests are mocked JDBC controller tests; no concurrent PostgreSQL stress test or live browser session was performed.
- **Auth/dashboard recheck:** the current source still persists only the session and forces transient auth loading false during hydration; the dashboard refresh button remains visible in the error state. Attendance CI #426 was confirmed successful (static, API and frontend jobs).
- **Limitations:** conflict locks are verified by source and unit test invocation, not by two live PostgreSQL transactions contending concurrently. No manual browser timetable session was performed. Classroom capacity versus active batch size was not enforced because the policy and reliable expected headcount were not confirmed.
- **Next module plan — Faculty Management:** audit teacher/classroom CRUD and archive lifecycle, teacher-user links, teacher batch/subject assignments, validation and tenant isolation, assignment replacement behavior, permission gates, V3/V12 schema and indexes, timetable/attendance dependencies, frontend CRUD/assignment states, regression tests and concurrency/uniqueness edge cases.


## Faculty Management — whole-module audit (2026-11-29)

- **Scope checklist:** `/owner/faculty` page and controller routes for teacher CRUD/archive, teacher assignments, classroom CRUD/archive, and faculty resources; tenant context and permission expressions; direct JDBC queries; V3/V12 schema, uniqueness and capacity constraints; frontend state, dialogs, error/loading/empty states and API integration; dependencies on timetable, attendance, payroll/homework and portal teacher identity.
- **Architecture/schema:** Faculty is implemented in `FacultyController` with JDBC rather than separate service/entity/repository layers. V3 creates the teacher/classroom and assignment tables and exact-value uniqueness constraints; V12 adds status/capacity checks and supporting indexes. Existing tenant and method-security gates were reviewed. No schema migration was added.
- **Finding — assignment replacement could leave a partial set:** the endpoint deleted the existing batch and subject links and then inserted the replacement without a transaction; concurrent replacements could interleave.
- **Fix:** replacement now runs transactionally and acquires a tenant/resource-scoped advisory lock for the teacher's assignment set before validation and writes. Batch and subject IDs are tenant-checked and must be active. Empty arrays still intentionally clear assignments.
- **Finding — normalized employee codes and classroom names were race-prone:** whitespace/case variations could evade the check-before-insert query and concurrent requests could bypass case-insensitive application checks; the database's existing exact-value uniqueness was not sufficient for these logical duplicates.
- **Fix:** codes and names are trimmed, duplicate checks compare `lower(trim(...))`, and create/update operations acquire tenant-scoped advisory locks for normalized keys inside transactions. No data-changing migration or index was introduced.
- **Finding — locale and database-bound validation:** status uppercasing used the default JVM locale; fields could exceed the existing database column limits.
- **Fix:** status normalization uses `Locale.ROOT`; teacher and classroom fields are validated against existing schema lengths before writes.
- **Frontend:** added request-sequence protection for the three concurrent page loads, explicit loading states, retry action on errors, distinct load-failure versus true-empty messages, and duplicate-save guards for teacher, classroom and assignment dialogs. Archive operations and selected-resource flows were rechecked. The page does not currently expose a teacher-user linking selector even though the API accepts a `userId`; this remains a usability gap for creating teacher portal links.
- **Regression tests:** `FacultyControllerTest` covers locale-independent status normalization and employee-code trimming, inactive batch rejection before assignment replacement, field-length rejection, classroom name/room-code normalization, teacher assignment replacement lock, and transactional annotations on create/update/assignment replacement.
- **CI corrections and final verification:** runs #433–#441 exposed and corrected test-source import/throws mistakes and two literal newline characters introduced during the frontend edit. The latest code-change run #442 passed all three jobs: static checks, API Maven tests (including the new FacultyControllerTest), and the frontend build. Earlier failure logs correspond to intermediate commits, not the latest source.
- **Previously committed fixes reverified by current source:** authentication hydration forces transient `loading=false`; the dashboard refresh control remains visible while the summary load error is displayed.
- **Limitations:** no local/browser session was performed. The advisory-lock behavior has not been stress-tested with simultaneous live PostgreSQL requests. Frontend has no configured test runner, so UI changes are build-verified only. Classroom-capacity policy against batch headcount remains unconfirmed. The teacher-user linking gap is not resolved in this audit pass.
- **Next module plan — Homework & submissions:** audit assignment creation/edit/archive, batch/teacher eligibility, student submission and resubmission lifecycle, status/score/feedback, file/document handling if present, tenant and role permissions, migrations and indexes, portal integration, frontend dialogs/list/submission states, concurrency/idempotency and regression tests. Map the teacher/batch, student enrollment and portal dependencies before fixing any lifecycle rules.


## Homework & Submissions — whole-module audit (2026-11-29)

- **Scope checklist:** homework list/create/update/delete and submission/grade endpoints; Portal student homework view and submit action; tenant-scoped assignments, active batches/teachers, active enrollment and teacher-to-batch checks; V3 assignments/submissions schema and V13 indexes/status/score constraints; route and permission gates; frontend HomeworkPage and PortalPage loading/error/empty/save states; due-date handling, batch-change lifecycle, duplicate submissions, grading and tenant isolation.
- **Architecture:** The module is implemented in a JDBC controller (no separate service/repository/entity layer). V3 defines assignments and assignment_submissions; V13 adds indexes and status/score constraints. There were no Homework-specific API regression tests before this pass.
- **Finding — grading endpoint was broken:** the insert listed eight columns but used nine placeholders, causing the grading upsert to fail at runtime. **Fix:** corrected the placeholder count, tenant-guarded the conflict update and returned row, normalized status with `Locale.ROOT`, and rejected inactive students. Regression tests assert eight arguments and tenant-guarded SQL.
- **Finding — homework write permission missing from catalog:** `homework.manage` was used by create/update/delete/grade method-security annotations but was not inserted by the existing migrations. **Fix:** added idempotent V36 permission and grants to institute owner/admin roles. This restores write access through normal role-permission provisioning.
- **Finding — moving homework after submissions could hide submission history:** update allowed a batch change while submission rows remained linked to the assignment, making them invisible to the newly selected batch roster. **Fix:** the assignment is locked in a transaction and a batch change is rejected once any submission exists. The student submit endpoint also locks the assignment to serialize this lifecycle check.
- **Finding — inactive students remained in the grading roster:** active enrollment rows can persist when student status is changed to INACTIVE. **Fix:** submissions roster and grading eligibility now require active students.
- **Finding — late submissions were recorded as on-time and repeat submits could overwrite graded/submitted status:** the portal submit route always wrote SUBMITTED and unrestricted conflict-updated existing rows. **Fix:** submission status is derived from the deadline (LATE when past due), and the upsert is tenant-guarded and only transitions an existing PENDING record. A zero-row conflict update is rejected. The frontend awaits its refresh and blocks duplicate clicks.
- **Finding — frontend request race/false empty states:** batch-filter requests could race, and the page could show “No homework yet” before loading or after a failed load. **Fix:** request-sequence guard, loading/error retry states and save/delete/submission guards were added. The portal displays available score data.
- **Regression tests:** added `HomeworkControllerTest` for grading parameter count/tenant guard, inactive student rejection, batch-change rejection and transactional update, plus write-permission annotation coverage; added `PortalControllerTest` for deadline status, assignment lock, active-student eligibility, pending-only upsert and duplicate submission rejection.
- **Verification:** source changes and tests were committed on the dedicated audit branch. CI is the available validation; no local Maven/browser session was available in this run. Frontend has no test runner configured, so its changes are build-verified only. The tests use mocked JDBC and do not replace a live PostgreSQL concurrency test.
- **Limitations / follow-up:** the owner Homework page currently displays submission status/score but does not expose a grading editor for score and feedback; this remains a UI gap. File attachments and submission text are not part of the current submission API. Deadline policy now records late rather than rejecting late submissions. No live tenant/user data was read or modified.
- **Next module plan — Exams & Attempts:** audit exam CRUD and schedule/status lifecycle, exam-subject marks/eligibility, question bank and option ownership, attempt start/answer/submit/resume/expiry, grading/result publication, tenant/role permissions, V14/V24/V26 concurrency schema, student portal integration, frontend ExamsPage/QuestionBank/PortalPage states, idempotency and regression tests. Map dependencies on active students, enrollments, academic years, subjects, question bank and results before fixing.


### Homework audit — CI final verification

- CI #444 initially failed on two test assertions: the grading test checked the eligibility SQL in the wrong captured statement, and the fresh-migration test expected version 35 after V36 was added. Both were corrected.
- CI #445 confirmed the new Homework and Portal tests compiled and ran; its remaining failure was the stale migration-version expectation. The migration test now expects version 36 and explicitly checks the `homework.manage` permission.
- **CI #446 passed all three jobs** (static/migration checks, Maven API tests against the PostgreSQL service, and frontend build) on commit `2f664990`. The newly added Homework/Portal regression tests and V36 migration passed.
- Source recheck confirms the auth store still persists session-only state and resets transient loading during hydration, and the dashboard refresh action remains available after the error state. CI #443 also passed for the preceding audit-report revision.
- No local Maven run or live browser session was performed; CI is the verification evidence for this pass.


## Exams & Attempts — whole-module audit (2026-11-29)

- **Scope checklist:** exam CRUD/status transitions and academic-year ownership; exam-subject mark/pass/negative-marking configuration; question bank/options and exam-question selection; attempt start/resume/read/submit; answer grading and scoring; result generation/ranks/subject marks/publication; portal exam list and attempt dialog; tenant/role gates and student-parent-teacher resource access; schema and migrations V3/V14/V15/V18/V24/V26; API/frontend integration and error/loading/empty states.
- **Architecture:** the exam engine uses JDBC controllers (ExamManagementController, ExamEngineController and QuestionBankController), with ResultsAnalyticsController for generation/publication and PortalController for student-facing schedule data. There is no dedicated examinations test package in the current tree. Frontend routes include ExamsPage, QuestionBankPage, ResultsPage and PortalPage/ExamDialog.
- **Finding — answer upsert had no matching unique constraint:** the submit SQL uses `ON CONFLICT(attempt_id,question_id)`, but the reviewed migrations define no unique index for that pair. **Fix:** V37 adds the unique index; it checks for duplicates first and raises a migration error instead of deleting or silently changing existing answer rows. The fresh-PostgreSQL migration test now asserts V37 and the index.
- **Finding — attempt eligibility was broader than the exam's academic year:** start only required any active enrollment in the tenant and did not require the student status to be ACTIVE. **Fix:** start locks the exam row and requires an active student with active enrollment in that exam's academic year.
- **Finding — scheduled exam configuration could change after attempts started:** subjects/questions/metadata remained editable while SCHEDULED even though the exam engine allowed attempts. **Fix:** configuration writes lock the exam row and reject changes once any attempt exists; attempt-start uses the same exam row lock. Archiving is blocked while an attempt is in progress.
- **Finding — question content could drift after linking:** QuestionBank updates could change subject/marking/options after an exam had selected the question, and duplicate option text could make grading ambiguous. **Fix:** edits to linked questions are rejected until the question is removed from exam configuration; creation/update/archive writes are transactional, active subjects are required, and option text is normalized for duplicate checks.
- **Finding — results omitted subjects with unanswered questions and rejected negative scores:** generation inserted only subjects with answer rows and rejected negative total/subject scores despite negative marking being configured. **Fix:** generation now includes every configured exam subject with zero when unanswered, allows negative scores, and serializes against publication by locking the exam row; generation is restricted to SCHEDULED/LIVE exams after the end time.
- **Question-bank UX:** the MCQ_SINGLE form previously sent an empty option list, which the backend validation rejects. The form now supplies four options and a selected correct option.
- **Regression coverage:** fresh PostgreSQL migration test verifies the V37 unique index; added QuestionBankControllerTest for duplicate option text rejection. Other fixes are source-reviewed; controller concurrency and scoring paths remain unverified by a live database stress test.
- **Verification status at this commit:** CI has not yet run. No local Maven, live PostgreSQL, browser or portal attempt session was performed. The audit branch is the only target; base branch remains untouched.
- **Limitations:** Exam/Results pages still lack comprehensive loading/empty/retry controls and request-race protection; no exam timer or server-side auto-expiry is implemented; supported exam question types remain limited to the live grader; no saved-answer/resume endpoint exists; results generation concurrency and real negative-marking scenarios need integration tests; the existing V26 migration is a legacy cleanup migration and was not modified.
- **Previously committed fixes reverified:** source recheck confirms auth hydration resets transient loading and dashboard refresh remains visible in the summary error state. CI #446 was verified successful (static checks, Maven tests/PostgreSQL, frontend build).
- **Next module plan — Finance:** audit invoice lifecycle, installment/fee plan setup, payment idempotency and verification, receipt issuance, tenant/resource authorization, migration/schema, finance dashboard and portal fee ledger, loading/error states, concurrency and regression tests.


### Exams audit — CI correction

- CI #447 passed static checks and frontend build but failed one new QuestionBankControllerTest because the test did not initialize TenantContextHolder. The test now sets and clears the tenant context; the controller fix was not implicated. CI #448 is pending.
- ExamsPage now displays a loading state and retry on exam-list/resource load failure, avoids the false empty state, and hides the status selector on create (new exams must start in DRAFT).


## Finance — whole-module audit (2026-11-30)

- **Scope checklist:** invoice list/create and tenant scoping; payment creation/idempotency; pending-payment review and verification; invoice balance/status transitions; receipt table and issuance; summary calculations; fee-plan/installment schema dependencies; permissions/resource access; portal fee-ledger integration; frontend invoice/payment dialogs, summary and list states; migrations V1/V3/V5/V6/V8/V17/V30; concurrency and regression coverage.
- **Architecture reviewed:** `FinanceController` exposes `GET /finance/invoices`, `POST /finance/invoices`, `POST /finance/payments`, `POST /finance/payments/{id}/verify`, `GET /finance/payments/pending`, and `GET /finance/summary`. The frontend finance workspace is `LiveFinancePage` in `Phase1Pages.tsx`; student/parent portal fee totals are read from `PortalController` and displayed in `PortalPage`. Payment gateway interface and manual gateway are placeholders; no provider/webhook integration is wired into this controller.
- **Finding — finance permissions did not match the access helper:** method security allowed custom `finance.manage` and `dashboard.read` users to read all invoices, but the controller's no-student-ID check relied only on owner/admin roles. The payment resource-access check similarly treated only owner/admin as finance staff. **Fix:** invoice-list access now recognizes the granted finance-read/manage permissions; payment resource access recognizes `finance.manage` in addition to the existing owner/admin roles, without bypassing student/parent resource checks for ordinary portal users.
- **Finding — idempotency-key reuse could return a payment for a different invoice or gateway:** existing-key checks compared only amount, so the same key and amount could be reused across invoices or payment methods and return the prior payment. **Fix:** normalize keys, enforce the existing 200-character column limit, and compare invoice ID, amount and gateway in both the initial lookup and unique-index conflict path. A mismatch returns an idempotency conflict.
- **Finding — monetary validation used floating-point values:** amounts with more than two non-zero decimal places could be rounded by the NUMERIC column (including small values becoming zero), and values outside its precision could fail at the database. **Fix:** request records use `BigDecimal`; positive amounts are normalized exactly to two decimals, rounding is not allowed, and the NUMERIC(12,2) precision is checked before writes.
- **Finding — successful verification did not issue a receipt and verification retries were not idempotent:** the existing `receipts` table was unused by the controller. **Fix:** verification now creates a tenant-bound receipt row with a deterministic `RCPT-<payment UUID>` number inside the transaction and returns it. Repeated verification of a SUCCESS payment returns the existing receipt (and backfills a missing receipt row for legacy success records) without reapplying the invoice balance.
- **Frontend integrity/UX:** payment submission now has a busy guard and retains the same idempotency key across retry attempts, so a response-loss retry cannot create a fresh payment. Finance summary and pending-list failures are surfaced with retry; invoices show an explicit empty state; invoice creation prevents duplicate submissions and exposes student-list loading/error/retry; verification confirmation displays the receipt number. Each request path remains tenant-bound.
- **Regression tests:** added `FinanceControllerTest` for finance permission-based invoice listing, idempotency key mismatch across invoice/gateway, receipt creation on verification, repeated-verification behavior, and exact amount validation.
- **Verification:** CI #455 on commit `19c5cb27` passed all three jobs: static source/migration checks, API Maven tests (92 tests, including the 7 new FinanceControllerTest cases and fresh-PostgreSQL migration tests), and frontend build. CI #451–#454 failed only during test-source compilation due Mockito generic authority stubbing; that test setup was corrected and #455 passed. No local Maven, live browser, payment-provider or receipt-download session was performed.
- **Limitations:** fee-plan/installment CRUD and student/batch fee-plan assignment are not implemented; the invoice form currently creates standalone invoices. Receipt rows are issued, but there is no receipt retrieval/PDF/download UI. UPI_QR/RAZORPAY labels are accepted but are not connected to provider verification; pending payments are manually verified by institute staff. The portal shows invoice balances but does not offer a payment-history or receipt view. No concurrent PostgreSQL stress test was performed.
- **Next module plan — Admissions CRM:** audit lead CRUD/pipeline transitions, source and contact validation, tenant and role permissions, conversion to student/parent/enrollment and deduplication, schema/migrations V3/V19, frontend lead list/form/detail states, request races, errors/retry/empty states, and regression tests. Review its student-import/enrollment dependencies before any conversion changes.


## Admissions CRM — whole-module audit (2026-11-30)

- **Scope checklist:** lead list/search/stage filters and funnel analytics; lead create/update; stage transitions and lost reason; lead activity attribution; follow-up creation/completion; conversion to student/enrollment; counsellor assignment validation; tenant boundaries and permissions; schema V3 and admissions permission catalog V8; frontend AdmissionsPage request/state handling; student/batch/year/class/stream/program dependencies; regression tests.
- **Architecture reviewed:** `AdmissionsController` provides `GET /admissions/leads`, `GET /admissions/funnel`, `GET /admissions/leads/{id}`, lead create/update/stage, activity and follow-up endpoints, conversion, and follow-up completion. The module is JDBC-based; no dedicated admissions entity/repository/service layer or existing admissions test suite was present. Frontend integration is `AdmissionsPage.tsx` using the shared Axios service. Lead and activity/follow-up schema is in V3; `admissions.manage` is catalogued in V8 and tenant rows are filtered in the controller SQL.
- **Finding — direct ADMITTED stage bypassed conversion:** lead create/update/stage accepted ADMITTED without creating a student/enrollment. The conversion endpoint then treated ADMITTED as already converted, blocking the real conversion. **Fix:** ADMITTED is reserved for the conversion transaction; manual stage changes/create/update reject it and the UI excludes it from the stage menu.
- **Finding — converted lead could be moved/edited back:** after conversion, update/stage endpoints could change the ADMITTED lead stage, allowing another conversion to be attempted. **Fix:** update and stage transitions lock the lead row and reject edits/moves on converted leads. Conversion itself locks the lead and rejects already-converted or LOST records (lost leads must be reopened through an explicit manual stage change before conversion; no reopen UI currently exists).
- **Finding — conversion bypassed enrollment lifecycle safeguards:** conversion directly inserted an enrollment without locking/validating active batch/year/class/stream, configured class-stream mapping, program eligibility, or capacity. **Fix:** conversion locks the batch, academic year and class rows; requires active resources and configured stream mapping; validates active program/subjects when the batch has a program; checks active-enrollment capacity under the batch lock (matching the Student Management capacity policy, including active enrollment rows retained for inactive students); carries the batch program into the enrollment; and validates admission-number length. The same batch lock is used by the existing student enrollment flow, so capacity checks serialize at that resource.
- **Finding — conversion duplicate-admission race:** the application count check alone could race with another write. **Fix:** duplicate constraints are still the authoritative guard; conversion maps a unique-constraint failure to a validation conflict instead of a generic server error. No migration was needed or added.
- **Finding — tenant-crossing activity attribution:** the activity endpoint accepted a caller-supplied user UUID without checking active status or tenant. **Fix:** the user must be an active user in the current tenant before activity insertion. Counsellor and follow-up assignee validation remains tenant-bound.
- **Finding — invalid input reached database writes:** lead name/contact/source/lost-reason bounds were not checked; invalid email was accepted; blank lost reason passed the LOST requirement; stage filtering accepted case/whitespace variants but queried using the original value. **Fix:** validation now enforces the corresponding column bounds, a basic email format, nonblank LOST reason after normalization, and canonical uppercase stage filters. The lead-name bound matches the student first-name column used during conversion.
- **Frontend:** added request-sequence/debounce guards for search and stage filters; explicit loading and empty states; retry on load failure; duplicate-submit protection for create and stage movement; stage conversion is not offered as a direct transition; and a lost-reason dialog replaces the previous hard-coded reason. The route now also checks `admissions.manage` before rendering the CRM, while API authorization remains enforced server-side. No new schema was required.
- **Regression tests:** added `AdmissionsControllerTest` for direct ADMITTED rejection, blank LOST reason, field/email validation, normalized stage filter, cross-tenant activity user rejection, converted-lead movement rejection, archived academic-year conversion rejection, batch-capacity rejection, program carried through conversion, and transactional lifecycle methods.
- **Verification:** CI #464 passed all three jobs on commit `1bcc8fb1` (static/migration checks, API Maven tests against PostgreSQL: 101 tests, 0 failures, frontend build). The capacity-policy refinement and test matcher passed all three jobs in CI #467. CI #459–#466 contained iterative test/assertion failures (conversion write-capture and capacity SQL matcher); the final regression tests were corrected and #467 passed. The Admissions route-permission guard also passed CI #468 (all three jobs). The audit-report revision is currently running in CI #469. No local Maven or live browser session was performed. CI #448 (Exams) and #455 (Finance) were independently rechecked as successful before starting Admissions.
- **Limitations:** the UI still lacks lead-detail/activity-history, follow-up scheduling/completion, counsellor assignment, and student-conversion dialogs, even though those APIs exist. The funnel source breakdown is returned by the API but not rendered. Conversion uses direct JDBC and remains duplicated with enrollment logic; this pass hardens the current path but does not introduce a shared enrollment service. Existing converted leads are read-only in the Admissions API; editing the linked student must use Student Management. No global deduplication policy for leads by phone/email was imposed because duplicate matching and merge policy are not defined.
- **Next module plan — Communication:** audit messaging/conversations, member selection and tenant-bound recipient eligibility, message CRUD/read lifecycle, notification side effects, API routes/permissions, V3/V16 schema, frontend conversation list/detail/composer state, empty/error/retry states, request races, and regression tests. Map parent/student/teacher identity-link and tenant scope before modifying any member-selection or read-marking behavior.


## Communication, messaging, video sessions and notifications — whole-module audit (2026-11-30)

- Scope checklist: conversation create/list/detail/message/read endpoints; member eligibility and tenant boundaries; video-session create/list/participant/status lifecycle; notifications list/unread/read/broadcast; V3 conversation/message/notification/video schema; V16 portal identity links; V8 communication permission; frontend CommunicationPage and NotificationsPage state/API integration; route guards; loading/error/empty/retry, request races and duplicate actions; regression tests.
- Architecture: JDBC controllers (CommunicationController, VideoController, NotificationController) with no dedicated communication repository/entity layer. V3 defines conversations, members, messages, notifications, video sessions/participants and supporting indexes. V16 adds portal identity links, not messaging tables. The authenticated communication route is in App.tsx; membership is enforced server-side for conversation read/send. Notifications are tenant/user scoped. There is no video-session UI or conversation-creation/recipient-selection UI in the current frontend.
- Finding — video management authorization was tenant-wide: any user with communication.send could add participants or change status for another user's session in the same institute. Fix: participant and status changes now require the session host, lock the session row, and enforce SCHEDULED to LIVE/CANCELLED and LIVE to ENDED/CANCELLED transitions; same-status requests are idempotent. Host/user eligibility and title/role bounds are validated.
- Finding — notification unread filter was inverted: the list passed the negated unreadOnly value to the SQL predicate, causing the default list to show only unread while unreadOnly=true returned all rows. Fix: bind the actual unreadOnly value. Broadcast now validates all active tenant recipients before writing, caps recipients at 500, bounds type/title/body and is transactional to avoid partial broadcasts.
- Finding — conversation creation/message writes were not transactional and input bounds were absent: a participant insert failure could leave a conversation partially provisioned; oversized title/body could exceed database/request expectations. Fix: transactional create/send/read, active-user validation, participant cap (100), title cap (200) and message cap (10,000 characters. Sender and conversation ordering reads are tenant-scoped.
- Frontend: CommunicationPage distinguishes loading and empty state, protects list/message requests from stale responses, exposes retry and send/loading guards. NotificationsPage now has loading/empty/error retry and mark-read feedback.
- Regression tests: new CommunicationControllerTest and VideoControllerTest cover bounds, transaction annotations, host-only management and transition rejection/acceptance. NotificationControllerTest covers unread-filter binding, prevalidation of recipients and transactional broadcast.
- Auth/dashboard recheck: current authStore merge still forces transient loading=false after hydration, and the dashboard refresh action remains in the header outside the summary error return. Source recheck only, not a browser reproduction.
- Verification: CI #473 on commit 6065fae771bdac358e2225eeb203ee61f6f03759 passed all three jobs (static source/migration checks, API Maven tests and frontend build). CI #471 exposed a frontend JSX parse error and missing Mockito ArgumentCaptor import in the new test; both were corrected. CI #472 confirmed the frontend build after the JSX correction but API tests still failed on the missing import; #473 passed all three jobs. No local Maven/browser/live PostgreSQL stress test was performed.
- Limitations: no UI to create conversations/select recipients or broadcast notifications; no video-session UI or real video provider integration (the local room identifier is generated, and provider interfaces are not wired into controller lifecycle); conversation history remains unpaginated; the single legacy message read_at still cannot represent per-user group read receipts; no concurrent PostgreSQL stress test was performed.
- Next module plan — Support/Tickets: audit ticket create/list/assignment/status and ticket-message lifecycle, user/tenant/role scope, validation, permissions (support.manage), V3 schema/indexes, frontend support/ticket route integration, loading/error/empty/retry, request races and regression tests.


## Support & Tickets — whole-module audit and fixes (2026-11-30)

- Checklist: tenant-scoped ticket create/list/status lifecycle; creator identity and manager access; field/priority/status validation; V3 tickets and ticket_messages schema; V4 tenant/status index; support.manage method authorization; App.tsx route/nav and SupportPage loading/error/empty/retry and duplicate-submit states; ticket assignment/messages lifecycle; regression tests.
- Architecture: JDBC-only SupportController; V3 contains tickets and ticket_messages tables; V4 indexes tickets by tenant/status/priority; V8 grants support.manage in the permission catalog. SupportPage is mounted at /owner/support. There is no ticket assignment, ticket-message endpoint/UI or detailed support conversation history in this pass.
- Finding — tenant-wide ticket listing exposed other users' descriptions to non-manager institute members. Fix: ordinary authenticated users list only their own tickets; users with support.manage can see all tickets in their active tenant. No cross-tenant rows are queried.
- Finding — ticket creation accepted blank/oversized subject or description and arbitrary priority strings. Fix: trim and validate subject (1–200), description (1–5000) and priority (LOW/NORMAL/HIGH/URGENT; default NORMAL); reject before write.
- Finding — status endpoint accepted arbitrary values and arbitrary transitions. Fix: validate the allowed status set and transition map; lock the tenant-scoped ticket row with SELECT ... FOR UPDATE; missing tickets return updated=false; terminal CLOSED tickets cannot be reopened via this endpoint.
- Frontend: added loading state, empty state, retry, field length limits/counters and create-in-progress guard. Load failure is visible and retryable.
- Regression tests: SupportControllerTest covers creator/tenant list scope, manager list, field normalization, invalid inputs/priority, invalid status and transition locking/terminal state.
- Verification: source changes and tests added; remote CI verification pending after commit. No live browser or concurrent PostgreSQL test performed.
- Limitations: no assignment/management UI, ticket message endpoints/history, SLA, pagination or support-team inbox. Status/priority policy is now explicit; production rollout should verify existing data conforms to accepted values.
- Next: start WhatsApp outbound milestone 1 (tenant configuration/credential storage/provider interface) after CI verifies Support changes.

## WhatsApp Automation — incremental implementation roadmap (2026-11-30)

- **Milestone 0 — architecture/source discovery:** VERIFIED (source review). Rechecked automation engine/action dispatch, event/outbox, communication/notifications, attendance and finance integration points. Current AutomationExecutionService treats generic SEND_* action types as in-app notification inserts; SEND_WHATSAPP_TEMPLATE is not wired. No WhatsApp-specific account/template/consent/message/webhook tables or provider integration were found. AttendanceController and FinanceController contain no event publication/outbox insert calls; DomainEventPublisher is only an interface with no implementation in the current tree.
- **M1 — tenant WhatsApp settings and provider foundation:** NOT STARTED. Build official Meta Cloud API provider adapter, tenant account config, encrypted access-token storage, phone-number/WABA identifiers, status and safe configuration test. Require runtime encryption key via deployment secret; never store plaintext credentials or return tokens from API. No credentials or Meta account access were available in this audit.
- **M2 — consent and contact preferences:** NOT STARTED. Store opt-in source/timestamp, revocation, recipient validation and recheck at dispatch; respect opt-out and privacy/data-retention controls.
- **M3 — templates and provider-approved validation:** NOT STARTED. Store/sync template metadata and status/category/language; block non-approved templates and validate variable mapping.
- **M4 — dispatch, queue and status lifecycle:** NOT STARTED. Isolated outbound dispatch, idempotency, timeout/retry/backoff, rate limits, cancellation/tenant disable recheck, failure/dead-letter tracking and delivery status updates.
- **M5 — Automation Engine action and MVP events:** NOT STARTED. Add SEND_WHATSAPP_TEMPLATE to existing action engine (not a second engine); wire only verified attendance/fee/payment events with live balance and consent/template checks and reliable publication. The existing outbox publisher can leave rows in `PUBLISHING` indefinitely if the process crashes after claiming; recovery for stale claims is absent. Event publication from attendance/finance is not wired, so outbox recovery and transactional event insertion are prerequisites before these triggers are considered reliable.
- **M6 — UI and audit trail:** NOT STARTED. Settings, template manager, consent/contact controls, action-builder mapping/preview, test/activate and message history/status.
- **M7 — inbound webhook and Phase 2 inbox:** NOT STARTED/DEFERRED. Signature/verification, dedup/replay protection, tenant-safe status processing, inbound foundation; inbox, conversation assignment/reply and analytics only after outbound foundation stabilizes.
- **Security/testing gates:** tenant boundaries, secrets encryption and access, opt-out suppression, duplicate dispatch/webhooks, paid/partially paid fees, invalid recipient/template, provider errors/timeouts/rate limits, disabled rules and queue recovery. Do not claim real Meta connectivity/delivery/template approval without external credentials and verified provider evidence.
- **Current next milestone:** M1 architecture and tenant credential-storage foundation; first recheck existing tenant settings/security/crypto/deployment conventions and migration numbering before adding schema.


### WhatsApp architecture discovery — source evidence (2026-11-30)

- RabbitMQ uses the durable topic exchange `projexa.events`, durable queue `projexa.automation`, and a wildcard binding. `AutomationExecutionService` consumes event payloads, applies tenant/rule conditions, cooldown/depth and `automation_runs` idempotency, then handles existing actions. A separate WhatsApp action must be added to the existing action dispatcher; the current generic `SEND_*` path inserts in-app notifications.
- V3 defines `outbox_events` with PENDING/PUBLISHING/PUBLISHED/FAILED-compatible status, attempts, available_at and published_at. The scheduled `OutboxPublisher` polls 50 due PENDING rows, claims by conditional status update, publishes to Rabbit and retries with delay, but stale PUBLISHING rows have no recovery path. No outbox insertion/event publication implementation was found in AttendanceController or FinanceController during this source pass.
- Integration points identified: attendance session closure/marking and finance payment verification/invoice due events; tenant settings for provider credentials; existing AutomationExecutionService for rules; Rabbit/outbox for asynchronous dispatch; NotificationController as a tenant-scoped reference; and current tenant permission/security conventions. Events and payloads must be designed with balance revalidation and tenant-safe recipient mapping.
- **Next engineering prerequisite before WhatsApp trigger wiring:** audit/fix stale outbox claim recovery and introduce transactional event publication where the source operation is verified. Then proceed to M1 configuration/provider foundation and subsequent consent/template/dispatch milestones.


## Outbox reliability milestone — stale-claim recovery (2026-11-30)

- **Finding:** the outbox publisher can leave rows in `PUBLISHING` indefinitely if the process stops after claim and before completion/failure state is persisted. This blocks retry and downstream automation for those rows.
- **Fix:** forward-only migration V38 adds `claimed_at`, `last_error`, `updated_at` and a stale-claim index. Publisher reclaims claims older than a configurable lease (default 5 minutes), marks exhausted attempts `FAILED`, clears claim metadata on publish/failure, and uses capped exponential retry (30 seconds through 5 minutes) with a five-attempt ceiling.
- **Regression tests:** OutboxPublisherTest covers lease recovery, successful publish state transition and bounded retry/claim clearing after broker failure. Fresh PostgreSQL migration test now verifies V38 and its new columns/index.
- **Delivery semantics:** this remains at-least-once; a crash after RabbitMQ accepts a message but before the database marks it `PUBLISHED` can cause a duplicate after lease recovery. Consumers must deduplicate by event ID. Recovery does not guarantee exactly-once delivery.
- **Verification:** CI #476 was rechecked and succeeded on 2026-11-29 21:05 UTC (static, API and web jobs). The new V38 code/test changes have not yet been run in CI at this point in the cycle.
- **Limitations/next:** domain-event insert implementation and verified transactional attendance/finance event wiring remain incomplete. Proceed to transactional source event publication only after V38 CI passes.


- **CI #477:** static and frontend jobs passed; API test compilation failed because Mockito's generic `any()` matcher was ambiguous across JdbcTemplate/RabbitTemplate overloads. The regression-test matchers were narrowed to explicit `Object.class` types; rerun is pending.


## Outbox reliability follow-up — legacy NULL claim recovery (2026-11-30)

- **Verification of prior correction:** GitHub Actions run #478 completed successfully across static checks, API Maven/PostgreSQL tests, and frontend build; it verified the Mockito matcher correction for the V38 stale-claim recovery change.
- **New finding:** rows already in `PUBLISHING` before V38, or any legacy/partially persisted claim without a timestamp, have `claimed_at=NULL`. SQL's comparison `claimed_at < ...` excludes NULL and therefore would still leave these claims stuck indefinitely.
- **Fix:** recovery predicate now also matches `claimed_at IS NULL`, while retaining the configured lease for timestamped claims, retry ceiling, and terminal-state handling. No data deletion or destructive migration was introduced.
- **Regression:** OutboxPublisherTest now asserts the recovery query includes the NULL-timestamp case.
- **Commit:** publisher fix `9e198e5e` and regression test `dbf6a445` committed separately. CI #480 (code/test commit) and CI #481 (tracker revision) both passed all three jobs: static checks, API Maven/PostgreSQL tests, and frontend build.
- **Next:** wait for this CI run, then audit event insertion/publication boundaries and implement transactional outbox events only for source operations whose business state transitions are verified. Preserve at-least-once semantics and consumer idempotency.


## Outbox publisher acknowledgement hardening — 2026-11-30

- **Finding:** the publisher previously marked an outbox row PUBLISHED immediately after `RabbitTemplate.convertAndSend` returned. That call alone did not wait for a broker publisher-confirm acknowledgement; broker-side acceptance/routing failure could therefore be treated as success and remove the event from retry.
- **Fix:** enabled correlated RabbitMQ publisher confirms and mandatory routing in application configuration. The publisher now assigns the outbox event UUID as correlation ID, waits for a bounded confirm (10 seconds by default), rejects NACKs and returned/unroutable messages, and only marks PUBLISHED after a positive confirm. Confirm timeout/NACK/return is handled through the existing bounded retry/terminal-failure path. No schema migration or destructive data operation was introduced.
- **Lease/throughput safety:** reduced each poll batch to 10 events so a series of sequential confirm waits is less likely to exceed the default five-minute claim lease; the batch size is asserted in the regression test.
- **Regression coverage added/updated:** successful confirm before PUBLISHED transition; negative confirm schedules retry; bounded confirm timeout schedules retry; poll batch limit; previous stale-claim and NULL-claim recovery tests remain. Tests use mocked RabbitTemplate/CorrelationData and do not establish live broker behavior.
- **Commits:** publisher-confirm change `d23a8f24`; test update `5dc1bb83`; Rabbit configuration `6ba0fe81`; test-structure correction `0c342c5d` and `41e475b4`; bounded batch `38e4b2f0` and `3d4a8970`; batch test `31999530`; source-query concatenation correction `1e2e8864`.
- **Verification:** source reviewed against Spring AMQP CorrelationData/Confirm API documentation. GitHub commit status/workflow-run lookup for the latest commit returned no checks, and this runtime cannot run the Maven test suite locally. The publisher query syntax was corrected in `1e2e8864` after source re-review; CI verification is therefore **PENDING/NOT CONFIRMED** for this change. No live RabbitMQ integration test was performed.
- **Limitations:** at-least-once delivery remains; ACK followed by DB-update failure can still lead to duplicate delivery after recovery, so consumers must deduplicate by event ID. Mandatory routing and publisher confirms do not guarantee consumer processing.
- **Next:** verify the outbox base-table contract and source event insertion conventions before adding transactional attendance/finance event wiring; then proceed to WhatsApp M1. WhatsApp provider integration remains not started.


## Transactional domain-event publication — attendance and finance (2026-11-30)

- **Verification of previous outbox publisher correction:** CI runs #492 (commit `1e2e8864`) and #493 (commit `68cc30a9`) passed all three jobs (static checks, API tests and frontend build); the query-concatenation/batch-size correction and tracker revision are verified.
- **Architecture prerequisite:** V3 already provides `outbox_events`; V38 adds claim recovery metadata. A new JDBC outbox publisher writes serialized JSONB event payloads using the same database transaction and existing outbox schema; no migration is added.
- **Attendance wiring:** closing an OPEN session emits `attendance.session.closed` with tenant/session/batch/date and active-roster status counts. It emits individual `attendance.absent` and `attendance.late` events only for explicit marked rows of active students. Closing a non-OPEN session emits no event; unmarked records are not silently converted to absent.
- **Finance wiring:** invoice creation emits `finance.invoice.created`; successful payment verification emits `finance.payment.confirmed` with payment, invoice, student, receipt and remaining-balance snapshot. The invoice balance update now must affect exactly one row or verification fails, preventing success/receipt/event after an unapplied balance update. Idempotent already-successful verification does not emit a duplicate event.
- **Regression tests added:** JDBC event JSON/tenant/validation tests; attendance session-close and per-student event tests plus no-event transition failure; finance invoice/payment event tests, idempotent suppression and invoice-balance update failure.
- **Verification:** changes committed on the audit branch; CI pending. No local Maven run, live PostgreSQL/RabbitMQ, browser, or real event-consumer integration test was performed in this runtime. Event insertion is transactional only when invoked through the existing transactional domain methods; publisher-confirm delivery remains at-least-once.
- **Next:** complete CI verification; review event-consumer payload/condition contracts and add scheduled fee-due/overdue event generation only after its scheduler and live-balance suppression logic are designed/tested. WhatsApp M1 remains not started; Meta credentials and approvals are unavailable.


## Automation Engine event contract audit — 2026-11-30

- **Contract check:** the outbox envelope (`id`, `tenantId`, `eventType`, `payload`) matches the existing `AutomationExecutionService.consume` listener. The new attendance/finance payloads expose recipient/resource fields at the top level expected by condition matching, and routing keys are the dotted event types.
- **Finding — failed runs are terminal:** `executeEvent` skips any rule/event pair with a prior `automation_runs` row regardless of status. Failed runs therefore receive no automatic retry; the handler records FAILED but the duplicate guard suppresses re-execution. Actions are also executed without a single transaction/action-idempotency boundary, so partial side effects are possible if an action sequence fails. This is a reliability blocker before introducing a retryable WhatsApp action; no change was made in this cycle because safely retrying existing actions needs action-level idempotency.
- **Integration conflict:** `SEND_WHATSAPP_TEMPLATE` would be caught by the existing generic `type.startsWith("SEND_")` in-app notification branch unless it is explicitly dispatched before that branch or excluded. This is a verified source-level conflict and is recorded for M5.
- **CI correction history:** #494 failed test compilation due a missing test variable; #495 then failed two test assertions/stubs (generated invoice identifier expectation and mocked outbox insert result). The test corrections were committed in `a94af0fc` and `4370c590`; CI #496/#497 are currently in progress. No successful CI claim is made for this new event-wiring milestone yet.
- **Next:** verify #496/#497, then update the tracker with the final result. Before WhatsApp action wiring, define action/run retry policy and idempotency, and ensure the WhatsApp action bypasses the generic in-app `SEND_*` branch.


### Transactional event wiring — CI verification update (2026-11-30)

- **Verified CI:** run #497 on commit `4370c590` passed all three jobs (static, API and frontend). API Maven/PostgreSQL suite: **131 tests, 0 failures, 0 errors, 0 skipped**. This run includes the attendance/finance event-wiring code, transactional JDBC outbox publisher, regression tests and the preceding test corrections.
- **Correction history:** #494 failed test compilation (missing `student` test variable); #495 failed two test assertions/stubs; #496 resolved the invoice-event assertion but still failed the outbox publisher test because the mock insert returned 0. The fixes were applied and #497 verified the complete code/test set.
- **Remaining verification limitations:** no local Maven run, live production RabbitMQ test, browser test or real provider integration. CI PostgreSQL migration validation and unit tests are verified; runtime delivery and consumer behavior are not.


## Automation Center — trigger contract and loading/error UX (2026-11-30)

- **Finding — default trigger did not match published events:** the UI defaulted to `PaymentCompleted`, while the verified outbox event contract publishes `finance.payment.confirmed`. Example trigger names also used legacy/non-contract names such as `AttendanceRecorded`.
- **Fix:** default rule trigger now uses `finance.payment.confirmed`; helper examples use verified dotted event types (`finance.payment.confirmed`, `finance.invoice.created`, `attendance.absent`, `attendance.late`, `attendance.session.closed`).
- **UX gaps:** rule loading lacked an indicator, list failures lacked a retry control, the empty state was absent, and create/activation requests could be repeated while in flight.
- **Fix:** added loading and empty states, retry action, name/event length limits, create-in-progress guard, and activation update guard. Successful reload clears prior errors.
- **Verification limitation:** the web package has no configured unit-test script/framework. Source-level change is committed and CI TypeScript/Vite build is the available verification; no browser interaction test was run.
- **Next:** expand the rule builder to conditions/actions and, before adding WhatsApp actions, implement run/action idempotency and retry policy for the existing AutomationExecutionService. Failed runs currently remain terminal under the unique tenant/rule/event constraint.


## Automation Engine — condition evaluator correctness (2026-11-30)

- **Finding:** the standalone `AutomationEngine.evaluate` helper used lexicographic string comparison for numeric operators, so values such as `100` and `20` could be ordered incorrectly. The helper also did not implement the existing `IN`, `NOT_IN`, and `BETWEEN` operators present in the enum, despite the event-service evaluator supporting these operators.
- **Fix:** numeric operators now parse finite numeric values and fail closed on malformed inputs; `BETWEEN` validates two ordered bounds and is inclusive; `IN`/`NOT_IN` compare exact trimmed comma-delimited values. Equality and text operators retain their existing semantics.
- **Regression tests:** numeric string ordering, all four numeric comparisons, inclusive/invalid BETWEEN bounds, IN/NOT_IN exact matching, and invalid numeric inputs.
- **Commits:** `ed869f4d` (evaluator); `53c595ea` (regression tests).
- **Verification:** source and test committed to the audit branch. CI for the evaluator commits has not yet been retrieved/confirmed; no local Maven execution was performed.
- **Reverification:** documentation run #499 (commit `9b03d93d`) was checked and all three jobs (static, API/PostgreSQL tests, web build) passed. This run predates the evaluator change and does not verify it.
- **Next:** verify the evaluator commit in CI; continue the action-level execution/idempotency design. Failed automation runs remain non-retryable automatically until the payload persistence, bounded run-claim, and action ledger design is implemented and tested.


## Automation Execution Service — evaluator integration and recursion fail-closed (2026-11-30)

- **Finding:** the condition helper was duplicated inside `AutomationExecutionService`, so the standalone evaluator's operator fixes would not affect real rule execution. Malformed `_automationDepth` was also treated as depth zero, which could bypass a configured recursion limit; cooldown queries were not tenant-scoped.
- **Fix:** the execution service now delegates condition evaluation to the shared `AutomationEngine`; invalid operator names fail closed. Malformed recursion depth now fails closed at the capped depth value (100), so configured positive depth limits skip the rule. Cooldown reads and successful-run lookups now include tenant ID.
- **Regression tests:** matching numeric condition reaches the run path with tenant-scoped cooldown lookup; malformed depth skips rules before writes; invalid numeric condition skips the run.
- **Commits:** `ed869f4d` evaluator; `53c595ea` evaluator tests; `b661f6a4` shared evaluator integration and tenant-scoped cooldown; `c3ac5d1c` execution/depth tests; `65d4af78` import correction.
- **Verification:** CI #507 (commit `65d4af78`) passed all 3 jobs (static, API Maven/PostgreSQL tests, frontend build), including shared evaluator integration and regression tests. CI #508 (tracker revision `e345d772`) also passed all 3 jobs. Runs #505 and #506 failed before test execution due a missing import; the import was corrected in #507. No local Maven run or live RabbitMQ/browser test was performed.
- **Remaining retry/idempotency blocker:** failed runs still lack persisted event payload and per-action ledger, and automatic retry is not implemented. This remains a prerequisite for WhatsApp action integration.


## Automation test endpoint — side-effect-free dry-run and hard recursion cap (2026-11-30)

- **Finding:** the `/{id}/test` endpoint called the live execution path with a synthetic event ID. It could execute real actions, and because the execution path selects all active rules for the trigger event, testing one rule could trigger other matching rules. The test response also falsely implied execution rather than preview.
- **Fix:** the endpoint now invokes a tenant-scoped `previewRule` method for the requested rule only. It reports conditions, recursion eligibility, cooldown, action types and `wouldExecute` without inserting automation runs or performing domain actions. Action configuration is not returned.
- **Recursion hardening:** malformed, negative or out-of-range depth is rejected; a hard depth cap of 100 applies even when a rule has no configured max-depth. Valid missing depth remains zero. The preview uses the same fail-closed eligibility logic.
- **Regression tests:** selected-rule preview is tenant-scoped and side-effect-free; negative depth cannot bypass the hard cap for an unlimited rule.
- **Limitations:** no browser test was performed; the test endpoint is now a dry-run preview, not a live provider/action test. Provider-specific test actions must be implemented separately with explicit sandbox controls.
- **Next:** audit automation rule creation transactions and action configuration validation, then design run/action idempotency and bounded retries before adding WhatsApp action dispatch.


- **Test-source correction:** the two new regression methods were initially appended after the test class closing brace; source inspection caught this before CI. They are now placed inside the class and the final class brace restored. CI remains unconfirmed.


## Automation Center — rule creation integrity (2026-11-30)

- **Whole-module checklist recheck:** controller route/method authorization (`automation.manage`); tenant-scoped list, activation and preview; rule parent/condition/action schema; runtime trigger, cooldown and depth checks; action type/operator handling; frontend create/list/activation and loading/error/empty/retry states; verification and retry limitations.
- **Finding — partial rule writes:** `POST /api/v1/automations` wrote the parent rule and then conditions/actions using separate JDBC calls without a transaction. If a later child insert failed (including JSONB configuration failure), earlier writes could persist as a partial rule.
- **Finding — request validation gaps:** unknown condition operators and action types could be persisted, and action configuration was passed directly to JSONB. Blank values and null list items could also fail late during writes.
- **Fix:** creation is now `@Transactional`; validation/normalization is completed before any insert. Names and trigger events are trimmed and bounded, condition/action counts are capped, condition operators and action types are validated against their enums, fields are bounded, and action configuration is normalized to a JSON object (blank/null config defaults to `{}`). The parent remains inactive at creation. No migration was required.
- **Regression tests:** transaction annotation presence; rule/condition/action insert order and tenant argument; normalized parent values and ordered action config; invalid operator, action type and malformed config rejected before writes.
- **Verification:** GitHub Actions run #516 on commit `2467c367b51c74fc6b743ed98293424cbf2b4e23` passed all three jobs (static/migration checks, API Maven tests with PostgreSQL service, and frontend production build). [Run #516](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46361459440). Unit tests verify the transaction annotation and write ordering, but a direct database rollback reproduction for a forced child-insert failure was not added in this cycle.
- **Coverage limitations:** UI remains a basic rule list/create/activate view; it does not yet edit condition/action groups or expose execution history. Provider delivery, live browser interaction and rule-retry behavior were not verified.
- **Next:** design persisted payload/run claim and action-level ledger with bounded retry; do not re-execute completed side effects. This is still a prerequisite before WhatsApp action dispatch.


## WhatsApp automation — integration contract and roadmap (2026-11-30)

- **M0 source mapping:** Verified source-level event/outbox/consumer contracts and available attendance/finance events. The existing `SEND_WHATSAPP` enum is a placeholder; it was routed through the generic `SEND_*` in-app notification branch, which could misleadingly create an in-app notification rather than WhatsApp delivery.
- **Fail-closed fix:** `AutomationExecutionService.perform` now explicitly rejects the placeholder `SEND_WHATSAPP` before the generic `SEND_*` notification branch. It records the run as failed rather than pretending delivery or creating a notification. This is not provider delivery.
- **Regression test:** Added a test asserting the placeholder action fails and no notification insert occurs. Code/test commits are pending CI verification.
- **Verified integration points:** transactional domain outbox, RabbitMQ event envelope, attendance absent/late/session-close and finance invoice/payment-confirmation source events. Fee due/overdue scheduling is not present/verified in this source audit.
- **Blocked prerequisites:** safe retry and per-action idempotency are not implemented; failed automation runs remain terminal. Do not add a live WhatsApp action until these are designed/tested.
- **Roadmap:** `docs/engineering/WHATSAPP_ROADMAP.md` tracks M0–M7 and Phase 2, security/consent requirements, tests, and Meta setup blockers. M1 settings/provider, dispatch, templates/consent, webhooks, UI and live Meta verification remain **not started**.
- **Verification limitation:** repository contents were edited through the GitHub connector; this runtime could not clone the repository (network DNS unavailable) or execute Maven/browser tests locally. CI is pending for the code/test commit. No secrets, destructive migration, or data operation was performed.


### WhatsApp placeholder guard — CI verification (2026-11-30)

- **Verified:** runs #518–#521 each completed successfully across all three CI jobs: static checks, API Maven/PostgreSQL tests, and frontend production build.
- **Code/test evidence:** #518 verifies the fail-closed `SEND_WHATSAPP` guard; #519 verifies the regression test asserting no in-app notification is inserted and the automation run is recorded FAILED; #520 and #521 verify the tracker and roadmap revisions.
- **Limitation:** this is not Meta provider verification or delivery. No credential, webhook, template approval or actual WhatsApp message was tested. Local Maven/browser execution remains unavailable in this runtime.
- **Next:** continue the run/action retry and idempotency audit. The WhatsApp action must remain disabled until retry can safely resume without repeating completed side effects.


## Automation Execution — bounded retry and action-ledger foundation (2026-11-30)

- **Whole-module pass:** rechecked rule triggers, conditions/operators, cooldown, recursion cap, preview, tenant-scoped rule lookup, action dispatch, run idempotency, rule creation validation, and UI loading/error/empty-state limitations.
- **Finding — failed runs were terminal:** the event/rule uniqueness guard suppressed duplicates, but failed actions could not resume and completed actions could be repeated if a retry were introduced without an action ledger.
- **Fix in progress:** V39 adds persisted event/action snapshots, bounded retry metadata, a completed-action ledger, and stale-claim recovery. Database actions and ledger completion are executed in the same transaction in production; retries skip completed action orders and use the immutable run snapshot.
- **Retry policy:** five total attempts, exponential backoff capped at five minutes, 10-run batch claim with PostgreSQL `SKIP LOCKED`, and a 10-minute stale-claim lease. Unsupported legacy WhatsApp action is terminal. Runs are tenant-scoped and cancelled if the rule is disabled before an action.
- **Schema safety:** forward-only migration; no destructive data migration. Legacy runs without snapshots are not automatically retried.
- **Additional finding/fix:** action user validation queried a nonexistent `users.active` column; the foundation schema uses `users.status`. The lookup now requires `status='ACTIVE'` and tenant ID.
- **Regression tests:** completed-action skipping, retry scheduling/backoff, stale claim recovery/claim query, legacy WhatsApp terminal handling, and schema-aligned active-user lookup. Tests are committed but CI is pending; no local Maven/browser execution.
- **Next:** verify CI and inspect retry recovery under PostgreSQL. WhatsApp M1 settings/provider and M2 dispatch remain blocked until the retry foundation passes CI.

## Retry foundation CI correction (2026-11-30)

- **CI run #524:** static and API jobs failed; web build passed. API compilation reported two missing closing parentheses in the ticket/task action guards. Static verification also found the service source's parenthesis imbalance. These were corrected.
- **Review corrections:** reordered the PostgreSQL retry-claim subquery to place `LIMIT` before `FOR UPDATE SKIP LOCKED`; added tenant validation for follow-up assignees (invalid cross-tenant/inactive assignees become unassigned); adjusted regression assertions to avoid relying on JSON map key order and the wrong JDBC overload.
- **Next verification:** CI for the correction commit is pending.

## Retry foundation — constructor and tenant-assignee regression correction (2026-11-30)

- **CI run #525:** static checks passed; API compilation failed because the test convenience constructor's null argument was ambiguous between the transaction manager and template overload. This was corrected with an explicit `TransactionTemplate` cast.
- **Additional regression test:** a follow-up action with an assignee from another tenant (or inactive user) now persists the follow-up without that assignee; the tenant-scoped validation is tested.
- **Verification:** CI for this correction remains pending.

## Retry foundation CI correction — migration count and schema assertions (2026-11-30)

- **CI run #526:** static and frontend jobs passed. API Maven/PostgreSQL suite ran 150 tests with 1 failure: the fresh-migration test hard-coded schema version 38. Flyway successfully applied and validated V39; the expected migration version was stale.
- **Fix:** migration assertion updated to 39, and the fresh-PostgreSQL test now explicitly verifies the retry payload/action snapshot columns, retry timestamp, action ledger table, and due-retry index.
- **Verification:** CI for the correction is pending.

## Automation retry foundation — CI verified (#527, 2026-11-30)

- **Verified:** GitHub Actions run [#527](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46375619871) completed successfully for all three jobs: static checks, API Maven tests against PostgreSQL, and frontend production build. The API job's `mvn -B test` completed successfully; V39 fresh-schema assertions and retry tests are included in this revision.
- **Source review finding:** retry snapshot decoding previously silently converted a non-list action snapshot to an empty list and ignored non-map entries. A malformed persisted snapshot could therefore be treated as an empty successful run, or a parsing exception could abort processing of the remaining claimed batch.
- **Hardening in progress:** snapshot decoding now rejects malformed list/entry/type/config shapes. Retry-batch decoding is isolated per claimed run so one malformed snapshot is marked failed and does not abort processing later claims. Regression test covers two malformed snapshots followed by a valid empty snapshot in the same batch.
- **Verification:** source and regression-test commits are awaiting CI for the fail-closed decoding change. No provider or external action is enabled.
- **Next:** verify this regression in CI; then audit action-claim/stale-lease behavior and transaction boundaries before WhatsApp M1.


## Automation action dispatch fail-closed audit (2026-11-30)

- **Finding:** `GENERATE_RECEIPT` is accepted by the action enum and rule-creation validator, but `AutomationExecutionService.perform` had no implementation branch for it. Unsupported action types could fall through and be recorded in the action ledger as completed, producing a false-success run.
- **Fix:** the action dispatcher now throws a terminal `UnsupportedOperationException` for every action type that reaches the end of dispatch without a handler. This prevents unimplemented receipt generation and unknown snapshot action types from being silently marked successful.
- **Regression test:** `unimplementedReceiptActionFailsTerminallyInsteadOfSuccess` asserts the run is FAILED and neither the run-success update nor action-ledger insert is executed.
- **Verification:** snapshot fail-closed decoding and batch-isolation changes passed CI run [#528](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46378901536) across static checks, API Maven/PostgreSQL tests, and frontend build. The new unsupported-action fix/test is committed next and pending its own CI.
- **Scope limitation:** receipt generation itself remains unimplemented; it now fails visibly and terminally instead of reporting success. No migration or external side effect was introduced.
- **Next:** audit claim/lease overlap and run/action transaction behavior; preserve fail-closed dispatch while adding a separate implementation milestone for actual receipt support or WhatsApp provider actions.


## Automation retry — transient rule-state lookup handling (2026-11-30)

- **Finding:** `ruleActive` caught every exception from the tenant-scoped database lookup and returned `false`. A temporary database outage during execution could therefore be interpreted as a disabled/missing rule and permanently cancel a run rather than schedule retry.
- **Fix:** only `EmptyResultDataAccessException` (missing row) maps to inactive. Other database failures propagate to run failure handling and schedule bounded retry when attempts remain.
- **Regression test:** simulates a transient data-access exception during the active-rule lookup and asserts the run schedules retry (30 seconds at attempt 1) instead of being cancelled or marked successful.
- **Verification:** snapshot hardening CI #528 passed. The fail-closed unsupported-action fix and this transient-state fix/tests are committed on the audit branch; their separate CI runs are pending.
- **Next:** recheck lease recovery and action transaction boundaries before M1 provider settings. No migration or secret change was made.


## Automation execution — follow-up hardening verified (2026-11-30)

- **Verified CI:** runs #533–#535 passed all three jobs (static checks, API Maven/PostgreSQL tests, and frontend build) for fail-closed handling of unimplemented action types. `GENERATE_RECEIPT` previously fell through without a handler; unsupported dispatch now throws terminally, and the regression test verifies the run is not marked SUCCESS or ledger-completed.
- **Verified CI:** runs #536–#538 passed all three jobs for transient rule-state lookup handling. Only a missing rule maps to inactive/cancelled; other data-access failures propagate into bounded retry. The regression test verifies a transient lookup failure schedules retry rather than cancellation.
- **Lease/transaction audit:** V39 stale claims are recovered after 10 minutes; completed database action side effects and ledger rows are atomic under the production transaction manager. Current actions are database/in-app-notification operations. No network provider action is enabled. The lease has no heartbeat; provider calls must remain outside synchronous rule execution and be dispatched asynchronously via a durable outbox with provider idempotency before any WhatsApp action is enabled.
- **Limitations:** CI is verified, but no live multi-worker concurrency test or browser run was performed. The Automation Center UI remains a basic list/create/activate flow; condition/action editing and run-history UI are not yet built.
- **Next:** begin WhatsApp M1 tenant-scoped configuration/credential encryption/provider connection-check scaffolding after this retry foundation; M2 dispatch remains gated on durable queue/outbox and consent/recipient/template revalidation.


## Automation action dispatch — unknown SEND-prefix fail-closed (2026-11-30)

- **Finding:** the dispatcher had a generic `type.startsWith("SEND_")` notification branch. Creation-time enum validation protects new rules, but persisted/retry snapshots can still contain an unknown nonblank action type. An unknown `SEND_*` type could fall through to the generic notification path and be recorded in the action ledger instead of failing as unsupported.
- **Fix:** `perform` now validates every action type against `AutomationEnums.Action` before dispatch. Unknown types fail terminally as unsupported, before any generic SEND handling or notification write.
- **Regression test:** `unknownSendPrefixActionFailsTerminallyInsteadOfRecordingSuccess` asserts an unknown `SEND_UNKNOWN` snapshot becomes FAILED and produces neither a notification nor a completion-ledger entry.
- **Verification:** code and regression-test commits are on the audit branch; CI for these two commits is pending. No local Maven execution is available in this runtime.
- **Scope:** this does not add email/SMS/WhatsApp provider integrations. The existing enum values continue to use their existing dispatcher behavior; WhatsApp remains fail-closed.
- **Next:** verify CI and continue the retry lease/ownership audit. Any network/provider action must remain in durable asynchronous dispatch with revalidation and idempotency, not the synchronous action executor.


## Automation notification recipient lookup — retry transient DB failure (2026-11-30)

- **Finding:** `studentUser` caught every exception from the tenant-scoped student-to-user lookup and returned null. During a temporary database failure, a student-targeted notification action could therefore skip notification insertion, insert its action-ledger completion, and mark the run SUCCESS.
- **Fix:** only `EmptyResultDataAccessException` is treated as a missing association; other data-access failures now propagate into bounded run retry. No notification is written or ledger-completed when lookup fails transiently.
- **Regression test:** `transientStudentUserLookupFailureRetriesNotificationAction` simulates a transient lookup failure and asserts RETRY_WAIT, no notification, no action ledger, and no SUCCESS.
- **Verification:** code/test commits are on the audit branch; CI pending. A Java-string fixture was source-rechecked and corrected before CI. No local Maven execution.
- **Next:** verify both automation dispatch hardening regressions in CI, then continue lease/claim ownership review.


## Automation dispatch hardening — CI verification update (2026-11-30)

- **Verified:** CI run #545 passed all three jobs for the transient student-to-user lookup fix; run #547 passed all three jobs for the corrected unknown-action and transient lookup regression fixtures. Runs #548 and #549 passed all jobs for the tracker and roadmap updates.
- **Fixture correction:** run #546's API job failed because the test JSON fixture was over-escaped, causing the source snapshot decoder to reject it. The fixture was corrected in commit `c6654fe9`; run #547 verified the corrected test and code.
- **External dependency resolution:** runs #541–#543 and #544 had web install failures fetching the Rollup `4.69.1` tarball (registry 404). Subsequent runs #545 and #547 completed npm install and frontend builds successfully; no frontend dependency or source change was made to mask the transient registry issue.
- **Next:** continue the stale-claim/worker-ownership review and keep external provider actions out of synchronous execution. No destructive migration or secret modification.


## Automation execution lease / worker ownership audit — 2026-11-30

- **Whole-unit checklist reviewed:** rule trigger selection and condition evaluation; persisted action snapshots; run idempotency; retry claiming (FOR UPDATE SKIP LOCKED); stale-claim recovery; action-ledger transactions and uniqueness; status transitions; rule-disable checks; retry error classification; V38 outbox lease recovery and publisher-confirm handling; tenant boundaries; unit tests and migration coverage.
- **Coverage verified:** the V39 action ledger primary key and per-action database transaction protect committed database action effects against a duplicate completion record. The bounded retry claimant is database-driven and uses skip-locked selection. Outbox publishing uses conditional state claims and bounded publisher-confirm waits.
- **Concurrency limitation identified (not yet reproduced):** stale automation claims are recovered after ten minutes without a claim-generation token/heartbeat. Run status/failure/success transitions are guarded by status=RUNNING but not a distinct owner token. If a worker stalls beyond the lease and a second worker reclaims the same run, an older worker may race with the newer owner on run-state updates. Existing action-ledger uniqueness/transaction boundaries reduce duplicate database action effects, but they do not constitute a verified multi-worker ownership protocol.
- **Outbox limitation identified (not yet reproduced):** V38 stores a lease timestamp, but publisher state updates are fenced by status=PUBLISHING rather than a unique claim generation. A publisher stalled beyond its lease could overlap a reclaimed publisher. The normal confirm timeout is shorter than the default lease; an actual stall/concurrency scenario is not covered by a dedicated PostgreSQL multi-worker test.
- **Verification:** source and migration review only. No concurrency claim is made. CI #550/#551 tracker/roadmap documentation revisions were verified successfully.
- **Next:** add a PostgreSQL-backed concurrency/lease-expiry test using two workers and a controlled barrier; then implement claim-owner fencing (or another verified ownership mechanism) only with the test proving the race and safe migration semantics. Keep provider/network actions out of the synchronous executor until durable external idempotency/cancellation/revalidation is independently verified.


## Worker claim-token fencing — implementation (2026-11-30)

- **Fix:** forward-only V40 adds nullable `claim_token` columns to `automation_runs` and `outbox_events`. Automation retry claims generate a fresh UUID token; the initial event run also receives a token. Action transactions lock the RUNNING row and verify the token before side effects/ledger insertion. Run success/cancellation/retry/failure transitions require the matching token and clear it when relinquishing ownership. Stale recovery clears the token.
- **Outbox:** publisher claims use a UUID token and published/failure updates are fenced by status plus token. Stale recovery clears the token. Duplicate publish remains possible when an external publish succeeds but the publisher stalls before fenced persistence; downstream event ID idempotency remains required.
- **Regression coverage:** mock-based stale automation-owner test verifies the action aborts before ticket/ledger writes when the row token differs; outbox unit assertions check claim and completion/failure token fencing; PostgreSQL migration test asserts V40 and both columns.
- **Verification:** implementation and tests are committed on the audit branch; GitHub CI pending. No live two-process Rabbit/PostgreSQL stall test has yet reproduced the overlap. A rolling deployment must drain older workers before relying on claim-token fencing.
- **Limitation:** this fences database status and action transactions, not an external provider's side effects. WhatsApp dispatch remains blocked until its own durable idempotency and cancellation/revalidation protocol is implemented.
- **Next:** verify V40 migration and all API tests in PostgreSQL CI, inspect any failures, then continue the next module audit. M1 WhatsApp settings/provider foundation remains not started.


## Worker claim-token fencing — CI verification (2026-11-30)

- **Verified:** GitHub Actions run #567 [passed](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46422141080) across static/migration checks, API Maven tests against PostgreSQL 17, and frontend build. The migration test validates V40 and both `claim_token` columns. All 156 API tests passed.
- **Regression:** a mocked transactional stale-owner test confirms a mismatched run token aborts before the ticket side effect and action-ledger insert; outbox unit tests assert claim/completion/failure token fencing. The final matcher correction is in commit `a0734939`.
- **Implementation commits:** V40 `9bc3078d`; automation service `85635632`; outbox publisher `93a81228`; stale-owner test `e0445cf7`; outbox tests `a0feecff`; matcher corrections `e25eb0c0`/`a0734939`.
- **Remaining limitation:** this is source/mock plus PostgreSQL migration verification, not a live two-process stalled-worker/barrier reproduction. External publish success followed by lost lease can still cause a duplicate outbox delivery; event-ID consumer idempotency remains required. Drain older executor/publisher instances during rollout.
- **Next:** continue whole-module review and add a real multi-worker stall test only where it can safely isolate test data. WhatsApp M1 remains not started.


## WhatsApp M1 — settings/provider foundation (2026-11-30)

- **Status:** implementation in progress; CI verification pending at this revision.
- **Scope added:** forward-only V41 tenant-scoped WhatsApp configuration table; credential encryption with AES-256-GCM, per-tenant authenticated data, Base64 32-byte server key; masked/safe configuration API; restricted `whatsapp.settings.manage` permission for institute owner/admin roles; official Meta Cloud API phone-number connection check with bounded request timeouts and sanitized failures; Settings UI configuration, enable/disable and test states.
- **Tests added:** credential round-trip and tenant-binding test; mocked Meta request/token and phone-ID verification tests; settings validation, encrypted-storage, sanitized-summary and connection-test service tests; migration verification for V41/table/permission grant.
- **Security scope:** tokens, app secret and webhook verification token are encrypted and never returned. The permission is excluded from custom-role delegation. Changing credentials/IDs resets connection state and prevents enabling until a successful connection test.
- **Limitations:** CI pending; no live Meta request/credentials/account approval verified; no webhook or outbound message delivery; no queue, templates, consent, automation action or recipient dispatch. This M1 scaffold is not production delivery readiness.
- **Setup:** provision a Base64-encoded 32-byte `WHATSAPP_ENCRYPTION_KEY` in the API environment (generate locally with `openssl rand -base64 32`, keep it out of repository and logs), configure the Meta phone-number ID/WABA ID/API version and secrets in the tenant Settings UI, then test connection. The Graph API version field must be confirmed against the Meta app's supported version.
- **Next:** confirm CI, verify encryption-key operational/rotation guidance and UI permission handling, then implement durable outbound dispatch only as the next milestone.


## WhatsApp M1 CI correction — 2026-11-30

- CI #570/#571 exposed missing Mockito `ArgumentCaptor` imports in the provider/settings regression tests and an implicit TypeScript state-update parameter in the settings screen. The source correction is committed; re-verification is pending.


## WhatsApp M1 verification — 2026-11-30

- **Verified CI:** run #572 completed successfully (static checks, API Maven/PostgreSQL tests, and web TypeScript/Vite build).
- **Test evidence:** 163 API tests passed with 0 failures/errors; the new provider client (2), settings service (3), credential cipher (2), and V41 PostgreSQL migration assertion all passed.
- **Scope verified:** tenant-scoped configuration read/write, encrypted secret storage with tenant-bound AES-GCM, masked response flags, owner/admin credential-management permission, custom-role delegation exclusion, validation and mock connection checks; Settings UI compiles with loading/error/reload and save/test states.
- **Earlier CI correction:** #570/#571 failed test compilation (missing Mockito captor imports) and web TypeScript typing. Commit `9e0224c` fixed both; #572 verifies the corrected revision.
- **Limitations:** no live Meta credentials, account registration, API-version support confirmation, live connection, or message delivery. No outbound queue, templates, consent, webhooks, or automation action is implemented. M1 does not enable provider sending.
- **Next:** M2 outbound dispatch requires durable message/idempotency records, queue recovery, tenant/rule disable checks, cancellation and dispatch-time consent/template/recipient/balance revalidation; M3 consent/template work must precede sending.


## M1 access/UI hardening follow-up — 2026-11-30

- The settings UI now hides WhatsApp configuration and avoids calling the endpoint for sessions without `whatsapp.settings.manage`; API method-security remains the authoritative guard.
- The Meta Graph API base URL is rejected unless it is HTTPS with a host and no embedded user-info, preventing configured credentials from being sent to an insecure base URL.
- Added regression assertions for custom-role credential permission delegation rejection and insecure provider base URL rejection. CI verification is pending.


## WhatsApp M1 hardening verification — 2026-11-30

- **Verified CI:** run #574 passed static checks, API/PostgreSQL tests and web build after adding permission-aware UI visibility, HTTPS-only Graph API base URL validation, and custom-role permission delegation regression coverage.
- **Version default review:** the settings UI default was updated to Graph API `v27.0` based on the Meta Graph API changelog currently listing v27.0 as latest. The version remains editable and must be checked against the app/account support before live use.
- **Remaining external verification:** no live Meta account/token/connection was supplied or tested. M1 code and mock/provider foundation are verified; live integration remains blocked by external setup.


## WhatsApp M2a queue-persistence slice — 2026-11-30

- Added forward-only V42 `whatsapp_messages` table with tenant/idempotency uniqueness, validated E.164 recipient/template/language fields, bounded JSON parameters, retry metadata, claim-token fields and due/claim indexes.
- Added tenant-scoped enqueue service. It requires settings enabled and CONNECTED, validates/bounds variable payloads, returns the existing record on identical idempotent replay and rejects payload collisions. New records are `PENDING_POLICY`; they are not dispatchable.
- Added regression tests for insertion, identical replay, payload collision, disabled tenant and validation bounds. Fresh PostgreSQL migration verification now expects V42 and asserts the message table/index/claim token.
- **Limitation:** CI pending; no dispatcher, approved-template check, consent table, provider send, webhook or UI history is implemented. This slice cannot send messages.
- **Next:** finish M3 consent/templates and policy gating, then implement durable asynchronous dispatch only behind those checks.


## WhatsApp M2a encrypted queue follow-up — 2026-11-30

- **Coverage:** tenant settings gate, E.164/template/language/idempotency validation, bounded parameter map, tenant/idempotency uniqueness, duplicate replay and payload collision behavior, fail-closed `PENDING_POLICY` state, and parameter encryption/fingerprint.
- **V42:** durable queue record and indexes; the E.164 SQL check was corrected to match a literal plus sign. **V43/V44:** add tenant-bound encrypted parameters and SHA-256 payload digest columns, then enforce their paired/null state with a strict additive constraint. No columns or data were dropped.
- **Privacy:** new enqueue records do not persist variable JSON in plaintext; the existing legacy JSONB column remains in the schema and defaults empty for new rows. E.164 recipients remain plaintext in this slice. Existing legacy records are not backfilled; the dispatcher must fail closed for records lacking ciphertext/digest.
- **Tests:** enqueue insertion, encrypted payload round-trip, idempotent replay, collision rejection, disabled/unconnected settings, validation bounds and fresh PostgreSQL migration assertions. CI run #578 passed the initial V42 idempotency stub correction; the final encryption/V43/V44 revision is awaiting CI (#585). Earlier failures were test-stub/compile-fixture issues and are not presented as passing verification.
- **Limitation:** no dispatch worker/provider send, approved-template check, consent storage, webhook, automation action or UI history. Messages stay `PENDING_POLICY`.
- **Next:** confirm final CI, then implement M3 consent/template policy and dispatch-time revalidation before any outbound send.


## M2a CI verification and source integration mapping — 2026-11-30

- **Verified CI #585:** static checks, API/PostgreSQL 17 tests and web build passed. API suite: **169 tests, 0 failures/errors**. The five queue-service tests and fresh PostgreSQL migration test passed.
- **V42–V44:** queue schema, literal-plus E.164 constraint, encrypted parameter columns/digest and strict pair constraint verified on a fresh database. New parameter payloads are tenant-bound AES-GCM ciphertext; the SHA-256 digest supports idempotent comparison.
- **Source mapping reverified:** attendance controller emits `attendance.session.closed`, `attendance.absent`, and `attendance.late`; finance controller emits `finance.invoice.created` and `finance.payment.confirmed` (the latter after payment verification). The domain-event publisher writes to the existing transactional outbox.
- **Gap:** no fee-due/overdue scheduler/event source was found in the audited finance controller/service paths. `SEND_WHATSAPP` remains a fail-closed placeholder in the Automation Execution Service; queue enqueue is not wired to rules/events.
- **Limitation:** E.164 recipient is still plaintext; legacy JSONB column remains unused for new records; existing rows are not backfilled. New queue records stay `PENDING_POLICY`. No dispatch, consent, approved templates, webhook or delivery is implemented.
- **Next:** implement M3 consent/template management and policy gates; then dispatch/revalidation, rate limiting, retries and dead-letter behavior.


## WhatsApp M3a — consent and template-policy scaffolding (2026-11-30)

- **Status:** implemented on the audit branch; CI verification pending. No outbound sending path was added.
- **V45:** additive tables for tenant-scoped template metadata, current consent state (recipient fingerprint plus encrypted number), and append-only consent transition events. Added distinct `whatsapp.templates.manage` and `whatsapp.consent.manage` permissions, granted to institute owner/admin roles; credential-setting permission remains separate.
- **Consent API:** tenant-scoped opt-in, opt-out and status endpoints. Opt-in requires an allowed source and opaque evidence reference; opt-out creates a suppression state even when no prior opt-in exists. The recipient is encrypted at rest, and status responses mask the number. Consent events store a tenant-scoped HMAC fingerprint, not the phone number.
- **Template API:** tenant-scoped registration/listing of name, language, category and variable-count metadata. New records remain `PENDING_SYNC`; no endpoint can manually mark a template approved. Provider sync and live approved-template verification are not implemented.
- **Dispatch policy scaffold:** a read-only evaluation checks tenant settings, connection, provider-approved template status, variable count and current consent/revocation state. It is not wired to a worker because no dispatcher exists yet; sending remains impossible through this slice.
- **Tests:** consent opt-in encryption/evidence, opt-out/suppression, invalid source/evidence, template pending-sync registration and validation, and policy eligibility/denial (unapproved template, revoked/missing consent, variable mismatch and invalid recipient). Cipher fingerprint test covers stability and tenant separation.
- **Privacy limitations:** consent status does not yet support recipient self-service identity matching; administrative controls are permission-protected. No consent import/backfill or erasure/retention workflow is implemented. Consent reference is an opaque evidence identifier; the application does not store proof documents.
- **Verification:** CI run #597 passed static checks, API/PostgreSQL 17 tests and frontend build. The API suite reported 180 tests, 0 failures/errors; the fresh migration test verified V45 and the new tables/permissions.
- **Next:** provider template-status synchronization and dispatch-time policy revalidation in the durable dispatcher. No credentials, templates, opt-in evidence or delivery are fabricated.


## M3a verification — CI #597 (2026-11-30)

- **Passed:** [GitHub Actions #597](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46452532978), static source/migration checks, API Maven/PostgreSQL 17 tests and frontend build.
- **API:** 180 tests, 0 failures, 0 errors. Consent service (3), template service (2), dispatch-policy gate (5), cipher (3) and queue (5) passed.
- **Migration:** V45 applied on fresh PostgreSQL; the migration test asserts version 45, template/consent/event tables and separate template/consent permissions.
- **CI corrections:** intermediate runs exposed a timestamp accessor typo, test assertion/index mistakes, a missing captor import and a migration test hard-coded at V44. Each was corrected; only #597 is counted as final passing verification.
- **Limitations:** no live Meta template sync, approved-template data, dispatch worker, inbound webhook, self-service identity matching or outbound delivery. Policy evaluation remains a scaffold and is not called by any sender.


## WhatsApp M3b — provider template synchronization (implementation cycle)

- Added a bounded, read-only Meta Cloud API template-list client using the configured WABA ID, encrypted access token and Graph API version. Pagination is cursor-based and capped at five 100-item pages; incomplete/oversized sync fails without applying a partial result. Requests have a 10-second timeout and provider failures are sanitized.
- Added tenant-scoped sync service and `POST /api/v1/whatsapp/templates/sync`, guarded by `whatsapp.templates.manage`. It requires settings enabled/CONNECTED and decrypts the token only server-side.
- Provider templates are upserted by tenant/name/language; categories are validated, component placeholders are counted, approved/rejected/paused statuses are mapped, and unknown states fail closed to `PENDING_SYNC`. Invalid/duplicate/over-20-variable templates are skipped. No records are deleted.
- Added template-manager UI for loading/retry, read-only sync, registration of local pending metadata, provider status and sync timestamps. UI build verification is pending CI.
- Tests added for API cursor pagination, provider error handling, template status/variable parsing, tenant sync, disabled tenant and invalid/duplicate templates. CI verification pending.
- Limitations: live Meta credentials/provider template approval were not exercised; no sending worker or dispatch-policy integration exists; template content/preview and variable-component mapping are not persisted.


## WhatsApp M3b — provider template synchronization verified (2026-11-30)

- CI [#602](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46465641310) passed static source checks, the web build and API Maven tests against PostgreSQL 17. The API suite reported **187 tests, 0 failures/errors**.
- The read-only Meta template-list client uses the configured WABA ID, encrypted access token and Graph API version, with 10-second request timeout, cursor pagination capped at five pages/500 templates and sanitized provider failures. Exceeding the pagination bound fails before any local upsert, avoiding partial sync.
- Tenant-scoped `POST /api/v1/whatsapp/templates/sync` requires `whatsapp.templates.manage`, enabled/CONNECTED settings, and decrypts the token only server-side. Provider metadata is upserted by tenant/name/language; no records are deleted.
- APPROVED, REJECTED and PAUSED map to their local statuses; unknown states remain `PENDING_SYNC`. Invalid identifiers/category/language, duplicate template keys and over-20-variable templates are skipped. Placeholder counts are imported from component text/URL fields.
- Added template manager UI for read/retry, provider sync, local pending registration, status, provider ID and status-check timestamp. Tests cover API cursor handling, provider errors, WABA validation, variable parsing, tenant-scoped upsert, disabled settings, unknown status and duplicate/invalid template cases.
- Limitations: live Meta credentials and provider sync/approval were not exercised. Component-specific variable mapping and preview are not stored; the count is a bounded metadata estimate, not a dispatch-ready mapping. There is no outbound worker, dispatch-time policy check, webhook or delivery evidence.
- **Next:** M2b durable worker/claim/retry/rate-limit/cancellation and dead-letter groundwork, gated by consent/template policy at dispatch time.


## WhatsApp M3c — provider component metadata and preview (implementation cycle, 2026-11-30)

- Added additive migration V46 to store bounded provider component JSON on tenant templates; existing rows remain nullable and are not backfilled. A database constraint limits the JSON array to 10 components and 16 KB.
- Meta template sync now stores a sanitized allowlist of component type, format, text and button fields. Provider example payloads are deliberately excluded. Component slot keys are distinct per component: HEADER_1, BODY_1 and BUTTON_0_URL_1; repeated placeholders within the same component are counted once.
- The template-manager panel now renders local text-only previews and variable-slot labels. It clearly marks previews as non-dispatchable and does not persist mapping values or enable sending.
- Added API-client component-sanitization/slot tests and migration assertions for V46. CI verification is pending; live Meta sync is not exercised.


## WhatsApp M3c — component metadata and preview verified (2026-11-30)

- **CI #609 passed:** static source/migration checks, API tests against PostgreSQL 17, and frontend build. API suite: **189 tests, 0 failures/errors**.
- **V46:** adds nullable bounded JSONB component metadata for provider-synced templates; the constraint limits components to 10 and serialized metadata to 16 KB. Fresh-schema migration assertions verified V46 and the component column/constraint. Existing templates are not backfilled or deleted.
- **Provider data:** synchronization stores a sanitized allowlist of component type, format, text and button fields; provider example payloads are excluded. Slot keys are component-specific (HEADER_1, BODY_1, BUTTON_0_URL_1), repeated placeholders within a component are deduplicated, and variable indices outside 1–20 are rejected.
- **UI:** the template manager displays local text-only previews and slot labels with sample values. It explicitly marks mapping as non-persisted and preview as non-dispatchable.
- **Regression tests:** component-slot counting and repeated-placeholder deduplication, dynamic URL-button slots, example-data omission, invalid variable index and unsupported footer variable rejection, cursor pagination and provider failure behavior.
- **CI corrections:** #604–#608 were intermediate failures during TypeScript typing/parenthesis correction, DTO test-fixture updates, Java import/test-fixture fixes and the static script's raw-brace check. They are not counted as successful verification; #609 is the final passing run.
- **Limitations:** no live Meta sync, approved template data, variable-mapping persistence, dispatcher, dispatch-time policy enforcement or delivery. Local/manual templates without provider component metadata remain non-dispatchable.

## Automation module — source audit checkpoint (2026-11-30)

- **Reviewed together:** automation controller CRUD/list/activate/test routes; rule/condition/action persistence; execution service and shared condition engine; immutable event/action snapshots, action ledger, retry/stale-claim recovery and claim-token fencing (V39–V40); tenant authorization and action-resource checks; automation workspace UI; and controller/execution regression tests.
- **Tenant/security review:** rule list, activate and dry-run preview are tenant-scoped. Execution validates tenant membership for referenced users, students, leads and tickets before side effects. Conditions/actions are linked to tenant-owned rules. Source review only; no live RabbitMQ or cross-tenant runtime test was performed in this checkpoint.
- **Finding/feature gap:** the current UI supports rule listing, creating a draft with empty conditions/actions and activation. It does not yet provide the requested visual condition/action builder, recipient/variable mapping, preview/activate workflow for WhatsApp, or message-history integration.
- **WhatsApp action:** the existing SEND_WHATSAPP placeholder remains explicitly fail-closed. SEND_WHATSAPP_TEMPLATE has not been added and must not be introduced until the outbound dispatch foundation is verified.
- **Verification:** the automation regression tests ran in CI #609's API suite. No live event replay, multi-worker race test or browser session was exercised.
- **Next:** finish WhatsApp template mapping persistence (M3d) before dispatch; then audit and implement the dispatch worker and event integration without blocking domain transactions.


## WhatsApp M3d — component variable mapping persistence (implementation cycle, 2026-11-30)

- **Concrete M3c UI defect found:** the prior JavaScript placeholder regex was over-escaped and did not match literal Meta placeholders such as `{{1}}`. The component-slot/preview helper therefore could miss slots in real template text. Corrected the pattern and moved the pure slot/preview helpers into a testable module.
- **V47:** additive `variable_mapping_json` JSONB with object-shape, 20-entry and 8-KB bounds. No data was deleted or backfilled.
- **API:** added tenant-scoped `PUT /api/v1/whatsapp/templates/{templateId}/mapping` under the existing template-management permission. Slot names are derived from the sanitized provider component metadata (HEADER, BODY and supported URL-button slots); logical mapping values are restricted to lowercase identifier tokens. Extra/ambiguous slots, unsupported components, invalid indexes, and component/expected-count mismatches fail closed. Partial mapping is permitted but reports `complete=false`; this is not dispatch configuration.
- **Synchronization safety:** provider sync clears the persisted mapping only when component metadata changes, avoiding stale slot mappings after a template revision. The tenant/id query prevents cross-tenant mapping writes.
- **UI:** the manager now edits and persists per-slot logical keys and renders previews using the saved/draft mapping. Sending remains disabled.
- **Regression tests added:** API mapping complete-save, unknown slot, invalid logical key, slot-count mismatch and tenant-not-found guard; fresh PostgreSQL migration assertions for V47; four dependency-free frontend tests for real-placeholder extraction/deduplication, component slots, mapping parse and preview rendering.
- **Local verification:** the isolated Node helper test suite passed **4/4**. The API/Maven suite, fresh PostgreSQL V47 migration and web build have not been run locally. The connector does not expose the push-triggered Actions run listing in this session; CI verification is therefore pending/not claimed.
- **Commits:** V47 `a96e000b`; mapping API/service `08dc5e71`, `658b9c23`, `707e4292`; regression/migration test revisions `6c1402b2`, `805889d8`, `ae8bff18`; UI/helper/CI revisions `d39db5a9`, `893e56bc`, `d138653c`, `734f1d8b`, `25a8a81f`, `5f34cdfd`, `b3b40bc9`, `636f21d1`, `e5cdb483`.
- **Limitations:** mapping keys are logical placeholders only; no rule-specific source mapping, provider send, consent recheck at dispatch, queue worker, cancellation, delivery/read status or webhook is wired. Live Meta synchronization is not exercised.
- **Next:** obtain CI verification for this milestone; then proceed to the M2b dispatch-worker design only with claim fencing, bounded retries, cancellation/disable checks, rate limiting, terminal failure handling and dispatch-time consent/template/mapping revalidation. Sending remains fail-closed.


## M3d implementation recheck — 2026-12-01

- V47 and the mapping endpoint/UI/helper files were re-read from the audit branch. The migration adds bounded JSONB mapping; the helper derives component slots and renders preview placeholders.
- Re-ran the four dependency-free Node tests against the fetched helper/test source in an isolated verification directory: **4/4 passed**. This is not a full repository checkout.
- The GitHub connector did not resolve workflow-run jobs for runs #609/#610 in this session. M3d API/Maven, fresh PostgreSQL migration, and full web-build CI remain **unverified here**; no CI pass is claimed.
- M3d remains implemented with verification pending; outbound delivery remains disabled. M2b dispatch-worker work is not started.


## M3d CI correction — V47 PostgreSQL constraint failure (2026-12-01)

- **Reproduced from CI log:** run #630 failed the API job during fresh-schema migration. The constraint in V47 referenced `jsonb_object_length(jsonb)`, which PostgreSQL 17 does not resolve. The migration prevented the mapping API regression test from reaching its assertions.
- **Fix:** corrected the V47 object-size bound to count top-level object values using `jsonb_array_length(jsonb_path_query_array(variable_mapping_json, '$.*'))`, retaining the 20-entry and 8-KB bounds and the object-shape check. This is a correction to the failing fresh-schema migration before it could apply; no data or deployed schema was modified by this audit run.
- **Commit:** `53980621d0c610624836423ad7a822bb62f03b88`.
- **Verification:** CI #630 web and static jobs passed; API job failed on V47 and the mapping persistence test consequently errored. CI #631 for the corrected migration is in progress; no pass is claimed yet.
- **Next:** confirm V47 applies on fresh PostgreSQL 17 and all mapping API tests pass, then reverify frontend/static checks. M2b worker remains unstarted and outbound delivery remains disabled.


## M3d verification follow-up — false-positive mapping test and CI correction (2026-12-01)

- **CI #631:** the corrected V47 constraint successfully applied on fresh PostgreSQL 17 and Flyway reached version 47. The API suite then reported 193 tests with one error in `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings`; web unit tests/build and static checks passed.
- **Finding:** the positive mapping test's Mockito varargs stub did not match the two-UUID query call, causing the service to see an empty result and throw the tenant-scoped not-found guard. Other negative tests using the same stub pattern were false positives (they could pass through the not-found guard instead of their intended validation branch).
- **Fix attempt:** stubs were changed to match the tenant and template UUID arguments directly. CI #634 exposed a Java overload ambiguity in the individual `any()` varargs form; web unit tests passed, static checks passed, but API test compilation failed.
- **Correction:** stubs now use typed UUID `eq(tenant)` and `eq(template)` matchers to select the varargs overload unambiguously and exercise the actual mapping validation/update path.
- **Commit:** `816edf7d8028856068ad10d1615f065a4ef4c567`.
- **Verification:** CI #635 for the typed stub correction is pending. The V47 migration correction itself has already passed fresh PostgreSQL migration in #631; API mapping regression verification remains pending.
- **Next:** require a green API suite plus static/web checks before M3d is marked verified or M2b dispatch begins. Outbound sending remains disabled.


## M3d CI follow-up — mapping query stub correction (2026-12-01)

- CI #635 completed: static checks and frontend unit tests/build passed; API suite failed with one error in the mapping-save test. Fresh PostgreSQL schema was at V47 and validated.
- **Reproduced from job log:** the mapping test stub did not intercept the actual JdbcTemplate queryForList(String,Object[]) varargs invocation; the service therefore received an empty result and threw the tenant-scoped not-found error. This was a test-stub defect, not evidence of a production mapping failure.
- **Correction:** the mapping tests now stub the Object[] overload explicitly and assert the exact tenant/template UUID array in a shared helper. The helper is used by positive mapping, validation-rejection and tenant-not-found tests so they cannot pass by hitting the wrong query branch.
- **Commit:** 449eee8e18a5c9182a26eb08907183e5fdd054d8.
- **Verification:** this correction is pushed; API CI for the commit is pending. CI #635 web/static jobs passed, but its API suite did not. V47 fresh PostgreSQL migration was previously verified in #631; full M3d verification remains pending until the corrected API suite passes.
- **Next:** verify CI for this correction, then continue the dispatch-worker module audit only after M3d's green API/static/web evidence. Outbound sending remains disabled.


## M3d test-stub follow-up — CI #639 (2026-12-01)

- CI #639 failed the API job: the shared test helper matched the query but treated Mockito's expanded varargs invocation as a single Object[]; the second invocation argument was the tenant UUID, causing ClassCastException and three assertion-type failures. Static checks and web unit/build passed.
- **Correction:** the helper now reads the full invocation argument list and asserts the three expanded arguments (SQL, tenant UUID, template UUID), rather than casting the tenant UUID to Object[]. This still verifies the exact tenant/template query and keeps validation/not-found tests on the intended branch.
- **Commit:** 77e8c16321657e177d550718c39866649035f675. CI verification is pending. No product code changed in this test-only correction.
- **Next:** green API tests plus fresh PostgreSQL/static/web verification are required before M3d is marked verified or M2b worker work begins.


## M3d test-overload correction and M2b source audit checkpoint — 2026-12-01

- CI #641 completed with static and web checks passing but the API suite failing on the mapping test's tenant-scoped not-found path; the array-level stub did not match the multi-argument query as written.
- **Conservative code/test correction:** the template mapping lookup now passes an explicit tenant/template Object[] to JdbcTemplate, and the regression helper captures/asserts that array. Commits: service `771f2daa040c6e132b41bd86be7df99c3712d541`; test `8b9e781d7bac7e5b6632a7d6fed0431522a91498`. CI verification is pending. No schema or data change was made in this correction.
- **M2b whole-unit source audit checkpoint:** reviewed queue service, V42–V44, policy service/tests, consent service/controller, settings service/controller, template service/controller/sync client, V45–V47 and template UI. The enqueue path is tenant-scoped, validates E.164/template/language/parameter bounds, checks enabled/CONNECTED settings, stores parameter ciphertext+SHA-256 digest and rejects idempotency collisions. Records remain PENDING_POLICY.
- **Blockers/findings:** no queue promotion/worker/claim loop exists; dispatch policy is a scaffold and does not revalidate persisted component mapping; consent reads are not lock/revocation-serialized with send; opt-out does not cancel queued records; queue recipient E.164 is still plaintext; no message-status history/dead-letter worker/rate-limit/send interface exists. Legacy queue rows lacking ciphertext/digest must remain non-dispatchable.
- **Event-source review:** Attendance publishes session-closed plus attendance.absent/attendance.late through the transactional outbox. Finance publishes invoice-created and payment-confirmed; there is no verified due/overdue reminder scheduler. This is source-review evidence, not live RabbitMQ replay.
- **M2b implementation gate:** green M3d CI first; then a separate forward-only recipient-protection migration (without deleting/backfilling unverified legacy records), fenced claims, dispatch-time settings/template/component-mapping/consent revalidation, cancellation checks, bounded retries/rate limits, conservative handling of ambiguous provider timeouts to avoid duplicate sends, failure/dead-letter records and tests. Provider sending remains disabled.


## M3d CI #645 test-fixture correction — 2026-12-01

- CI #645 static checks and frontend unit/build passed. API suite executed 193 tests but the four mapping persistence tests failed/error because the test helper attempted to cast Mockito's expanded varargs invocation argument at index 1 to `Object[]`; the actual value there was the tenant UUID. The failure is in the test fixture, not evidence of a production mapping defect.
- Replaced the varargs `thenAnswer`/cast helper with direct stubbing against the exact SQL varargs matcher tuple: `anyString(), eq(tenant), eq(template)`. This matches the invocation shape and removes the unsafe cast. 
- **Fix commit:** `d74c5fbc2d166d2f3e078b6a5a409dafda1a2e23`. The new CI run is pending; M3d remains gated until API tests and overall CI pass. No dispatcher/live sending was implemented or enabled.


## M3d follow-up — CI #649 and query overload correction (2026-12-01)

- **CI #649 failure confirmed from job logs:** static source/migration checks and frontend unit/build passed; API suite ran 193 tests with 1 error in `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings`. The test returned the tenant-scoped not-found guard because its stub used the three-argument matcher form while the service passed an explicit `Object[]`, selecting a different JdbcTemplate invocation shape. V47 fresh-schema migration remains verified from #631.
- **Production query correction:** restored the natural varargs invocation (`tenantId, templateId`) in `saveVariableMapping`, aligning the service call with the existing three-argument tenant/template regression stub and avoiding explicit-array overload mismatch. This is a query-call-shape correction only; tenant predicate, validation, and update predicate are unchanged.
- **Commit:** `ff461903bb8a1e6a06b3e7ee95fbc96b3b888590`.
- **Verification:** CI #649 failed on the prior commit `b367922`; the corrected commit's CI is pending. M3d remains not verified until API/Maven, fresh PostgreSQL, static and web jobs pass on the corrected commit. M2b dispatch remains gated and outbound sending disabled.


## Attendance module — whole-unit audit and marked-count correction (2026-12-01)

- **Reviewed together:** attendance sessions/list/create/duplicate slot guard; active-batch/academic/class/stream locking; subject/class-year mapping; teacher/batch/subject assignment; roster and per-session summary; batch summary; bulk marking and status normalization/upsert; student self-check-in and fee restriction; close-session transition and transactional outbox event publication; tenant/resource authorization; V3 attendance schema, V4 student index and V10 attendance constraints/indexes; `LiveAttendancePage` loading/error/retry/empty states, selection race protection, duplicate-submit guard and session controls; AttendanceController regression tests.
- **Finding:** the batch aggregate's `marked` field used `count(ar.id)`, which counted persisted `UNMARKED` rows created through the permitted bulk-status path as marked records. This made the summary overstate marked attendance when rows were explicitly saved as UNMARKED.
- **Fix:** count only attendance-record statuses PRESENT, ABSENT, LATE and LEAVE for the batch-summary `marked` aggregate. Present/absent/late/leave counts and the attendance-percentage numerator remain unchanged; total session/student opportunities remain the denominator.
- **Regression test:** `AttendanceControllerTest.batchSummaryUsesActiveStudentSessionOpportunitiesAndReturnsAggregateForEmptyBatch` now asserts the marked aggregate filters to the four recognized marked states and rejects the unfiltered `count(ar.id) marked` expression.
- **Commits:** controller `334bddd901c1b419d44a6fced5f14546790d6f07`; test `9de78734d7320103ba1c40ce3d4b0b838a0e8d26`.
- **Verification:** source/migration review completed; `AttendanceControllerTest` passed all 13 tests in CI #655, including the marked-count assertion. The overall #655 API job failed on the unrelated WhatsApp mapping test fixture; the Attendance controller tests themselves passed. No live browser, multi-tenant runtime, outbox replay or concurrent-session test was performed. The session-slot unique index and batch/resource lock are source-reviewed; their concurrency behavior is not independently runtime-verified here.
- **Limitations/next:** direct SQL in the controller remains the current architecture (no separate repository/service layer was found in the attendance package). Continue with CI verification and runtime/integration coverage for cross-tenant isolation, session close/replay, capacity/eligibility races and fee restriction policy before considering the module fully runtime-verified.


## M3d test-overload correction — fixed JDBC array/types query (2026-12-01)

- CI #651 again failed the API job on the mapping-save test's tenant-scoped not-found guard. The test stubs continued to mismatch the varargs query invocation shape; repeated matcher-only corrections were not reliable.
- **Conservative correction:** the mapping lookup now uses JdbcTemplate's fixed `queryForList(String,Object[],int[])` overload with an explicit two-element UUID parameter array and `Types.OTHER` for both UUIDs. This avoids varargs ambiguity while retaining the tenant/id SQL predicate. No schema or data changes.
- The mapping regression helper now stubs that fixed overload, and the positive test captures/asserts both exact UUID arguments and SQL types before checking the update tenant/template predicates. Negative-slot and tenant-not-found cases use the same fixed query stub.
- **Commits:** service `1068c18b2c74fc18069c5e053d4bd0b1916566e7`; test `6a9501e3b2bfcef3547f18aff938a00506e220bb`.
- **Verification:** pending CI on this correction. #651's static and web jobs passed, but its API suite failed on the previous varargs path. M3d remains unverified until API tests, fresh PostgreSQL V47 and static/web checks pass on the new commits; M2b and live sending remain gated.


## M3d fixed-overload test helper compile correction (2026-12-01)

- CI #658 exposed one remaining call site using the old three-argument helper signature after the fixed array/types stub was introduced; API test compilation failed before tests ran.
- Corrected the remaining helper call to the new one-argument row-list helper.
- **Commit:** `f7e8f0735500cd5a50ed7f88ff1e1ab14edd77c1`. CI verification pending; no runtime test pass is claimed for the corrected mapping query yet.


## M3d CI #664 — JDBC stub mismatch follow-up (2026-12-01)

- CI #664 failed one API test: `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings` reached the tenant-scoped not-found guard because the test stub for the fixed `queryForList(String,Object[],int[])` overload still did not match in the CI mock invocation. Fresh V47 migration validation and the other 192 API tests passed; static and web jobs passed.
- **Conservative correction:** mapping lookup returns to the simpler `queryForList(String,Object...)` binding form with tenant/template UUIDs. The test helper now stubs that varargs-array overload, and the positive test captures/asserts the exact UUID array plus tenant predicate. The update predicate remains tenant/template scoped. No schema or data changes.
- **Verification:** pending CI on this correction. M3d remains unverified until the API test and complete workflow pass; M2b dispatch remains gated and sending disabled.


## Finance — whole-module audit and duplicate invoice-number correction (2026-12-01)

- **Reviewed together:** invoice/payment/receipt controller routes; tenant access and parent/student invoice/payment guards; amount/date/gateway/idempotency validation; invoice creation and payment verification transactions/locks; receipt idempotency; domain outbox event publication; V1 foundation finance tables, V3 invoice uniqueness, V6 payment idempotency index, V17 sequence; Finance workspace loading/error/retry/empty states and invoice/payment dialogs; Portal student fee display; controller regression tests.
- **Finding:** a duplicate custom invoice number violated the existing `(tenant_id,invoice_number)` unique constraint and could surface as a generic database error. Concurrent requests could race even if a pre-check were added.
- **Fix:** invoice insert now uses `ON CONFLICT(tenant_id,invoice_number) DO NOTHING` and raises `INVOICE_NUMBER_CONFLICT` when no row was inserted. This preserves the unique constraint, returns a clear domain error, and prevents invoice-created event publication on conflict. No migration/data change.
- **Regression test:** duplicate invoice number asserts the conflict code, conflict-safe SQL, no invoice read-back and no domain event.
- **Verification:** source review completed; CI is pending on this change. Finance payment idempotency and balance locking remain source-reviewed; no live gateway, browser or concurrent-payment runtime test was performed.
- **Limitations:** payment gateway integrations are still scaffolds/manual verification; fee-due/overdue reminder scheduling is not verified. No live payment, database or browser test was performed in this audit cycle.


## M3d CI #665–#668 — varargs matcher recheck (2026-12-01)

- The latest four workflows (#665–#668) consistently failed the same single mapping persistence test with a tenant-scoped not-found guard; 192 other API tests passed, and static/web jobs passed on these commits. The test helper matched the array form but the service expanded the two UUIDs into Mockito's varargs invocation shape.
- **Follow-up correction:** pass an explicit two-element `Object[]` to the varargs query so the service call, shared array matcher and captured query arguments use the same invocation shape. Tenant/id SQL predicates and update validation remain unchanged. No schema or data change.
- **Verification:** pending CI on this correction. M3d remains unverified; dispatch worker and outbound sending remain gated.


## Automation — whole-unit source audit and activation guard (2026-12-01)

- **Reviewed together:** tenant-scoped rule CRUD/list/activate/preview routes; rule/condition/action validation; execution engine, condition evaluator, action snapshots and ledger; cooldown/depth/idempotency; claim/retry/recovery and claim-token fencing; V7/V25/V39/V40 schema; AutomationPage loading/error/retry/empty states; controller/execution/evaluator tests.
- **Finding:** the UI creates rules with empty conditions/actions, but the activation endpoint allowed such drafts to become active. The engine would execute an empty action snapshot and record success, creating an enabled rule that did nothing.
- **Fix:** activation now verifies the tenant-scoped rule exists and requires at least one action before enabling. Deactivation remains available. A missing tenant-scoped rule returns `updated=false, active=false`; activation checks and update run transactionally.
- **Regression tests:** empty action set rejected without update; populated rule activates with tenant predicate; deactivation remains allowed; missing tenant rule does not update.
- **Verification:** source review complete; CI pending. No live RabbitMQ, concurrent-worker or browser test was performed.
- **Limitations:** the frontend still only creates drafts and toggles activation; full condition/action visual builder, preview/activation validation UX, and `SEND_WHATSAPP_TEMPLATE` action are not implemented. Legacy `SEND_WHATSAPP` remains fail-closed. Worker/event delivery is source-reviewed only.


## Finance regression-test compile correction — CI #674–#676 (2026-12-01)

- CI #674–#676 failed at test compilation because the new duplicate-invoice regression used `ArgumentCaptor` without importing it. The production duplicate-number guard was not reached in those runs.
- Added the missing Mockito `ArgumentCaptor` import. No product code or schema change in this correction.
- **Verification:** pending the next CI run; the Finance duplicate-number regression and M3d mapping query still require green API verification.


## M3d direct-varargs matcher follow-up (2026-12-01)

- CI #678 confirmed the template-mapping persistence test still failed on the tenant-not-found guard despite the explicit-array matcher correction. The current source now uses the natural expanded tenant/template varargs call and direct typed matchers/captors in the helper/positive test. One negative-test helper call remained on the old signature and was corrected in commit `b08e9a75bf629a568c65fd2c06e2c4210f31f92a`.
- **Verification:** pending next CI; M3d remains unverified. No schema/data change; M2b and sending remain gated.


## M3d — repeated CI matcher failure replaced with PostgreSQL regression coverage (2026-12-01)

- **Verified failure pattern:** CI runs #683–#685 all checked out commit `b08e9a75bf629a568c65fd2c06e2c4210f31f92a`. Static and frontend unit/build jobs passed in all three; API each reported 197 tests, zero assertion failures and one error in `WhatsAppTemplateServiceTest.persistsValidatedComponentSlotMappings`, where the mock query returned no rows and triggered the tenant-scoped not-found guard.
- **Finding:** the mapping persistence test repeatedly relied on fragile Mockito matching of `JdbcTemplate.queryForList(String,Object...)`. The mock boundary did not faithfully exercise the actual JDBC query and produced repeated false failure paths.
- **Test correction:** removed the brittle varargs mapping tests from the mock-only service suite and added `WhatsAppTemplateMappingPostgresTest`, using the dedicated CI PostgreSQL 17 database and actual migrations/query/update. Coverage includes successful mapping persistence/read-back, invalid slot/logical-key rejection, component-count mismatch, and tenant mismatch.
- **Safety:** the integration test requires the dedicated `projexa_phase1` database URL, runs Flyway with `cleanDisabled(true)`, creates unique test tenants/templates and deletes only its exact test tenant ID in cleanup. No migration or application data is deleted or reset.
- **Commit:** `dc2987bc3466feda44e041361005cb741210e538` (integration test) plus `d66fff9bb18d8bdc7c3304a5a11473c90f5baa45` (remove mock-only mapping cases).
- **Verification:** the new test has been pushed and awaits CI execution. CI #683–#685 are failure evidence, not passes. M3d remains pending; M2b worker and outbound delivery stay gated.


## CI #683 module recheck — Finance, Attendance and Automation (2026-12-01)

- Re-read the API job logs for CI #683 (commit `b08e9a75bf629a568c65fd2c06e2c4210f31f92a`). FinanceControllerTest: **10/10 passed**; AttendanceControllerTest: **13/13 passed**; AutomationControllerTest: **8/8 passed**.
- The API suite's only reported error was the brittle WhatsApp mapping persistence mock test. These three module suites passed in the same API run, but the overall API job was not green.
- The mapping tests have since been replaced with PostgreSQL integration coverage; verification of the new tests remains pending CI.


## Admissions CRM — whole-unit source audit (2026-12-01)

- **Reviewed together:** lead list/search/funnel/detail/create/update/stage/activity/follow-up/convert/complete routes; SQL tenant predicates; stage/email/length validation; counsellor validation; lead and batch locks; batch/year/class/stream/program eligibility; capacity and admission-number duplicate checks; transactional writes; AdmissionsPage debounce, request fencing, error/retry, empty states and lost-reason flow; controller tests.
- **Verification evidence:** CI #683 reported AdmissionsControllerTest **9/9 passed** (same run was overall API-red only on the unrelated WhatsApp mock mapping test). This is mocked controller coverage, not a live cross-tenant/concurrency test.
- **Finding status:** no new reproducible defect identified in this source pass. The frontend currently displays next-follow-up metadata but does not provide follow-up/activity creation/completion/detail UX; tracked as a scope gap, not classified as a defect.
- **WhatsApp integration limitation:** no transactional Admissions domain/outbox events for lead creation, stage change, follow-up scheduling/completion or conversion were verified. No CRM WhatsApp trigger was added; event wiring remains deferred until the outbound foundation is stable.


## Timetable — whole-module source audit and stale-filter correction (2026-12-01)

- **Reviewed together:** timetable list/week/resources/create/update/delete routes; tenant predicates and resource joins; batch/year/class/stream/subject/teacher/classroom validation; overlapping batch/teacher/room conflict queries; advisory resource-lock ordering; transaction/row-lock behavior; V11 index/check constraints; controller tests; TimetablePage filtering, request fencing, loading/error/empty states and CRUD dialog behavior.
- **Finding — stale filtered timetable after request failure:** after changing batch/day filters, a failed list/resources request set the error banner but retained the previous entries. Once loading ended, the old schedule could be rendered under the new filters, misleading the user about the selected batch/day.
- **Fix:** the current-request catch now uses `createTimetableLoadFailure` to clear entries and expose the API error/fallback. The sequence guard remains so stale requests cannot clear or overwrite the current request's state.
- **Regression coverage:** added `timetableLoadState.test.js` for clearing rows and error/fallback behavior; added a declaration file and included the test in the web `test:unit` script.
- **Commits:** helper `cd012ccd`; type declaration `fe25f2b8`; tests `3509a3af`; page correction `835e9429`; test script `d0394a57`.
- **Verification:** source correction and test wiring are committed; local clone/build could not run because this environment cannot resolve `github.com`. Fresh CI verification is pending. This is not a claimed test pass.
- **Limitations:** controller tests are mock-based; no controlled multi-worker PostgreSQL schedule-conflict test or live browser test was run. Timetable create/update/delete do not publish a transactional timetable-change outbox event in the reviewed controller; M7 timetable/class-change WhatsApp wiring remains deferred until outbound dispatch is stable.
- **Next:** verify CI; then add controlled PostgreSQL overlap/concurrency tests for batch, teacher and classroom locking, and audit timetable event publication before considering change-alert automation.


## M3d PostgreSQL assertion defect found and corrected — 2026-12-01

- **CI evidence:** run #694 and run #699 both reached the PostgreSQL mapping integration tests and reported one failure in `persistsValidatedMappingAndReadsItBackFromPostgres` at the raw JSONB text `contains` assertions; the mapping write itself was not reported as failing. The test assumed compact JSON without spaces, while PostgreSQL `jsonb::text` renders separators with spaces.
- **Correction:** the integration test now deserializes the persisted JSONB string into `Map<String,String>` using Jackson and asserts the logical slot values, rather than relying on JSON formatting.
- **Commit:** `2d39c578`.
- **Verification:** correction pushed; fresh API CI is pending. No production mapping logic, migration or data was changed.


## Homework — whole-module audit and submission-preservation hardening (2026-12-01)

- **Reviewed together:** homework list/create/update/delete/submissions/grade/resources routes; tenant-scoped SQL; active batch/teacher validation; assignment row locking on update; active enrollment/students validation; tenant-guarded submission upsert; V13 indexes/status/score constraints; V36 permission grant; HomeworkPage request fencing, filter/loading/error/empty states and CRUD/submission dialogs; controller tests.
- **Finding — deleting homework cascaded student submissions:** assignments use a submission FK with `ON DELETE CASCADE`, while the delete endpoint previously removed assignments without checking for submissions. This could permanently remove student work/feedback.
- **Fix:** delete now runs transactionally, locks the assignment row, and refuses deletion when tenant-scoped submissions exist. Grade now also locks the assignment row inside a transaction, serializing submission writes with deletion. No migration or data deletion was performed.
- **Regression tests:** deletion rejected when submissions exist; delete allowed only when none exist; delete/grade transaction annotations; grade lookup asserts row-lock SQL. The existing assignment-update lock remains.
- **Frontend finding — stale filtered rows:** the page retained prior batch rows during a new request and after a request error. Load now clears items immediately, and failure state remains empty with the error message; request sequence fencing remains.
- **Frontend regression coverage:** added Node tests for the start/failure empty-state helpers and wired them into `test:unit` alongside the timetable helper tests.
- **Verification:** source/migration review and test wiring are committed; fresh CI verification is pending. Local clone/build was unavailable because the environment could not resolve `github.com`.
- **Limitations:** no live browser or controlled PostgreSQL deletion-versus-grade concurrency test. The page lists submissions but does not provide complete grading-edit controls. No transactional homework/assignment outbox events were verified; WhatsApp homework reminders are deferred until event publication and outbound dispatch are stable.
- **Next:** verify CI, then add a controlled PostgreSQL race test for assignment delete versus grade/submission; audit event publication before Homework WhatsApp automation.


## M3d checked-exception compile correction — 2026-12-01

- CI #702–#713 checked the JSONB parse assertion correction but still compiled an earlier test method signature. API logs showed the checked Jackson `JsonProcessingException` was not declared in the test method.
- **Correction:** the mapping regression method now declares `throws Exception` (commit `19259725`). CI #714 static and web jobs passed; API Maven verification is running.
- The Homework concurrency recheck also confirmed the student portal submit endpoint locks the assignment row `FOR UPDATE` before its submission upsert. The new homework grade/delete paths use the same assignment-row lock, so these paths serialize at the assignment row. This is source verification, not a controlled concurrency test.


## Exams / Results — whole-unit lifecycle audit and guards (2026-12-01)

- **Reviewed together:** ExamEngine start/submit/attempt access and grading; ExamManagement status transitions, configuration locks, subject/question selection; QuestionBank validation/archive; Results generation, subject marks, ranks, publication and analytics; ExamsPage/ResultsPage loading/error/retry/empty states; V14/V15/V24/V26/V37 migrations and unique-index lifecycle.
- **Finding 1 — submit after completion:** an IN_PROGRESS attempt could be submitted after the exam was COMPLETED/ARCHIVED if no end timestamp was configured, because submit checked attempt status and end time but not exam lifecycle status. **Fix:** submit now rejects unless exam status remains SCHEDULED or LIVE.
- **Finding 2 — premature result generation/publication:** result generation/publication did not block while attempts were still IN_PROGRESS. **Fix:** both transactional operations now reject when any tenant-scoped in-progress attempt remains.
- **Regression tests:** ExamEngineControllerTest (2 tests) covers completed-exam rejection and allowed LIVE submission; ResultsAnalyticsControllerTest (2 tests) covers generation and publication guards. No migration or data change.
- **Verification:** CI #721 passed static checks, frontend unit/build and the API suite: **204 API tests, 0 failures/errors**. ExamEngineControllerTest 2/2; ResultsAnalyticsControllerTest 2/2; HomeworkControllerTest 8/8; WhatsAppTemplateMappingPostgresTest 4/4. Frontend unit tests 8/8 and build passed.
- **Migration safety finding:** existing V26__exam_attempt_submitted_uniqueness.sql contains DELETE statements that remove duplicate submitted attempts and their answer rows before creating the unique index. This historical migration was not modified or executed against user data in this audit. Before it is applied to a real database, operators should back up and manually reconcile duplicates; do not rely on the migration to preserve every duplicate attempt.
- **Limitations:** no controlled PostgreSQL attempt-start/submit/result-publication concurrency test. ExamManagement lifecycle/configuration and ResultsAnalytics paths still have limited direct test coverage. Live grader is fail-closed for unsupported question types (MATCH, ASSERTION_REASON, IMAGE, CASE_PASSAGE); full grading UI for those types is a product gap.
- **WhatsApp event readiness:** no transactional exam/result outbox event for exam submission, result generation or result publication was verified. M8 results notifications remain deferred until the event contract and outbound dispatch are stable.
- **Next:** add concurrency tests for exam start/submit/result publication; preflight V26 duplicate detection before any production migration; add transactional exam/result events before M8 notification wiring.


## WhatsApp M2b-1 — recipient protection for new queue records (2026-12-01)

- **Forward-only migration V48:** adds recipient HMAC and ciphertext columns, relaxes the plaintext E.164 column for new protected records, enforces a protected/plaintext-legacy pair constraint and adds a tenant/hash index. No existing message rows were backfilled, rewritten or deleted.
- **Queue service:** new enqueue records store the recipient as tenant-bound ciphertext plus fingerprint and leave `recipient_e164` NULL. Idempotency matching supports both protected new records and preserved legacy plaintext rows. Parameter encryption remains unchanged.
- **Regression coverage:** `WhatsAppMessageQueueServiceTest` ran 6/6 successfully in CI #727, covering protected recipient storage, encrypted parameter storage, protected and legacy idempotency, mismatched payload rejection, disabled settings and validation.
- **CI status:** CI #727 static/web passed and the queue tests passed, but the API job failed because the fresh-migration smoke test still expected schema version 47. Commit `92104d15` updates it to 48 and asserts the recipient-protection columns/constraint; CI #728 is queued. This submilestone is not yet marked verified.
- **Privacy limitation:** pre-existing queue records retain plaintext recipients until an explicitly approved migration strategy is developed; no backfill or deletion was performed. New outbound sending is still disabled and the dispatch worker is not yet implemented.
- **Next:** verify V48 on fresh PostgreSQL, then implement M2b-2 claim-token worker, dispatch-time policy checks, provider send API, retries/dead-letter and ambiguous-timeout handling.


## M2b-1 recipient-protection verification — CI #728 (2026-12-01)

- CI #728 passed static checks, frontend unit/build and fresh PostgreSQL API/migration suite: **205 API tests, 0 failures/errors**. V48 applied successfully on the fresh database and the migration smoke test verified recipient_hash, recipient_ciphertext and the protection constraint.
- `WhatsAppMessageQueueServiceTest` 6/6 passed; `PhaseOnePostgresMigrationTest` 1/1 passed; the full API suite passed. M2b-1 is **verified**.
- CI #728: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46564047722
- M2b-2 durable dispatch worker remains not started; new messages are protected, but legacy recipient plaintext is retained and no outbound sending is enabled.


## WhatsApp dispatch-policy mapping guard — 2026-12-01

- **Source finding:** The policy scaffold verified approved template status and parameter count but did not read the saved component-slot mapping. A tenant could receive an `ELIGIBLE` decision for an approved template whose mapping was empty or incomplete; the worker was not yet wired, so this was a policy-validation gap rather than a live-send defect.
- **Fix:** The policy now parses persisted provider component slots, requires the mapping keys to match those slots, and validates the supplied logical parameter-key set against the mapping values. Repeated component slots may map to the same logical parameter. A shared slot parser is used by template mapping save and dispatch-policy evaluation.
- **Regression coverage:** Incomplete mapping rejection, repeated slot-to-logical mapping, parameter-key mismatch, approval status, consent and tenant-scoped fingerprint lookup.
- **Verification:** CI #734 passed static checks, web unit tests/build, and the API Maven suite (**207 tests, 0 failures/errors**). `WhatsAppDispatchPolicyServiceTest` passed **7/7**, including incomplete-mapping rejection and repeated slot-to-logical-variable reuse. No local Maven/browser run was possible because the container could not resolve GitHub DNS. Dispatch-worker and live sending remain disabled.


## Communication & video — whole-module audit checkpoint (2026-12-01)

- **Scope reviewed:** conversation create/list/detail/message/read routes, participant membership and active-user checks, tenant predicates, transactional send/read/create paths, V3 schema/indexes, frontend conversation list/message loading and retry states, and video session host/participant/status routes and tests.
- **Finding — DIRECT participant cardinality:** the create endpoint accepted a `DIRECT` conversation with more than two members after the caller was added. It now rejects any `DIRECT` conversation unless the deduplicated participant set contains exactly two users (caller plus one other). Regression test asserts rejection before database reads/writes.
- **Finding — stale communication list on failure:** the frontend retained prior conversation rows after a failed list load and the shared Retry action could retry the selected message view instead of the list. List loading now clears stale rows, uses an explicit error scope, and routes Retry to the failing request. Added pure-state regression tests.
- **Video review:** host-only management, tenant scope, active-user checks, transaction boundaries and scheduled/live/ended/cancelled transition guards were source-reviewed; no new defect identified. Existing controller suite remains the verification baseline.
- **Verification status:** code/docs commit created; CI pending. Local Maven/browser execution is unavailable in this run.
- **Product limitations:** the Communication page has no conversation-creation UI and messages are fetched without pagination. These are tracked scope/performance gaps, not additional confirmed defects.


## Communication UI build correction — CI #736 (2026-12-01)
- CI #736 static checks passed and the API job was still running at this correction checkpoint. Web unit tests reported 8/8 because the newly added communication state test was not yet included in the test script; the build failed with TS7016 because the JavaScript helper lacked a declaration file.
- **Correction:** Added `communicationLoadState.d.ts` and included `communicationLoadState.test.js` in the web unit-test command. CI #737 is pending; the Communication module remains in progress until build and expanded tests pass.


## Communication test matcher correction — CI #736 (2026-12-01)

- CI #736 static checks passed, but API test compilation failed because the new no-query assertion used an invalid `JdbcTemplate.queryForObject(String,Object[])` overload. The assertion now uses the typed `queryForObject(String,Class<T>,Object...)` signature used by the controller.
- Web unit/build also exposed the missing declaration for the new helper; the declaration and test-script inclusion were committed separately. CI #738 is pending for the corrected API test and expanded web unit/build.


## Communication — CI #738 final verification (2026-12-01)

- CI #738 completed successfully on commit `888968a54828faf946896958095311a7dd33567a`: static/migration checks, API Maven suite, frontend unit tests and build all passed.
- Communication backend regression: DIRECT conversations are rejected unless the deduplicated participant set is exactly caller plus one other; rejection occurs before database reads/writes. The corrected typed `JdbcTemplate.queryForObject` assertion compiled and passed in the API suite.
- Communication frontend regression coverage: stale conversation rows are cleared on a new list request and on list failure; the scoped retry action targets the failing list/message request. Expanded frontend unit tests and build passed.
- **Verification:** CI #738 API/static/web jobs all successful. Communication fixes are verified. No live browser test or production database test was performed.
- **Remaining scope:** conversation-creation UI and message pagination remain product gaps; not defects newly confirmed in this audit.
- CI #738: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46570639794

## Next audit/implementation checkpoint

- Communication module closes with CI #738 verification.
- Next WhatsApp implementation milestone is M2b-2 durable dispatch worker; no worker or live sending is implemented yet. Continue only after source-level review of queue/schema/provider/settings/consent paths and preserve the disabled-send gate until tests verify claim fencing, dispatch-time consent/configuration/mapping revalidation, retry and ambiguous-outcome handling.


## Support — scoped error/retry audit (2026-12-01)

- **Source review:** `SupportController` list/create/status routes, tenant context and creator scoping, `support.manage` list/status authorization, ticket status transition lock, V3 ticket/ticket-message schema, V4 tenant/status index and V8 permission catalog; the controller suite contains 8 regression tests.
- **Frontend finding:** a single page error state was shared by list loading and ticket creation. The page-level Retry action always reloaded the list, so it could silently clear a failed ticket-create message without retrying the create request. List loads also retained old ticket rows in state while the request was pending/failed.
- **Correction:** list loading/failure helpers now clear rows and isolate list errors. Create errors are displayed inside the still-open dialog and remain separate from list retry; no automatic or ambiguous create retry was added because the create endpoint does not expose an idempotency contract.
- **Regression coverage:** dependency-free Node tests verify list-start clearing, failure clearing/fallback and create-error extraction. The web unit-test script includes the new tests.
- **Verification:** code and docs committed; CI verification pending. No local browser or live PostgreSQL test was performed in this remote-only cycle.
- **Limitations:** ticket-message table is present but no conversation/message API/UI was verified; no ticket-create idempotency contract was verified, so ambiguous client retries can still create duplicates. The support controller is source-reviewed, not runtime-tested here.



## WhatsApp M2b-2a provider send interface checkpoint (2026-12-01)

- Added a Cloud API template-send method to the provider abstraction and HTTP client. The client requires HTTPS, bounded request components/payload, valid phone/template/language inputs and a successful provider message ID.
- Explicit HTTP 429 and 5xx responses are classified as retryable; transport errors and unconfirmed successful responses are ambiguous and are not automatically retryable. No provider error body is copied into error text.
- Regression tests cover success/request shape, explicit rate-limit response, transport ambiguity and validation rejection. CI is pending.
- This does not implement or enable the durable worker. Queue claim fencing, dispatch-time policy/consent checks, mapping-to-components construction, rate-limit reservation, persistence/recovery and delivery status remain gated.


## Support verification — CI #46575292450 (2026-12-01)

- The Support scoped-error correction, helper tests and frontend build passed in CI #46575292450. The Support module's frontend regression fix is verified; backend source review remains 8 existing controller tests, not newly run in this cycle.

## WhatsApp M2b-2a — CI failure diagnosed

- CI #46575512633 failed during test compilation because the four new provider-send tests were appended after the test class closing brace. The compiler reported unnamed-class/preview-feature errors and missing semicolons at the appended methods.
- Correction: moved the new test methods inside `MetaWhatsAppCloudApiClientTest` and restored the final class brace. No production code or test assertions were weakened.
- **Verification:** correction committed; CI rerun pending. The API logs were reviewed to establish this exact compile-time failure.


## WhatsApp M2b-2a — second CI compile correction

- CI #46575770503 reported two Java syntax errors in the new provider-send test methods: the method declarations used `throwsException` rather than `throws Exception`.
- Corrected both declarations; test methods and assertions remain intact. CI rerun pending.


## WhatsApp M2b-2a — verified (CI #46575902795, 2026-12-01)

- The Meta template-send provider method and tests are verified. `MetaWhatsAppCloudApiClientTest` passed 12/12, including request construction/message ID confirmation, explicit 429 retry classification, ambiguous transport non-retry and invalid-request rejection.
- **CI:** static checks passed; API Maven suite 212/212; web unit tests 13/13; frontend build passed.
- The provider method is still not wired into the queue worker. No live sending, provider account, delivery, credential or idempotency verification is claimed.
- **Next milestone:** M2b-2b durable worker — claim fencing, dispatch-time policy/settings/consent/mapping revalidation, component payload builder, rate-limit reservation, guarded persistence, retry/dead-letter/recovery tests. Keep the sending gate disabled until that milestone is verified.
- CI #46575902795: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46575902795


## Reports module — full audit and regression correction (2026-12-01)

- **Whole-module coverage:** dashboard/attendance report routes and SQL; tenant-context scoping; method-level report/dashboard permissions; underlying students, invoices, leads, attendance records and attendance-session schema/indexes; frontend request wiring, loading/error/empty states and retry. The module has no dedicated service/repository layer or report-specific migration; report queries reside in `ReportsController`.
- **Finding — attendance metrics inconsistent with the attendance engine:** the per-student report counted every attendance-record row, including unmarked/open-session records, and excluded `LATE` from the numerator. The batch attendance summary treats `LATE` as attended. The report query now counts only marked attendance in closed sessions and treats `PRESENT` plus `LATE` as attended, keeping the rate denominator to marked statuses (PRESENT, ABSENT, LATE, LEAVE).
- **Finding — coupled frontend requests and missing retry/empty/loading states:** the dashboard and attendance calls were coupled by `Promise.all`; a failure in either hid both reports, and neither had a retry/empty/loading state. The page now loads independently, scopes errors and retry per report, clears stale data on retry, and presents a closed-session empty state.
- **Regression tests:** added `ReportsControllerTest` to verify tenant-scoped closed-session query semantics and permission annotations; added dependency-free web state reducer tests for independent loading, success, failure, stale clearing, response-envelope handling and safe fallbacks. The web unit-test script includes the reports tests.
- **Verification:** CI for this commit is pending. No local browser or production database was exercised. The report remains all-time (closed sessions); date-range filtering and export are not implemented.
- **Limitations:** source-level SQL and unit verification cannot establish live tenant-data behavior or browser accessibility. No migration was added.


## Reports CI #747 compile correction (2026-12-01)

- CI #747 failed during test compilation: the Reports permission-contract regression method used `Class.getMethod(...)` but did not declare/catch `NoSuchMethodException`. The production report SQL and frontend unit/build jobs were not implicated; web and static jobs passed.
- Added `throws Exception` to that test method only. The test assertions and source implementation are unchanged.
- Correction commit: `be9ec06797cc999c37c35d563d152720a9eedcf2`. Fresh API CI verification is pending; Reports remains unverified until the full run passes.


## Reports — verified by CI #748 (2026-12-01)

- The Reports attendance-query correction and independent dashboard/attendance load-state regressions were verified on commit `be9ec06797cc999c37c35d563d152720a9eedcf2` by CI run #748 (`46594411087`).
- **API:** fresh PostgreSQL 17 service; all 48 migrations validated/applied on the fresh CI database; Maven suite **214 tests, 0 failures/errors**.
- **Web:** unit tests and production build passed. **Static/migration checks:** passed.
- CI #748: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46594411087
- CI #750 verified the follow-up documentation commit `152ebc45ab7bf00b77099c3e6330a0c80b5aa4c0` (static, API, web unit and build jobs all successful): https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46594434334
- **Status:** Reports audit fix is verified. Remaining product limitations are date-range filtering/export and live-browser accessibility verification.


## WhatsApp M2b-2 claim/fencing primitive — CI pending (2026-12-01)

- Added a bounded claim primitive using `FOR UPDATE SKIP LOCKED`, due-time and five-attempt checks, and per-claim UUID tokens. The primitive is not scheduled or wired to provider dispatch.
- Result transitions are fenced by message ID, `PROCESSING` status and the claim token. A stale token cannot persist a result.
- Stale `PROCESSING` rows are dead-lettered for manual review rather than automatically resent, because provider acceptance may be ambiguous after a crash.
- PostgreSQL regression tests cover distinct claims, stale-token rejection, fenced transition, stale-claim dead-letter, due-time and attempt-limit checks. Fresh CI is pending; local execution was not available.
- **Scope limitation:** no provider send, dispatch-time policy evaluation, mapping payload construction, tenant rate-limit reservation, retry/backoff or scheduler is wired by this checkpoint. Outbound sending remains disabled.


## Finance module — source audit and WhatsApp event readiness (2026-12-01)

- **Reviewed:** Finance invoice/payment routes, tenant scoping and ResourceAccess checks; amount/date/invoice-number validation; invoice and payment row-lock paths; idempotency; receipts; V6 idempotency index and V17 invoice-number sequence; LiveFinancePage and student fee-ledger loading/error paths in Phase1Pages; and FinanceControllerTest.
- **Finding:** no new reproducible defect identified in this source checkpoint. Invoice creation validates the tenant's student/installment and publishes `finance.invoice.created`; payment verification locks the payment and invoice, rechecks the current balance, applies the payment once, issues a receipt and publishes `finance.payment.confirmed`.
- **Verification baseline:** CI #748 API suite passed **214 tests**; `FinanceControllerTest` ran **10/10**, `ReportsControllerTest` 2/2. Fresh PostgreSQL migrations to V48 also passed in that CI. Finance source review is recorded; no new finance code was changed.
- **Transactional event path:** `JdbcDomainEventPublisher` persists the events to the tenant-scoped outbox in the transaction; the existing `OutboxPublisher` publishes them. This provides a confirmed integration point for payment-confirmation automation after the WhatsApp worker is stable.
- **Not verified/implemented:** no scheduled due/overdue WhatsApp reminder event producer was found in the reviewed FinanceController path. Future reminders must re-read the invoice balance and suppress paid/changed invoices at dispatch; partial payment must use the live remaining balance. No live payment-provider/browser test was performed.


## WhatsApp M2b-2 claim/fencing primitive — verified (CI #752) (2026-12-01)

- CI #752 on commit `2dd3a30e84759db19e271c4ce3e7e61d74853353` passed all three jobs: static, web unit/build and API Maven/PostgreSQL.
- API: **217 tests, 0 failures/errors/skips**. Fresh PostgreSQL migration verification remained at V48; no migration was added.
- `WhatsAppMessageClaimPostgresTest` passed **3/3**, covering distinct claim tokens, stale-token rejection, fenced transition, stale-claim dead-letter, due time and attempt-limit checks.
- **Verified:** claim/fencing/recovery primitive only. It is not scheduled and does not send. Dispatch-time policy checks, mapped components, tenant rate reservation, Meta sending, retry/backoff and delivery persistence remain gated.
- CI #752: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46600801238


## WhatsApp M2b-2c — dispatch preflight and component payload construction (2026-12-01)

- Added a preflight service that rejects legacy plaintext-only recipient/payload records, decrypts protected data, verifies the tenant recipient fingerprint and parameter SHA-256 digest, checks the current enabled/connected tenant configuration, decrypts the provider token internally, and re-evaluates the current approved template, exact mapping and consent/revocation policy before constructing any payload.
- Added component payload construction for dynamic text HEADER/BODY slots and one dynamic URL variable per URL button. Unsupported dynamic component shapes and mismatched slot/logical-variable sets fail closed.
- Added unit regressions for header/body/button construction, mapping/parameter mismatch, protected-recipient rejection, digest mismatch, current-consent preflight and revoked-consent suppression.
- **Limitations:** this is preparation only. It is not scheduled, does not call Meta, does not reserve rate capacity, and does not persist delivery state. Live sending remains disabled. Local clone/build was blocked by DNS/network access; fresh GitHub CI is the verification gate.
- **Next:** tenant rate-limit reservation and worker orchestration with explicit provider-result persistence/retry/dead-letter rules, followed by worker integration tests and CI.


## M2b-2c CI compile correction (2026-12-01)

- CI #755 static checks and frontend unit/build passed, but API test compilation failed because the legacy-recipient test called the checked-exception digest helper without declaring `throws Exception`. The test declaration was corrected; no assertions were removed or weakened.
- **Verification:** correction committed; fresh CI pending. The API job stopped at test compilation before running the Maven suite.


## WhatsApp M2b-2c — CI #756 verified (2026-12-01)

- CI #756 on commit `63e3462cdb949ff186e4c96562c66bce5c829789` completed successfully across static checks, API Maven/PostgreSQL tests, frontend unit tests and frontend build.
- API suite: **223 tests, 0 failures/errors/skips**. `WhatsAppDispatchPreparationServiceTest` passed **6/6**; `WhatsAppMessageClaimPostgresTest` passed **3/3**.
- The preflight/payload-construction milestone is verified; the earlier test compilation defect from CI #755 was corrected without removing assertions.
- No live Meta send, worker scheduling, tenant rate reservation or delivery persistence was exercised. Sending remains disabled.
- CI #756: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46607401200

## WhatsApp preflight diagnostic redaction audit (2026-12-01)

- **Finding:** Java record-generated `PreparedDispatch.toString()` would include its bearer access token, recipient phone number and component payload. If the internal record were accidentally logged, diagnostic logging could expose credentials and personal/message data.
- **Fix:** Override `toString()` to redact token and recipient, omit component contents, and report only a component count. A regression test asserts the token, phone and component payload strings are absent.
- **Status:** code and regression test committed; CI pending. No dispatch or provider integration is enabled by this change.
- **Limitation:** redaction of this record does not replace application-wide log review or secure log configuration.


## WhatsApp M2b-2c — preflight verified and diagnostics redacted (2026-12-01)

- CI #756 verified preflight/payload construction on commit 63e3462cdb949ff186e4c96562c66bce5c829789: API **223 tests**, static checks, frontend unit tests/build passed.
- CI #757 verified the PreparedDispatch.toString() redaction change. CI #758 verified its regression test: API **224 tests, 0 failures/errors/skips**; WhatsAppDispatchPreparationServiceTest **7/7**. Static checks, frontend unit tests/build also passed.
- Generated diagnostic text no longer prints bearer token, recipient phone or component values; it reports a component count. The regression test confirms those sensitive strings are absent.
- No worker scheduling, tenant rate reservation, provider sending or delivery persistence is enabled/verified.
- CI #757: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619647276
- CI #758: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46619674842

## Homework — whole-module audit and stale submission correction (2026-12-01)

- **Scope reviewed:** Homework list/create/update/delete, batch and teacher validation, tenant-scoped assignment/submission queries, active enrollment/teacher-batch checks, grade upsert and row-lock transactions, V13/V36 schema/permission changes, controller regression tests, frontend API wiring/loading/error/dialog states, and the submission-list request lifecycle.
- **Backend checklist:** tenant context/predicates; active batch and teacher checks; active student enrollment before grading; tenant-guarded submission upsert; nonnegative score; assignment row lock for update/delete/grade; prevent moving/deleting assignments after submissions exist; homework.manage write permission; test coverage. Source review found no new backend defect in this pass.
- **Finding — stale submissions and race:** the frontend did not clear previous assignment rows when opening a new submission dialog and did not fence overlapping requests. A slower response for assignment A could overwrite the list after assignment B was selected; a failed B request could also leave A's rows visible under B's title.
- **Fix:** clear rows/errors on request start; guard response/error/finally updates with a monotonically increasing request ID; invalidate outstanding requests when the dialog closes; expose a Retry action for submission-list failures.
- **Regression coverage:** new dependency-free helper tests for start-state clearing, failure-state clearing/message extraction and stale-request rejection. Included in the web unit-test script. Fresh CI pending.
- **Limitations:** source-level audit and CI are the verification path; no local browser, live database or student portal runtime test was performed. The existing submissions route lists active students and their submission/grade state; no file-upload/student submission workflow was verified in this pass.


## Homework submission-list race — CI #767 verified (2026-12-01)

- CI #767 verified the complete branch revision across static checks, API Maven/PostgreSQL tests and web unit/build jobs. API suite **224 tests, 0 failures/errors/skips**; web unit suite **24/24**.
- The three new homework-submission state tests passed: request-start clearing, failure clearing/message extraction, and stale-request fencing.
- HomeworkPage compiled in the production web build. The fix clears stale submission rows on request start, guards overlapping response updates, invalidates a request on dialog close and exposes Retry on submission-load error.
- CI #767: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46620046200
- **Verification scope:** automated CI only; no local browser/live database runtime test was performed.


## WhatsApp M2b-2d — tenant rate-limit reservation foundation (2026-12-01)

- Added forward-only migration V49 with a tenant-scoped minute-window counter and claim-token reservation ledger. It stores throttle metadata only; no recipient or message content is copied into the new tables.
- Added `WhatsAppTenantRateLimitService`: 30 reservations per tenant per fixed 60-second window by default; bounded constructor override for integration tests; row-locked window updates; tenant-scoped duplicate-claim suppression; and a `THROTTLED` result with the next-window time. Duplicate claim tokens do not consume another reservation.
- Regression tests cover tenant isolation, duplicate claim-token reservation, throttle/next-window behavior, window reset, and concurrent reservation limits. Fresh migration smoke assertions now verify V49.
- **Status:** implementation pushed; CI pending. Local PostgreSQL/Maven tests were not run in this environment.
- **Limitations:** this is the reservation primitive only. No worker invokes it yet, and no Meta send, retry transition, scheduling, or delivery persistence is enabled. The reservation ledger has an indexed timestamp but no automatic retention job yet; operational retention must be designed before high-volume production.
- **Next:** connect claim → preflight → reservation → provider call with bounded outcome classification and fenced persistence, keeping ambiguous transport outcomes in manual review.


## Communication and Notifications — whole-module source audit (2026-12-01)

- **Scope:** CommunicationController create/list/detail/messages/read routes, NotificationController list/unread-count/read/broadcast, tenant/member/active-user checks, authorization and transaction boundaries, V3 schema/indexes, communication.send permission catalog, frontend conversation/message load fencing, send/read state, notification list/read state, empty/loading/error/retry paths.
- **Backend findings:** source review confirmed tenant-scoped conversation access, membership checks, active-user checks, direct-conversation participant cardinality, message body limits, broadcast recipient validation before inserts and transactional writes. No new backend defect was identified in this pass. The V3 schema is tenant-scoped at conversation/message/notification rows; conversation membership is enforced through the conversation ID and controller predicates.
- **Finding — stale notification list on refresh failure:** NotificationsPage retained old rows while a refresh was pending and after a failed refresh. A successful mark-read followed by a failed list refresh could display stale unread state.
- **Fix:** clear notification rows at load start and on failure, fence list requests by sequence, and display a retry/error state instead of stale data.
- **Regression tests:** dependency-free helper tests verify start-state clearing and failure-state clearing/error extraction. Web test script includes the new tests.
- **Verification:** implementation committed; CI pending. No live browser/runtime session was performed. This module audit does not implement per-recipient message-read receipts or WhatsApp inbox behavior.


## Notification list type-check correction — CI #771 (2026-12-01)

- CI #771 static checks passed and the web unit suite passed **26/26**, including both new notification-load-state tests. The web build failed only because TypeScript could not resolve a declaration for the new JavaScript state helper (TS7016).
- Added `notificationsLoadState.d.ts` matching the existing helper declaration pattern. Runtime code and assertions were not weakened.
- **Status:** correction committed; fresh CI pending. The notification stale-list fix is not considered verified until the production frontend build passes.


## Communication/Notifications stale-list fix — CI #772 verified (2026-12-01)

- CI #771 found a TypeScript declaration gap (TS7016) for the new notifications load-state helper. Static checks and the 26 web unit tests passed; the frontend build failed at type-checking. Added the helper declaration file without changing runtime behavior or weakening assertions.
- CI #772 on the correction commit passed static checks, API Maven/PostgreSQL **227 tests, 0 failures/errors/skips**, web unit tests **26/26**, and the production frontend build.
- The two new notification state tests passed; the list clears stale unread rows during refresh and on failed refresh and exposes a retry/error state.
- **Verification scope:** CI only; no browser/runtime test was performed. The communication backend/schema/authorization review remains source-level; no new backend defect was found.
- CI #772: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46628658927
## WhatsApp M2b worker orchestration — implementation checkpoint (2026-12-01)

- Added a scheduled worker behind a global send-enable gate (default false). It reaps stale claims to manual-review dead letter, claims one message, performs dispatch preflight, reserves tenant capacity, revalidates current settings/template/mapping/consent, fences ownership immediately before the provider call, and persists the result using the claim token.
- Explicit retryable non-ambiguous provider responses receive bounded backoff; ambiguous outcomes, duplicate reservations and confirmed responses without usable provider IDs are dead-lettered rather than resent. Non-retryable rejection fails; settings/consent suppression cancels.
- Rate-limit deferral now releases the claim and decrements the provider attempt counter. The reservation ledger is pruned per tenant after two minutes.
- Added worker unit regressions and PostgreSQL claim/deferral and reservation-ledger retention tests. CI verification pending; no live Meta delivery or production credentials are verified.
- **Limitations:** the queue remains unlinked to Automation rule IDs/events and lacks message cancellation UI/API. This checkpoint does not wire `SEND_WHATSAPP_TEMPLATE` into the automation engine or attendance/finance events. Sending remains default-disabled.
- **Next:** CI verification, then tenant-scoped cancellation/API controls and reliable automation-event-to-queue wiring. Avoid enabling live sending before external Meta setup, template approval and operational review.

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


## WhatsApp M2b-2e and M5 — cancellation controls and automation action integration (2026-12-01)

- **Module checklist:** tenant-scoped history query; no recipient or parameter payload in history response; permission/role grant; cancellation row-lock and allowed-state transitions; cancellation/worker claim race; migration V50; Automation Controller action-config validation; action enum and execution/snapshot/retry integration; queue idempotency key; nested event-payload mapping; frontend action configuration, history loading/error/empty/retry and cancellation states; regression tests.
- **Finding — Automation Center could create actionless rules:** the frontend submitted `actions: []`, while the backend activation guard correctly required at least one action. Added the WhatsApp template action builder so newly created rules include `SEND_WHATSAPP_TEMPLATE`, recipient payload path, template name/language and logical-variable path mapping.
- **WhatsApp automation action:** the existing Automation Execution Service now resolves only bounded nested Map paths, rejects non-scalar/invalid recipient or parameter values, and queues through the existing tenant-scoped `WhatsAppMessageQueueService`. The queue idempotency key is stable for the automation run/action order (`automation-<runId>-<order>`), so action retries do not create a second queue record for the same action. The action transaction preserves the existing run claim/ledger boundary; it does not call Meta directly.
- **Cancellation/history:** additive migration V50 adds `whatsapp.messages.manage` for institute owners/admins. A tenant-scoped history endpoint returns only status/template metadata and provider ID (no recipient or encrypted payload). Cancel is row-locked and allowed only for `PENDING_POLICY`, `QUEUED`, and `RETRY_WAIT`. `PROCESSING` is deliberately not cancelled because a provider call may already be in flight; terminal statuses are not rewritten.
- **Regression tests added:** cancellation of queued records, already-cancelled idempotency, wrong-tenant/not-found suppression, in-flight/terminal suppression and history query PII exclusion; automation nested mapping/idempotency and invalid-path rejection; controller action-config validation; frontend message history and cancel controls.
- **Status:** implementation committed; CI verification pending. No live browser, Meta delivery or production event wiring is verified yet.
- **Verification limitation:** the fresh-schema migration test was updated to assert V50 and the owner/admin message-management grants. The GitHub combined commit-status endpoint returned no status entries for the latest commit at this checkpoint; CI results therefore remain pending/unverified here.
- **Source-only structural check:** brace/parenthesis balance and public class/file naming checks passed for the changed Java main sources; brace/parenthesis balance also passed for the changed Java test files. This is not compilation or test execution.
- **Limitations:** the currently reviewed attendance/finance events are not verified to carry a normalized guardian/student phone in their payload. This action builder intentionally accepts explicit payload paths and fails closed if a path is absent. Attendance and finance producers must be enriched or mapped through a tenant-safe lookup before automations can be activated for real recipients. Due/overdue finance reminder scheduling and live-balance suppression remain separate milestones.
- **Next:** verify fresh CI for V50, cancellation/history and `SEND_WHATSAPP_TEMPLATE` action integration; then audit and wire attendance/payment event recipient resolution without exposing raw phone numbers in outbox snapshots.


## WhatsApp recipient resolution — M6 integration checkpoint (2026-12-01)

- **Source audit:** Attendance session close writes transactional outbox events for each ABSENT/LATE record with tenant, student ID, session ID, date and status; it does not place raw contact phone numbers in the event. Finance `finance.payment.confirmed` likewise includes student ID and verified payment/balance fields, not a phone. `JdbcDomainEventPublisher` writes in the domain transaction and `OutboxPublisher` publishes after durable outbox claiming/confirm handling. The automation listener is bound to the topic exchange.
- **Finding:** the WhatsApp action's previous `recipientPath`-only contract could not resolve a phone from these minimized attendance/finance event payloads without adding phone PII to outbox snapshots.
- **Implementation:** the action now supports `PAYLOAD_PATH` (backward-compatible), `STUDENT_PHONE`, and `PRIMARY_GUARDIAN_PHONE`. Student/guardian lookups are tenant-scoped, require an ACTIVE student, and require exactly one primary guardian with a phone for guardian mode; zero or multiple primary-guardian rows fail closed. No recipient phone is added to the domain event payload.
- **Template variables:** `student.name`, `student.firstName`, `student.lastName`, and `student.admissionNumber` resolve through the same tenant-scoped active-student lookup when those paths are not present in the event payload. Other mappings remain event-payload paths. The Automation Center exposes the recipient modes and student-ID path.
- **Regression coverage added:** guardian lookup and tenant predicates; student-phone lookup; missing primary guardian suppression; student variable resolution; action configuration validation for recipient mode/student-ID path.
- **Status:** verified by CI #802 (commit d2bf75c). Static checks, API suite (254/254), frontend unit tests and production build passed. No Meta delivery or live consent/provider setup is claimed.
- **Limitations/next:** no automatic attendance/payment rule is activated. Event rules still need tenant consent, approved template, policy and dispatch gate. Finance due/overdue reminders remain unimplemented and require a reliable producer with live outstanding-balance suppression, including partial-payment checks.


## V50 migration-test correction — CI #800/#801 (2026-12-01)

- CI #800 and #801 passed static checks and frontend tests/build; the API suite failed only at the fresh-schema assertion for `INSTITUTE_ADMIN` message-management grant (line 58).
- **Cause:** the fresh V2 bootstrap creates only `INSTITUTE_OWNER`; the signup service also provisions the owner role, not an `INSTITUTE_ADMIN` system role. V50 grants to `INSTITUTE_ADMIN` when present, but a fresh migration fixture does not contain that role. The owner grant is verified.
- **Correction:** removed the incorrect fresh-schema assertion. No production migration or permission code was changed; the V50 grant to an existing admin role remains conditional.
- **CI #801 recipient-resolution evidence:** the new `AutomationExecutionServiceTest` tests passed **21/21** and `AutomationControllerTest` passed **12/12**; frontend unit tests and build passed; static checks passed. API overall remained failing only at the migration-fixture assertion. CI correction pending.
- **Limitations:** no live Meta send, live database or browser test was performed. Recipient resolution remains behind the dispatch gate.


- **Recipient-format limitation:** student/guardian phone records must already be E.164 (with country code); the resolver deliberately does not guess a country or normalize local numbers.


## Finance — due/overdue reminder event producer (M7 checkpoint, 2026-12-01)

- **Scope:** tenant timezone scheduler, due-date reminder and overdue offsets (1, 3 and 7 days), invoice eligibility query, active-rule gate, transactional idempotency ledger, minimized outbox event payload, migration V51, and scheduler/event-service regression tests.
- **Implementation:** runs in each active tenant's local 09:00–09:14 window; the five-minute poll is guarded by a unique tenant/invoice/reminder-kind/date ledger. The event producer emits only when an active automation rule subscribes to the event. Due and overdue events include invoice/student identifiers, amount, paid amount, remaining balance, due date and reminder metadata; they do not include contact phone numbers.
- **Eligibility:** only active students and invoices with UNPAID/PARTIALLY_PAID status and outstanding amount are queried. Overdue offsets are deliberately limited to 1, 3 and 7 days. Partial balances are included. Invalid tenant timezones are skipped fail-closed.
- **Migration:** V51 adds the reminder ledger with tenant/invoice FK, unique idempotency constraint and reminder-offset check. It is forward-only; no existing invoice/payment data is rewritten.
- **Tests:** scheduler window/timezone and offsets; invalid timezone; active-rule gate; duplicate-ledger suppression; event payload and consistency validation.
- **Verification:** CI #804 passed static checks, the API Maven/PostgreSQL suite (**261 tests, 0 failures/errors/skips**), frontend unit tests and production build. Fresh PostgreSQL migration smoke checks verified V51. No live WhatsApp dispatch or dispatch-time balance revalidation is claimed. The next milestone must link reminder messages to invoice metadata and revalidate paid/partial balances immediately before provider dispatch, including cancellation of stale reminder events.


## Finance reminder producer — CI #804 verification (2026-12-01)

- CI #804 passed static checks, API **261/261**, frontend unit tests and production build. The fresh PostgreSQL migration smoke test verified V51.
- The tenant-local producer, due-date and 1/3/7-day overdue offsets, active-rule gate, unique ledger suppression, minimized event payload and invalid-timezone fail-closed behavior are verified by tests.
- **Not verified/implemented:** queue linkage to invoice ID, dispatch-time live-balance/date revalidation, WhatsApp delivery, live Meta credentials or approved templates.
- CI run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46669587917



## Finance reminder dispatch safety guard (2026-12-01)

- Added a fail-closed Automation Engine guard: WhatsApp template actions triggered by DUE/OVERDUE reminder payloads cannot enqueue messages until invoice-linked dispatch-time balance/date revalidation is implemented.
- The action fails permanently without queue insertion, preventing a snapshot-balance reminder from being sent if the worker gate is enabled prematurely. Other WhatsApp automation event types remain unchanged.
- Regression test verifies the finance reminder action fails before queueing and does not record action completion.
- CI #808 passed: static checks, API **262/262**, frontend unit tests and production build. CI #807 exposed a test-only JSON-string escaping defect; the test literal was corrected in #808 without changing production guard behavior.


## Finance reminder queue guard — CI #808 verified (2026-12-01)

- CI #808 passed all jobs: static checks, API **262 tests, 0 failures/errors/skips**, frontend unit tests and production build.
- Regression test confirms a DUE/OVERDUE WhatsApp automation action fails before queue insertion or action-ledger completion.
- CI #807 failed at test compilation because of escaping in the newly added test JSON string; #808 corrected that test fixture. No production assertions were weakened.
- CI run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46670256023



## Finance reminder scheduler reliability — delayed-poll catch-up (2026-12-01)

- **Finding:** the tenant-local reminder scheduler previously queried invoices only during a narrow 09:00–09:14 window. A delayed deployment, restart, or missed tick after 09:14 could suppress that day's due/offset events even though the scheduler was running later.
- **Fix:** the scheduler now polls from 09:00 until the end of the tenant-local day. The reminder-event ledger's unique tenant/invoice/kind/date key continues to prevent duplicate events during repeated polls. No reminder offsets, invoice eligibility, timezone handling or migration data were changed.
- **Regression coverage:** before-09:00 suppression remains; a delayed 11:30 tenant-local poll is now explicitly verified to emit a due reminder candidate.
- **Verification:** source and test edits committed on the audit branch; GitHub Actions verification pending. No live invoice database or WhatsApp delivery was exercised.
- **Next:** M7b remains fail-closed until queue messages carry invoice metadata and dispatch preflight revalidates tenant, invoice status, outstanding balance, due date and reminder date/offset.


## WhatsApp M7b-1 — invoice linkage foundation (2026-12-01)

- V52 adds optional invoice ID/reminder kind/date/offset fields to queue messages with a tenant-composite FK, bounded reminder-kind/offset check and lookup index. Existing queue rows are not backfilled or rewritten.
- Queue service now validates complete metadata and persists it; the fenced claim primitive returns invoice linkage for the next dispatch-preflight step.
- Added queue unit tests for metadata persistence/incomplete metadata/invalid offset and claim metadata mapping. Fresh PostgreSQL smoke checks now require V52 and the metadata constraint/index.
- **Status:** implementation pushed; CI verification pending. Automation-event payload linkage and live invoice status/balance/date revalidation remain unimplemented; the finance reminder guard still blocks queueing. No provider sending is enabled.
- **Next:** wire finance reminder payload metadata to queue action, implement dispatch-time invoice revalidation and current balance parameter refresh, then test paid/partial/stale/tenant-mismatch suppression.



## V52 constraint null-safety review (2026-12-01)

- Source review found the reminder-metadata CHECK needed explicit NOT NULL predicates for reminder kind/date/offset on the invoice-linked branch; PostgreSQL CHECK constraints accept UNKNOWN, so relying only on nullable comparisons could permit incomplete linkage.
- V52 now explicitly requires all invoice-reminder metadata fields before applying the DUE/OVERDUE offset rules. This correction is on the unmerged audit branch before CI verification or production application.
- **Status:** source correction committed; CI pending. No production/deployed migration is altered or executed by this audit.


## M7b-1 CI #824 correction — invoice claim fixture (2026-12-01)

- CI #824 static checks and frontend unit/build jobs passed; API test compilation failed before execution because `WhatsAppMessageClaimServiceTest` used `Map.of` with more than ten key/value pairs (Java's fixed overload limit).
- **Correction:** replaced that test fixture with a `LinkedHashMap` populated explicitly. This is test-fixture-only; production code and assertions were not changed or weakened.
- **Commit:** `285a93bd9454d1d157c3647b1a1ff49fe3e41aa0`. Fresh CI verification is pending.
- V52 source review also confirms the CHECK constraint explicitly requires non-null invoice linkage/reminder kind/date/offset before evaluating the offset rules. PostgreSQL CHECK constraints accept UNKNOWN, so the explicit predicates are important. This migration has not been applied to any production database.
- **Next:** verify the corrected API suite against fresh PostgreSQL; then continue M7b event-to-queue linkage and dispatch-time live invoice preflight. Finance reminders remain fail-closed.


## M7b-1 CI #830 verified and M7b-2 metadata wiring checkpoint (2026-12-01)

- CI #830 completed successfully: static checks, API/Maven/PostgreSQL tests, and frontend unit/build jobs all passed. This verifies the V52 metadata schema and corrected claim-test fixture as part of the fresh CI run; the previous CI #824 compile defect is closed.
- **M7b-2 implementation:** the Automation Execution Service now extracts validated invoice reminder metadata (invoice ID, reminder kind, reminder date and overdue offset) from finance reminder payloads and passes it into the existing invoice-linked queue request shape. A public extraction helper is covered for complete metadata, incomplete/invalid metadata, and non-finance payloads.
- **Safety boundary:** the FinanceInvoiceReminderQueueGuard remains unchanged and still blocks DUE/OVERDUE automation queueing. The new metadata extraction/wiring is not a dispatch authorization and has not been exercised through a queue insertion for finance reminders.
- **Verification status:** code/test commits f9c57692fe3e278b024af207f41ff9bf291eb88d and 88712ba01b4f4db012c1134755ddb0c384d8e4b4 are pushed; fresh CI for M7b-2 is pending. No local Maven run was possible.
- **Next:** implement live invoice preflight in the dispatch preparation layer—tenant-scoped invoice lookup, current unpaid/partial status and balance, active student, due/reminder date/offset/timezone checks, and refresh of reserved logical template variables—then add PostgreSQL regressions. Do not lift the guard until this preflight is CI-verified. No migration or live provider delivery is claimed.


## M7b-2 CI #836 verification and M7b-3 preflight implementation checkpoint (2026-12-02)

- CI #836 for commit `b4eb24d0914ff93324d4bce38a97e99e74ccc9e8` passed all three jobs: static checks, API Maven/PostgreSQL tests and frontend unit/build.
- Source audit of dispatch preparation confirmed the queued invoice metadata was available but live invoice/student/contact/date/balance eligibility and mapped-variable refresh were still absent.
- M7b-3 adds a tenant-scoped read-only dispatch preflight: current invoice and active-student lookup, status/amount/paid/balance eligibility, tenant-local reminder-date and due/overdue-offset revalidation, current student or unique primary-guardian recipient linkage, and refresh of a bounded set of invoice-derived variables. Unsupported financial-template variables fail closed.
- Preflight is wired into dispatch preparation before policy evaluation and template payload construction; existing consent/template/settings checks remain in place and are repeated by the worker's second preparation.
- Regression tests cover partial payment balance refresh, paid suppression, missing tenant-scoped invoice, stale date/offset, primary-guardian linkage and unsupported variables, plus the preparation integration ordering.
- **Status:** implementation checkpoint; fresh CI is pending. The finance queue guard is intentionally not removed, so finance reminder queueing remains blocked until verification and race/operational limitations are reviewed. No external provider send is enabled or claimed.
- **Limitations:** preflight is a snapshot check and does not hold an invoice lock across the provider call; payment can still race the final external side effect. The guard remains in place. Live provider credentials, Meta delivery and browser tests are not available.
- **Next:** CI verification of M7b-3, review test failures conservatively, then decide whether to implement a transaction/outbox synchronization strategy before lifting the queue guard.


## M7b-3 CI #837 verification (2026-12-02)

- CI #837 for commit 91f565c53f5d8a6fa79bc1c156b71c803fd4d6e1 passed all three jobs: static checks, API Maven/PostgreSQL test job, and frontend unit/build.
- The new FinanceInvoiceReminderPreflightService and dispatch-preparation integration compiled and passed the API test suite. Regression tests cover partial-payment refresh, paid suppression, missing invoice, stale date/offset, current primary-guardian linkage, unsupported variables, and refresh-before-policy ordering.
- **Verified:** code-level preflight and its integration ordering. It is still a read-only snapshot check; no PostgreSQL-backed test specifically exercises its invoice/contact SQL yet.
- **Safety boundary:** FinanceInvoiceReminderQueueGuard remains fail-closed; no finance reminder queue insertion or live provider delivery is enabled. The worker remains default-disabled.
- **Limitations:** preflight does not hold a database lock across the external provider request, so the final payment race remains possible if the guard were lifted. A synchronization design and PostgreSQL-backed tests are required before queueing is allowed.
- **Next:** M7b-4—PostgreSQL preflight regression coverage and a reviewed synchronization/outbox strategy for payment-vs-dispatch before lifting the guard.


## Finance reminder ledger/outbox atomicity audit (2026-12-02)

- **Finding:** `FinanceInvoiceReminderEventService.publishReminder` inserted the duplicate-suppression ledger row before invoking the transactional outbox publisher, but the producer method itself was not transactional. If outbox publication failed, the ledger insert could remain committed and suppress a later retry.
- **Fix:** added Spring `@Transactional` to `publishReminder`, so the reminder ledger insert and outbox publication join one transaction through the service proxy. An outbox insert failure now rolls back the ledger write.
- **Regression:** added a structural test asserting the transaction annotation on the public producer method. This is a contract test, not a PostgreSQL rollback test; CI verification and a real database failure/rollback regression remain outstanding.
- **Finance source audit:** invoice payment verification already locks the invoice row and publishes `finance.payment.confirmed` through the transactional outbox. The WhatsApp dispatch worker performs read-only preflight in a separate transaction and then calls the provider outside an invoice lock. These boundaries do not serialize a payment commit with a provider side effect.
- **Safety:** the finance reminder queue guard remains fail-closed and the WhatsApp worker remains default-disabled. No migration, data mutation, or live send was performed.
- **Next:** verify the ledger/outbox transaction fix in CI; add PostgreSQL rollback coverage; separately review an invoice-dispatch synchronization design and concurrency tests before removing the finance guard.


## CI #843 failure analysis and correction (2026-12-02)

- CI #843 API compile failed before tests ran: `FinanceInvoiceReminderEventService.java` contained a duplicate `@Transactional` import and duplicate annotation on `publishReminder`; Spring's annotation is not repeatable.
- **Correction:** removed the duplicate import and duplicate method annotation, retaining exactly one `@Transactional` on the public producer method. Commit: `2d3429725287aa3fd01e3efab95103b01d81f01f`.
- CI #843 web and static jobs passed; API compilation failed on the duplicate annotation. Fresh CI triggered by the correction is pending.
- No production behavior beyond the intended transaction boundary was changed. The finance reminder guard remains fail-closed and provider sending remains disabled.


## M7b-4 CI correction verification — run #848 (2026-12-02)

- Run #848 passed all three jobs: static checks, API Maven/PostgreSQL test job, and frontend unit/build.
- The duplicate `@Transactional` import/annotation found by CI #843 was removed in commit `2d3429725287aa3fd01e3efab95103b01d81f01f`. The existing structural transaction-contract test compiled and passed in #848.
- This confirms compilation and the current API suite, not a dedicated rollback-on-outbox-failure PostgreSQL test. That deeper test remains a follow-up.
- CI #848: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46754190367

## Attendance module source audit checkpoint (2026-12-02)

- **Scope:** controller/routes, session lifecycle, batch/class/academic resource validation, subject/teacher assignment checks, roster and summary queries, bulk marking, self-check-in authorization, fee restriction, close-session event wiring, V10 schema/index/constraint, controller regressions, and the LiveAttendancePage frontend request/state/error/retry/empty/loading flows.
- **Tenant/authorization checks:** attendance session, roster, summary, batch, enrollment and student lookups carry tenant predicates; student self-check-in delegates to `ResourceAccess.requireOwnStudent`; management writes require `attendance.manage`. Batch creation locks the batch/academic year/class eligibility rows, and marking/check-in locks the session while checking its open state.
- **Lifecycle and event wiring:** closing an OPEN session transactionally publishes `attendance.session.closed` and per-record `attendance.absent`/`attendance.late` events for active enrolled students with explicit records. No raw phone number is added to event payloads; recipient resolution remains in the WhatsApp layer.
- **Schema:** V10 defines attendance indexes, session-slot uniqueness and status constraint, plus manual restriction table. No migration was applied. No new reproducible defect was established in this source pass, so no attendance code change was made.
- **Frontend:** overlapping session-list loads are request-fenced; roster/summary loads are cancellation-fenced; errors expose retry; save/close are guarded while loading/error/saving; inactive batches/subjects are filtered. Browser/runtime testing was not available.
- **Limitations:** controller tests are mocked/structural; no fresh PostgreSQL concurrency test for attendance session create/close/bulk, no browser test, and no tenant-composite FK review for the manual restriction table beyond this source checkpoint.
- **WhatsApp checkpoint:** attendance absent/late source events and student IDs are available at session close; end-to-end action-to-queue-to-provider delivery remains unverified and default-disabled.


## M7b-4 — PostgreSQL rollback regression (implementation checkpoint, 2026-12-02)

- Added `FinanceInvoiceReminderEventRollbackPostgresTest` on the dedicated audit branch. The test runs against the isolated `PHASE1_TEST_DATABASE_URL` PostgreSQL database and applies migrations with Flyway (clean disabled).
- It exercises the actual Spring transaction annotation through an explicit class proxy and `DataSourceTransactionManager`: a simulated outbox publisher failure after the reminder-ledger insert must roll back the ledger record; a retry with `JdbcDomainEventPublisher` must then commit both the ledger record and outbox event.
- Test commit: `1aea4b2b0acf9c35294baa74927095049555962d`.
- **Verification pending:** this test has been pushed; CI is required to confirm compile, fresh PostgreSQL execution and web/static checks. No local Maven run is available in this session.
- **Race boundary remains unresolved:** this rollback test does not serialize invoice payment verification with the external WhatsApp provider side effect. Finance DUE/OVERDUE reminder queueing remains guarded and the dispatch worker remains default-disabled.
- **Next:** review a reservation/state design and its payment-verification counterpart, then add concurrency tests only after the ordering semantics and failure recovery are reviewed. Do not hold a long database transaction across the provider request without an explicit operational design.


## WhatsApp dispatch — inactive-tenant suppression (implementation checkpoint, 2026-12-02)

- **Finding:** dispatch-time policy checked tenant WhatsApp settings, template approval and consent, but did not require the owning tenant to remain ACTIVE. A background worker could therefore continue processing queued messages for a suspended/inactive tenant if its settings remained enabled/CONNECTED.
- **Fix:** the policy settings lookup now joins the tenant record and requires `status='ACTIVE'` before template/consent evaluation. Inactive tenants are denied as `TENANT_INACTIVE`; the worker maps that denial to `CANCELLED` rather than a retry/failure loop.
- **Regression tests:** policy-level suppression before template/consent lookup and worker cancellation without rate reservation or provider send.
- **Commits:** policy `59a7712319ba6c6bdef1ff737144792c296ecdc1`; policy test `f967433dde02d21ea07c28478405afabf9489e98`; worker `fc50131ec0719820264dad102f67c3d4859f0490`; worker test `33586327c1ed3ec5f06988d4a174da8384e9c746`.
- **Verification pending:** fresh CI is required; no local Maven execution or live provider send was performed.


## M7b-4 rollback test — CI verification (2026-12-02)

- CI run #855 passed all three jobs (static checks, API Maven tests against PostgreSQL 17, and frontend unit/build). The rollback regression test was part of the tested commit `1aea4b2b0acf9c35294baa74927095049555962d`.
- CI run #859 also passed all three jobs on the audit branch checkpoint.
- The rollback regression is therefore **verified in CI**: simulated publication failure rolls back the dedupe ledger, and the retry commits ledger + outbox.
- The payment-versus-provider-send synchronization race is still unresolved. Finance reminder queueing remains fail-closed and the dispatch worker remains default-disabled.


## Inactive-tenant suppression — CI fixture correction (2026-12-02)

- CI #866 static and web jobs passed; API tests failed in two `WhatsAppDispatchPreparationServiceTest` cases because their Mockito stubs still matched the pre-change policy SQL and omitted the `tenant_status` result field. The failure was test-fixture mismatch, not a production-code assertion failure.
- Updated both stubs to match the tenant-joined settings query and supply ACTIVE tenant status. Correction commit: `749a71bb622fc7999fe4a0bcfa131eecb7d6f04c`.
- Fresh API CI verification is pending. The inactive-tenant suppression fix is not yet marked verified.


## Inactive-tenant suppression — CI verification (2026-12-02)

- CI #873 and #874 passed all three jobs: static source/migration checks, API Maven/PostgreSQL tests, and frontend unit/build.
- The inactive-tenant policy and worker-cancellation regression tests are verified. The two dispatch-preparation fixture updates also passed; the earlier #866 API failure was resolved.
- Verified commits include the tenant-status policy change, cancellation mapping/tests, and fixture correction `749a71bb622fc7999fe4a0bcfa131eecb7d6f04c`.
- No live provider send was performed. Finance DUE/OVERDUE queueing remains fail-closed; payment-versus-provider-send synchronization is still unresolved.


## M7b-4 — bounded invoice-lock dispatch design (2026-12-02)

- Documented a candidate synchronization boundary in `docs/engineering/FINANCE_WHATSAPP_DISPATCH_BOUNDARY.md` (commit `82523c86f1c2a0efc82ca85495d117d0d1d28511`).
- The candidate uses a separate proxied Spring service that locks the tenant-scoped invoice row with `FOR UPDATE`, performs final preparation/claim fencing inside the transaction, and invokes the provider under the existing 10-second send timeout. `FinanceController.verifyPayment` already locks the same invoice row, establishing a per-invoice order.
- The design includes lock-timeout deferral and PostgreSQL concurrency tests for payment-first, dispatch-first, partial payment, retryable/ambiguous outcomes, claim fencing, and tenant mismatch.
- **Not implemented or verified:** no new transaction boundary or concurrency test has been committed. Finance queueing remains fail-closed/default-disabled.
- **Residual races:** consent opt-out, tenant suspension, settings disable and template changes are not serialized by this invoice-only design and remain separately outstanding.


## Automation execution and WhatsApp consent-boundary audit (2026-12-02)

### Automation module checklist

- [x] Controller tenant scoping and `automation.manage` authorization for list/create/activate/preview.
- [x] Rule, condition, action count and configuration validation; WhatsApp template action path/variable validation.
- [x] Engine operators, numeric fail-closed behavior, BETWEEN, IN/NOT_IN, and null/empty handling.
- [x] Event execution, rule depth, event idempotency, action snapshot and action ledger.
- [x] Retry/stale-claim recovery and action transaction/claim-token fencing.
- [x] WhatsApp action recipient resolution, active-student and tenant checks, idempotent queue request.
- [x] Automation UI list, create, activate, loading/error/retry and empty state source review.
- [ ] Fresh browser-level test of AutomationPage.
- [ ] PostgreSQL concurrency tests for cooldown reservation and rule execution.
- [ ] Full event-source-to-WhatsApp-delivery verification.

### Source finding: cooldown race (unfixed)

`cooldownActive` counts only prior SUCCESS runs and is checked before a new automation run is inserted. There is no transactional per-rule reservation/lock spanning the cooldown check and initial RUNNING insert. Two different event IDs arriving concurrently for the same tenant/rule can both observe no recent successful run and start actions, bypassing a non-zero cooldown. The event/rule uniqueness constraint prevents duplicate processing of the same event, but does not serialize different event IDs.

- **Status:** reproduced from source-level ordering; not yet demonstrated in a PostgreSQL concurrency test.
- **Impact:** a non-zero rule cooldown can be bypassed by concurrent distinct events.
- **Fix plan:** introduce a short transactional per-rule reservation boundary around the cooldown decision and RUNNING-run creation; include in-flight runs in the cooldown/reservation decision without holding that transaction across action execution.
- **Regression plan:** PostgreSQL two-session test with different event IDs, one rule and a non-zero cooldown; assert at most one run reservation passes. Also test zero cooldown and failed/retryable runs to preserve intended semantics.
- **Limitations:** no source change was made in this cycle because local checkout/test execution is unavailable; the repository CI is available for verification after a focused implementation.

### WhatsApp consent race boundary

The worker performs policy preparation twice, including after rate reservation, and checks claim ownership immediately before the provider call. However, the policy/consent transaction ends before the provider side effect. A revocation can therefore commit after the final consent read and before/during the external send. The double-check narrows but does not serialize this gap.

- **Status:** documented design limitation; no claim that opt-out is atomic with send.
- **Next:** consider a bounded final-send boundary that locks the tenant/recipient consent row and revalidates settings/tenant/claim before provider invocation; prove revocation-first and send-first ordering with PostgreSQL tests. Avoid holding a transaction across a network call unless bounded timeouts and operational implications are reviewed.

### Verification and limitations

- CI run #885 passed static checks, API Maven tests against PostgreSQL, and frontend unit/build.
- Source reviewed: automation controller, enum/operator/action types, condition engine, execution/retry service, AutomationPage, automation idempotency/retry migrations, WhatsApp queue, consent service/controller, policy, worker, and message claim/management paths.
- No local test run was performed in this cycle: the runtime could not resolve GitHub during clone. No source changes, migration, live send, secret change, or data mutation was made.
- Next milestone: address the cooldown reservation race with a focused source/test change, then CI; keep finance reminder sending fail-closed while payment/dispatch synchronization and consent race boundaries remain unresolved.


## Cycle 13 — Automation cooldown reservation fix (2026-12-02)

- **Finding/fix:** distinct concurrent event IDs could race the cooldown read and initial RUNNING insertion. Added a per-tenant/rule PostgreSQL advisory transaction lock around the final cooldown decision and run reservation, with a bounded five-second reservation transaction. Action execution remains outside this short reservation transaction.
- Cooldown evaluation now suppresses recent SUCCESS runs within the configured window and any currently RUNNING reservation. Failed/RETRY_WAIT runs do not create a success cooldown; a zero cooldown continues to permit multiple distinct events.
- **PostgreSQL regression coverage:** AutomationCooldownReservationPostgresTest holds the same advisory key to force two concurrent reservations to wait, then verifies a non-zero cooldown permits only one run, a zero cooldown permits both, and a failed run does not block the next event. It also verifies that a recent successful run suppresses a subsequent event.
- **Verification:** CI #889 passed all three jobs: static source/migration checks, API Maven tests against PostgreSQL, and frontend unit/build. No migration was added. The source change is commit 5521f88491905fa323fcb1812124a6f1114015e2.
- **Limitations:** local checkout/test execution remains unavailable in this runtime; CI is the verification path. Fresh browser-level AutomationPage testing remains pending. The cooldown reservation does not resolve WhatsApp consent-revocation or finance payment-versus-send races; finance due/overdue sending remains fail-closed and the worker default-disabled.
- **Next:** reverify cooldown behavior on the branch and address the bounded consent/tenant/settings final-send boundary and finance synchronization only with focused concurrency tests.


## Finance module — payment workflow source audit checkpoint (2026-12-02)

- **Scope reviewed:** tenant-scoped invoice list and summary; invoice creation validation and uniqueness; invoice-number sequence (V17); payment request idempotency; invoice locking and balance validation; pending-payment verification; receipt idempotency; payment-confirmation outbox event; finance frontend invoice/summary/pending-verification states and payment/invoice dialogs.
- **Source findings:** invoice and payment queries are tenant-scoped; invoice creation validates student/installment ownership and bounded money values; payment creation locks the invoice and checks idempotency key reuse; verification locks payment and invoice, rechecks balance, updates the invoice, issues an idempotent receipt and publishes the payment-confirmed event transactionally.
- **Outcome:** no new reproducible defect identified in this source pass. The invoice-number sequence is confirmed in V17. The reminder producer/queue guard and dispatch preflight remain fail-closed for due/overdue WhatsApp reminders.
- **Verification limitation:** FinanceController tests remain primarily mocked-JdbcTemplate tests. Dedicated PostgreSQL payment-verification concurrency coverage (duplicate verify, competing partial payments and oversubscription) and browser-level finance UI testing remain outstanding. CI #889 and documentation verification runs #891/#892 passed static, API Maven/PostgreSQL and frontend unit/build, but those runs do not establish the missing finance concurrency scenarios.
- **Next:** add focused PostgreSQL tests for concurrent payment verification and balance serialization; keep WhatsApp due/overdue dispatch disabled until the shared invoice/send boundary is reviewed and tested.


## Finance payment verification concurrency tests — CI checkpoint (2026-12-02)

- Added FinancePaymentVerificationPostgresTest using the dedicated CI PostgreSQL database and a Spring transaction proxy for the controller.
- Scenario 1: two concurrent requests verify the same pending payment; the payment balance is applied once, one receipt is issued, and one finance.payment.confirmed outbox event is persisted.
- Scenario 2: two concurrent 300.00 payments attempt to settle a 500.00 invoice; exactly one succeeds, the other remains PENDING, the invoice remains PARTIALLY_PAID with 300.00 collected, and only one receipt/outbox confirmation exists.
- CI #895/#896 exposed a test-fixture compile error (the helper call omitted the student ID); corrected in commit 060170d1c09c0db5a6e5bff29d6d8967f6928dc8 without changing production code or weakening assertions.
- **Verification:** CI #897 passed all three jobs (static, API Maven/PostgreSQL and web unit/build). PR verification #898 was in progress at this report revision. No migration or production data change was made.
- **Limitations:** these tests cover payment-verification locking and balance serialization, not the finance WhatsApp dispatch/send boundary or consent race. Finance DUE/OVERDUE reminders remain fail-closed/default-disabled; browser-level finance testing remains pending.
- **Next:** review a shared synchronization boundary for finance reminder dispatch and consent/settings revocation with focused PostgreSQL concurrency tests before lifting the reminder guard.


## Finance WhatsApp final-send synchronization — M7b-5 (2026-12-02)

- **Implementation:** Added `FinanceInvoiceReminderFinalSendService` as a separate proxied Spring transaction boundary for invoice-linked WhatsApp reminders. It applies a bounded PostgreSQL lock wait, locks the tenant-scoped invoice row with `FOR UPDATE`, locks and validates the PROCESSING message/claim token, reruns the full dispatch preparation after acquiring the invoice lock, reserves tenant rate capacity, and performs the bounded Meta request before releasing the invoice lock.
- **Worker integration:** Invoice-linked queue claims now route through the final-send boundary. Non-finance WhatsApp messages retain the existing preparation/rate-limit/claim-fence path. Paid/stale invoice and recipient-linkage policy denials are persisted as CANCELLED, not FAILED.
- **Lock contention:** The default invoice/message/rate-reservation lock wait is 2 seconds (configurable with `app.whatsapp.dispatch.finance-lock-timeout-ms`, constrained to 50–5000 ms). Lock timeout defers the fenced claim for 15 seconds and restores the attempt counter because no provider request was made. Final claim locking also checks the persisted invoice ID, reminder kind/date and overdue offset against the claimed snapshot. The final transaction is bounded to 12 seconds; the Meta HTTP request remains bounded to 10 seconds.
- **Regression coverage added:** `FinanceInvoiceReminderFinalSendPostgresTest` covers payment-lock-first suppression, dispatch-lock-first ordering against a concurrent invoice update, stale claim-token suppression, and lock-timeout fail-closed behavior. `WhatsAppDispatchWorkerFinanceTest` covers finance routing, confirmed provider-result persistence, lock-timeout deferral and paid-invoice cancellation. `WhatsAppMessageClaimPostgresTest` covers lock-contention deferral without consuming an attempt.
- **Commits:** `8109f9a88ec79a7b276be4226ca176b453634cfd` (final-send service); `46d265847b986b8e226672428077eca5e49c68fd` (fenced lock-timeout deferral); `509b3d0a70eaef898a8a259d9e498caed883b001` (worker routing); `2b006327c35adcb97acf399a73d370b555496cff` (PostgreSQL concurrency tests); `1cba629d10b73d3484abb6fe399afa6971615b32` (claim deferral regression); `d0c9143da8bd78df82f7d8ffc2a8a4090918ab53` (worker routing regressions).
- **Verification status:** Verified by CI #925 (push), #926 (PR), #927 (push including changed-invoice-linkage regression) and #928 (PR); all static, API Maven/PostgreSQL, frontend unit and production-build jobs passed. CI #919/#920 also passed after the constructor correction.
- **Safety boundary:** The finance DUE/OVERDUE queue guard remains fail-closed and `app.whatsapp.dispatch.enabled` remains false by default. No migration or production configuration change was made. No live Meta request or delivery is claimed.
- **Limitations:** This boundary serializes invoice payment updates with the final provider request only. Consent revocation, tenant suspension, WhatsApp settings disable, template changes and student/guardian contact-linkage changes are not yet locked with the send. The external HTTP call holds a database transaction and invoice lock for at most the configured client request timeout; load/connection-pool behavior must be reviewed before any operational enablement. Ambiguous provider outcomes remain dead-lettered, never automatically retried.
- **Next:** Verify the PostgreSQL tests in CI; then design/test the final-send synchronization for consent, tenant/settings and template state. Keep finance queueing blocked until all required policy races and operational limits are verified.


### M7b-5 CI correction checkpoint

- Initial CI runs #911/#912 failed at Java compilation because the Spring-injected constructor and test constructor had identical parameter signatures, causing a duplicate-constructor/recursive-delegation error. No tests executed in those runs.
- Corrected by keeping one public constructor with the configurable lock-timeout parameter; tests instantiate that same constructor directly. No production behavior or test assertions were weakened.
- **Correction commit:** `de258f2d99892068438648d6f515907d5065c7cf`.
- **Verification:** CI #919 and #920 passed all three jobs on the corrected implementation. Subsequent hardening and regression tests passed in #925–#928.


### Finance payment-confirmation scope boundary

- Source audit confirms `finance.payment.confirmed` publishes invoice ID, student ID, payment amount, paid amount, remaining balance and invoice status.
- The current WhatsApp queue helper attaches V52 invoice linkage only for payloads containing DUE/OVERDUE `reminderKind`; payment-confirmation events do not enter the M7b invoice-locked final-send path.
- Payment-confirmation WhatsApp messages therefore remain **source-event-ready only**. Live invoice/payment/receipt revalidation and a dedicated message linkage contract are not implemented or verified. Do not describe payment confirmations as covered by M7b-5.


## Finance WhatsApp consent serialization — M7b-6a (2026-12-02)

- **Finding addressed for invoice-linked finance reminders:** the final preflight consent read previously ended before the provider call, allowing an opt-out transaction to commit in that gap.
- **Implementation:** `WhatsAppConsentService.optIn/optOut` and `FinanceInvoiceReminderFinalSendService` now acquire the same tenant + recipient-hash PostgreSQL transaction advisory lock. The final-send service acquires it after the invoice and fenced message locks and before fresh policy/preflight evaluation. An opt-out that commits first is observed as REVOKED; if a bounded finance send owns the lock first, opt-out waits and commits after that in-flight request.
- **Regression coverage:** `FinanceInvoiceReminderFinalSendPostgresTest` now tests opt-out-first suppression and opt-out waiting for an in-flight provider request. Existing finance payment/dispatch, claim, metadata and lock-timeout tests remain in the same PostgreSQL suite.
- **Commits:** `44e7ffdd1293bc2575a0c1b321a9a4665932fc03` (consent writer lock); `f52c10f5ecf85262836cd2f231d295d3355bbe2e` (final-send recipient lock); `3c63fdf39a837715ab44ca437d335ee4be513c41` (PostgreSQL opt-out concurrency tests); `eec4e502b8ea790e57d840027e40928288bac21d` (missing test Map import correction).
- **Verification:** CI #941/#942 passed for the lock implementation; CI #945/#946 passed all static, API Maven/PostgreSQL, frontend unit and production-build jobs including the opt-out concurrency tests. CI #943/#944 initially failed test compilation because the new test omitted `java.util.Map`; the import was added in `eec4e50` and the fresh runs passed.
- **Scope limitation:** This lock currently protects invoice-linked finance reminder sends only. Non-finance WhatsApp actions still use the older worker path and do not hold the shared consent lock across the provider request. Do not claim global opt-out serialization yet.
- **Remaining races:** tenant suspension, settings disable, template pause/rejection/mapping changes and student/guardian contact-linkage changes remain outside the final-send lock boundary.
- **Safety:** finance reminder queueing remains blocked by `FinanceInvoiceReminderQueueGuard`; dispatch remains default-disabled. No migration, secret change or live Meta send occurred.
- **Next:** generalize the shared final-send boundary to all WhatsApp message types, then lock tenant/settings/template state in deterministic order and add PostgreSQL races for those state changes.

## M7b-6b — shared final-send boundary for all WhatsApp messages (implementation checkpoint, 2026-12-02)

**Status: In progress; do not enable dispatch.**

- The production-injected WhatsAppDispatchWorker now routes both invoice-linked and non-finance claims through the shared proxied FinanceInvoiceReminderFinalSendService.sendAny boundary. The package-private compatibility constructor remains only for focused legacy non-finance unit tests; finance claims fail closed if the boundary is unavailable.
- Final-send lock order: tenant row FOR SHARE (must be ACTIVE), tenant WhatsApp settings row FOR SHARE (enabled + CONNECTED), exact tenant/template/language row FOR SHARE (APPROVED), tenant + recipient-hash transaction advisory lock (same key used by consent opt-in/opt-out), optional tenant-scoped invoice FOR UPDATE, then the PROCESSING message row FOR UPDATE with claim-token and null-safe invoice/reminder metadata matching.
- Row-level shared locks allow concurrent sends while blocking tenant suspension, settings changes and local template/mapping changes until the bounded provider request completes. WhatsAppSettingsService.save/testConnection reads the settings row FOR UPDATE; template registration/mapping and provider-status persistence lock template rows FOR UPDATE.
- Provider template-list HTTP fetch intentionally remains outside database locks/transactions (up to five pages); the subsequent syncFromProvider transaction locks existing template rows in stable name/language order before applying provider status. A Meta-side status change that occurs before the next sync cannot be atomically coordinated by the local database and remains a freshness limitation.
- Lock contention at any final-send state lock is converted to RETRY_WAIT for 15 seconds with the attempt counter restored and FINAL_SEND_LOCK_TIMEOUT; no provider request or rate reservation occurs after a lock timeout. Lock timeout defaults to 2 seconds, is bounded 50–5000 ms, and now accepts app.whatsapp.dispatch.final-send-lock-timeout-ms with the previous finance-specific property as a compatibility fallback. The final-send transaction timeout is 16 seconds; the Meta send request timeout remains 10 seconds.
- PostgreSQL regression coverage added for non-finance opt-out waiting for an in-flight send, inactive-tenant suppression, settings-disabled suppression, paused-template suppression, settings-disable waiting, template-pause waiting, and tenant-suspension waiting. Existing finance payment-first/dispatch-first, invoice-linkage, claim-fence, lock-timeout and finance-consent tests remain.
- Worker regression coverage verifies non-finance claims route through the same final-send service and lock contention uses the generalized no-attempt deferral.
- Commits: 372c8255deb1180eecab2a5dc95824bc21137d48 (shared boundary); 78a2d71a70fb53b4b8307f1a0814b6617d6daa5e (generic deferral); 24248460db38ef1d81c26cedf5b64414ce0fbc84 (worker routing); 07b3452016aa462c3a0b248daf3c25bcdd6b7a1c (settings locks); b214f9855e91d6561bebf860b245c32988d0cdad (template locks); 3658a7771d7e9eff13ce38ddd0b35af5585f08a9 (template-sync write serialization); 26cbca4fed65e4a5aa5d490a0abdf4dd5833a8eb and e029895980195c4d0fe4df01ab04d25e092c580c (PostgreSQL regressions); e084f8df4c048fa603084fab97b425c474884771 and c3b06c3ca78433830c69fcf192c45a67b99e3d7f (worker tests); 238fa04f60cf5d4bfdf732a1dcc23565629bf0f7 (generic denial/deferral codes); 6b7273e7a64e4785d12721a42dcc8468f0c83f01 (kept provider template fetch outside DB locks); a7bb5fdd92c9f6d2b791e1fffffe9a9b1cf40eb9 (16-second transaction budget and generic lock-timeout property).
- Verification: CI #969 was created for the initial shared-boundary/test checkpoint; static checks passed while API PostgreSQL and web jobs were still running. The later timeout-budget and provider-fetch lock-scope commits require a fresh CI result; no pass is claimed yet.
- Remaining limitations: non-finance recipient owner/contact-linkage changes are not locked/revalidated against the current student/guardian relationship; provider-side Meta approval can change before the next template sync; external HTTP still runs inside a bounded database transaction and requires realistic connection-pool/load assessment. Ambiguous provider outcomes remain dead-letter/manual-review, never automatic retry.
- Safety: finance DUE/OVERDUE queue guard remains fail-closed; app.whatsapp.dispatch.enabled remains false by default. Payment-confirmation WhatsApp linkage/preflight is still not implemented. No migration, secret change, production data mutation or live Meta send occurred.
- Next: verify a fresh CI run for the final code head; add a tenant/contact-linkage ownership contract for attendance and other non-finance messages; separately implement payment-confirmation invoice/payment/receipt linkage; keep the finance guard closed until those paths and the complete concurrency matrix pass.

### M7b-6b CI correction checkpoint

- CI #969/#970 and the subsequent #971/#972 API jobs failed on one stale PostgreSQL test expectation in WhatsAppMessageClaimPostgresTest: the generalized deferral now stores FINAL_SEND_LOCK_TIMEOUT, while the old finance-specific assertion still expected FINANCE_INVOICE_LOCK_TIMEOUT. The API suite ran 303 tests; this was the only reported failure. Static and frontend jobs passed.
- Updated the regression assertion and renamed the test to reflect the generalized final-send boundary. No production code or assertions were weakened.
- Correction commit: 140ffca42243bec78069102a66860c1804d09421.

## Scheduled audit checkpoint — 2026-12-05 05:37 IST

### Surefire discovery enabled, but fresh-container migration test is still skipped in CI

- **Branch:** `audit/continuous-bugfix-loop-2026-11`, based on `feat/phase-1-auth-access`. Branch refs were rechecked; no merge or base update.
- **Surefire discovery change:** commit `16a80838db605bdc9b6cebda3cbe5f33e14ebe9d` adds `**/*IT.java` while preserving the four default Surefire patterns. The class is now discovered by `mvn -B test`.
- **Exact push run:** #1725 (`47450341324`) completed successfully, all four jobs green. API log explicitly reports `Running com.projexa.coaching.auth.PhaseOnePostgresMigrationIT`.
- **Important limitation:** that test result is `Tests run: 1, Failures: 0, Errors: 0, Skipped: 1`, not an executed migration. Testcontainers could not connect to Docker: its client requested API 1.32 while the runner daemon requires at least 1.40. The test's `disabledWithoutDocker=true` guard skipped it. Therefore fresh-container migration verification remains **blocked**, even though Maven and the overall API job passed. Do not report the test as passed.
- **Other CI:** push #1725's static, API, web (unit/E2E/build), and authenticated browser tenant-isolation jobs all passed. PR run #1726 had API, web and static jobs pass, but its authenticated browser job failed because Maven Central returned HTTP 429 while resolving Spring Boot parent POM 3.5.6 (`Too Many Requests`); this is an external dependency-rate-limit failure, not an application assertion. Failed jobs were re-run via GitHub Actions; result is pending.
- **Attendance:** the API suite reports `AttendanceControllerTest` (13 tests), but these are controller-level tests and do not prove the two stream lock orderings. No Attendance PostgreSQL lock-order implementation was made in this run; the two independent-transaction scenarios remain open.
- **Finance:** mounted React component race coverage remains outstanding; existing request-sequence helper tests do not close that gap.
- **WhatsApp:** M7b-21b remains blocked on authoritative Meta account lifecycle semantics/fixtures. Do not infer restriction expiry or reinstatement from V61 throughput metadata. No speculative migration or account-state parser added; dispatch remains default-disabled.
- **Next:** fix the CI Testcontainers Docker API compatibility at the runner/test dependency boundary only after confirming the supported Docker-java/Testcontainers API configuration from the exact workflow and dependency tree; then require the migration test result to be non-skipped. Follow with Attendance's deterministic PostgreSQL lock-order tests and Finance mounted-component tests.
- **Scope:** remote GitHub branch/source/Actions inspection and CI retry only. No local checkout access, production database, live Meta request, secret modification, production migration, worker activation, merge, data deletion or destructive operation.
- No base-branch mutation, destructive migration, data deletion or secret alteration.


## Scheduled engineering checkpoint — 2026-12-05 06:34 IST

### Fresh PostgreSQL migration integration test: CI no longer depends on Testcontainers Docker API negotiation

- **Evidence:** Push CI #1725 API log reported Testcontainers 1.21.3, runner Docker daemon API 1.54, but the Testcontainers Docker client negotiated API 1.32 and received HTTP 400 (minimum server API 1.40). The class was discovered but skipped (Tests run: 1, Skipped: 1). The earlier report correctly did not count this as a migration pass.
- **Root cause boundary:** The failure is in the Testcontainers-to-runner Docker API negotiation, not in Flyway or a migration assertion. The API workflow already provisions a disposable PostgreSQL service for its ordinary integration tests.
- **Conservative fix:** Added a second isolated PostgreSQL 17 service (postgres-migration) to the API CI job on host port 5433 with a fresh database projexa_phase1_migration. Added dedicated PHASE1_MIGRATION_TEST_DATABASE_URL, username and password environment variables. The migration IT now prefers that explicit CI database and executes Flyway directly against it; when the variable is absent, it retains a local Testcontainers fallback. The Testcontainers JUnit extension/disabled-without-Docker annotation was removed so CI cannot silently skip this migration test before it reads the configured service URL. The test still has cleanDisabled(true) and does not clean or drop any database.
- **Commits:** dd922f22226c53cfb8d4f43c2d112f8ff2a2d06c (isolated CI PostgreSQL service and environment); 6938d8b9cd1b5f13adbe3953aa7b8859691eb083 (migration test uses dedicated service, local Testcontainers fallback).
- **Verification status:** Both changed files were re-fetched from the audit branch and confirmed to contain the dedicated service and test URL wiring. No workflow run had appeared for the test commit at checkpoint time. Therefore this is implemented, awaiting CI, not yet a verified migration pass. Acceptance requires PhaseOnePostgresMigrationIT to report exactly one test with zero failures/errors/skips and the API job to pass.
- **Safety:** The additional database is an ephemeral GitHub Actions service, separate from the API job's existing PostgreSQL service. No persistent or production database is addressed. No migration is run against user/production data; only Flyway forward migrations run against the fresh disposable CI database.
- **Next:** Inspect the exact CI job log and require the IT to execute with zero skips. If the dedicated service fails readiness or migration, diagnose that specific failure; do not restore the previous skip guard or weaken schema assertions.

### Other module gates rechecked

- **Attendance:** Existing AttendanceControllerTest has 13 controller tests, but they do not prove the two competing PostgreSQL stream/session lock orderings. The dedicated deterministic two-transaction tests remain open; no lock behavior is claimed verified by controller tests.
- **Finance:** Existing deferred request-sequencing utility tests are not mounted React component tests. Invoice, summary and pending-payment refresh ordering plus unmount behavior remain open.
- **WhatsApp:** The latest source audit already records M7b-6b shared final-send serialization and its limitations. The separate V62 Meta account lifecycle/restriction contract is not evidenced by authoritative fixtures in this checkpoint. Keep account restriction handling blocked rather than infer it from phone throughput signals; worker remains default-disabled.
- **Branch integrity:** All writes target audit/continuous-bugfix-loop-2026-11; base feat/phase-1-auth-access is untouched. No merge, destructive migration, data deletion, secret change, production send or worker activation.


## Scheduled engineering checkpoint — 2026-12-05 08:20 IST

### Fresh PostgreSQL migration integration test — verified

- **Exact branch head tested:** `0d47c8b90113c6a26e957ae3e5e6199826c29d89`; PR #10 remains open, draft and unmerged. Comparison against `feat/phase-1-auth-access`: 977 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- **Push CI:** run #1731 (run ID 47459058054) completed successfully across all four jobs: static, API, web (unit/E2E/build), and backend-authenticated browser tenant isolation.
- **PR CI:** run #1732 (run ID 47459064881) completed successfully across all four jobs.
- **Critical exact API-log evidence:** Maven reports `Running com.projexa.coaching.auth.PhaseOnePostgresMigrationIT`; the test connects to `jdbc:postgresql://localhost:5433/projexa_phase1_migration` (PostgreSQL 17.12); Flyway validates 61 migrations; the IT reports `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`. The overall API suite reports 475 tests, 0 failures, 0 errors, 0 skipped, and BUILD SUCCESS. This closes the previously open Testcontainers/Docker API and Surefire-discovery gate for CI.
- **Workflow service isolation:** the dedicated `postgres-migration` service is separate from the ordinary API integration database. The test uses the explicit migration-test URL in CI and retains Testcontainers as a local fallback. Flyway is configured with `cleanDisabled(true)`; no clean/drop is performed.
- **Authenticated browser job:** the backend-authenticated browser job initialized PostgreSQL, Redis and RabbitMQ, started the real API, seeded disposable tenants, and completed its Playwright checks successfully. Web unit, E2E and production build steps also passed.
- **Attendance:** current API output still shows 13 `AttendanceControllerTest` tests, which do not establish the two stream-deactivation/session-creation PostgreSQL lock orderings. Both deterministic two-transaction scenarios remain open; no concurrency pass is claimed.
- **Finance:** mounted React component-level race tests remain open. The current helper tests do not prove invoice/summary/pending-payment component request ordering and unmount behavior.
- **WhatsApp:** existing M7b-6b shared final-send source checkpoint and its limits remain as recorded. Account restriction semantics remain blocked pending authoritative Meta lifecycle payload/fixture evidence; V61 phone throughput is not account restriction state. Dispatch remains default-disabled.
- **Limitations:** verification is from remote GitHub Actions logs; no local checkout/browser session was accessed. No live Meta credentials, approved production templates, production migration or message delivery is claimed.
- **Safety:** no merge, base-branch update, production database access, destructive migration, data deletion, secret modification, live provider request or worker activation.
- **Next:** implement deterministic PostgreSQL Attendance lock-order tests as the next focused module milestone; then add Finance mounted-component race tests. Continue WhatsApp account lifecycle work only after the authoritative provider contract is evidenced.

## Scheduled engineering checkpoint — 2026-12-05 08:52 IST

### Reverification after the fresh PostgreSQL migration milestone

- **Branch comparison:** `audit/continuous-bugfix-loop-2026-11` remains 978 commits ahead and 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR #10 is open, draft and unmerged.
- **Migration CI recheck:** documentation push run #1736 (run ID 47469974902) completed successfully. This is a documentation-only checkpoint after the already verified application head; it does not replace the exact application CI evidence recorded in the 08:20 section.
- **Migration gate remains closed as verified:** the exact application head tested in push/PR #1731/#1732 ran `PhaseOnePostgresMigrationIT` against isolated PostgreSQL 17.12; Flyway validated 61 migrations; 1 test, 0 failures, 0 errors, 0 skipped. Overall API suite: 475 tests, 0 failures/errors/skips. No new migration was added in this checkpoint.

### Attendance — interconnected source re-review

- Re-fetched and reviewed `AttendanceController`, `AttendanceControllerTest`, `StreamService`, `StreamRepository` and the Attendance source-audit section together.
- Confirmed tenant predicates on session/batch/enrollment/student access; management endpoints require `attendance.manage`; self check-in delegates student ownership to `ResourceAccess.requireOwnStudent`; active student/enrollment checks precede writes; session row locking serializes close, bulk marking and self check-in; create-session locks batch/academic year/class and separately locks the nullable stream row; StreamService update/deactivate uses a tenant-scoped pessimistic write lock.
- Close-session status transition is conditional on OPEN and publishes the session-closed plus explicit ABSENT/LATE record events through the existing DomainEventPublisher within the transaction. No phone number is included in those event payloads.
- The 13 existing AttendanceControllerTest cases are mocked/structural. They do not prove PostgreSQL stream/session lock ordering. The existing StreamServiceTest likewise verifies repository method use with Mockito, not actual row-lock blocking.
- **No new reproducible application defect was established in this source-only pass.** No speculative Attendance code or migration was added. The two real PostgreSQL lock-order tests remain a coverage improvement, not evidence that the current lock implementation is defective.
- **Frontend limitation:** the web package currently has no React DOM/component testing library; its unit command runs Node's built-in `node:test` against pure state/request helpers. Finance mounted-component race behavior therefore remains unverified. Do not add a framework dependency without reviewing compatibility and CI impact.

### WhatsApp scope recheck

- PR #10's current implementation record identifies M7b-21a phone-number throughput routing as verified, including V61 uniqueness, HMAC fingerprinting, idempotency and stale/conflicting timestamp handling.
- M7b-21b account restrictions / disabled or reinstated WABA lifecycle / partner-app installation and offboarding remain the next unverified contract area. Do not infer account restriction semantics from V61 throughput tiers.
- Shared final-send M7b-6b is an implementation checkpoint with documented limits: recipient owner/contact-linkage changes are not yet locked/revalidated for every non-finance message; provider-side template approval can change before sync; external provider HTTP occurs inside a bounded transaction; payment-confirmation invoice/payment/receipt linkage is not implemented.
- WhatsApp dispatch, finance DUE/OVERDUE queueing and homework reminder gates remain default-disabled/fail-closed as previously documented. No live Meta request, production migration or delivery is claimed.

### Next actions

1. Add deterministic PostgreSQL Attendance tests only after fixture setup is derived from the exact V10 schema and transaction wiring; cover both stream-deactivation-first and session-create-first outcomes using independent transactions and barriers, not sleeps as the sole synchronization.
2. Select and pin a compatible React component test harness, then test Finance invoice/summary/pending-payment request ordering, stale failures, loading ownership and unmount behavior.
3. Obtain authoritative Meta account lifecycle payload contracts/fixtures before designing V62; then implement account restriction state and final-send enforcement with replay/idempotency and tenant ownership tests.
4. Re-run full static, API/PostgreSQL, frontend, Playwright, production build and backend-authenticated browser CI on each resulting code head.

### Scope and safety

Remote GitHub source/branch/CI inspection only. No local checkout or uncommitted local work was accessed. No base-branch mutation, merge, destructive migration, production database access, data deletion, secret modification, live provider request or worker activation.


## Scheduled engineering checkpoint — 2026-12-05 09:36 IST

### Branch and PR state revalidated

- Compared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: **979 commits ahead, 0 behind**; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- PR #10 remains open and draft. No merge or base-branch mutation.
- Reconciled the latest PR implementation summary with this file's older historical V62 notes: M7b-21a phone-number throughput routing is reported verified by PR #10's latest implementation record; M7b-21b account restrictions remain the next unverified milestone. V61 throughput remains strictly separate from account restriction state.

### M7b-21b — provider contract evidence review

- Rechecked the existing V61 boundary and shared callback contract. The shared webhook currently handles verified message/template/phone-quality fields; account lifecycle fields are not yet durably ingested. Final-send must not assume account state from throughput metadata.
- Reviewed Meta's official WhatsApp Business Platform Postman collection for webhook envelope fields and account update examples. It documents the WABA `account_update` envelope and `ban_info.waba_ban_state` examples including `FLAGGED`, `DISABLE` and `REINSTATE`. Reference: https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components
- Reviewed the current account_update reference mirror, which documents partner installation/uninstallation, account deletion, policy violations and partner business-verification events. It is useful for discovery but is not itself a Meta-owned specification: https://github.com/kapso-meta-docs/documentation/blob/main/documentation/whatsapp/webhooks/reference/account_update.mdx
- Secondary provider documentation shows `restriction_info[]` examples with restriction types and expiration timestamps, but those examples are not sufficient to establish the exact Meta-owned contract for every current event/version: https://partner-docs.gupshup.io/docs/events
- **Decision:** do not add V62 schema/parser/final-send behavior in this pass. Officially surfaced evidence is adequate to recognize some account lifecycle concepts, but not sufficient to safely normalize every restriction capability, expiry/effective timing, alert discriminator or partner ownership mapping. Do not treat secondary provider examples as authoritative Meta fixtures.
- Required acceptance evidence before implementation: Meta-owned current payload examples or signed callbacks from a Meta-controlled test WABA for each supported account event; explicit WABA/phone scope; event timestamp/order semantics; restriction capability and expiration semantics; scheduled versus effective disable; partner app installation/offboarding ownership mapping. Unknown or incomplete events must fail closed and must never enable dispatch.
- No V62 migration, parser, production code, secret, provider request or worker setting changed in this contract-review checkpoint. Outbound dispatch remains default-disabled.

### Attendance and Finance coverage gates

- Attendance source and tests remain reviewed; current controller/Mockito coverage does not prove the two independent-PostgreSQL-transaction lock orderings for stream deactivation versus session creation. No new reproducible defect was established by the current source review; the concurrency test gap remains open.
- Finance's existing request-sequencing helper tests do not establish mounted React component lifecycle behavior. Invoice, summary and pending-payment request ordering, stale failures, loading ownership and unmount remain open. Component test-harness selection requires a compatibility review before adding dependencies.
- No new application fix is claimed in this checkpoint. Avoid changing already-correct locking code without a deterministic failing reproduction.

### Next milestone

1. Obtain Meta-owned account lifecycle fixtures and complete the V62 field/semantics matrix.
2. Only then implement a separate forward-only WABA/phone account-event ledger, idempotency/order/conflict handling and capability-aware final-send enforcement with PostgreSQL concurrency tests.
3. Add Attendance's two deterministic PostgreSQL lock-order tests and Finance mounted-component race tests as separate focused changes.
4. Run static, API/PostgreSQL, frontend, Playwright and backend-authenticated browser CI on each application-code head.

### Safety

Remote GitHub inspection and documentation update only. No local checkout or uncommitted local changes were accessed. No merge, destructive migration, production database access, data deletion, secret alteration, live Meta request or worker activation.


## Scheduled engineering checkpoint — 2026-12-05 10:58 IST

### State reconciliation and next-step decision

- Re-fetched this audit document from `audit/continuous-bugfix-loop-2026-11`. The latest dated engineering entry in the file is 09:36 IST; this checkpoint adds no claim that subsequent application work or CI occurred without evidence.
- The fresh PostgreSQL migration gate remains verified by the exact application-head evidence recorded at 08:20 IST: `PhaseOnePostgresMigrationIT` executed against the isolated PostgreSQL 17.12 CI service, Flyway validated 61 migrations, and the test reported 1 run / 0 failures / 0 errors / 0 skipped. Push/PR runs #1731/#1732 passed all four jobs. The later 08:52 and 09:36 entries were documentation/source-review checkpoints, not new application test runs.
- Attendance remains a test-coverage gap, not a confirmed production defect: existing controller and Mockito tests do not demonstrate the two real PostgreSQL transaction orderings (stream deactivation first; session creation first). Do not modify locking logic without a deterministic reproduction. Next implementation must use independent transactions and explicit barriers/latches; avoid sleep-only synchronization.
- Finance mounted-component race tests remain open. Before adding a React DOM harness, inspect the exact Vite/React/Node versions and lockfile compatibility, keep the dependency test-only, and test invoice, summary and pending-payment response ordering, stale errors, loading ownership and unmount cancellation.
- WhatsApp: the latest implementation record identifies M7b-21a phone throughput routing as verified; M7b-21b account lifecycle/restriction ingestion remains blocked on authoritative Meta-owned current payload fixtures or signed callbacks from a Meta-controlled test WABA. Do not infer restriction scope, expiry, scheduled/effective disable or reinstatement from throughput metadata or secondary-provider examples. Existing dispatch and queue gates remain default-disabled/fail-closed. No V62 schema/parser was added.
- The broad module audit roadmap remains tracked in this file. This checkpoint did not claim that every module has been re-audited in this run; no new source-level reproducible defect was established from the available evidence.
- **Scope:** remote GitHub branch/documentation inspection. No local checkout or local uncommitted changes were accessible. No application code, migration, dependency, secret, production data, worker setting or base branch changed. No merge, data deletion, destructive migration or live Meta request occurred.

### Next focused implementation sequence

1. Inspect exact Attendance test fixtures and schema dependencies; add two deterministic PostgreSQL lock-order integration tests in a separate application commit.
2. Review frontend package/lockfile and select the smallest compatible React DOM test harness; add Finance mounted-component race tests in a separate commit.
3. Request/obtain authoritative Meta lifecycle fixtures; only then design V62 account-event persistence, replay/order handling and capability-aware final-send checks.
4. Run the full CI matrix on each application commit and record executed-versus-skipped test counts explicitly.


## Scheduled engineering checkpoint — 2026-12-05 13:18 IST

### Branch, PR and CI re-verification

- Compared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: **982 commits ahead, 0 behind**; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- PR #10 remains open, draft and unmerged. Its head is `19024e7b438b0c1d83bb357fbdbba632bcce33ba`; base remains unchanged.
- Rechecked workflow run #1742 (run ID 47484026965): all four jobs completed successfully — API, static checks, web (unit, Playwright and production build), and backend-authenticated browser tenant isolation.
- Inspected the API job log directly. `PhaseOnePostgresMigrationIT` executed against the isolated `projexa_phase1_migration` PostgreSQL 17.12 service; Flyway validated 61 migrations; the IT reported 1 run / 0 failures / 0 errors / 0 skipped. The complete API suite reported 475 tests / 0 failures / 0 errors / 0 skipped and `BUILD SUCCESS`.
- This is a re-verification of the current PR head's CI, not a new application-code change. No CI success is inferred from a queued status or summary alone.

### Attendance source re-check — exact integration points

- Re-fetched `StreamRepository.java`, `StreamService.java`, `StreamServiceTest.java`, `AttendanceController.java` and `AttendanceControllerTest.java` from the audit branch.
- Confirmed stream update/deactivation calls `findByIdAndTenantIdForUpdate`, implemented as a tenant-qualified JPA pessimistic write lock.
- Confirmed attendance session creation locks the active batch/academic-year/class row, then reads and locks the batch's stream row with an active predicate. The existing controller test asserts those SQL fragments and ordering.
- Confirmed the current stream service tests are Mockito tests and the attendance controller tests mock JdbcTemplate. They do not create independent PostgreSQL transactions or prove blocking/commit ordering.
- No defect was demonstrated by these source assertions alone. Changing lock code without a failing PostgreSQL reproduction would be unsafe. The two concurrency scenarios remain open as missing regression coverage: (1) deactivation commits first, then session creation rejects; (2) session creation holds the stream lock first, then deactivation blocks and completes only after the session transaction resolves.

### Finance frontend harness review

- Re-fetched `apps/web/package.json`: React/React DOM 18.3.1, Vite 7.1.9, TypeScript 5.9.3, Playwright 1.65.1; unit tests use Node's built-in `node:test`. No React DOM mounting/testing library is declared.
- Do not treat pure request-sequence helper tests as mounted component coverage. Finance invoice, summary and pending-payment request ordering, stale success/error suppression, loading ownership, retry and unmount behavior remain unverified at component level.
- No dependency was added in this checkpoint: lockfile/Node compatibility and the smallest test-only DOM harness still need a focused review.

### WhatsApp roadmap boundary

- Current PR implementation record continues to identify M7b-20 template quality/category and M7b-21a phone throughput routing as verified; M7b-21b account restrictions remain blocked on authoritative current Meta-owned payload fixtures or signed callbacks from a Meta-controlled test WABA.
- V61 throughput remains informational and is not account restriction state. Do not infer capability scope, expiry, scheduled/effective disable, reinstatement or partner offboarding semantics from throughput or secondary-provider examples.
- Existing shared final-send limitations remain open: complete non-finance recipient owner/contact revalidation, provider approval freshness at send time, external provider HTTP inside a bounded transaction, and payment-confirmation invoice/payment/receipt linkage.
- Dispatch remains default-disabled; finance DUE/OVERDUE and homework reminder gates remain fail-closed/default-disabled. No live Meta delivery or production approval is claimed.

### Work/limitations/next actions

- This checkpoint performed remote GitHub source and CI-log inspection plus an audit-document update. It did not add application code or claim the open concurrency/component test gates are solved.
- Next application milestone: implement deterministic Attendance PostgreSQL tests using independent transactions and explicit synchronization, then verify both lock orders. Keep Finance component tests as a separate change after test-harness compatibility review. Continue V62 only after authoritative provider fixtures are available.
- Remote GitHub access did not touch the user's local checkout or uncommitted local changes. No merge, base-branch update, destructive migration, production database access, data deletion, secret modification, live provider request or worker activation.


### Addendum — PR-head workflow #1744 (2026-12-05 13:20 IST)

- After reconciling the PR head SHA `19024e7b438b0c1d83bb357fbdbba632bcce33ba`, fetched the push workflow runs associated with that exact commit. Workflow #1744 (run ID 47491211602) completed successfully.
- All four jobs passed: API, static checks, web (unit tests, Playwright and production build), and backend-authenticated browser tenant isolation.
- Inspected the API job log for that exact PR head: `PhaseOnePostgresMigrationIT` ran against the isolated PostgreSQL 17.12 migration database; Flyway validated 61 migrations; the IT reported 1 test / 0 failures / 0 errors / 0 skipped. The API suite reported 475 / 475 with zero failures/errors/skips and `BUILD SUCCESS`.
- Workflow #1744 is the authoritative PR-head CI evidence for the 19024e7 commit. The earlier workflow #1742 remains a separate preceding run and is not substituted for this exact-head check.
- The documentation-only checkpoint commit `abffbd7ae7e2a66e8c133f3c4fc537749c780ffc` has no push workflow run returned by the commit-workflow lookup at inspection time; do not claim that new documentation commit itself has passed CI.


## Scheduled engineering checkpoint — 2026-12-05 13:38 IST

### Branch and pull-request state

- Reconfirmed the audit branch exists and compared it with `feat/phase-1-auth-access`: **984 commits ahead, 0 behind**; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- PR #10 remains open and draft; no merge or base-branch update was performed.
- The latest evidenced application checkpoint remains `19024e7b438b0c1d83bb357fbdbba632bcce33ba`. This run does not assume later unverified application commits.

### Exact-head CI re-verification

- Fetched workflow runs by exact commit SHA and event type:
  - Push workflow #1744, run ID `47491211602`: completed, conclusion **success**.
  - Pull-request workflow #1745, run ID `47491214962`: completed, conclusion **success**.
- Inspected the PR workflow's job/step records. All four jobs completed successfully:
  - API: container initialization and `mvn -B test` succeeded.
  - Static source and migration checks succeeded.
  - Web: unit tests, Playwright E2E and production build succeeded.
  - Backend-authenticated browser tenant-isolation job succeeded.
- The previously recorded exact API log evidence for this same head remains: 475 API tests, zero failures/errors/skips; `PhaseOnePostgresMigrationIT` executed against isolated PostgreSQL 17.12 and validated 61 Flyway migrations with zero skips.
- This is re-verification of the existing PR-head checkpoint, not a new application-code test run.

### Focused audit decisions

- Attendance remains a demonstrated coverage gap, not a confirmed locking defect. The existing source review shows tenant-qualified pessimistic locking and session/batch/stream lock ordering, but the current test set does not prove both competing operations with independent PostgreSQL transactions. Next change must add deterministic transaction coordination and assert both commit/reject/block outcomes; do not modify locking logic without a failing reproduction.
- Finance mounted-component request lifecycle tests remain open. Before adding a test-only DOM dependency, review the lockfile and CI Node version. Cover invoice, summary and pending-payment request ordering, stale success/error suppression, loading ownership, retry and unmount cleanup.
- WhatsApp M7b-21b remains blocked on authoritative current Meta-owned account lifecycle payload fixtures or signed callbacks from a Meta-controlled test WABA. Do not infer restriction scope, expiry, scheduled/effective disable, reinstatement or partner offboarding from throughput signals or secondary-provider examples. No V62 migration/parser is claimed.
- Existing shared final-send limitations remain explicit: full non-finance recipient ownership/contact revalidation, provider template-approval freshness at send time, provider HTTP outside bounded database locks, and payment-confirmation invoice/payment/receipt linkage. Dispatch remains default-disabled and finance/homework reminder gates remain fail-closed.

### Scope and safety

- This run performed remote branch/PR comparison and exact-head Actions verification, then updated this audit record. No new reproducible application defect was established from this evidence set, so no application source, test, dependency or migration was changed.
- The remote GitHub connector does not expose the user's local checkout or uncommitted local changes. No merge, base-branch mutation, destructive migration, production database access, data deletion, secret alteration, live Meta request, provider send or worker activation occurred.

### Next implementation sequence

1. Add the two deterministic Attendance PostgreSQL lock-order tests in a focused application commit.
2. Add Finance mounted-component request lifecycle tests after the test-only DOM harness/lockfile compatibility review.
3. Obtain authoritative Meta lifecycle fixtures before designing V62 persistence, event ordering/replay handling, expiry semantics or account-aware final-send enforcement.
4. Run push and PR CI against each application-code head; record executed versus skipped test counts.


## Scheduled engineering checkpoint — 2026-12-05 14:50 IST

### Exact-head CI verification for the current audit documentation

- Re-read PR #10 metadata and confirmed head `860eaf069fe8430bd685aafc4cd1ea46565173dc`, base `feat/phase-1-auth-access`, state open/draft/unmerged. The dedicated audit branch exists; no base update or merge was performed.
- Queried Actions by the exact PR head SHA and event type. Push workflow #1750 (run `47497573556`) and pull-request workflow #1751 (run `47497577533`) both completed with conclusion `success`.
- Inspected all job and step records for both runs. Each run passed all four jobs: API (`mvn -B test`), static source/migration checks, web (unit tests, Playwright and production build), and backend-authenticated browser tenant isolation. The real API/browser job initialized disposable services and completed its authenticated browser checks successfully.
- This closes the earlier uncertainty recorded in the previous checkpoint about whether the documentation commit itself had a push workflow. These are CI results for the exact documentation head; no new application code was included in that head, so they do not close the Attendance or Finance coverage gaps.

### Source-access limitation and next implementation decision

- Rechecked the frontend manifest on the audit branch: React/React DOM 18.3.1, Vite 7.1.9, TypeScript 5.9.3, Playwright 1.65.1; unit tests currently run through Node's built-in `node:test`. No mounted React component test harness is declared.
- Attempted to resolve the Attendance test source through the remote repository file/search endpoints, but the candidate paths were not found and code search returned no matching excerpts (the connector's code search covers the default branch, not this feature branch). No source edit was attempted from guessed paths. This is a tooling/path-discovery limitation, not evidence that the tests or module are absent.
- Attendance's two independent-PostgreSQL-transaction lock orderings remain an explicit test gap. Finance mounted-component request lifecycle coverage remains open. Do not mark either verified until source paths, fixtures and actual test execution are confirmed.
- WhatsApp M7b-21b remains blocked on authoritative current Meta-owned account lifecycle fixtures or signed callbacks from a Meta-controlled test WABA. No V62 schema/parser or account restriction behavior is claimed. Existing outbound dispatch remains default-disabled/fail-closed; no live provider request or message delivery occurred.

### Next focused work

1. Resolve the exact Attendance test/source paths from the branch tree/PR changed-file metadata, then implement the two deterministic PostgreSQL transaction-order tests in a focused application commit.
2. Review the web lockfile and CI Node version before selecting a minimal test-only React DOM harness; add Finance mounted-component tests separately.
3. Continue V62 only after authoritative Meta lifecycle payload evidence establishes scope, ordering, expiry and reinstatement semantics.
4. Run exact-head push and PR CI for each application commit and record executed-versus-skipped test counts.

### Safety

Remote GitHub inspection and audit-document update only. No local checkout or local uncommitted changes were accessed. No merge, base-branch mutation, destructive migration, production database access, data deletion, secret alteration, live Meta request, provider send or worker activation.


## Scheduled engineering checkpoint — 2026-12-05 15:59 IST

### Repository and PR head

- Re-read PR #10 metadata: head `70eb7e9f3d12078eb8a7185377664a8a83a08c60`, base `feat/phase-1-auth-access` at `458fa5628e0cca60500046887c17be3011e731d4`; open, draft and unmerged.
- Re-ran branch comparison: 986 commits ahead, 0 behind. No base update or merge.
- Re-fetched the current Attendance stream service/repository/controller and the current audit record. Stream deactivation uses tenant-qualified pessimistic write locking; session creation locks batch/academic/class rows and then the nullable stream row. Existing StreamService tests are Mockito-based; no PostgreSQL attendance lock-order class appears in the current PR changed-file inventory. This confirms a test-coverage gap, not a proven locking defect.
- Rechecked the frontend package manifest: React/React DOM 18.3.1, Vite 7.1.9, TypeScript 5.9.3, Playwright 1.65.1; unit script uses Node `node:test`. No React DOM mounted-component test harness is declared.

### M7b-21b — updated official Meta contract evidence

- Freshly reviewed Meta's official WhatsApp Business Platform Postman collection and Graph API WABA reference. The official webhook example documents `account_update` in the WhatsApp Business Account webhook envelope and a `ban_info` object with `waba_ban_state` values `FLAGGED`, `DISABLE`, `REINSTATE`, plus `waba_ban_date`. It also documents a separate WABA `status` field (default ACTIVE) and `health_status` field for send health.
- Sources: [Meta Postman — WhatsApp Business Platform webhook components](https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components); [Meta Graph API — WhatsApp Business Account reference](https://developers.facebook.com/docs/graph-api/reference/whats-app-business-account/); [Meta Webhooks reference](https://developers.facebook.com/docs/graph-api/webhooks/reference).
- This narrows the payload contract enough to design a conservative WABA-level event ledger, but does not establish that `waba_ban_date` is an expiry timestamp, nor provide complete partner app installation/offboarding semantics or all send-capability transitions. Do not treat FLAGGED as DISABLE; do not infer expiry/reinstatement from date arithmetic; preserve independent operator/tenant disable state.
- Existing shared webhook router currently handles template, phone-throughput and messages fields; unknown fields are counted as ignored. V62 still needs explicit WABA-level routing by verified WABA + app-secret mapping, bounded event validation, dedupe and monotonic event ordering before any final-send gate is changed.
- No V62 schema/parser/final-send behavior was added in this checkpoint. This is a deliberate safety boundary: the next implementation must keep provider account health distinct from tenant configuration/dispatch enablement and must fail closed only for explicitly documented DISABLE, without allowing REINSTATE to override tenant/operator disablement.

### Next implementation sequence

1. Implement V62 as a forward-only WABA account-signal ledger using only documented `ban_info.waba_ban_state` and `waba_ban_date`; preserve raw payload minimization and never store alert prose. Add strict field/state/date validation, event-key dedupe, per-WABA transaction lock and timestamp ordering.
2. Add PostgreSQL tests for FLAGGED (alert only), DISABLE (account-level block), REINSTATE (clears only provider restriction), duplicate replay, stale event, conflicting same-time event, multi-tenant WABA routing and mixed-app-secret rejection.
3. Integrate the account block into existing shared final-send preflight without overriding tenant/settings/consent/template/recipient/payment checks. Keep worker default-disabled.
4. Separately implement Attendance's two independent-transaction PostgreSQL lock-order tests and Finance mounted-component request lifecycle tests after harness compatibility review.
5. Run exact-head push and PR CI; no milestone is verified until the corresponding tests execute without skips.

### Safety

This checkpoint performed remote source/PR inspection and documentation update only. No application source, test, dependency or migration was changed; no production data, secrets, worker settings or base branch were touched. No live Meta request, delivery, merge or destructive operation occurred.
