# Projexa Coaching OS — Continuous Engineering Audit

**Date:** 2026-12-02  
**Audit branch:** `audit/continuous-bugfix-loop-2026-11`  
**Base:** `feat/phase-1-auth-access`

## Current audit snapshot — 2026-12-02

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
- CI #978 was queued for the corrected test commit; verification remains pending until API/PostgreSQL and frontend jobs complete.

## Admissions CRM vertical-slice audit (2026-12-02)

**Status: source audit complete; two conservative fixes committed; CI #983/#984 pending at the last check.**

### Coverage
- Controller routes: lead list/search/filter, funnel, lead detail, create/update, stage move, activity, follow-up creation/completion and conversion.
- Authorization: admissions.manage on write/lead PII routes; funnel allows admissions.manage or reports.read; frontend route is guarded by admissions.manage.
- Tenant isolation: tenant context scopes leads, activity/follow-up queries, counsellor/user validation, batch/year/class/stream/program lookup, admission-number uniqueness checks and student/enrollment inserts.
- Transaction boundaries: all lifecycle writes are @Transactional; lead updates/conversion/stage changes lock the lead row; conversion locks batch, academic year and class, and stream reads use FOR SHARE.
- Schema: V3 creates leads, lead_activities and follow_ups; V3 has a tenant-scoped unique constraint on students.admission_number; V4 indexes follow-ups. The leads stage/lost_reason business rules are application-enforced; no corresponding database CHECK constraint is present.
- Frontend: AdmissionsPage, /owner/admissions route and permission guard; request fencing/debounce, loading, error/retry, empty state, create form and lost-reason dialog reviewed.

### Findings and fixes
1. **Whitespace-only lost reason accepted by the lead update path.** create and stage-move paths normalized the reason before validation, but update passed the raw string to validateLostReason and later cleaned it for persistence. A value such as three spaces therefore passed validation and was stored as NULL while stage became LOST. Fixed by validating clean(r.lostReason()).
2. **Database failures masked as “Lead not found”.** requireLeadForUpdate caught every Exception from queryForMap, converting connectivity/SQL failures into a misleading client validation error. It now catches only EmptyResultDataAccessException; other database failures propagate to the normal error handler.

### Regression tests and commits
- AdmissionsControllerTest.updateRejectsWhitespaceOnlyLostReasonBeforeWrite.
- AdmissionsControllerTest.databaseFailureDuringLeadLockIsNotMisreportedAsNotFound.
- Production fix: 926627d75a1585b08ef2bbff8bd05013af171e5a.
- Regression tests: f47db2658fbef8d991f5332348477229eae1725c.

### Verification and limitations
- CI #983/#984 were still running at the last check; static source checks had passed, while API Maven/PostgreSQL and frontend jobs were still in progress. No full pass is claimed yet.
- Existing tests cover tenant-scoped activity attribution, terminal converted leads, stage validation, column/email validation, batch capacity, archived academic year and conversion locking.
- The UI does not yet expose the backend conversion endpoint or follow-up create/complete workflow; the page currently supports lead create, search/filter and manual stage movement. This is a feature gap, not a security bypass.
- V3 has no database CHECK constraint for lead stage/lost_reason; application validation now rejects invalid writes, but a future forward-only NOT VALID constraint should only be considered after existing rows are audited.
- Program active/subject eligibility is checked during conversion but those rows are not yet locked as a single configuration snapshot; test a concurrent program/subject deactivation before changing that path.
- No migration or existing data was modified.

### Next
1. Verify CI #983/#984 for the admissions fix.
2. Continue the next complete vertical-slice audit (timetable/faculty) without repeating the already-reviewed attendance/finance/automation work.
3. Keep admissions conversion/follow-up UI and program-configuration concurrency as explicit follow-up items.

## Verification checkpoint and Timetable vertical-slice audit (2026-12-02)

### Prior checkpoints now verified
- Shared WhatsApp final-send boundary: CI #978 (push) and #979 (PR) passed static, API Maven/PostgreSQL and frontend unit/build jobs. The stale deferral expectation found in #969/#970 was corrected in commit 140ffca42243bec78069102a66860c1804d09421; the fresh runs passed.
- Admissions CRM: CI #983/#984 passed all three jobs for the controller and regression-test fixes. Documentation CI #985/#986/#987 also completed successfully across the associated push/PR checkpoints.

### Timetable vertical-slice audit
**Status: two defects fixed; fresh CI #988–#992 pending at the last check.**

Coverage:
- API routes: list, resources, week, create, update and delete.
- Authorization: timetable.manage for writes; timetable.manage/dashboard.read for reads.
- Tenant scoping: timetable entries, batch, subject, teacher, classroom, class-subject, teacher-batch and teacher-subject validation.
- Transaction/concurrency: create/update transactions; batch/year/class and stream/class-stream locks; sorted per-tenant advisory locks for batch/teacher/classroom overlap resources; overlap checks use start < requested end and end > requested start.
- Schema: V11 indexes for tenant/day/time, batch/day, teacher/day and classroom/day; CHECK constraints enforce day 1–7 and end_time > start_time.
- Frontend: TimetablePage filters, request sequence fencing, loading/error/retry/empty states, create/edit/delete UI; timetableLoadState helper and unit tests.

Findings and fixes:
1. **Delete TOCTOU race:** delete previously checked exists() and then issued a separate DELETE, returning deleted=true even if a concurrent request had already removed the row. It now relies on one tenant-scoped DELETE and requires exactly one affected row. Regression tests cover zero-row concurrent removal and successful one-row deletion.
2. **Stale resource selectors after load failure:** TimetablePage cleared entries but retained old batch/subject/teacher/classroom arrays when the combined timetable/resources load failed. The failure state now clears all lists, so the Add action cannot continue with stale selectors. Unit tests assert all lists clear for API and fallback errors.

Commits:
- Backend fix: e8669cc179bd68b59d752d8cd6f29d67a58b546a.
- Backend regressions: 880f48247756c5236fcae4f0e7a0e0538df076df.
- Frontend failure-state helper: 5f463f3c56c5ce0f7fed7dcd20a77c3bf24a77b6.
- Page state wiring: ab6122efb6400575e620770a3a11ede04a29616e.
- Frontend regression tests: bf7bb3c9c22c4abd983b1184d5e9f36aa30af8ae.

Remaining limitations:
- Reference validation for subject, teacher, classroom and their assignment rows is read-based; concurrent deactivation/assignment changes are not yet serialized with timetable creation/update.
- Existing tests verify advisory-lock key ordering with mocks; dedicated PostgreSQL concurrent create/update overlap tests remain outstanding.
- Browser-level timetable create/edit/delete and failure/retry testing remains pending.
- No timetable migration or existing data was changed.

CI:
- #988/#989 (backend delete fix), #990 (PR check), #991/#992 (frontend failure-state fix) were running/queued at the last check. Static checks had passed on the observed runs; no full pass is claimed yet.

### Timetable frontend type-check correction

- CI #992/#993 and the later documentation/PR runs #994–#997 failed only at TypeScript production build. The JavaScript load-state helper returned the new batches/subjects/teachers/classrooms arrays, but timetableLoadState.d.ts still described only entries/pageError. All 26 frontend unit tests passed; API/PostgreSQL and static jobs passed.
- Updated the declaration to include the four resource arrays using TimetableResource. No runtime behavior or test assertion was weakened.
- Correction commit: c097e197bbc3bb13bed561b989f73b788410a34c.
- Fresh CI #999 was queued for the declaration correction; full verification is pending.

## Faculty ↔ Timetable reference synchronization audit (2026-12-02)

**Status: implementation and regression tests committed; CI #1024/#1025 pending at the last check.**

### Coverage
- Faculty routes: teacher list/detail/create/update/archive, teacher batch/subject assignment replacement, assignment reads, classroom list/create/update/archive and faculty resources.
- Authorization: teachers.read/create/update/delete, academics.read/manage and settings.manage gates reviewed; tenant context scopes teacher, classroom, batch and subject queries.
- Schema: V3 teacher/assignment/classroom tables; V12 indexes for tenant/status/name, batch assignments, subject assignments and active classrooms; V12 CHECK constraints for teacher status and non-negative classroom capacity.
- Frontend: FacultyPage teacher/classroom CRUD, assignment dialogs, loading/error/retry/empty states and request-sequence fencing.
- Cross-module: TimetableController reference validation and V11 timetable transaction/overlap-lock path reviewed together with FacultyController lifecycle/assignment writes.

### Findings and fixes
1. **Inactive teachers could receive new batch/subject assignments.** saveAssignments previously called requireTeacher (existence only), so INACTIVE/ON_LEAVE/ARCHIVED teachers could be assigned. It now locks and requires an ACTIVE teacher row FOR UPDATE. Active batch and subject rows are locked FOR SHARE first, then the teacher row, before replacing assignment rows.
2. **Timetable reference checks could race Faculty/Academics changes.** Subject, class-subject, teacher, teacher-batch assignment, teacher-subject and classroom checks were read-only. TimetableController now takes FOR SHARE locks on the exact active/reference rows before conflict checks and insert/update. This serializes with teacher status updates, assignment replacement, classroom status updates and subject/class-subject changes.
3. **Faculty UI exposed assignment controls for inactive teachers.** The assignment control is now disabled unless the teacher status is ACTIVE.
4. **Faculty load failure retained stale records/resources.** A failed Promise.all load previously left previous teachers, classrooms, batches and subjects visible. Added a typed failure-state helper that clears all lists and preserves a safe error message; two frontend unit tests cover API and fallback errors.

### Lock ordering
- Faculty assignment replacement: active batches (UUID-sorted) FOR SHARE → active subjects (UUID-sorted) FOR SHARE → active teacher FOR UPDATE → per-teacher assignment advisory lock → assignment delete/insert.
- Timetable create/update: batch/year/class and optional stream/class-stream locks → active subject/class-subject locks → active teacher and teacher-batch/teacher-subject locks → active classroom lock → sorted batch/teacher/classroom conflict advisory locks → overlap queries and write.
- Teacher/classroom/subject lifecycle updates lock their own rows through UPDATE and therefore wait for timetable FOR SHARE locks. This order avoids acquiring the teacher row before the batch/subject rows in assignment replacement.

### Regression coverage and commits
- FacultyControllerTest: rejects inactive teacher, rejects inactive batch, verifies batch/subject locks precede teacher lock, verifies transactional assignment replacement.
- TimetableControllerTest: rejects inactive teacher, rejects unmapped subject/unassigned teacher, verifies tenant-scoped delete and conflict lock ordering.
- Faculty frontend helper tests: clears teachers/classrooms/batches/subjects after load failure.
- Production commits: 2951b2dcb031f9e98f94bc8e64dbf43341448f57 (faculty assignment lifecycle); 7e2cb3a96c8d160670d7df29c694ebaabe1c6136 (timetable reference row locks); 01e2f62e9dd575e9f89d4cbb0c3e9a728564b06a (faculty UI stale-state/active control).
- Test commits: 5e24782f6ff6bb204d3e646e74f70110b10d530c, 84b606f7dadd96a39ee02089eb4b27ded22cc9a0, 15405139ca4d67e4d24900ee03af3a3da8f174e4, 8e0ed2e2f6fe1f80a7cd13b528e22e8cce121181, d16550cb0ff2990a05e3d00bd5777183215203c8, a4ffd18f05dfbb3f7d9b658f97db193590a1a6ea, 29e3c5f09b46e01f83bea4ed65e30beec75a546d, bc1e6331f0a7244304ac206898f8e1decbbc1738, aee1157bdf11313c901187ac37f25f949a93e9cd.

### Verification and limitations
- Timetable type-declaration correction CI #999 passed static, API Maven/PostgreSQL and frontend unit/build.
- CI #1022/#1023 failed on two FacultyControllerTest mock stubs that did not match JdbcTemplate varargs queryForList calls; production code compiled and the other test suite portions ran. Updated the stubs to match the typed varargs overload and inspect SQL. CI #1024/#1025 are the fresh verification runs; no full pass is claimed yet.
- Dedicated PostgreSQL concurrency tests for teacher archive vs timetable create, assignment replacement vs timetable create, classroom deactivation vs timetable create and subject/class-subject removal vs timetable create remain outstanding.
- FacultyPage still shows edit/archive controls to read-only users; backend authorization remains authoritative, but permission-aware action visibility is a UI follow-up.
- No migration or existing data was changed.

### Next
1. Verify CI #1024/#1025.
2. Add PostgreSQL concurrency tests for Faculty/Timetable lock ordering.
3. Add permission-aware FacultyPage action visibility.
4. Continue the next complete vertical slice without repeating the already-reviewed finance, attendance, admissions, timetable or automation modules.

### M7b-6b verification update — 2026-12-02

**Status: Verified in CI (code/test milestone only).** CI #978 (push) and #979 (PR) passed all three jobs: static checks, API Maven/PostgreSQL tests, and frontend unit tests/production build. The stale generalized-deferral expectation found in earlier runs was corrected in commit 140ffca42243bec78069102a66860c1804d09421; the fresh runs passed on the final shared-boundary code, including the 16-second transaction budget and provider template-fetch outside DB locks.

This verifies the shared local final-send boundary for finance and non-finance messages, including local tenant/settings/template state locks and recipient consent serialization. It does **not** verify live Meta delivery or eliminate external Meta template-status freshness and recipient owner/contact-linkage races. Finance DUE/OVERDUE queue guard remains fail-closed; worker remains default-disabled.


## Faculty/Timetable permission verification and Homework whole-module audit (2026-12-02)

### Faculty/Timetable CI correction
- CI #1041/#1042 failed during test compilation because `FacultyControllerTest` referenced Spring's `PreAuthorize` annotation without importing it. This was a test-source compile failure; production code compiled, and the static/web jobs passed.
- Added the missing import in commit `db9cd34231a3512c44f71a1354abf08a26359411`.
- CI #1043 (push) and #1044 (PR) passed all three jobs: static checks, API Maven/PostgreSQL, and frontend unit/build.
- The permission alignment work now filters Faculty/Timetable navigation by read permissions, guards the routes, and hides write controls for users without the relevant manage permissions. Backend method authorization remains authoritative.
- Dedicated PostgreSQL concurrency tests for Faculty assignment replacement vs timetable writes remain outstanding; browser-level permission testing remains outstanding.

### Homework whole-module audit
**Status: verified by CI #1045/#1046 and PostgreSQL concurrency tests.**

Coverage:
- API routes and method permissions for list, create, update, delete, submissions, grading and resources.
- Tenant-scoped assignment lookup and submission queries.
- V3 assignment/submission schema, V13 indexes/status/score constraints and V36 homework.manage permission grant.
- Batch, teacher and teacher-batch eligibility; assignment-row locking; submission upsert/idempotency.
- Frontend HomeworkPage, auth session permissions, App route/navigation, loading/error/empty/retry states and stale-request fencing.
- Automation/outbox source-event review for possible homework reminders.

Findings and fixes:
1. **Create lifecycle TOCTOU:** create previously had no transaction and checked batch/teacher/teacher-batch eligibility with unlocked reads. It now runs transactionally, locks the active batch and teacher rows FOR SHARE, then validates the teacher-batch assignment before insert. Update uses the same active-resource locks inside its existing transaction.
2. **Grade eligibility TOCTOU:** grading previously counted active enrollment/student eligibility without holding row locks through the upsert. It now selects the eligible enrollment/student rows FOR SHARE inside the grading transaction, preventing concurrent student deactivation or enrollment movement from invalidating the eligibility check before the write.
3. **Database failures masked as missing homework:** get/getForUpdate previously caught every exception and returned “Homework not found”. They now translate only EmptyResultDataAccessException; connection/SQL failures propagate as server errors and remain observable/retryable.
4. **Read-only users saw write controls and route access was too broad:** the Homework route now requires homework.manage or dashboard.read; navigation is permission-filtered; create/edit/delete controls and handlers require homework.manage. Submission viewing remains available to the existing read permissions.
5. **Stale resource selectors after load failure:** the load-start/failure helpers now clear batches and teachers as well as homework rows, so stale selectors cannot be used after a failed combined request.

Regression coverage:
- HomeworkControllerTest verifies create/update transaction and lock ordering, enrollment/student FOR SHARE eligibility, inactive-student rejection, and propagation of database failures.
- homeworkLoadState unit tests verify stale rows and resource selectors clear on request start/failure and safe fallback errors.
- Source review confirms HomeworkController does not currently publish homework-created/due/updated/submission outbox events. No WhatsApp homework reminder event or send was fabricated.

Implementation commit: `a46d959f0630e76d4462420b5b266ae4ea170c39`.
Verification: CI #1045 (push) and #1046 (PR) passed static checks, API Maven/PostgreSQL tests, frontend unit tests and production build. No migration or existing data was changed.

### Homework PostgreSQL lifecycle concurrency verification
- Added `HomeworkLifecycleConcurrencyPostgresTest` in commit `cbfab85f769356e22ea229b1ba4adb13412de741`.
- `createWaitsForTeacherAssignmentReplacementAndRejectsRemovedAssignment` holds the teacher row FOR UPDATE while removing the teacher/batch mapping; concurrent create waits for the teacher lock and then rejects the now-removed mapping without inserting homework.
- `gradingWaitsForStudentDeactivationAndRejectsTheNowInactiveStudent` holds the student row FOR UPDATE while deactivating the student; concurrent grading waits on the `FOR SHARE OF e, st` eligibility query and rejects without creating a submission.
- CI #1049 (push) and #1050 (PR) passed all three jobs: static, API Maven/PostgreSQL and frontend unit/build.

Limitations:
- Dedicated PostgreSQL tests now cover teacher-assignment replacement vs create and student deactivation vs grading. A separate batch deactivation and teacher deactivation race case remains useful additional coverage.
- Browser-level read-only/manage permission, retry and stale-resource behavior remains untested.
- Homework reminders remain blocked until a reliable transactional outbox event contract is designed for due/updated/submission lifecycle events.

### Next
1. Verify CI #1045.
2. Add PostgreSQL concurrency coverage for homework eligibility locks.
3. Continue the next unreviewed complete vertical slice (exams/results or communication) without repeating completed finance, attendance, admissions, timetable, faculty and automation reviews.
4. Keep WhatsApp homework reminders unimplemented until the source-event contract exists.


## Exams/Results source audit — next concurrency defect (2026-12-02)

**Status: backend lock-order fix and PostgreSQL regression committed; permission-aware UI committed; CI verification pending.**

Coverage reviewed:
- ExamManagementController lifecycle, configuration locking, subject/question selection and archive operations.
- ExamEngineController attempt start, submit, attempt retrieval, question grading and tenant checks.
- QuestionBankController create/update/archive and exam-question coordination.
- ResultsAnalyticsController generation, publication, dashboard and student result queries.
- V14 exam-question schema, V15 result indexes, V24 submitted-attempt uniqueness, V26 attempt uniqueness and V37 attempt-answer uniqueness.
- ExamsPage, ResultsPage and QuestionBankPage request states, write controls and App route authorization.

Findings:
1. **Exam submission/finalization lock-order race:** `start` locks the exam row, while `generate` and `publish` also lock the exam row before checking in-progress attempts. However, `submit` currently locks the attempt row first and then reads the exam without a row lock. This permits a submit to race the results-generation/publication boundary and can produce a submitted attempt after the results path has already passed its in-progress check. The next fix must use a consistent exam → attempt lock order in submit, matching start/generate/publish, and add a PostgreSQL concurrency test.
2. **Enrollment TOCTOU at attempt start:** start currently counts active student/enrollment rows without locking them. A student deactivation or enrollment move can race attempt creation. Add `FOR SHARE OF students, enrollments` inside the existing transaction.
3. **Broad exception masking:** exam/attempt/question lookup helpers in ExamEngineController and ExamManagementController/ResultsAnalyticsController catch broad Exception and map database failures to “not found” or invalid-question errors. Narrow these to EmptyResultDataAccessException so database failures remain server errors.
4. **Read-only UI mismatch:** ExamsPage and ResultsPage display generate/configure/publish controls without checking manage permissions; App routes lack matching read/manage guards. QuestionBankPage similarly displays its create form to users whose API permissions only allow exam read. Add permission-aware routes/navigation/actions.
5. **Results stale-state race:** ResultsPage does not clear/fence prior exam data when the selected exam changes or a request fails; old results can remain visible under a newly selected exam. Add request sequencing and explicit loading/empty/error state.

Implementation commits:
- `afcb2cd3cdff124cdbf9fe972730c862974c12a8`: exam → attempt lock order, student/enrollment FOR SHARE at attempt start, narrowed ExamEngineController missing-row catches, and PostgreSQL submission/finalization concurrency test.
- `71f248fb295ab677bf77aa0fe12cf36e605b2959`: permission-aware Exams/Results/QuestionBank routes and UI actions, ResultsPage request fencing/loading/empty states, and question archive row locking.

Verification:
- Homework CI #1049/#1050 passed all three jobs.
- Exam backend code/test CI #1053/#1054 and UI CI for commit `71f248fb295ab677bf77aa0fe12cf36e605b2959` were triggered; final API/PostgreSQL and frontend job conclusions are pending at this report revision. No pass is claimed yet.
- New `ExamSubmissionConcurrencyPostgresTest` holds the exam row while attempting submission; submit must wait, then observe COMPLETED and leave the attempt IN_PROGRESS with no answer rows.

Additional fixes:
6. **Submit/result finalization race:** submit now reads the attempt's immutable exam ID, locks the tenant-scoped exam row, checks status, then locks the attempt row. This matches the exam → attempt lock order used by start and the exam lock used by results generate/publish.
7. **Attempt-start eligibility TOCTOU:** start now selects and locks active student/enrollment rows FOR SHARE before inserting the attempt.
8. **Question archive race:** question archive now locks the active question row, serializing it with exam question selection/update.
9. **Read-only UI mismatch:** Exams/Results/QuestionBank routes and navigation are permission-aware; generate/publish/configuration/create actions are hidden and guarded for users without the corresponding manage permissions.
10. **Stale ResultsPage state:** selected-exam loads now use request sequencing and clear old students/dashboard before loading or on failure; loading and empty states are explicit.

Remaining:
- ExamManagementController and ResultsAnalyticsController still contain broad missing-record catches that can mask database failures; narrow them and add regression tests.
- Browser-level role/permission and result-switch testing remains outstanding.
- No migration or existing data was changed.


### Exam/Results verification checkpoint (2026-12-02)

- Exam submission lock-order fix and PostgreSQL finalization-race test: commit `afcb2cd3cdff124cdbf9fe972730c862974c12a8`; CI #1053 (push) and #1054 (PR) passed all three jobs.
- Exams/Results/QuestionBank permission-aware routes/actions and ResultsPage request fencing: commit `71f248fb295ab677bf77aa0fe12cf36e605b2959`; CI #1055/#1056 passed static, API Maven/PostgreSQL and frontend unit/build.
- Lookup error handling correction: commit `1d6bd0ffa1cfa93255509f68d2d8a2800225ca0e`. ExamManagementController and ResultsAnalyticsController now translate only EmptyResultDataAccessException; added regression tests proving database resource failures propagate. CI for this commit was pending at this report revision.
- QuestionBank archive now locks the active question row before archiving, serializing it with exam question selection.
- Remaining: browser-level permission tests, PostgreSQL question archive vs exam selection test, and CI verification for the lookup exception correction.


## Communication/video lifecycle re-verification — 2026-12-02

**Status: source review complete; targeted VideoController correction committed; CI verification pending.**

- Rechecked the prior Communication/Notifications whole-module audit against the current branch: CommunicationController conversation create/list/detail/message/read paths; tenant and membership predicates; active-user checks; transaction boundaries; NotificationController and V3 schema/indexes; CommunicationPage list/message request fencing, scoped retry and loading/empty/error states; App route/navigation; VideoController session create/list/participant/status lifecycle.
- Prior Communication/Notifications fixes remain present: DIRECT conversations require exactly caller plus one other participant; create/send/read are transactional and bounded; message reads/sends require membership and active tenant user; notification unread filtering and stale-list recovery remain covered by the previously passing CI #738 and #772.
- **New finding — closed video sessions accepted participant additions:** VideoController.participant locked the tenant-scoped session row and checked host ownership, but did not validate the locked session lifecycle state. A host could add participants after the session was ENDED or CANCELLED.
- **Fix:** after the existing `FOR UPDATE` host/session lookup, participant addition now permits only SCHEDULED or LIVE sessions. ENDED, CANCELLED, null or unsupported states fail before active-user lookup and before any participant write. The session row lock serializes this check with the status transition endpoint.
- **Regression test:** `VideoControllerTest.closedSessionsRejectNewParticipants` is parameterized for ENDED and CANCELLED and asserts that no database write occurs.
- **Commits:** production `45bcf3bb32c6fbf1abbfe767fe786454a2f525cf`; regression test `64f74b0335f10058938c80a5a5382d15dae612f0`.
- **Verification:** commit diff reviewed; fresh GitHub Actions run/status was not yet exposed by the workflow lookup at this checkpoint. Do not mark this correction CI-verified until the API and frontend jobs pass.
- **Product/integration limitations reverified:** CommunicationPage is internal messaging only; there is still no conversation-creation/recipient-selection UI or message pagination. VideoController has no corresponding frontend route/page and only accepts LOCAL/ABSTRACT provider labels; no real video provider integration or lifecycle event publication is claimed. Internal communication/video records are not WhatsApp messages and are not wired into the WhatsApp automation engine.
- **WhatsApp boundary unchanged:** no new WhatsApp source event was added. The shared final-send boundary remains CI-verified at M7b-6b, but the worker is default-disabled, finance DUE/OVERDUE queue guard remains fail-closed, and Meta production delivery is not verified.
- No migration, existing data, secret, base-branch ref or PR merge was changed.

### Next

1. Verify CI for `64f74b0335f10058938c80a5a5382d15dae612f0`.
2. Add a PostgreSQL participant-add vs session-close concurrency test if the video-session feature is retained for production use.
3. Continue the next unreviewed complete vertical slice (Support/Tickets) only after this verification checkpoint; do not repeat the already audited Communication/Notifications implementation.
## Reverification — exam lookup error handling (2026-12-02)

- The correction in commit `1d6bd0ffa1cfa93255509f68d2d8a2800225ca0e` is now verified: CI #1060 completed successfully in all three jobs (static checks, API Maven/PostgreSQL tests, frontend unit tests and production build).
- The controller now maps only `EmptyResultDataAccessException` to the domain not-found response; database resource failures propagate instead of being disguised as missing exam/question records.

## Communication/video lifecycle correction — CI #1065 verified (2026-12-02)

- VideoController participant addition now checks the status returned by the existing tenant-scoped `FOR UPDATE` session/host lookup and permits only SCHEDULED or LIVE. ENDED and CANCELLED sessions reject participant additions before any participant write.
- Regression `VideoControllerTest.closedSessionsRejectNewParticipants` covers both ENDED and CANCELLED.
- Production commit: `45bcf3bb32c6fbf1abbfe767fe786454a2f525cf`; test commit: `64f74b0335f10058938c80a5a5382d15dae612f0`.
- CI #1065 passed all three jobs: static checks, API Maven/PostgreSQL tests, frontend unit tests and production build. No migration was required.
- The existing Communication/Notifications module verification remains CI #738/#772. Video-session UI and a real video provider remain absent; internal communication/video is not wired to WhatsApp events.

## Support — stale list response race (2026-12-02)

**Status: implementation committed; CI verification pending.**

- Rechecked the prior Support/Tickets whole-module audit (V3 schema, V4 index, V8 support.manage permission, creator/manager tenant scoping, status transitions and field validation) and the scoped-error correction verified in CI #46575292450.
- **Finding:** SupportPage.load had no request sequencing. A slow older list/retry response could overwrite a newer response, and a pending request could still update state after the page unmounted. This is independent of the existing start/failure helper that clears stale rows.
- **Fix:** added a small request-fence helper; each load receives a sequence token, only the latest request may update tickets/error/loading, and effect cleanup invalidates outstanding requests.
- **Regression:** `supportLoadState.test.js` now verifies that a newer request supersedes an older request and unmount invalidation makes a pending token stale. The existing web test script already includes this test file.
- **Commits:** helper `7c5bef6b0a9dd9552aa96d89a7bb86c2a596db85`; declaration `6da0f51b0114829c87ebbccfe64ce10769cce036`; test `899b0115c2736406779d918852cf0b619e888465`; SupportPage `eec862c282d0458e8933e0455258e9fa0567a0dd`.
- **Verification:** code/test diffs reviewed; no workflow run was returned yet for the latest support UI commit. Do not mark this fix CI-verified until frontend unit tests/build pass.
- Existing limitations remain: no ticket assignment or ticket-message endpoint/UI, no pagination/SLA/team inbox, and no create idempotency key (ambiguous client retry can still create duplicate tickets). No new backend defect or migration was introduced in this checkpoint.

### Next

1. Verify CI for the Support request-fencing commits.
2. Add a PostgreSQL participant-add vs session-close test if video sessions remain a production feature.
3. Continue only the next unreviewed vertical slice after the Support UI verification; do not repeat already completed Communication, Support backend, Attendance, Finance, Homework or Exams/Results source audits.
### Support request-fence verification — CI #1075 (2026-12-02)

- CI #1075 passed all three jobs: static source/migration checks, API Maven/PostgreSQL tests, and frontend unit tests plus production build.
- The new support request-fence unit test is included in the existing `npm run test:unit` script. The SupportPage build/type-check also passed.
- The list request race correction is therefore verified in CI. No backend schema/controller change or migration was made.
## Portal — whole-module audit and lifecycle hardening (2026-12-02)

**Status: implementation committed; CI verification pending.**

### Coverage

- Backend: PortalController `/me`, `/student/{studentId}` and homework submission; ResourceAccess student/parent/teacher/staff scoping; TenantContext predicates; PortalGuard role gate; V16 student/parent identity-link columns and tenant/user unique indexes; joins to attendance, invoices, published results, assignments/submissions, timetable, exams and notifications.
- Frontend: PortalPage parent child selection, student detail fetch, tabs, homework submit/refresh, loading/error/empty states and retry behavior; route `/portal` and STUDENT/PARENT PortalGuard.

### Findings and fixes

- **Broad exception masking in portal homework submission:** the assignment eligibility lookup caught every Exception and converted database outages/SQL failures into an ordinary “Homework is not assigned” validation response. Narrowed this to `EmptyResultDataAccessException`; database resource failures now propagate. Added unit regressions for missing/inactive assignment mapping and DataAccessResourceFailureException propagation.
- **Student/enrollment eligibility TOCTOU:** portal homework submission locked the assignment row but did not lock the active student/enrollment rows used by the batch eligibility subquery. Added `FOR SHARE OF st,e` to that subquery while retaining `FOR UPDATE OF a`, so deactivation or enrollment mutation serializes with submission. Added a PostgreSQL concurrency test where student deactivation holds the student row; submission waits, observes the committed inactive state and writes no submission.
- **Parent child-switch stale response/data race:** PortalPage did not fence `/portal/me` or selected-student requests. A slow prior child request could overwrite the newly selected child, and the previous child's data remained visible while the new request loaded. Added independent request fences for child-list and student-detail requests, clear student data before each selection load, invalidate requests on effect cleanup, and expose a Retry action for list/detail errors.

### Regression coverage and commits

- Backend production: `234d01462a77f61cd51398721c55545ee02768d6` (narrow missing-row handling); `a367b422166374b61af55cb96b19a69408ca7fae` (student/enrollment shared locks).
- Backend tests: `b6c2f5b898bee9bc119f6ea9fce7769027bb69a6` (database failure propagation and missing assignment); `f22f98e1a622a873331f820d55c7dd7653eeab7c` (assert shared eligibility lock); `4e54f0f72120b7a54691a582809ad8af8fed9e14` (PostgreSQL deactivation/submission race).
- Frontend request fence: `ae65e40863808e35ea2af7f420570e1ac3aa31d7` (helper); `2dfa158103c85b70ae19a7f1a06dfa64c3f6d3ca` (declaration); `f23c910b18556557fef5bb1f3329dc08b9933f4f` (sequence/cleanup tests); `197fcf5e751c63e82698eaa206c7fe913624e24f` (unit-test script); `23c98e453202c550dcb2f5ab0fdb7bb7f1893aac` (PortalPage integration).

### Verification and limitations

- CI has not yet reported for the latest Portal commits at this checkpoint; do not mark the Portal milestone verified until static, API/PostgreSQL and frontend unit/build jobs pass.
- No browser session or production database was used. The PostgreSQL concurrency test runs only when the CI test database environment is configured.
- V16 identity-link schema was rechecked; no migration was required. Existing Portal endpoints remain tenant-scoped, with student/parent identity checks and teacher batch assignment checks in ResourceAccess. Staff owner/admin access remains tenant-bounded.
- Portal homework submission currently publishes no transactional outbox event. Do not wire WhatsApp homework reminders to this endpoint until a source event is defined and inserted in the same transaction as the submission state.
- Existing product scope limitations remain: portal exposes current learning/fee/result data but no parent messaging/inbox; no WhatsApp event or live provider delivery is claimed.

### Next

1. Verify Portal CI, including the PostgreSQL student-deactivation/submission test and frontend request-fence tests/build.
2. If the Portal milestone passes, audit the remaining Settings/tenant configuration vertical slice before adding any WhatsApp homework or exam-result triggers.
3. Keep WhatsApp homework/results automations NOT STARTED until source outbox events and recipient owner/contact linkage are implemented and verified.
## WhatsApp recipient ownership source review — M7b-6c (2026-12-02)

**Status: NOT STARTED — source discovery; implementation deliberately deferred.**

- Rechecked AutomationExecutionService recipient resolution, WhatsAppMessageQueueService protected queue persistence, WhatsAppMessageClaimService claim record, WhatsAppDispatchPreparationService and the shared FinanceInvoiceReminderFinalSendService boundary.
- STUDENT_PHONE and PRIMARY_GUARDIAN_PHONE are resolved from current active student/primary guardian data at enqueue time, but the queue persists only recipient hash/ciphertext and template data. Student/guardian owner IDs and relationship identity are not persisted in the queue/claim.
- Final send serializes tenant lifecycle, settings, template status, recipient consent, optional invoice and claim ownership. It does not yet serialize or revalidate the student phone or primary-guardian relationship for non-finance messages. This is a stale-contact/privacy risk when student/guardian linkage or phone changes after enqueue.
- The proposed V53 owner-link metadata and deterministic final-send lock/revalidation are tracked separately in WHATSAPP_ROADMAP.md. No migration has been created and no send gate was relaxed.
- Portal homework submission has no transactional outbox publication. The Portal audit's submission hardening does not create a WhatsApp event; homework reminders remain NOT STARTED until a durable event is inserted in the source transaction.

## Portal implementation checkpoint — 2026-12-02

- PortalController broad exception masking, student/enrollment eligibility locking, PortalPage request fencing and retry behavior have been implemented. Backend production commits `234d01462a77f61cd51398721c55545ee02768d6` and `a367b422166374b61af55cb96b19a69408ca7fae`; backend tests `b6c2f5b898bee9bc119f6ea9fce7769027bb69a6`, `f22f98e1a622a873331f820d55c7dd7653eeab7c` and PostgreSQL concurrency test `4e54f0f72120b7a54691a582809ad8af8fed9e14`; frontend helper/type/test/script/page commits `ae65e40863808e35ea2af7f420570e1ac3aa31d7`, `2dfa158103c85b70ae19a7f1a06dfa64c3f6d3ca`, `f23c910b18556557fef5bb1f3329dc08b9933f4f`, `197fcf5e751c63e82698eaa206c7fe913624e24f`, `23c98e453202c550dcb2f5ab0fdb7bb7f1893aac`.
- CI #1098 is still in progress at this report revision: static checks passed; frontend unit tests passed and production build was running; API Maven/PostgreSQL tests were running. No Portal pass is claimed yet.
- No migration, production data, secret or base branch was changed. The PostgreSQL concurrency test uses isolated synthetic fixtures in the CI database and cleans only those test fixtures.
### Portal verification — CI #1098 (2026-12-02)

- CI #1098 passed all three jobs: static source/migration checks; API Maven tests against PostgreSQL (including the new `PortalHomeworkSubmissionConcurrencyPostgresTest`); frontend unit tests and production build (including the portal request-fence tests).
- The Portal milestone is verified at the code/test/CI level. No browser-level session or production database test was performed.
## Institute Settings and WhatsApp settings — whole-slice audit checkpoint (2026-12-02)

**Status: source audit complete; response-shape and preference-mapping fixes committed; CI verification pending.**

### Coverage

- Backend: common/config/SettingsController GET/PUT; tenant_settings JSONB contract in V3; V4 seeded preference shape; V1/V8 permission catalog; TenantContextHolder; WhatsAppSettingsController/Service; V41 tenant-scoped credential/settings schema; WhatsAppCredentialCipher; settings tests.
- Frontend: SettingsPage institute settings GET/PUT, fee-attendance and rank switches, WhatsApp settings permission gate, secret fields, save/test/reload state; WhatsAppTemplatesPanel and WhatsAppMessagesPanel independent permission gates.

### Concrete defects and fixes

- **Settings GET/PUT contract mismatch:** GET returned `{settings: <jsonb>}` while PUT returned the raw settings object. SettingsPage treated GET as raw settings, so controls read the wrong level and subsequent saves could wrap the previous JSON under a nested `settings` key while writing flat preference fields. GET now parses `settings::text` and returns the raw JSON object, matching PUT; a missing row returns `{}`. PUT rejects null/non-object payloads and caps JSON size at 32 KiB while retaining existing nested keys.
- **Preference schema mismatch:** V4 stores `feeAttendanceRestriction` as an object (`enabled`, `overdueDays`, `graceAmount`) and ranking as `ranking.visibility`; SettingsPage previously treated the restriction object as a boolean and wrote `showRanks` as a flat key. AttendanceController explicitly reads `settings->'feeAttendanceRestriction'->>'enabled'`. Added tested helpers that read/write the nested structure, preserve overdue/grace values and other ranking fields, and retain legacy flat-value read compatibility.

### Commits and tests

- SettingsController response/payload fix: `2fffb835d7c605fd9d450b3f1b85c2e982223556`.
- Backend contract tests: `2c302dcfa54b21b25a52378356273e8c494d655b` and matcher/tenant-scope assertions `7fb6d7a8d44bae20d8b08f5d1a17e801f530eafc`, `8ae442dcb5947232f36dd688b43d39fa782f422f`.
- SettingsPage nested mapping: `55267b2ffbecdc2c3e7f2fc2662e5a8f6230ac72`.
- Preference helper/type/tests: `42ede4f272a62a16eb0383bca9bad72ebced40b8`, `1968a932201dd32db3ce6b2bf1410db7511f2c09`, `9abf509c5b1b3cd9c13ca3df02b5fcc37d45fa29`; unit test script `4f6b42e0f9d94e38f543ae4f28a9d3300cac525a`.
- CI for the latest settings commit was not yet returned by workflow lookup at this checkpoint. Do not mark the settings fixes CI-verified until API and frontend jobs pass.

### WhatsApp settings security boundary

- WhatsApp settings are tenant-scoped by tenant_id and `whatsapp.settings.manage`; credentials are encrypted with AES-GCM and tenant AAD; GET returns configured flags rather than secret values; initial setup requires all credentials; changed configuration is forced to NOT_TESTED/disabled; enabling requires a successful connection test. The test-connection operation uses the stored token and sends no message.
- Meta account approval, a production encryption key, verified phone registration, webhook setup, approved templates and live delivery remain external blockers. No credentials were configured or altered in this audit.
- Follow-up review: testConnection currently holds the tenant settings row lock while the bounded provider connection check runs; confirm the Meta client timeout and consider separating the network call from the DB transaction without allowing stale configuration to be re-enabled.
- GET `/api/v1/settings` remains authenticated/tenant-context scoped but is not method-permission gated; current seeded JSON contains operational preferences, not credentials. Keep secrets out of tenant_settings JSON and review whether read access should be narrowed before adding sensitive keys.

### Portal verification rechecked

- Portal CI #1098 passed static, API Maven/PostgreSQL (including student-deactivation/submission concurrency) and frontend unit/build jobs. Portal fixes remain verified.

### Next

1. Verify the latest SettingsController and SettingsPage changes in CI.
2. Review the settings connection-test row-lock duration against Meta client timeout before changing its transaction boundary.
3. Continue tenant/setup lifecycle audit; do not begin WhatsApp owner-link V53 or enable the worker until its separate lock-order and contact-linkage tests are complete.
### Settings CI correction checkpoint — 2026-12-02

- CI #1123 passed all three jobs for the settings response-shape and nested preference changes before the final tenant-argument assertion was added.
- CI #1125/#1126 then failed at API test compilation because the test-only formatting update inserted literal `\\n` characters into a Java source line. This was not a production-code or test-assertion failure.
- Corrected the test source formatting in commits `814aae9a3c3420405f99b952c47e7fefcb7a4a2c` and `2548676b68b9282bc28e2e5a1c3c12435bf51477`.
- Fresh CI #1131 (push) and #1130 (PR) are running on the corrected commit. Static and frontend unit/build jobs have passed; API Maven/PostgreSQL tests are still running. Settings remains pending until those API jobs pass.
### Settings verification — CI #1131/#1130 passed (2026-12-02)

- Both corrected runs passed all three jobs: static checks, API Maven/PostgreSQL tests (including SettingsControllerTest), and frontend unit tests/production build (including settingsPreferences.test.js).
- Institute Settings response-shape and nested preference mapping corrections are now verified in CI. The test-only source-formatting failure in #1125/#1126 is closed by the corrected runs.
## WhatsApp settings connection-test lock scope — 2026-12-02

**Status: implementation committed; CI verification pending.**

- Finding: WhatsAppSettingsService.testConnection held a tenant_whatsapp_settings `FOR UPDATE` lock while MetaWhatsAppCloudApiClient performed a network request with a 5-second connect timeout and 10-second request timeout. This could block tenant configuration saves for the duration of the HTTP call.
- Fix: testConnection now reads a configuration snapshot without a row lock, performs the provider check outside a database transaction, and applies the result with a conditional update matching tenant, phone-number ID, WABA ID, Graph version, all three credential ciphertexts, enabled flag, prior connection status and prior last_checked_at. A stale test result cannot overwrite newer settings or re-enable a changed configuration.
- Tests: success path verifies no initial `FOR UPDATE` and checks the compare-and-set predicates; stale-result test verifies a changed configuration (zero-row conditional update) fails safely. The provider is mocked; no live Meta call.
- Production commit `80f1ad454272e528e996564421c431b272c79b9f`; test commit `119a1f7d363142c59048816d350adfabb7efcd94`.
- CI #1137/#1136 are pending at this checkpoint: static passed; API Maven/PostgreSQL and frontend unit/build were running.
- No credential, secret, tenant data or migration was changed. The operation still only checks connection and sends no message.### WhatsApp settings connection-check verification — CI #1139/#1138 (2026-12-02)

- CI #1139 (push) and #1138 (PR) passed all three jobs for the final-send-safe settings test-connection refactor and regression tests.
- The earlier #1137/#1136 runs on the production-only commit failed because the existing success-path test had not yet stubbed the conditional update row count. The following test commit added the successful update stub and stale-configuration regression; the new workflows passed. No production assertion or test expectation was weakened.
- Settings connection-check lock-scope hardening is verified. The Meta client remains mocked; no live credentials or delivery were used.

## 2026-12-02 — M7b-6c recipient owner/contact linkage

**Status: VERIFIED in GitHub Actions (push and PR workflows).**

### Coverage and implementation
- Added forward-only migration `V53__whatsapp_recipient_owner_linkage.sql`.
- Backfilled `student_parents.tenant_id` from the owning student, then added tenant-composite foreign keys to both students and parents.
- Added a partial unique index allowing at most one primary guardian per tenant/student.
- Added WhatsApp message owner metadata: `LEGACY_UNVERIFIED`, `PAYLOAD_PATH`, `STUDENT`, or `PRIMARY_GUARDIAN`, with tenant-composite foreign keys to owner records.
- Existing queued rows receive `LEGACY_UNVERIFIED`; they are deliberately not auto-sent. Final dispatch returns a terminal policy denial and the worker cancels them when processed.
- Automation recipient resolution now persists student ID for student-phone mode and student + parent IDs for primary-guardian mode. Payload-path recipients remain explicitly unowned.
- Idempotency matching includes owner type and owner IDs.
- Final-send claim fencing includes owner metadata. Immediately before rate reservation/provider request, the service locks and revalidates active student status/current phone, or the current primary-guardian relationship/current parent phone. Those owner rows remain locked for the bounded provider request.
- Finance reminders using a payload-path recipient derive the invoice's student and accept only that student's current phone or current primary guardian phone under locks.

### Regression tests
- Queue owner-shape validation and owner metadata persistence.
- Automation student/guardian owner ID resolution.
- Student phone change and inactive-student suppression.
- Primary guardian replacement and guardian phone change suppression.
- Student phone update waits while provider request is in flight.
- Cross-tenant student-parent relationship rejected by PostgreSQL composite FK.
- Fresh-schema migration test now verifies version 53 and the new tenant/owner columns, index and constraints.
- Existing Portal scope PostgreSQL fixture now supplies the new relationship tenant key.

### Verification
- Commit `98eed2376222a460efd9396e7f93583b83089e0f`: V53, queue/claim/automation/final-send changes and regression tests.
- Commit `516e6bce9125288cfb08002b4154030f14ce48af`: missing UUID import and tenant-scoped Portal fixture correction.
- Commit `106a8359b113a768c65f51da4664f817e797a140`: fresh-schema migration expectation and V53 schema assertions.
- CI #46809803760 (push) and #46809810016 (PR) passed static checks, API Maven/PostgreSQL tests, and frontend unit/build.

### Limitations and deployment notes
- V53 intentionally aborts if existing student-parent rows cross tenants or if a student has multiple primary guardians. Run the diagnostic queries below and resolve those records before deployment; the migration does not delete or silently rewrite parent relationships.
- Existing WhatsApp messages become `LEGACY_UNVERIFIED` and will be cancelled rather than sent. Review and re-enqueue legitimate pending messages with explicit owner metadata after deployment.
- PostgreSQL CI 17.12 is verified; no production database was inspected or migrated.
- No live Meta credentials, approved template sync, or provider delivery was tested. The worker remains default-disabled.
- Non-finance payload-path recipients intentionally have no student/guardian owner; they remain subject to consent and dispatch policy but do not receive student/guardian linkage locking.

Preflight diagnostics:
```sql
SELECT sp.student_id, sp.parent_id, s.tenant_id AS student_tenant, p.tenant_id AS parent_tenant
FROM student_parents sp
JOIN students s ON s.id = sp.student_id
JOIN parents p ON p.id = sp.parent_id
WHERE s.tenant_id <> p.tenant_id;

SELECT student_id, COUNT(*) AS primary_count
FROM student_parents
WHERE is_primary = true
GROUP BY student_id
HAVING COUNT(*) > 1;
```

### Next milestone
Add a guardian-link-change-vs-provider-send PostgreSQL concurrency test, verify owner-reference FK rejection on WhatsApp messages, then implement homework and exam/results outbox events only after their source transaction boundaries are audited.

## WhatsApp recipient relationship concurrency — M7b-6d (2026-12-02)

**Status: regression tests committed; CI #1156 pending at this checkpoint.**

- Added `guardianLinkChangeWaitsForInFlightProviderRequest` to `FinanceInvoiceReminderFinalSendPostgresTest`. The test creates a current primary guardian, starts a final WhatsApp send and blocks the mocked provider request, then attempts to replace the `student_parents.parent_id` relationship. The relationship update must remain blocked while the final-send transaction holds the current primary-link row `FOR SHARE`; after the provider request completes, the update commits and the new guardian is visible.
- Added `whatsappMessageOwnerForeignKeysRejectCrossTenantReferences`. It verifies that a WhatsApp message tenant cannot reference a student from another tenant or a parent from another tenant through the V53 composite owner FKs.
- Test commit: `79d7d3b8c6b29110b1d95f9df25beaa11a50ae6e`.
- CI #1156 (push) was in progress at the last check: static checks passed; API Maven/PostgreSQL and frontend jobs were still running. Do not treat this milestone as verified until all jobs pass.
- The concurrency test exercises the database relationship mutation directly because the active source tree has no dedicated parent/student-parent management controller or service. Any future relationship write path must preserve the same lock order: student row, primary student-parent relationship row, then parent row. A relationship API must be added with explicit authorization and tests before enabling UI-based guardian management.
- No production migration or live provider send was performed.

## Homework and Exams/Results transactional event-source audit — 2026-12-02

**Status: source audit complete; event implementation not started.**

- `HomeworkController.create/update/grade` are transactional, but the current implementation does not inject or call `DomainEventPublisher`. `PortalController.submitHomework` also has no transactional outbox publication. Homework WhatsApp reminders must not be triggered from a post-commit-only or synthetic event.
- `ResultsAnalyticsController.generate/publish` are transactional and lock the exam row, but currently do not publish domain events. The publish transaction updates draft results to PUBLISHED and marks the exam COMPLETED; a per-student `results.published` event can be inserted in this same transaction after the final result state is persisted.
- `JdbcDomainEventPublisher.publish` inserts into `outbox_events` and participates in the caller transaction. `OutboxPublisher` uses claim tokens, publisher confirms, bounded retries and stale-claim recovery. `AutomationExecutionService.consume` passes the event ID, tenant ID, event type and payload into the existing rule engine; no duplicate automation engine is needed.
- Proposed next source-event milestone: add assignment-created/updated event(s) in the Homework source transaction with tenant, assignment, batch and due-date context; define student fan-out explicitly and cap/batch the fan-out rather than inventing a scheduler. Then add per-student `results.published` events inside the Results publication transaction. Test rollback of source write + outbox insert, tenant payload boundaries, duplicate event delivery and action idempotency before enabling any WhatsApp rule.
- Do not wire homework due-soon reminders until a durable scheduler/outbox event is designed. No event is currently published by these source paths.

### M7b-6d initial verification — CI #1156/#1157 passed (2026-12-02)

- Push CI #1156 and PR CI #1157 both passed static checks, API Maven/PostgreSQL tests and frontend unit/build for the guardian-link concurrency and cross-tenant owner-FK regression tests.
- Follow-up test-hardening commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` replaces the timing-only wait assertion with a `pg_stat_activity` / `pg_blocking_pids` check, proving the guardian relationship UPDATE is actually blocked by a PostgreSQL lock. Its fresh CI run is pending; the final hardened test is not yet marked verified.

### M7b-6d verification update — 2026-12-02

- Hardened test commit `dfeb608856f5eb3ff0cdcd690abac55b52f2bcda` passed push CI #1163: static checks, API Maven/PostgreSQL tests and frontend unit/build all succeeded.
- The hardened test now confirms the tagged guardian relationship UPDATE is actually waiting on a PostgreSQL lock via `pg_stat_activity` and `pg_blocking_pids`, rather than inferring a wait from elapsed time.
- PR CI #1164 completed successfully; static, API Maven/PostgreSQL and frontend unit/build jobs all passed.
- Documentation verification workflows #1165–#1169 passed. The audit branch remains ahead of the unchanged base by 648 commits and the draft PR remains open/unmerged.


## Homework transactional assignment events — M7b-7a (2026-12-02)

**Status: Verified in CI #1173/#1174 and #1175/#1176.**

- `HomeworkController.create` now publishes one `homework.assignment.assigned` domain event for each distinct ACTIVE student with an ACTIVE enrollment in the assigned batch.
- Event payload is minimal: assignmentId, studentId, batchId, and optional teacherId/dueAt. It contains no phone number or other contact data.
- Events are published through the existing `DomainEventPublisher` after the assignment insert, inside the same `@Transactional` source operation. The existing outbox → RabbitMQ → `AutomationExecutionService` path is reused; no new queue, engine or migration is introduced.
- Existing `SEND_WHATSAPP_TEMPLATE` recipient mapping can resolve `STUDENT_PHONE` or `PRIMARY_GUARDIAN_PHONE` from the event's studentId. Final-send consent and current-owner/contact checks remain mandatory.
- Added unit coverage for per-active-student event payloads and a PostgreSQL integration test for event persistence and rollback when a later fan-out publication fails. The PostgreSQL test also verifies inactive students are excluded.
- No assignment update, grade, or Portal submission events are emitted in this milestone.
- **Not included:** due-soon reminders require a durable scheduler and are not implied by assignment-created events.
- No WhatsApp rule is activated, no worker enablement changed, no production migration or live Meta send occurred.

### Next
1. Verify push and PR CI for the homework source-event implementation.
2. Add a dedicated results-published event per student inside the existing result publication transaction.
3. Add PostgreSQL rollback/idempotency tests for results publication.
4. Only then wire the verified source events to mock-provider WhatsApp automation tests.


## Per-student cooldown scope for homework assignment fan-out (2026-12-02)

**Status: Implemented; CI verification pending.**

- Homework assignment events include the internal `_automationCooldownKey` equal to the student UUID.
- The existing automation cooldown reservation remains tenant/rule advisory-locked, but checks SUCCESS/RUNNING records within the same cooldown key when one is supplied. Events without a scope key retain the existing rule-global cooldown semantics.
- This prevents a non-zero rule cooldown from sending to only the first student in an assignment fan-out, while still suppressing duplicate/in-flight events for the same student.
- Added PostgreSQL tests for two concurrent students executing the same rule independently and for a RUNNING reservation suppressing a second event for the same student.
- No change to action execution transaction boundaries or event idempotency. WhatsApp worker remains default-disabled.


### M7b-7a final verification — 2026-12-02

- Initial transactional homework assignment event commit `c1f642bc7005bae6ddd0d1ab7a4ef39d226f0524` passed push CI #1173 and PR CI #1174 across static, API/PostgreSQL and frontend unit/build jobs.
- Integration review caught a rule-global cooldown interaction that would suppress later students in a batch. Follow-up `ca78244409c1a476fe5f04466a52cdd06bc1e8bf` adds a per-student cooldown key for this event type while retaining global cooldown behavior for unscoped events.
- The follow-up passed push CI #1175 and PR CI #1176 across all three jobs. PostgreSQL tests cover concurrent different-student events passing independently, same-student in-flight suppression, and successful-run suppression scoped to the same student.
- Homework source event, per-active-student outbox fan-out and cooldown behavior are verified in CI. Due-soon scheduler, assignment update/grade/Portal submission events remain separate work.
- No WhatsApp automation rule was activated; worker remains default-disabled and finance reminder guard remains fail-closed.


## Results publication transactional events — M7b-7b (2026-12-02)

**Status: Verified in push CI #1183 and PR CI #1184.**

- `ResultsAnalyticsController.publish` now snapshots the tenant/exam-scoped DRAFT result IDs and student IDs while holding the existing exam row lock.
- After publishing those result rows and marking the exam COMPLETED, it emits one minimal `results.published` event per result within the same transaction.
- Payload contains resultId, examId, studentId, publishedAt and a per-student automation cooldown key; marks/grades and contact data are intentionally excluded.
- Reuses `DomainEventPublisher` and the existing outbox/Rabbit/AutomationExecutionService path. No migration, new queue or duplicate automation engine.
- Added unit coverage and PostgreSQL tests for atomic result/exam/outbox commit, rollback when the second outbox event fails, and duplicate publication suppression.
- No result WhatsApp rule is activated; worker remains default-disabled.


### M7b-7b CI correction — 2026-12-02

- Initial push CI #1179 and PR CI #1180 reached test compilation but failed because the new unit test used Mockito `ArgumentCaptor` without importing the class.
- Corrected the test import only; production result-publication code and assertions were not weakened.
- Fresh push/PR CI is required before marking M7b-7b verified. The initial API failure was a test-compilation issue, not a PostgreSQL/runtime result.


### M7b-7b second CI correction — 2026-12-02

- Push CI #1181 exposed a second test-only compile issue: the reflection-based transaction-annotation test calls `Class.getMethod`, which declares `NoSuchMethodException`.
- Updated the test method to declare `throws Exception`; no production code or assertion changes.
- A fresh push/PR CI run is required before M7b-7b can be marked verified.


### M7b-7b final verification — 2026-12-02

- Initial CI #1179/#1180 found two test-only compile issues (missing Mockito ArgumentCaptor import, then the checked reflection exception). Both were corrected without changing production code or weakening assertions.
- Final commit `86da84bd89fbab1fead0736f56482ca962e6cadf` passed push CI #1183 and PR CI #1184: static checks, API Maven/PostgreSQL tests, frontend unit tests and production build all passed.
- PostgreSQL tests verified per-result event persistence with result/exam state, full rollback when the second outbox insert fails, and repeat publication suppression after the exam reaches COMPLETED.
- M7b-7b source-event implementation is verified. Result WhatsApp rule activation and live Meta delivery remain disabled/unverified.


## Homework/results event-to-automation integration — M7b-7c (2026-12-02)

**Status: Verified in push CI #1189 and PR CI #1190.**

- Added a PostgreSQL integration test that creates a homework assignment and publishes exam results through the actual controller/outbox paths, reads the persisted event payloads, then feeds the event IDs/payloads into the existing `AutomationExecutionService`.
- Uses the existing `SEND_WHATSAPP_TEMPLATE` action and a mocked `WhatsAppMessageQueueService`; verifies homework routes to the current primary guardian and results routes to the current student, with student-name and event variables mapped.
- Simulates Rabbit redelivery with the same outbox event IDs and verifies no duplicate queue calls; automation run idempotency remains in the existing engine.
- No Meta network request, live provider delivery, worker enablement or production migration.


### M7b-7c final verification — 2026-12-02

- Integration test commit `09c9c66d7bd4d9c6ba409ed27d654f00eaabbd40` passed push CI #1189 and PR CI #1190 across static, API Maven/PostgreSQL and frontend unit/build jobs.
- The PostgreSQL test creates the homework assignment and publishes results through their actual transactional controller/outbox paths, reads persisted outbox payloads, and passes the original event IDs/payloads into the existing AutomationExecutionService.
- The mocked WhatsApp queue verifies current primary-guardian delivery for homework, current student delivery for results, student-name/due-date/exam variables, SUCCESS run records, and no duplicate queue calls when the same outbox event IDs are replayed.
- This proves the source-event → existing automation engine → queue interface path with a mock queue. It does not prove Meta API delivery, provider approval, or production worker enablement.


### Automation Center event discoverability (2026-12-02)

- Updated the existing trigger-event helper text and student-ID mapping guidance to include the verified `homework.assignment.assigned` and `results.published` source events.
- This is discoverability only; the existing free-text trigger input, recipient selector, template mapping and activation controls remain unchanged. No rule is created or activated by this UI change.


## Homework final-send linkage gap — M7b-7d (2026-12-02)

**Status: Blocked pending implementation; homework WhatsApp activation is not safe yet.**

The M7b-7a/M7b-7c source-event and mock-queue path is verified, but a final-send review found that the current message record/claim does not persist homework assignment linkage. `whatsapp_messages` currently carries invoice metadata and recipient-owner metadata, but not assignmentId/batchId/dueAt. `FinanceInvoiceReminderFinalSendService.sendAny` locks tenant, settings, template, consent, optional invoice, claim and recipient owner, but does not lock/revalidate the homework assignment.

Consequently an assignment could be edited, moved or deleted after the automation queues a message but before provider dispatch. The event-to-mock-queue test does not prove this final-send lifecycle is safe.

### Required M7b-7d work
1. Add a forward-only V54 migration with nullable assignment linkage metadata and tenant-safe composite foreign keys/indexes.
2. Extend `EnqueueRequest`, WhatsApp message persistence/idempotency comparison and claimed-message projection with assignmentId, assignmentBatchId and assignmentDueAt.
3. Extend the shared final-send transaction to lock the tenant-scoped assignment and verify it still exists, remains in the expected batch and has the same dueAt before rate reservation/provider send.
4. Revalidate the recipient student remains ACTIVE and enrolled in the current assignment batch; keep the current student/guardian contact and consent locks.
5. Add PostgreSQL tests for assignment deletion, due-date change and batch move racing final send; stale messages must be cancelled without provider calls.
6. Only after those tests pass, design the tenant-local due-soon scheduler and unique per-student reminder ledger.

**Do not activate** `homework.assignment.assigned` or `homework.assignment.due_soon` WhatsApp rules until M7b-7d is verified. Due-soon scheduling has not been implemented. Worker remains default-disabled.


## M7b-7d — Homework final-send lifecycle safety (2026-12-02)

**Status: VERIFIED in push CI #46835678484 and PR CI #46835687331. Homework WhatsApp activation remains blocked pending the next enrollment/concurrency and scheduler milestones.**

- Added forward-only V54 whatsapp_homework_assignment_linkage: whatsapp_messages stores nullable assignment ID, batch ID and due-at snapshot; composite tenant-safe assignment/batch linkage; assignment-to-batch tenant FK; ON DELETE SET NULL plus an BEFORE UPDATE OF batch_id trigger to clear assignment/batch metadata; owner and finance/homework exclusivity checks; lookup index.
- V54 preflights existing assignments against tenant-owned batches and aborts rather than repairing or deleting inconsistent records. Existing messages remain unlinked; no historical assignment is guessed.
- Extended queue request, persistence, idempotency matching and claim projection with assignment metadata. Homework linkage requires a verified STUDENT or PRIMARY_GUARDIAN recipient and matching student identity; payload-path and invoice-linked homework messages are rejected.
- AutomationExecutionService extracts assignmentId, batchId, studentId and optional dueAt from the source event and carries them through the existing queue.
- Shared final-send locks the exact tenant-scoped assignment snapshot and ACTIVE batch before the queue claim, then verifies the student remains ACTIVE and enrolled in that batch. Assignment update/delete/batch move and due-date changes serialize against the bounded provider request.
- Stale/deleted/due-date-changed/batch-moved assignment messages are cancelled without rate reservation or provider call. Assignment deletion/batch move clears only assignment and batch IDs; due-at remains a historical snapshot.
- Added queue unit, migration schema, event-to-automation propagation and PostgreSQL final-send regression coverage for stale assignment state and actual database lock waits.
- No due-soon scheduler implemented. It remains a separate milestone requiring tenant-local scheduling, a unique per-student reminder-date ledger, DST/reschedule/cancellation handling and assignment revalidation.
- No rule activated, worker enablement changed, production migration run, secret changed or live Meta send.
- Next: complete push/PR CI, add PostgreSQL enrollment deactivation/reassignment race coverage, and review V54 deployment preflight before any production rollout.


### V54 PostgreSQL 17 compatibility correction

The first CI attempt exposed that PostgreSQL supports a column list with ON DELETE SET NULL but not ON UPDATE SET NULL. V54 now uses the supported ON DELETE action and a tenant-scoped AFTER UPDATE OF batch_id trigger to clear queued assignment linkage when an assignment moves batches. The fresh-schema test asserts the trigger exists. The event integration assertion now verifies the queued assignment ID exists for the same tenant, without an invalid Object-to-Map cast.


### V54 trigger ordering correction

PostgreSQL CI showed that an AFTER UPDATE trigger runs after the immediate composite FK check, so a batch move was still rejected. The linkage-clearing trigger now runs BEFORE UPDATE OF batch_id, clearing queued message references while the old composite key is still valid. This preserves the assignment -> message lock order and lets the batch move complete without deferring the FK.


### M7b-7d verification result

- Push CI #46835678484: static, API Maven/PostgreSQL and web unit/build all passed.
- PR CI #46835687331: static, API Maven/PostgreSQL and web unit/build all passed.
- API evidence from the push run: FinanceInvoiceReminderFinalSendPostgresTest 29/29 passed; WhatsAppMessageQueueServiceTest 13/13 passed; HomeworkResultsWhatsAppEventIntegrationPostgresTest 1/1 passed; PhaseOnePostgresMigrationTest 1/1 passed; Maven BUILD SUCCESS.
- PostgreSQL regression cases now pass for assignment deletion, due-date change, batch move, inactive enrollment, and lock waits for assignment deletion/due-date update/batch move while the mock provider request is held.
- CI initially caught two real issues: PostgreSQL does not support an ON UPDATE SET NULL column list; the batch invalidation is now a BEFORE UPDATE OF batch_id trigger. The first AFTER trigger ran too late for the immediate FK check. CI also caught a missing preparation stub in the inactive-enrollment test; the fixture now reaches the intended policy branch. No production assertions were weakened.
- Migration V54 has only run in ephemeral CI PostgreSQL. It has not been applied to production.


### M7b-7d — enrollment lifecycle verification

- Added a PostgreSQL stale-enrollment test: a student reassigned to another batch before dispatch is denied with HOMEWORK_ENROLLMENT_INACTIVE before rate reservation/provider call.
- Added PostgreSQL lock-wait tests proving enrollment deactivation and batch reassignment wait while the bounded mocked provider request is in flight. The final-send path locks the current ACTIVE enrollment with FOR SHARE through the provider request.
- Push CI #46836038934 and PR CI #46836045197 passed all static, API Maven/PostgreSQL and web unit/build jobs.
- API test evidence: FinanceInvoiceReminderFinalSendPostgresTest 32/32; WhatsAppMessageQueueServiceTest 13/13; HomeworkResultsWhatsAppEventIntegrationPostgresTest 1/1; AutomationExecutionServiceTest 27/27; PhaseOnePostgresMigrationTest 1/1; Maven BUILD SUCCESS.
- M7b-7d is now verified. Homework WhatsApp activation remains blocked on the separate due-soon scheduler/ledger, deployment review and remaining global provider/account gates.


## M7b-8 — Tenant-local homework due-soon scheduler and durable ledger

**Status: IMPLEMENTED behind default-disabled feature gates; CI verification pending.**

- Added forward-only V55 homework_reminder_events. Its unique key is (tenant_id, assignment_id, batch_id, student_id, reminder_offset_minutes, assignment_due_at). Composite tenant/student and tenant/batch FKs preserve tenant integrity; assignment ID and due-at remain immutable snapshots so assignment deletion does not erase reminder evidence.
- Added HomeworkReminderEventService. In one Spring transaction it checks for an active SEND_WHATSAPP_TEMPLATE rule, locks and revalidates the assignment/active batch, locks and revalidates the active student/enrollment, inserts the idempotency ledger row, and publishes homework.assignment.due_soon through the existing transactional outbox. Outbox failure rolls the ledger back.
- Added HomeworkDueSoonScheduler using the existing tenant-local timezone pattern and injected Clock. It polls every five minutes, defaults to a 1,440-minute lead time, sends only in the tenant-local 09:00–20:00 window, processes at most 500 pending student/assignment candidates per tenant/tick, and catches up delayed ticks only while the assignment is still in the future.
- The scheduler requires both HOMEWORK_REMINDERS_ENABLED=true and WHATSAPP_DISPATCH_ENABLED=true; both default false. It emits only when an active rule contains SEND_WHATSAPP_TEMPLATE. The WhatsApp worker remains separately default-disabled.
- Tenant-local wall-clock semantics match the existing assignments.due_at TIMESTAMP contract. A nonexistent local due time after a DST spring-forward is treated as already passed and skipped; repeated fall-back wall times are deduplicated by the ledger key.
- Regression coverage added for disabled gates, tenant timezone/send-window behavior, delayed ticks, invalid zones, DST spring gap, lead-time validation, duplicate ledger suppression, assignment snapshot changes, inactive enrollment, minimal event payload, and ledger rollback/retry after outbox failure.
- Fresh PostgreSQL migration test now expects V55 and asserts the table, unique constraint, tenant FKs, check constraint and index.
- No rule is auto-created or activated. No production migration, worker enablement, live Meta call or delivery is claimed.
- **Next:** verify push/PR CI, then review the complete due-soon rule/preview UX and operational deployment runbook before any controlled tenant opt-in. Keep finance DUE/OVERDUE guard fail-closed.



### M7b-8 safety correction — submitted and past-due homework

- First push CI #46837876234 passed static and frontend jobs but failed one API test: the DST-gap test expected a candidate query at 03:00 local, which was correctly outside the 09:00–20:00 send window. The test clock is moved to 09:00 local after the spring gap; the dueAt snapshot remains 02:30 and is therefore already past.
- Whole-flow review identified that due-soon reminders must not reach students who have already submitted. Candidate SQL and the transactional event service now exclude SUBMITTED/GRADED/LATE submissions; PENDING remains eligible.
- Shared final-send now revalidates and locks the assignment submission after the student/enrollment locks. A completed submission is denied before rate reservation/provider call. Existing Portal and grading writers lock assignment first, so submission-first is observed and dispatch-first holds the assignment lock until the bounded provider request returns.
- Shared final-send also rejects a queued due-soon reminder after assignment dueAt has passed in the tenant IANA timezone. Assignment notifications with null dueAt remain unaffected.
- Added PostgreSQL coverage for submitted suppression, past-due suppression, and a submission insert blocked behind an in-flight provider request. CI for these corrections is pending.


### M7b-8 — verification and rollout safeguards

- V55, the tenant-local due-soon scheduler, transactional reminder ledger and outbox service passed push CI #46838892957 and PR CI #46838902665. Both workflows passed static, API Maven/PostgreSQL and frontend jobs.
- A test-only failure in the earlier #468378 runs was corrected: the DST-gap test now evaluates at 09:00 local, after the spring-forward gap and inside the configured send window. A second test-only failure in #468387 was corrected by stubbing the dispatch-preparation result before asserting the completed-submission denial. The corrected #468388/#468389 runs passed.
- Shared final-send now rejects homework messages after tenant-local dueAt and suppresses SUBMITTED/GRADED/LATE work. The PostgreSQL test serializes a new submission insert against an in-flight provider request using the same assignment-first lock order as Portal submission and teacher grading.
- Automation Center helper text now lists homework.assignment.due_soon and provides student_name/due_at mapping examples. PR CI #46839035496 passed all three jobs; push run #46839027125 had static and web passed, API still running at documentation time.
- Added a pilot runbook and documented safe environment flags. HOMEWORK_REMINDERS_ENABLED and WHATSAPP_DISPATCH_ENABLED remain false by default. No production migration, live Meta send, approved-template verification or tenant opt-in is claimed.



## WhatsApp template-management audit — provider sync fail-closed correction

- Reviewed template controller permissions/tenant context, local registration, provider synchronization/pagination, component parsing, variable mapping, UI loading/error/retry and final-send approved-template checks.
- Confirmed Meta template listing follows provider pagination and returns success only after all pages complete. Provider request failure/timeout does not call local sync.
- **Finding:** a previously APPROVED local template absent from a later successful complete provider list remained locally APPROVED. A deleted/removed provider template could therefore pass local approval checks and only fail after a send attempt.
- **Correction:** sync now snapshots the tenant's previously approved rows under the existing stable row-lock order. After a successful complete provider sync, any previously approved template not present as a valid provider template is marked PAUSED with a bounded reason and current check timestamp. New local PENDING_SYNC metadata is not paused merely because it has not yet been created in Meta. Invalid provider component metadata also fails closed.
- Added unit regressions for a missing approved template and invalid provider components. Provider failures remain non-mutating. CI pending.
- No credentials, provider templates or tenant settings were changed; no live Meta call was made by this audit.



### WhatsApp template-sync tenant lifecycle guard

- Source audit found that template synchronization was tenant-scoped but did not join the tenant lifecycle row. A suspended tenant with an enabled/CONNECTED WhatsApp settings row could still initiate an external Meta template-list request.
- The settings lookup now requires an ACTIVE tenant before decrypting credentials or calling Meta. Missing/suspended tenant returns the existing not-configured denial; no provider call or template update occurs.
- Added a regression test for missing/inactive tenant settings and the active-tenant join. CI pending.



### WhatsApp connection-check tenant lifecycle guard

- The connection test previously loaded tenant settings by tenant ID without checking tenant lifecycle, so a suspended tenant could still initiate an external Meta account lookup.
- The initial settings snapshot now joins an ACTIVE tenant. The conditional status update also requires the tenant to remain ACTIVE when the provider result is committed; suspension during the call produces a stale-result denial rather than updating connection state.
- Added a regression test proving missing/inactive tenant settings do not call the provider. CI pending.



### WhatsApp template-sync finalization race — corrected

- The earlier tenant lifecycle guard prevented suspended tenants from starting a template-list request, but the provider call runs outside a database transaction. A tenant could be suspended or its WABA/token configuration changed while Meta was responding; the old response could then update local template approval state for a no-longer-current configuration.
- Template sync now captures a non-plaintext configuration snapshot (WABA ID, Graph API version, encrypted access-token value, enabled state and connection state) before the provider request.
- The provider request remains outside a database transaction. After a complete successful response, the transactional apply step locks rows in the stable order tenant -> WhatsApp settings -> templates, requires the tenant to remain ACTIVE and the settings snapshot to remain unchanged/CONNECTED, then applies provider template state. Stale responses are discarded without local template mutation.
- Added unit regressions for suspension and settings changes between request and apply, plus a PostgreSQL 17 integration test for suspended-tenant rejection, changed-WABA rejection and successful current-snapshot application.
- The immediately preceding tenant lifecycle guard commit `44036e4bf1e1934adf26f7077e6e04983bdedc00` passed CI #46840642906 (static, API/PostgreSQL and frontend all successful).
- **This finalization correction is awaiting fresh push/PR CI; do not mark it verified until both workflows pass.** No live Meta call, credential change, production migration or template approval is claimed.


### WhatsApp provider template component validation — corrected

- **Finding:** Meta template parsing converted a missing/non-array components field to an empty JSON array. The local validator accepted an empty array and did not compare parsed component slots with the provider-reported variable count. A malformed/incomplete provider response could therefore mark a local template APPROVED with zero usable component metadata.
- **Correction:** Meta parsing now requires a non-empty component array with exactly one non-blank BODY text component. Local provider-template validation independently enforces the same BODY requirement and requires the parsed, supported component-slot count to equal the provider-reported variable count. Unsupported/duplicate slots, empty components and mismatched counts are skipped; any previously APPROVED local template missing from the valid complete result is PAUSED.
- Added Meta-client regressions for missing/empty components, service regressions for empty components and variable-count mismatch, and updated valid provider fixtures to include BODY metadata.
- The template-sync snapshot finalization implementation passed PR CI #46842883899 after correcting a test-only missing `ArgumentCaptor` import (initial CI #46842590679 failed at test compilation; static and web jobs passed). The component-validation correction is awaiting fresh CI.
- No live Meta response, approved production template, credential change, production migration or delivery is claimed.


### Meta Graph API egress restriction — corrected

- **Finding:** the Cloud API client accepted any HTTPS base URL. Because it sends the tenant's decrypted bearer token to that configured host, an incorrect or malicious `WHATSAPP_GRAPH_BASE_URL` could exfiltrate credentials or target an internal HTTPS service.
- **Correction:** the client now allows only `https://graph.facebook.com` (optionally port 443 and a root path), rejecting user-info, alternate hosts, custom ports, path prefixes, query strings and fragments. Connection-check and template-list inputs also validate phone/WABA IDs, non-blank tokens and the supported Graph API version format before any HTTP request.
- Added regressions for attacker-controlled hosts, host suffix tricks, loopback, custom ports, path/query overrides and invalid API inputs. No network call is made for rejected settings.
- The provider component validation and template-sync finalization code passed PR CI #46843607497 (static, API/PostgreSQL and web all successful). The egress restriction is awaiting fresh CI.
- No live Meta request or credential was used.


### WhatsApp template/provider audit — CI verification checkpoint

- Template-sync configuration snapshot finalization passed PR CI #1251 (run ID 46842883899): static, API Maven/PostgreSQL and web unit/build all successful.
- Provider component validation passed PR CI #1265 (run ID 46843607497): all three jobs successful. This covers missing/empty Meta components, required BODY metadata, parsed slot-count equality and pausing previously approved templates on invalid metadata.
- Meta Graph API egress restriction passed PR CI #1268 (run ID 46843893357): all three jobs successful. The client now sends bearer credentials only to the official HTTPS `graph.facebook.com` host and validates identifiers/API version before requests.
- Test-only CI failures were corrected without weakening assertions: #1249 caught a missing ArgumentCaptor import (fixed in `8825504ecfb34c5b6ebae1ab375b8bd7bd552b39`, then #1251 passed); #1263 caught over-escaped JSON literals in new test fixtures (fixed in `5a8419af29ed3f919ef968bb4f7b7058d887e1fc`, then #1265 passed).
- Template registration, provider pagination/fail-closed behavior, component parsing, variable mapping, UI loading/error/preview behavior, tenant lifecycle, stale-configuration rejection and Graph API destination validation have now been audited together.
- No live Meta request, production credential, approved live template, production migration or delivery is claimed. The WhatsApp worker remains default-disabled; finance reminder queueing remains fail-closed.
- **Next WhatsApp milestone:** webhook verification/signature validation and idempotent delivery-status processing. The audited WhatsApp package currently has no webhook controller/service or webhook-event migration; this remains not started.


## WhatsApp webhook foundation — verified

**Status: Verified in push CI #1285 and PR CI #1286.**

### Coverage

- Added a tenant-scoped public webhook route at GET/POST /api/v1/whatsapp/webhook/{tenantId}. SecurityConfig permits only this webhook path without JWT; the callback is authenticated by the tenant's configured Meta verification token and app secret.
- GET verification requires mode=subscribe and constant-time comparison with the decrypted tenant verification token; it returns only the challenge as text/plain.
- POST verifies X-Hub-Signature-256 with HMAC-SHA256 over the exact raw request bytes and constant-time digest comparison before JSON parsing.
- The controller rejects a declared or streamed body above 256 KiB. The reverse proxy must preserve X-Hub-Signature-256 and enforce its own request-size limit as well.
- Processing requires an ACTIVE tenant, holds shared tenant/settings row locks during the bounded database-only callback processing, and validates both WABA ID and phone-number ID against that tenant's settings. Delivery receipts remain processable when outbound sending is disabled.
- Delivery statuses SENT, DELIVERED, READ and FAILED are recorded with monotonic transitions. Tenant-scoped event keys deduplicate retries; recipient identifiers are converted to tenant-keyed fingerprints before storage.
- If a callback arrives before the outbound provider message ID is committed, the event remains RECEIVED and the endpoint returns 503 with Retry-After: 30. Repeated delivery retries the pending event; after ten attempts an unmatched event is retained as IGNORED for review.
- Raw webhook bodies, raw recipient phone numbers and inbound message text are not persisted. The event table retains hashes, provider status metadata and provider error codes.
- V56 adds provider delivery status columns, tenant-scoped webhook event storage, dedupe constraints and indexes. The tenant FK uses NO ACTION rather than cascading deletion so webhook audit evidence is not silently removed with a tenant record.
- WhatsApp message history now displays the latest provider delivery status and timestamp.

### Verification

- WhatsAppWebhookSignatureVerifierTest: 3 tests passed.
- WhatsAppWebhookPostgresTest: 6 PostgreSQL tests passed, covering tenant challenge verification, HMAC rejection, WABA/phone mapping, recipient mismatch, duplicate delivery, pending callback retry, SENT/DELIVERED/READ/FAILED progression and stale/out-of-order events.
- WhatsAppWebhookControllerTest: 4 tests passed, covering plain-text challenge response, bounded request body, 503 retry response and successful acknowledgement.
- Full API suite: 410 tests, zero failures/errors/skips in the latest CI run.
- Push CI #1285 (run ID 46855134588) and PR CI #1286 (run ID 46855144866) passed static checks, API Maven/PostgreSQL tests and frontend unit/build.
- The initial CI #1275/#1276 detected a stale fresh-schema migration assertion expecting version 55 after V56 was added. The assertion was updated to version 56 and expanded to verify webhook columns/table/constraints; CI #1277/#1278 then passed. Later webhook controller and terminal-failure/phone-mapping regressions are included in the final #1285/#1286 verification.

### Limitations and safety

- The callback URL is tenant-specific: https://<api-host>/api/v1/whatsapp/webhook/<tenant-uuid>. This matches the current per-tenant app-secret and verification-token model. A single shared Meta app/callback serving multiple tenants with one app secret requires a separate shared-app routing design and is not claimed here.
- Inbound message bodies are acknowledged but not processed or stored in this milestone. Inbound STOP/UNSUBSCRIBE consent revocation is therefore not yet implemented; do not enable production messaging until that compliance path is complete.
- Meta message-template status-update webhook fields are not yet processed. Template synchronization remains the existing explicit provider-sync flow.
- Webhook event retention is intentionally not automated. No purge job or destructive retention migration was added; define and approve a retention policy before production scale.
- CI verifies fresh PostgreSQL migration V56; V56 has not been applied to any production database.
- No live Meta credentials, webhook registration, production app approval, approved live template, delivery or inbound conversation is claimed. The WhatsApp worker remains default-disabled and finance reminder queueing remains fail-closed.
- Reverse-proxy/access logs must redact the hub.verify_token query parameter and preserve the signature header. Use HTTPS only.

### Next milestone

M7b-11: implement inbound STOP/UNSUBSCRIBE handling without storing message bodies, map the sender to a tenant-scoped consent fingerprint, persist a deduplicated consent-revocation event, and add PostgreSQL race tests proving that opt-out suppresses subsequent dispatch. Add template-status webhook handling separately after this consent safety milestone.


## M7b-11 — inbound STOP/UNSUBSCRIBE consent revocation

**Status: Verified in PR CI #1303 (run ID 46858399787).**

### Implemented

- The tenant-scoped signed webhook processor now recognizes text commands STOP, STOP ALL, UNSUBSCRIBE, CANCEL, END and QUIT.
- Sender numbers are normalized to E.164 in memory and immediately converted to a tenant-keyed fingerprint for durable event storage. The raw sender number and inbound message body are not persisted.
- V57 creates `whatsapp_inbound_events` with tenant-scoped uniqueness for provider message ID and event key, sender fingerprint, normalized keyword, provider timestamp, payload digest and a hashed consent evidence reference. The tenant FK does not cascade-delete the inbound audit evidence.
- A recognized command inserts its inbound event and invokes `WhatsAppConsentService.optOut(..., "INBOUND_KEYWORD", ...)` in the same webhook transaction. A failure rolls back both.
- Inbound opt-out and final dispatch use the same tenant + recipient-fingerprint PostgreSQL advisory transaction lock. If opt-out commits first, final preparation observes REVOKED and suppresses the provider request. If dispatch holds the lock first, inbound opt-out waits for the bounded provider request to finish, then commits.
- Ordinary inbound text is acknowledged but not stored or processed as a conversation. Unsupported non-text message types are ignored.
- Replay handling checks an existing provider message ID against the stored event key, sender fingerprint, normalized keyword and canonical payload digest. A conflicting reuse returns HTTP 409 instead of being silently counted as a duplicate.
- The inbound webhook processor caps total inbound messages at 500 per callback across all entries/changes, in addition to the 256 KiB request cap and per-change limits. Exceeding the cap returns 413 and the whole transaction rolls back.
- The opt-out payload digest is calculated from canonical non-content metadata (tenant, provider message ID, sender fingerprint, keyword and provider timestamp); raw message text is not hashed or persisted.

### Regression coverage

- `WhatsAppWebhookPostgresTest`: 12 tests, including STOP revocation, duplicate callback idempotency, unknown-sender revocation, ordinary-text non-storage, wrong phone-number rejection, conflicting provider-message-ID rejection and 600-message batch rejection with transaction rollback.
- `FinanceInvoiceReminderFinalSendPostgresTest`: 37 tests, including an inbound STOP webhook suppressing a subsequent non-finance final send, and an inbound STOP webhook demonstrably waiting on the same PostgreSQL advisory lock while a provider request is in flight.
- The concurrency test detects the waiting advisory-lock query through `pg_stat_activity` rather than relying on a sleep-only assertion.
- PR CI #1303 (run ID 46858399787) passed static checks, API Maven/PostgreSQL tests and frontend unit/build. The API suite reported 418 tests, zero failures, zero errors and zero skips; Maven BUILD SUCCESS.

### Limitations and operational safety

- Only recognized text commands are handled. Inbound conversation matching, staff assignment/replies and inbound content storage remain Phase 2 and are not implemented.
- Template-status webhook notifications are implemented and verified in M7b-12; see the section below. Live Meta subscription and callback routing remain external setup blockers.
- The callback remains tenant-specific because each tenant currently stores its own Meta app secret and verification token. A shared Meta app callback serving multiple tenants with one app secret is not claimed.
- Webhook/inbound event retention has no automated purge job. No destructive retention process was added; define an approved retention schedule before production scale.
- V57 and the preceding V56 webhook migration are verified against fresh CI PostgreSQL only and have not been applied to production.
- No live Meta webhook registration, production app approval, credentials, approved production template or delivery is claimed. The WhatsApp worker remains default-disabled and the finance reminder queue remains fail-closed.

### Next milestone

M7b-13: verify Meta app-level webhook subscription and callback routing, implement the template category lifecycle callback if supported by the configured Graph API version, and complete tenant/setup deployment-readiness checks. Keep sending disabled pending approved Meta setup and compliance review.


## M7b-12 — Meta template-status webhook processing

**Status: verified in push CI #1326 (run 46867392617) and PR CI #1327 (run 46867407053).**

- Added forward-only migration V58 with tenant-scoped `whatsapp_template_webhook_events`, exact-event and provider-template/timestamp uniqueness, normalized reason codes, payload digests and processing state. Added `provider_status_event_at` and `provider_status_event_key` to template metadata.
- The signed tenant webhook now handles the WABA-level `message_template_status_update` field after the existing raw-body HMAC verification and tenant/WABA match. It does not require a phone-number ID for this WABA-level change.
- Provider template ID, name, language, event and entry timestamp are validated. Raw callback JSON, rejection prose, sender numbers and message content are not stored.
- Exact duplicate callbacks are idempotent. Reuse of a provider template ID and timestamp with conflicting event data returns HTTP 409.
- Template updates lock tenant/settings first (existing webhook transaction), then the tenant-scoped template row, matching the final-send/template-sync lock order.
- Status timestamps are monotonic. Older callbacks are recorded as IGNORED and cannot reactivate a template after a newer pause/rejection. APPROVED and REINSTATED can map to APPROVED; REJECTED maps to REJECTED; pause/disable/archive/delete/appeal/flag/lock/pending and unknown future events fail closed to PAUSED.
- Meta Graph API template sync now requests `last_updated_time` and persists the provider timestamp. A sync snapshot with an older timestamp cannot overwrite a newer webhook-observed status. When the provider timestamp is unavailable, approval callbacks cannot reactivate a non-approved template after a completed sync.
- Template manager displays provider event time separately from local sync time.

### Regression coverage and verification

- New PostgreSQL cases cover approval, exact duplicate, stale approval after rejection, newer reinstatement, unknown-event fail-closed behavior, same-timestamp conflicting callback, cross-tenant template lookup and update waiting behind the final-send template read lock.
- Meta API client test verifies `last_updated_time` request/parse; template service test verifies provider timestamp persistence; fresh-schema migration test verifies V58, table, columns, unique constraint and indexes.
- Full API Maven/PostgreSQL suite: **426 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- Push CI #1326 and PR CI #1327 both passed static checks, API Maven/PostgreSQL tests and frontend unit/build.

### Limitations and operational safety

- No live Meta app subscription, WABA webhook registration, production credential or callback delivery is verified.
- The current webhook URL is tenant-specific and uses that tenant's stored Meta app secret/verification token. Configure each tenant's own Meta app default callback to `/api/v1/whatsapp/webhook/{tenantId}`. A single shared Meta app default callback serving many WABAs requires a separate WABA-to-tenant dispatcher and shared app-secret handling; that topology is not claimed.
- Template category-update and quality-update webhook fields are not implemented in this milestone.
- V58 is verified on fresh CI PostgreSQL only and has not been applied to production.
- The WhatsApp worker remains default-disabled and finance reminder queueing remains fail-closed.

### Next milestone

M7b-13: verify Meta app-level callback/subscription topology, implement category lifecycle updates if supported by the configured Graph API version, and continue the tenant/setup deployment-readiness audit. Keep production sending disabled until Meta registration, approved templates, consent and operational controls are verified.


## M7b-13 — shared Meta app-level callback routing

**Status: verified in push/PR CI #1373 (run 46873978762) and #1378 (run 46874312754).**

- Added GET/POST /api/v1/whatsapp/webhook/meta while preserving the existing tenant-specific /{tenantId} callback.
- Shared GET verification uses WHATSAPP_META_SHARED_WEBHOOK_VERIFY_TOKEN; it fails closed when unset. This is separate from the Meta App Secret used for POST HMAC validation.
- Shared POST reads bounded original request bytes, parses only enough untrusted WABA metadata to locate active tenant settings, then validates X-Hub-Signature-256 against candidate encrypted tenant Meta App Secrets before any event processing.
- Supports multiple WABAs and multiple Meta Apps on one app-level callback: the valid app secret selects only tenant settings belonging to the signed app. A mixed-app callback payload is rejected atomically.
- Message/status/inbound changes are routed by the WABA + phone_number_id pair. WABA-level message_template_status_update events are routed to matching active tenant configurations using the verified app secret.
- V59 adds a preflight duplicate check and unique index on (business_account_id, phone_number_id). If existing duplicate phone mappings are present, migration aborts with an actionable error; no rows are changed or deleted.
- The existing tenant processor is reused after signature verification, preserving its tenant/WABA/phone validation, opt-out, delivery-status and template-status handling. No second webhook processing pipeline was added.
- Tests added: WhatsAppSharedWebhookPostgresTest covers shared verification token, multi-WABA message routing, WABA-level template-status fan-out across tenants sharing a WABA, mixed Meta App Secret rejection before writes, and V59 duplicate-phone constraint. WhatsAppSharedWebhookControllerTest covers challenge response, body-size rejection and Retry-After behavior.
- **CI status:** pending. Do not mark this milestone verified until push and PR workflows pass static, API/PostgreSQL and frontend checks.

### Shared callback setup

1. Configure WHATSAPP_META_SHARED_WEBHOOK_VERIFY_TOKEN in the API runtime secret manager. Use the same random verify token in each Meta App Dashboard that targets this shared callback. Do not commit the value.
2. Each tenant continues to store its own encrypted Meta App Secret, WABA ID and Phone Number ID in tenant WhatsApp settings.
3. Configure each Meta App callback URL as https://<api-host>/api/v1/whatsapp/webhook/meta, then subscribe the relevant WABAs to the required webhook fields.
4. Preserve X-Hub-Signature-256 and the original raw body through the reverse proxy; enforce HTTPS and the 256 KiB request limit at the edge; redact hub.verify_token from access logs.
5. Confirm each (WABA ID, Phone Number ID) maps to one tenant. Resolve any pre-existing duplicate mapping manually before V59 is applied.

### Limitations and safety

- The shared verification token must be configured and shared across Meta Apps using this one callback. The previous tenant-specific route remains available for tenants that use separate callback URLs/tokens.
- A callback containing entries signed by different Meta Apps is rejected; Meta sends each App's callback independently.
- Template-status events are WABA-level and are fanned out only to active tenant settings whose stored App Secret matches the verified callback. A tenant without a matching local template records the event as ignored through the existing processor.
- V59 is only a forward migration tested by CI; it has not been applied to production. No live Meta callback, app subscription, credential, template approval or message delivery is claimed.
- WhatsApp worker remains default-disabled; finance DUE/OVERDUE queue remains fail-closed.

### Next milestone

Complete M7b-13 CI and test the shared callback with the configured reverse-proxy body/signature behavior. Then audit tenant suspension, WhatsApp settings changes, credential rotation and role permissions as one lifecycle slice. Category/quality/account webhook fields remain a separate follow-up after their exact Meta payload contracts are verified.


## M7b-13 — shared Meta app-level callback and tenant settings lifecycle

**Status: verified in push/PR CI #1373 (run 46873978762) and #1378 (run 46874312754).**

- The shared /api/v1/whatsapp/webhook/meta callback supports multiple WABAs and Meta Apps while preserving the tenant-specific callback. Original raw-body HMAC-SHA256 verification is required before event processing; tenant App Secrets remain encrypted and tenant-AAD protected.
- Message/delivery/inbound changes route by WABA + Phone Number ID. WABA-level template status changes fan out only to active tenant settings whose decrypted App Secret matches the verified signature. Mixed-App callback payloads fail atomically.
- V59 enforces one tenant owner per (business_account_id, phone_number_id) mapping. Its preflight aborts on existing duplicates without changing or deleting rows.
- The settings lifecycle audit found that WhatsAppSettingsService.save() locked the settings row without first locking/rechecking the tenant lifecycle row. It now locks tenants first, rejects missing or non-ACTIVE tenants, then locks settings. This matches final-send lock order.
- WhatsAppSettingsLifecyclePostgresTest.settingsSaveWaitsForTenantSuspensionAndRejectsAfterItCommits verifies the save request is blocked by a concurrent tenant suspension using pg_stat_activity/pg_blocking_pids; after suspension commits, the save is rejected and settings remain disabled.
- WhatsAppSettingsServiceTest covers inactive-tenant rejection. tenantRequestFence.d.ts was added so strict TypeScript can type the shared JS tenant request fence used by settings UI.
- Fresh migration coverage now expects V59 and asserts uq_tenant_whatsapp_waba_phone.

### CI corrections found and resolved

- CI #1366 exposed a stale fresh-migration assertion (expected V58 instead of V59) and test fixtures that reused the same WABA/phone pair across concurrently running tenants. Fixtures now generate a unique numeric Phone Number ID per tenant while retaining the WABA mapping needed by each test; no production uniqueness rule was weakened.
- The frontend build also exposed a missing declaration for tenantRequestFence.js; a matching .d.ts was added.
- CI #1373 passed static, API/PostgreSQL and frontend jobs: **434 API tests, 0 failures/errors/skips; BUILD SUCCESS**.
- CI #1378 passed static, API/PostgreSQL and frontend jobs after the settings lifecycle change: **436 API tests, 0 failures/errors/skips; BUILD SUCCESS**.

### Limitations and operational safety

- Shared callback deployment still requires WHATSAPP_META_SHARED_WEBHOOK_VERIFY_TOKEN in the API runtime secret manager and the same high-entropy verify token configured in each Meta App Dashboard targeting the shared route. The value is not committed.
- Preserve the original request body and X-Hub-Signature-256 header through the reverse proxy, enforce HTTPS and the documented request-size limit, and redact hub.verify_token from access logs.
- V59 is verified against fresh CI PostgreSQL only; it has not been applied to production. No live Meta app registration, WABA subscription, credential, approved production template or delivery is claimed.
- WhatsApp worker remains default-disabled; finance DUE/OVERDUE queueing remains fail-closed.

### Next milestone

M7b-14: finish the browser-level tenant-switch/role matrix for WhatsApp settings and template management, then implement category/quality/account webhook fields only after verifying their exact Graph API payload contracts. Keep production dispatch disabled until a controlled Meta setup and compliance review are complete.


## M7b-14 — tenant-safe settings and WhatsApp UI request lifecycle

**Status: verified in push CI #1396 (run 46875183014) and PR CI #1397 (run 46875204012).**

- SettingsPage now remounts its tenant-owned state when the active tenant changes. Pending requests are invalidated by the existing tenant request fence.
- Institute settings are no longer editable or saveable until the current tenant's GET /settings request succeeds. A load failure leaves the form unavailable and exposes Retry; save is disabled during load and while another save is in flight. This prevents an early empty-object PUT from overwriting existing tenant preferences before the initial read completes.
- A tested settingsCanSave helper centralizes the tenant-present, loaded, not-loading and not-saving preconditions.
- WhatsAppTemplatesPanel now hides prior-tenant template rows during the render/effect gap and continues to fence async load/sync/register/mapping responses by tenant and request sequence.
- WhatsAppMessagesPanel now uses the shared tenant request fence plus separate load and mutation sequence counters. Tenant changes/unmounts clear rows, errors, messages and busy state; stale list and cancellation responses cannot update a different tenant's view.
- tenantRequestFence.test.js is now included in the web test:unit script. The suite reports **38 tests passed, 0 failed**; TypeScript project build and Vite production build passed.
- settingsPreferences.test.js now covers settingsCanSave for missing tenant, not-yet-loaded, loading, saving and ready states. Existing tenantRequestFence tests cover tenant switch, cleanup and logout invalidation.
- Backend settings lifecycle is covered by M7b-13: save locks tenant before settings and rejects after concurrent suspension; PostgreSQL test verifies the actual lock wait.
- Push CI #1396 and PR CI #1397 passed static checks, API Maven/PostgreSQL and frontend unit/build. API suite: **436 tests, 0 failures/errors/skips; BUILD SUCCESS**.

### Limitations

- The web package currently has Node unit tests and TypeScript/Vite builds but no browser automation dependency or authenticated browser E2E harness. Tenant-switch rendering and role controls are therefore covered by request-fence/helper tests and build checks, not a real browser session.
- No production database migration, live Meta callback, credential, template approval or message delivery is claimed. WhatsApp worker remains default-disabled; finance DUE/OVERDUE remains fail-closed.

### Next milestone

M7b-15: complete a browser-level role/tenant matrix for settings, template manager and message history when a browser test harness is available; then implement Meta category/quality/account webhook lifecycle fields only after confirming their exact supported Graph API payload contracts.


## M7b-15 — browser authorization matrix and Settings API read protection

**Status: Verified in PR CI #1411 (run 46879197876); matching push CI #1410 (run 46879186818) was still running when this documentation commit was prepared.**

### Findings and corrections

- The institute Settings route and sidebar item were previously available to every authenticated user. The page also requested GET /settings regardless of whether the user had institute-settings permission.
- SettingsController.get() had no method-level authorization even though PUT already required INSTITUTE_OWNER or settings.manage. Since SecurityConfig permits any authenticated principal to reach controller methods, a tenant user without settings-management permission could read the entire tenant settings JSON.
- Added the same method-security expression to GET: INSTITUTE_OWNER or settings.manage. SettingsControllerTest now verifies the GET and PUT method annotations.
- Added a SettingsGuard and matching sidebar visibility rule. The route is available to INSTITUTE_OWNER or users with one of the specific settings/WhatsApp permissions. General institute settings are fetched/rendered only for INSTITUTE_OWNER or settings.manage; WhatsApp settings, templates and message history are requested independently only for their corresponding permissions.
- Preserved the backend owner-role fallback explicitly, so a legacy owner session without a redundant settings.manage authority still sees the settings form and matches the API's authorization expression.

### Browser harness and coverage

- Added pinned @playwright/test 1.65.1, apps/web/playwright.config.ts, an npm run test:e2e script and Chromium installation/browser execution to the web CI job.
- The browser suite uses representative persisted sessions and deterministic mocked API responses. It exercises actual Chromium navigation, route guards, panel visibility, request scoping, error/retry, sign-out/sign-in and tenant A → tenant B transitions. It does **not** claim a live authenticated backend session or real provider calls.
- 11 browser tests cover: anonymous redirect; owner access; owner-role fallback; institute-admin WhatsApp grants; template-only access; message-history-only access; WhatsApp-settings-only access; institute-settings-only access; no-permission redirect/navigation; settings-load failure/retry with no premature save; and sign-out/login across two tenants without prior-tenant settings/template/message data appearing.
- Secret inputs remain blank after settings load; mocked settings responses expose only configured flags, not credential values.
- Frontend unit suite: **38 tests passed**. Playwright Chromium suite: **11 tests passed**. TypeScript project build and Vite production build passed.
- API Maven/PostgreSQL suite: **437 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- PR CI #1411 (run 46879197876) passed static checks, API/PostgreSQL tests and frontend unit/E2E/build jobs.
- Initial E2E iterations #1404–#1409 exposed test-harness assumptions rather than production regressions: React StrictMode replays effects in Vite development, and the template title appears in more than one rendered node. Assertions now compare unique requested resource paths, model both initial failed reads before explicit retry, and select the intended visible heading. No production assertions or security gates were weakened.

### Remaining limitations

- Browser API calls are mocked; there is not yet a browser test that starts the real Spring API, creates test tenants/users, logs in against the real auth endpoint and proves server-side 403/tenant isolation through the browser.
- API read authorization is enforced by @PreAuthorize and its method annotation is covered by unit reflection tests, but a dedicated MockMvc method-security integration test remains a follow-up.
- No production migration, live Meta app/WABA registration, credentials, approved production template or message delivery is claimed. WhatsApp worker remains default-disabled; finance DUE/OVERDUE queueing remains fail-closed.

### Next milestone

M7b-16: add a backend-backed authenticated browser fixture using isolated CI PostgreSQL tenant/user records; verify real owner/admin/denied-user API responses and cross-tenant data isolation. Then continue the exact-contract review for Meta category, quality and account webhook events. Keep production dispatch disabled.


## M7b-16 — Institute Setup Center vertical-slice hardening

**Status: Push CI #1440 (run 46881179084) passed all three jobs. PR CI #1441 (run 46881194866) had static and API jobs passed; frontend browser/build job was still running when this documentation update was prepared.**

### Coverage and findings

Reviewed the tenant-facing Institute Setup Center end to end: /owner/setup route/sidebar, InstituteSetupPage, /api/v1/institute-setup controller, profile/progress writes, tenant context, role authorities, V19 setup schema, readiness checks and the platform-admin setup write controller.

### Corrections

- Setup route and sidebar are now permission-aware. INSTITUTE_OWNER, setup.read, setup.manage, settings.manage or dashboard.read can reach the read workspace; users without those permissions are redirected and do not mount the setup API panel.
- dashboard.read / setup.read users receive a read-only view. Editable fields are disabled and profile/progress/ready/go-live writes are disabled or hidden. setup.manage, settings.manage and INSTITUTE_OWNER retain write access.
- Fixed the load-error dead-end: previously, a missing data object returned only a progress indicator and hid the error indefinitely. The page now exposes the error and a Retry action.
- Added tenant request fencing and a tenant-keyed render guard. Old tenant responses cannot replace the current tenant setup profile. Multi-request write flows check the captured tenant fence before continuing after each await.
- The next-step path now performs one progress update for the next step instead of writing the current step and then issuing a second update for the next step.
- Ready-for-review now requires the computed readiness checks and preserves the actual completed-step list instead of marking every step complete. Go Live remains readiness/status gated.
- Institute and platform-admin profile/progress write methods now use transactional boundaries, so profile row creation, tenant/profile updates, go-live timestamps and audit writes are not partially committed.
- Invalid profile/progress inputs are validated before ensureProfile creates a row. Completed-step payloads must be a JSON array of unique, known setup step names; invalid current steps now return a validation error rather than an unchecked IllegalArgumentException.
- Setup GET permission now explicitly includes setup.manage, matching the route manage role and write policy.

### Regression coverage and verification

- Added InstituteSetupControllerTest: invalid current step, unknown completed step, duplicate completed step and invalid profile do not create a setup row; write transaction and permission annotations are asserted.
- Added PlatformInstituteSetupControllerTest: platform profile/progress writes remain transactional and require platform.institutes.manage.
- Extended Chromium browser suite with read-only dashboard reader, setup manager write, no-permission route/nav, setup-load failure/retry and tenant A to tenant B setup reload cases.
- Latest push API suite: **443 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- Frontend unit suite: **38 tests passed**.
- Playwright Chromium suite: **16 tests passed**.
- TypeScript and Vite production build passed.
- Push CI #1440 (run 46881179084) passed static, API/PostgreSQL and frontend unit/E2E/build jobs. PR CI #1441 (run 46881194866) static/API passed; frontend job was still running at documentation time.

### Limitations

- Browser tests use deterministic mocked API responses and seeded persisted sessions; they are browser UI/route tests, not a real Spring-authenticated end-to-end fixture.
- PlatformInstituteSetupPage still needs route-id request fencing and a retryable load state. Platform backend writes are now transactional, but the platform UI slice is not yet complete.
- No migration was required or applied. No production tenant data was changed.

### Next milestone — M7b-17

Finish Platform Institute Setup UI request sequencing/error retry; then build a backend-backed browser fixture with real CI PostgreSQL tenants/users to prove owner/admin/denied-user server authorization and cross-tenant isolation. Continue the remaining Meta category/quality/account webhook contract review separately.

## Platform institute setup — M7b-17 (2026-12-02)

- **Whole-flow scope reviewed:** platform institute list and setup routes; PlatformInstituteController and PlatformInstituteSetupController; platform-admin role and platform.institutes.read/manage authorities; setup profile migration V19; profile/progress writes and audit records; frontend route, API calls, loading/error/empty states and navigation between institute IDs.
- **Finding — mutating GET:** GET /api/v1/platform/institutes/{tenantId}/setup called ensureProfile, inserting an institute_setup_profiles row during a read. Removed the insert from the GET path and changed the profile lookup to tenants LEFT JOIN institute_setup_profiles. Explicit profile/progress writes still create the row transactionally. Added a Mockito regression asserting overview performs no JDBC update and uses the left join.
- **Finding — stale institute response:** PlatformInstituteSetupPage did not fence requests when the route ID changed. A delayed response for institute A could overwrite the page after navigation to institute B. Added tenant request fencing plus per-load and per-save sequence checks; stale completions cannot update state or trigger a reload under the new route ID.
- **Finding — failed initial load exposed an editable empty form:** the previous page rendered the form after a failed GET because error made the loading guard false. The revised page shows a retryable error state and does not expose write controls until the selected institute has loaded successfully.
- **Finding — platform read-only UI mismatch:** the platform setup and list pages displayed write controls to users with only platform.institutes.read, although backend writes require platform.institutes.manage. The revised UI hides management actions and disables fields for read-only platform administrators.
- **Finding — list lifecycle gaps:** PlatformInstitutesPage had no visible loading/empty state, no retry action, no request-sequence cleanup, and no client-side duplicate-submit guard. Added loading, retryable error and empty states, request fencing, basic name/slug validation, and mutation busy states.
- **Regression coverage:** PlatformInstituteSetupControllerTest.overviewIsReadOnlyAndDoesNotCreateSetupProfileAsGetSideEffect; new Playwright spec covers read-only platform admin, failed setup load/retry/no premature writes, late response after institute A→B navigation, and empty/read-only institute list.
- **Migration:** no migration added or applied. Existing V19 schema remains unchanged.
- **Limitations:** Playwright tests use mocked HTTP responses and a seeded PLATFORM_ADMIN session. They verify browser rendering and request behavior, not a live Spring Security session or real CI tenant database. The backend-authenticated browser fixture remains outstanding.
- **WhatsApp impact:** no provider, dispatch, consent, webhook or automation behavior changed. Worker remains default-disabled; finance DUE/OVERDUE remains fail-closed.
- **Verification:** push CI #1447 (run 46890883628) and PR CI #1448 (run 46890895054) both passed static, API/PostgreSQL and web jobs. API suite: 444 tests, 0 failures, 0 errors, 0 skipped; frontend unit suite: 38/38; Chromium Playwright suite: 21/21; TypeScript and Vite production build passed.

### M7b-18 next steps

1. Enforce READY_FOR_REVIEW as a server-side prerequisite for GO_LIVE in both tenant and platform setup progress endpoints, with row locking and idempotent already-live handling.
2. Add controller regression tests and a platform browser test for the state transition.
3. Build a backend-authenticated browser fixture using isolated PostgreSQL tenants and real platform-admin test users; verify read/manage authorization and cross-tenant isolation.
4. Revisit Meta category/quality/account webhook payload contracts after the platform setup state machine is verified.
### M7b-17 verification correction

- Initial push CI #1446 (run 46890294361) passed static checks and all 444 API tests but exposed two Playwright fixture/assertion issues: React StrictMode replays the initial effect (so the failure mock must cover both initial requests), and the broad accessible-name locator for Go Live also matched the Review & Go Live step-navigation button. The test now uses an exact action-name match and accounts for StrictMode replay.
- Added explicit frontend read-permission gates to both platform institute pages. Platform administrators lacking platform.institutes.read now see an access-denied state and do not issue platform institute API requests; management controls still separately require platform.institutes.manage.
- Added a browser regression for the no-read-permission case. Follow-up CI is required before this correction is marked verified.
### M7b-18 finding discovered during final review

- Both tenant and platform setup progress controllers check required data counts before GO_LIVE, but neither currently requires the persisted setup status to be READY_FOR_REVIEW. A caller with the relevant manage authority can skip the review state by sending GO_LIVE directly when readiness counts are satisfied.
- The tenant-facing UI currently gates this transition, but frontend gating is not an authorization/state-machine boundary. The platform setup UI also needs to mirror the backend transition rule.
- **Status:** finding confirmed by source review; implementation and regression tests are the next milestone. No GO_LIVE state or production tenant data was changed in this run.

## M7b-18 — Go-live state transition enforcement and setup read purity

**Status: implementation committed; CI verification in progress.**

### Coverage checklist
- [x] Tenant setup controller progress endpoint.
- [x] Platform setup controller progress endpoint.
- [x] Setup profile row locking for progress writes.
- [x] Setup profile row locking for profile writes, serializing profile changes with go-live evaluation.
- [x] Tenant setup overview GET no longer inserts a setup profile.
- [x] Tenant setup overview uses a tenant LEFT JOIN so a tenant without a setup profile remains readable.
- [x] Existing readiness-count checks retained for first GO_LIVE transition.
- [x] Existing READY_FOR_REVIEW prerequisite enforced by the server.
- [x] GO_LIVE retry is idempotent and does not rewrite go_live_at.
- [x] A GO_LIVE setup cannot be downgraded through the progress endpoint.
- [x] Platform setup Go Live button requires READY_FOR_REVIEW.
- [x] Tenant setup UI already enforced READY_FOR_REVIEW; rechecked and retained.
- [x] Tenant and platform controller regression tests added.
- [x] Platform browser tests added for DRAFT-disabled and READY_FOR_REVIEW-enabled Go Live action.
- [ ] Real PostgreSQL concurrency integration for simultaneous profile update and go-live transition.
- [ ] Backend-authenticated browser fixture with real Spring Security users and isolated tenant records.

### Findings and fixes
- **Finding — state transition bypass:** both tenant and platform progress endpoints previously checked readiness counts but accepted GO_LIVE without checking the persisted setup status. A caller with manage authority could bypass READY_FOR_REVIEW by calling the API directly. Both endpoints now lock the setup profile row and require persisted READY_FOR_REVIEW before the first GO_LIVE transition.
- **Finding — concurrent progress/profile writes:** both setup profile update and progress update now lock the same setup profile row in the transaction. This serializes profile fields that feed readiness checks with the go-live transition, and serializes competing progress transitions.
- **Finding — live-state downgrade:** a live setup cannot be changed back to DRAFT, CONFIGURING or READY_FOR_REVIEW through the progress endpoint. A repeated GO_LIVE request returns successfully without rewriting go_live_at or reapplying progress fields.
- **Finding — tenant GET side effect:** tenant setup overview previously called ensureProfile() and inserted a setup row on GET. The GET now uses tenants LEFT JOIN institute_setup_profiles, matching the platform read-only behavior. Explicit profile/progress writes still create the profile transactionally.
- **Finding — platform UI mismatch:** PlatformInstituteSetupPage could enable Go Live based on completed-step count while the persisted status was still DRAFT/CONFIGURING. The action now additionally requires READY_FOR_REVIEW. The tenant-facing UI already had this guard and was retained.
- **Readiness:** the original required profile/academic-year/class/subject/batch/faculty checks remain in place for the first transition. No readiness check is bypassed.
- **Schema:** no migration was required; existing setup_status and go_live_at fields are used. No migration was applied.

### Regression coverage
- Tenant controller: read-only overview, direct GO_LIVE from CONFIGURING rejected, READY_FOR_REVIEW transition retains readiness checks, already-live retry does not rewrite timestamp, and downgrade rejected.
- Platform controller: direct GO_LIVE from CONFIGURING rejected, READY_FOR_REVIEW transition retains readiness checks, already-live retry is idempotent, and downgrade rejected.
- Playwright: DRAFT with all preceding steps complete still has Go Live disabled; READY_FOR_REVIEW with preceding steps complete enables Go Live.
- The new controller unit tests assert the SELECT ... FOR UPDATE guard is used. A dedicated PostgreSQL lock-contention test is still outstanding and is not claimed as complete.

### Commits
- Tenant controller: 6ff424c7e8a361cce064e51e2446cb55b01b27ce
- Platform controller: 8633f16f8d4dce38605b790d31782b4f54fd8cff
- Tenant controller regression tests: c454b8ded1e65f7bbd738b44c929fa4d606d2c1e
- Platform controller regression tests: e64e049549f13cec47697d8db53beeab5bdc85af
- Platform UI gate: de211a3e40297e4f034070ccf649dfa0c6a51ae8
- Platform Playwright coverage: 9136d44d04d144ab6fe0b15b3702edede2bc7b35

### Verification
- Push/PR workflow associated with head 9136d44d04d144ab6fe0b15b3702edede2bc7b35: CI #1460 (run 46906951421) was in progress when this section was written.
- Static job passed. API PostgreSQL and frontend jobs were still running; no final pass is claimed.
- Previous M7b-17 baseline remains: API 444 tests, frontend unit 38/38, Playwright 21/21, TypeScript/Vite build passed.

### Limitations and next steps
1. Complete CI #1460 and correct any test failures without relaxing assertions.
2. Add PostgreSQL concurrency tests proving setup-profile row locking serializes updateProfile and progress/GO_LIVE requests.
3. Build the backend-authenticated browser fixture with actual Spring Security users and isolated PostgreSQL tenants.
4. Continue platform setup role and tenant-isolation audit.
5. Resume WhatsApp category/quality/account webhook payload contract review only after setup lifecycle verification.

No GO_LIVE state was changed in production. No data was deleted, no secret was altered, and no migration was applied.


### M7b-18 PostgreSQL concurrency follow-up

- Added `InstituteSetupStateTransitionPostgresTest.goLiveWaitsForConcurrentSetupProgressAndRejectsTheCommittedNonReviewState`.
- The test creates an isolated CI tenant/setup profile, holds a real PostgreSQL `SELECT ... FOR UPDATE` lock, invokes the transactional tenant progress controller on a second connection, verifies the controller is blocked via `pg_stat_activity` and `pg_blocking_pids`, then releases the lock and verifies the controller rejects the committed CONFIGURING state without setting `go_live_at`.
- The test uses only a dedicated CI fixture and cleans up only the fixture rows it creates. It does not touch production data.
- Commit: `11599e4f579f4f1760729759d3de15f40dafdcc8`.
- CI for this commit has not yet been observed; do not mark the new PostgreSQL test as passed until the workflow result confirms it.


### M7b-18 CI follow-up — 2026-12-02
- CI #1460 (run 46906951421) completed successfully for the controller state-transition guards, frontend READY_FOR_REVIEW gate and the two new Playwright cases: static, API/PostgreSQL and web jobs all passed.
- CI #1465 (run 46907242096) includes the added PostgreSQL lock-contention test. Static passed and API Maven/PostgreSQL job completed successfully. The web job was still executing the Playwright suite at the time of this update; final workflow completion is pending.
- The PostgreSQL test has therefore passed its API job execution, but the overall #1465 workflow is not yet marked fully passed.


### M7b-18 final verification — CI #1465

**Status: Verified.** Workflow run 46907242096 completed successfully on 2026-12-02.

- Static source/migration checks: passed.
- API/PostgreSQL: **453 tests passed, 0 failures, 0 errors, 0 skipped; Maven BUILD SUCCESS.**
- New `InstituteSetupStateTransitionPostgresTest`: 1/1 passed. It verified actual PostgreSQL row-lock waiting and rejection after the CONFIGURING state was re-read.
- Frontend unit tests: **38/38 passed.**
- Chromium Playwright: **23/23 passed**, including the two new DRAFT-disabled / READY_FOR_REVIEW-enabled Go Live cases.
- TypeScript and Vite production build: passed.
- CI #1460 (run 46906951421) also passed static, API/PostgreSQL and web jobs for the controller/UI changes before the dedicated PostgreSQL concurrency test was added.

Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46907242096


## M7b-19 preflight — backend-authenticated browser fixture

**Status: architecture audit in progress; no fixture implementation committed yet.**

### Confirmed integration points
- Real login route: `POST /api/v1/auth/login` in `AuthController`, backed by `AuthService.login`.
- Real identity route: `GET /api/v1/auth/me`.
- `AuthService` authenticates against ACTIVE tenant slug, tenant-scoped email, ACTIVE user and BCrypt password hash; JWT carries tenant/user identity and authorities.
- `JwtAuthenticationFilter` reloads current roles/permissions from PostgreSQL on each authenticated request, so the browser fixture must seed `users`, `roles`, `permissions`, `user_roles` and `role_permissions` consistently.
- `AuthRateLimitFilter` uses Redis and deliberately fails closed with 503 when Redis is unavailable. A real login browser job therefore requires a Redis service; it must not bypass or disable this security filter.
- `application.yml` requires a test JWT secret for application startup. The WhatsApp credential cipher also needs a test-only encryption key. The browser job must supply ephemeral CI-only values, never repository/production secrets.
- WhatsApp dispatch and homework reminders are default-disabled and must remain disabled in the fixture. No Meta credentials or provider calls are needed.
- Existing Playwright tests seed a localStorage session and mock API responses. They validate browser UI behavior but do not exercise the real login route, JWT filter, Redis rate limiter or live PostgreSQL tenant boundaries.

### Next implementation
1. Add a dedicated backend-browser CI job with an isolated PostgreSQL database and Redis service; confirm whether the application needs RabbitMQ at startup or for enabled listeners before choosing the minimal service set.
2. Start the real Spring API with ephemeral test-only JWT/encryption values, all outbound/WhatsApp/homework workers disabled, and a readiness health check.
3. Seed two isolated ACTIVE test tenants plus owner/admin/denied users, BCrypt password hashes, role/permission joins and setup profiles using only CI fixture data.
4. Drive the actual login form in Chromium; verify `/auth/me`, tenant-specific institute setup responses, owner/admin permissions, denied access and cross-tenant isolation.
5. Add cleanup that deletes only the unique fixture tenants created by the test. Do not use a shared or production database.
6. Keep the existing mocked Playwright suite; the backend-authenticated suite is additive.

### Limitations
- No backend-authenticated browser fixture exists yet.
- Redis-backed auth throttling is fail-closed; the fixture cannot run with Redis absent.
- Test JWT and encryption values must be generated per CI run and never committed.
- No Meta credentials, WhatsApp worker activation, production migration or live message is involved.

### Verification
- Auth service, JWT filter, rate-limit filter and application configuration were source-reviewed on the audit branch.
- CI #1465 passed: 453 API/PostgreSQL tests, 38 frontend unit tests, 23 Chromium tests and TypeScript/Vite build.
- Documentation CI #1474 was still running its web job at the time this preflight was recorded.


### M7b-18 additional profile-write lock regression — pending CI

- Added `InstituteSetupStateTransitionPostgresTest.profileUpdateWaitsForGoLiveEvaluationSetupProfileLock`.
- This second PostgreSQL concurrency case holds the setup-profile row lock in one transaction, starts the real transactional tenant profile update in another, verifies it waits on the same `SELECT setup_status ... FOR UPDATE` lock, then releases the lock and confirms the profile update commits.
- This proves the profile-update path uses the same lock as GO_LIVE evaluation; the earlier test proves GO_LIVE itself waits and re-reads the persisted status.
- Commit: `a3917d5b7aed1efd41f8eb5ab5d8cf6a5e18702b`.
- CI #1479 (run 46908365488): static passed; API/PostgreSQL and web jobs were in progress at the last check. This additional test is not marked passed until the workflow completes.


### M7b-18 additional profile-write concurrency — verified

CI #1479 (run 46908365488) completed successfully on 2026-12-02:
- Static source/migration checks: passed.
- API/PostgreSQL: **454 tests passed, 0 failures, 0 errors, 0 skipped; Maven BUILD SUCCESS.**
- `InstituteSetupStateTransitionPostgresTest`: **2/2 passed**. The first test proves GO_LIVE waits for a setup-profile lock and rejects the re-read CONFIGURING state; the second proves tenant profile updates wait behind the same setup-profile lock.
- Frontend unit: **38/38 passed.**
- Chromium Playwright: **23/23 passed.**
- TypeScript/Vite production build: passed.

Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46908365488

## M7b-19 — real Spring-authenticated browser fixture

**Status: implementation committed; CI verification pending.**

### Scope audited
- AuthController login, logout and /auth/me routes.
- AuthService tenant slug/status lookup, tenant-scoped email lookup, ACTIVE user check, BCrypt verification, JWT issuance and refresh-token persistence.
- AuthRateLimitFilter Redis-backed login throttling and fail-closed behavior.
- JwtAuthenticationFilter current-role/permission reload from PostgreSQL and tenant-context lifecycle.
- SecurityConfig stateless JWT chain and CORS.
- V1/V2 identity schema and seeded bootstrap role behavior; V8/V19/V41/V45/V50 permission catalog; V59 WhatsApp routing schema.
- Frontend login form and persisted Zustand session.
- Settings, institute setup, WhatsApp settings, templates and message-history protected endpoints.
- Tenant-scoped template/message list and cancellation operations.

### Implementation
- Added a dedicated backend-browser CI job with disposable PostgreSQL 17, Redis 7 and RabbitMQ 4 services.
- The job starts the actual Spring Boot API and waits for its health endpoint.
- JWT signing and WhatsApp encryption keys are generated ephemerally inside the CI step; no repository or production secrets are read or changed.
- Added a SQL fixture that creates two ACTIVE tenants, owner/admin/teacher users, tenant-owned roles and permission joins, setup profiles, one tenant-specific template and one pending message per tenant. Password hashes are generated with PostgreSQL pgcrypto BCrypt.
- Added a Playwright test that submits the actual login form to Spring Security, reads the persisted browser session and calls protected API routes with the real JWT.
- Owner A and Owner B are verified against /auth/me, settings, institute setup, WhatsApp settings, templates and message history.
- Institute Admin access is checked against the same management routes.
- A dashboard-only teacher is allowed to read setup but receives 403 for settings and WhatsApp management endpoints.
- Cross-tenant list filtering is verified for templates and messages. Attempting to cancel Tenant B's message using Tenant A's token returns 404; Tenant B's pending message remains unchanged.
- Existing mocked Playwright coverage remains unchanged. The new spec skips outside the isolated backend-browser CI job.
- WhatsApp dispatch, homework reminders and demo accounts remain disabled. No provider request is made.

### Test data and safety
- Fixed UUIDs and fixture credentials exist only in the disposable projexa_e2e service database.
- Test password: Projexa-E2E-Only-2026!; only a BCrypt hash is inserted.
- Fixture tenants/users/templates/messages are not production records. The CI service database is destroyed with the job.
- No production secrets, external credentials, real phone numbers, live Meta account or approved provider template are used.

### Verification
- Existing API/PostgreSQL and mocked Chromium suites remain in the normal CI jobs.
- The new backend-authenticated browser workflow must complete successfully before this milestone is marked verified.
- The browser test proves actual Spring login/JWT/Redis rate-limit behavior and protected endpoint authorization, but it is not a live Meta integration test.

### Next
1. Confirm the new backend-browser job passes on push and PR.
2. If CI exposes a schema/permission or app-startup dependency mismatch, correct the fixture/job without bypassing filters or weakening authorization.
3. Add tenant-B denial checks for remaining consent and setup write endpoints where the existing API contract supports them.
4. Continue the exact-contract audit for Meta account/category/quality webhook payloads only after backend-authenticated tenant isolation is verified.


### M7b-19 CI hardening — RabbitMQ test credentials

The disposable backend-browser service now provisions a dedicated non-guest RabbitMQ account and configures the API with that account. This avoids RabbitMQ's loopback-only restriction on the built-in guest user when the API connects through the GitHub Actions service port mapping. The username/password are fixed test-only service credentials scoped to the disposable job container; no production or repository secret is used.


### M7b-19 full-application startup finding and correction

The first full backend-browser startup exposed a real Spring bean-wiring defect that the focused service tests had not exercised. FinanceInvoiceReminderPreflightService had both a public JdbcTemplate constructor and a package-private JdbcTemplate/Clock test constructor, but neither was annotated for injection. Spring therefore attempted default-constructor instantiation and failed before the API could start.

**Correction in progress:** explicitly annotate the production JdbcTemplate constructor with @Autowired while retaining the fixed-Clock constructor for deterministic unit tests. Added FinanceInvoiceReminderPreflightServiceSpringWiringTest using AnnotationConfigApplicationContext to reproduce the exact bean-instantiation path. The full backend-browser workflow remains the integration verification gate.


### M7b-19 second full-context wiring finding

After the finance preflight constructor was fixed, the next full Spring Boot startup exposed the same constructor-selection defect in WhatsAppTenantRateLimitService: its production JdbcTemplate constructor and test-only limit-override constructor were both unannotated.

**Correction in progress:** annotate the production JdbcTemplate constructor with @Autowired and retain the configurable constructor for tests. Added WhatsAppTenantRateLimitServiceSpringWiringTest using AnnotationConfigApplicationContext. Full application startup remains the integration gate; do not treat the isolated constructor tests as proof that the complete application context is healthy.


### M7b-19 third full-context wiring finding

A source-level constructor audit of the WhatsApp package identified another Spring component with a production configuration constructor plus a package-private test constructor: MetaWhatsAppCloudApiClient. Its @Value-configured production constructor was not explicitly selected. This would be the next application-context failure after the two previously corrected services.

**Correction in progress:** annotate the production Graph API URL constructor with @Autowired and add MetaWhatsAppCloudApiClientSpringWiringTest using AnnotationConfigApplicationContext with an explicit official Graph API test URL. No HTTP request is made by the wiring test.


### M7b-19 SecurityFilterChain startup defect

The real API startup progressed past bean construction and exposed a Spring Security configuration error: AuthRateLimitFilter was positioned relative to JwtAuthenticationFilter, but Spring Security only accepts registered standard filter classes as the insertion anchor. The custom JWT filter has no registered order, so SecurityFilterChain creation failed.

**Correction committed:**
- Place AuthRateLimitFilter before the standard SecurityContextHolderFilter.
- Place JwtAuthenticationFilter after SecurityContextHolderFilter, ensuring the security context exists before JWT authentication is set.
- Disable servlet-container auto-registration for both Filter beans with disabled FilterRegistrationBean instances. They now execute only in the Spring Security chain, avoiding duplicate outer-container execution.
- Added SecurityFilterRegistrationTest for both disabled registrations.
- Extended the real browser test to verify Redis-backed login throttling: after four valid fixture logins, sixteen further failed attempts are allowed and the next attempt returns HTTP 429.

The full backend-browser job remains the integration gate. No authentication filter was removed or bypassed.


### M7b-19 CORS-safe rate-limit placement

The rate limiter must run after Spring Security's CorsFilter so a 429 response to a browser preflight-approved cross-origin login request still carries the allowed-origin headers. Its final order is after CorsFilter and before UsernamePasswordAuthenticationFilter. JWT authentication remains immediately after SecurityContextHolderFilter. The real browser regression asserts that the 21st login request receives HTTP 429, not a browser CORS/network error.


### M7b-19 final filter-chain ordering refinement

The final custom-filter order now uses only standard Spring Security anchors: CorsFilter runs first, AuthRateLimitFilter runs immediately after CORS (so browser-visible 429 responses retain CORS headers), and JwtAuthenticationFilter runs before UsernamePasswordAuthenticationFilter (after CORS and SecurityContextHolder initialization). Both filters are disabled for outer servlet-container registration and execute only once inside the security chain.


### M7b-19 readiness probe isolation

The backend-browser job now distinguishes HTTP application startup from aggregate dependency health: it accepts an Actuator health HTTP response of 200 or 503 as proof that the API server is listening, while the real browser login, protected-route and Redis rate-limit assertions remain mandatory. This prevents an unrelated optional health contributor from holding the fixture in a ten-minute readiness loop; an unavailable database/Redis still causes the actual API tests to fail. The job logs a concise warning when aggregate health is 503 and does not print environment values or secrets.


## M7b-19 — real Spring-authenticated browser tenant isolation — VERIFIED

**Verification date:** 2026-12-02

Both push and pull-request workflows completed successfully on the same audit-branch head.

- Push CI #1502, run 46916028799: all four jobs passed — static, API/PostgreSQL, web, and Backend-authenticated browser tenant isolation.
- PR CI #1503, run 46916043847: all four jobs passed — static, API/PostgreSQL, web, and Backend-authenticated browser tenant isolation.
- API suite: **459 tests, 0 failures, 0 errors, 0 skipped; Maven BUILD SUCCESS**.
- Backend-authenticated Chromium spec: **1 end-to-end scenario passed** on both push and PR.
- Existing frontend unit, mocked browser, TypeScript and Vite production-build jobs passed.

### Real authentication and tenant assertions

The isolated backend-browser job provisions disposable PostgreSQL 17, Redis 7 and RabbitMQ 4 services, starts the actual Spring Boot application, and seeds two disposable tenants with real BCrypt password hashes and database role/permission joins. The browser submits the actual login form to the Spring login endpoint; the issued JWT is then used for protected API requests through the real Spring Security and JWT filters.

Verified in the browser scenario:
- Institute Owner A and Owner B authenticate and resolve the correct tenant via /auth/me.
- Institute Admin authentication and permitted settings/WhatsApp reads.
- Dashboard-only teacher can read institute setup but receives 403 for settings and WhatsApp management routes.
- Tenant-filtered template and message lists return only the current tenant's rows.
- Tenant A cannot cancel Tenant B's pending message; the endpoint returns 404 and Tenant B's record remains unchanged.
- Own-tenant message cancellation succeeds.
- Redis-backed login rate limiting is exercised; the next request after the configured threshold returns HTTP 429.

The browser test intentionally mocks unrelated dashboard widget endpoints; login/logout/identity requests and the explicit protected API assertions use the actual backend. The CI fixture uses only disposable service databases, ephemeral JWT/encryption keys and test-only users. WhatsApp dispatch, homework reminders and demo accounts remain disabled. No Meta credential, real recipient or live provider request is used.

### Full-application startup defects found and fixed

The real Spring context exposed constructor-selection issues in FinanceInvoiceReminderPreflightService, WhatsAppTenantRateLimitService and MetaWhatsAppCloudApiClient. Explicit production-constructor injection annotations and focused Spring wiring tests were added.

The same startup exposed invalid custom filter ordering in SecurityConfig. The final chain uses standard Spring Security anchors: CORS first, rate limiting after CORS, JWT authentication after SecurityContextHolder initialization and before username/password authentication. Both custom filters are disabled for outer servlet-container auto-registration to prevent duplicate execution. The browser scenario verifies an observable 429 response rather than a browser CORS failure.

The API readiness probe only establishes that the HTTP server is listening; successful real login, protected-route checks and Redis throttling remain mandatory. A 503 aggregate health response is not treated as proof that dependencies work.

**Status supersedes earlier M7b-19 notes in this file that described the dedicated browser job as pending.**

Run links:
- https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46916028799
- https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46916043847

## M7b-20 — Meta template category and quality webhook contract audit — IN PROGRESS

### Confirmed implementation gap

Source review of WhatsAppSharedWebhookService and WhatsAppWebhookService confirms that the shared router currently forwards message_template_status_update and messages; other provider fields are counted as ignored. The tenant processor likewise ignores all non-message/non-template-status fields. Meta template-category and template-quality callbacks therefore do not currently update local template metadata.

### Official payload contract reviewed on 2026-12-02

- message_template_quality_update supplies previous_quality_score, new_quality_score, message_template_id, message_template_name and message_template_language; the event timestamp is entry.time. Scores documented by Meta are GREEN, YELLOW, RED and UNKNOWN.
- template_category_update has two distinct shapes. An impending change contains correct_category, new_category (the category that is current now) and category_update_timestamp. A completed change contains previous_category and new_category. The impending event must not change the active category early.
- phone_number_quality_update reports throughput/messaging-limit changes, not the template quality score. It identifies the display phone number and event; max_daily_conversations_per_business is the current limit field. Meta's current reference says current_limit and old_limit were scheduled for removal in February 2026, so new implementation must not depend on them.
- account_update is WABA-level and includes multiple event types such as ACCOUNT_RESTRICTION, ACCOUNT_VIOLATION, ACCOUNT_DELETED, DISABLED_UPDATE, PARTNER_APP_UNINSTALLED and ACCOUNT_RECONNECTED. Optional fields vary by event.
- account_alerts includes alert severity/status/type plus a free-text alert_description. Account callbacks can also contain free-text remediation and rejection-reason data.

Official Meta references:
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/message_template_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/template_category_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/phone_number_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts

### Safety decisions for implementation

- Persist template quality scores as provider metadata with a monotonic event timestamp; do not confuse template quality with phone-number throughput.
- Persist impending category changes as pending metadata only; apply category changes only on a valid completed event or a later authoritative provider sync.
- Use tenant-scoped idempotency and monotonic timestamp handling for both event types.
- Never store raw account_alerts descriptions, remediation prose, or arbitrary provider payloads. Store normalized event/restriction/severity codes and a digest only.
- Route phone-number-scoped account signals only when the display-number mapping is unique within the verified WABA; ambiguous or unmatched numbers must fail closed or be explicitly ignored with an audit outcome, never fan out blindly.
- Account-level restrictions must be modelled separately from the technical connection status. Dispatch gating will be added only for documented message-sending restrictions and disabled-account states, with expiry/reinstatement ordering tests.

### Next implementation steps

1. Add a forward-only V60 migration for template quality/category watermarks, pending category metadata and a normalized deduplicated signal-event ledger.
2. Extend the shared WABA router to fan out only the verified template-category and template-quality fields to tenants using the verified Meta App.
3. Implement strict payload parsers for both documented category event shapes and all documented quality-score values.
4. Add PostgreSQL tests for impending-versus-completed category changes, stale events, duplicate/conflicting timestamps, unknown scores, wrong tenant and shared-WABA routing.
5. Reconcile category metadata with provider sync timestamps so an older sync cannot overwrite a newer webhook observation.
6. Keep account_update, account_alerts and phone_number_quality_update for a separate V61 account/phone operational-state milestone after V60 passes.

No V60 migration or live Meta callback has been applied in this audit run. M7b-20 remains in progress until implementation and push/PR CI pass.


## M7b-20 — Meta template quality/category signals — IMPLEMENTED; VERIFICATION PENDING

Implementation commits on `audit/continuous-bugfix-loop-2026-11`:
- `15800b6f` — V60, tenant webhook processor, shared WABA routing, template metadata API/UI and PostgreSQL regression suite.
- `0c3d6143` — reject stale category snapshots and preserve a pending category until provider data confirms the change.- `d804535b` — stale provider snapshot regression.
- `e7f3d905` — scheduled-category regression for a newer snapshot that still reports the old active category.
- `8caca9ba` — fresh migration test expects V60 and asserts new schema objects.
- `adef38ad` — shared-WABA category callback fan-out regression.

### Coverage

- V60 adds template quality score and event watermark, pending category/scheduled timestamp, category webhook watermark, and provider category-sync timestamp.
- Adds `whatsapp_template_signal_webhook_events` with tenant/event uniqueness, provider-template/timestamp/type uniqueness, normalized enum checks, processing-state constraints and indexes. No raw callback body, recipient, rejection prose or alert description is stored.
- Tenant webhook processor validates Meta `message_template_quality_update` and both `template_category_update` forms. Quality score is metadata only; it does not imply approval or phone throughput.
- Impending category change stores a pending category without changing the active category. Completed category change applies only when timestamp and previous/current category preconditions pass.
- Duplicate callbacks are idempotent; conflicting reuse of a provider template/timestamp/type returns HTTP 409; stale callbacks are recorded as ignored.
- Shared WABA router authenticates the raw-body HMAC first and fans out quality/category events only to tenant settings matching the uniquely verified Meta App Secret.
- Graph API template sync now compares `last_updated_time` against category event/sync watermarks. Older snapshots cannot replace newer category state; a newer snapshot that still reports the current category does not prematurely apply a scheduled category change.
- Template list API exposes quality/pending-category metadata; template manager displays both separately from provider approval status.

### Regression coverage added

`WhatsAppTemplateSignalWebhookPostgresTest` includes:
1. Quality update, exact duplicate and stale event.
2. Unknown quality score rejected without ledger insert.
3. Impending category remains pending until completed event.
4. Stale category callback cannot restore an older pending category.
5. Shared WABA quality and category signals reach only tenants using the verified Meta App Secret.
6. Provider sync ordering: older snapshot ignored, still-current category retains pending state, completed provider snapshot applies category, stale sync cannot revert it.
7. Conflicting quality callback reusing the same tenant/template/provider timestamp returns HTTP 409; the original ledger row and quality score remain unchanged.

`PhaseOnePostgresMigrationTest` now expects V60 and checks the signal ledger, quality/pending-category columns and unique provider event constraint.

### Verification state

- Source-level delimiter checks passed for the three changed production Java files.
- Signal insert SQL placeholder count: 12 placeholders / 12 arguments.
- V60 filename/version and required schema objects checked.
- Full Maven/PostgreSQL, Playwright and production build have **not** been verified for this commit.
- Latest successful CI still belongs to the previous code/doc checkpoint (push #1502/#1505 and PR #1503/#1506, runs 46916028799, 46917669947 and 46917680569); no Actions run is currently associated with head `8caca9ba`. Do not treat those earlier runs as verification of V60.
- The current tool session cannot dispatch a new workflow run; a normal repository push/Actions run is required before marking M7b-20 VERIFIED.

Official Meta contracts reviewed 2026-12-02:
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/message_template_quality_update
- https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/template_category_update

No V60 production migration, live Meta callback, credential change, worker activation or message delivery has occurred.

### Next

1. Obtain a full push and PR CI run for head `8caca9ba`; fix any failures before marking verified.
2. Verify the migration on a fresh CI PostgreSQL database and the six new PostgreSQL regression scenarios.
3. Continue M7b-21 for phone-number throughput and WABA account lifecycle signals only after M7b-20 passes.


### M7b-20 CI compile correction — verification still pending

- Push CI #1517 (run 46924266349) and PR CI #1518 (run 46924743091) both failed before tests executed. Static and web jobs passed; API and backend-authenticated browser jobs both stopped at Maven test compilation.
- Exact compile defect: `WhatsAppTemplateSignalWebhookPostgresTest` accidentally contained a stale-provider-sync assertion block inside `impendingCategoryChangeRemainsPendingUntilCompletedProviderEvent`, where local variables `service` and `tokenCiphertext` were not declared. The complete provider-sync ordering scenario already exists in the dedicated `olderGraphTemplateSnapshotCannotOverwriteNewerCategoryWebhookObservation` test.
- Removed only the misplaced duplicate block and its now-unused Timestamp import. Commit: `ddd6b565deaf2fffcfca6b00f17bdde19b513061`.
- This correction is a test-source fix; production code and V60 are unchanged. The next full API/PostgreSQL and backend-browser run must pass before M7b-20 is VERIFIED. No workflow run is currently associated with the correction commit, so no post-fix CI pass is claimed.
- Existing static/web success on #1517/#1518 is not sufficient to verify V60. No production migration, live callback, secret change or dispatch activation occurred.


### M7b-20 additional replay-conflict regression

- Added `conflictingSignalReusingProviderTemplateTimestampIsRejected` to prove a second quality callback with the same tenant/template/provider timestamp but a different score returns HTTP 409 and does not overwrite the original event or quality score.
- Commit: `6afaf4e6916774d7c786a5a2350e1fec02369b9b`.
- Total authored PostgreSQL signal scenarios: seven. Execution remains pending a full post-fix CI run.


## M7b-20 post-correction verification checkpoint — 2026-12-02 23:39 IST

- Confirmed PR #10 remains open, draft and unmerged; head is `6776c7e58086a260d5aacd9418e76300231a7255`, base is `feat/phase-1-auth-access` at `458fa5628e0cca60500046887c17be3011e731d4`.
- GitHub compare confirms the test correction commit `ddd6b565deaf2fffcfca6b00f17bdde19b513061` is an ancestor of the current head. The follow-on replay-conflict test commit `6afaf4e6916774d7c786a5a2350e1fec02369b9b` is also in that history.
- Re-fetched `services/api/src/test/java/com/projexa/coaching/whatsapp/WhatsAppTemplateSignalWebhookPostgresTest.java` from the audit branch (374 lines). The misplaced duplicate provider-sync block and unused `Timestamp` import are absent; the dedicated provider-sync ordering test remains, and the conflicting same-timestamp replay test is present.
- Re-fetched V60 migration and confirmed the signal ledger's tenant/event and provider-template/timestamp/type uniqueness constraints plus normalized value and processing-state checks.
- GitHub Actions lookup for the current head returned no push or pull-request runs. The earlier #1517/#1518 failures are pre-correction runs and cannot verify the corrected head.
- The CI workflow is configured for pushes to `audit/**` and pull requests targeting `feat/phase-1-auth-access`. This documentation checkpoint is being committed on the audit branch to obtain a fresh full workflow run; it does not change application code or migration SQL.
- M7b-20 remains **IN PROGRESS** until the new API/PostgreSQL, frontend, Playwright and backend-authenticated browser jobs pass. No Maven/PostgreSQL execution is claimed from this tool session.
- Repository comparison remains 849 commits ahead / 0 behind at the inspected pre-checkpoint head. No base-branch change, merge, production migration, data deletion, secret change or live Meta send occurred.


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


## M7b-21a — Meta phone-number throughput signal implementation (verified)

Implementation date: 2026-12-03.

Coverage:
- Added forward-only V61 migration with a duplicate/malformed verified-display-number preflight and a unique WABA + normalized display-number expression index. Existing mappings are never rewritten or deleted; migration aborts with an actionable error if the preflight finds conflicts.
- Added `whatsapp_phone_signal_webhook_events` with tenant-scoped event identity, tenant/WABA-bound HMAC phone fingerprint, provider timestamp, normalized event/tier, payload digest and processing status. Raw display numbers and raw callback bodies are not stored.
- Added strict `phone_number_quality_update` parsing for documented `ONBOARDING` / `THROUGHPUT_UPGRADE` events and `max_daily_conversations_per_business` tiers. Deprecated `old_limit` / `current_limit` fields are not used.
- Tenant-specific callback requires the payload display number to match the saved provider-verified display number.
- Shared callback routes phone-level signals by WABA + normalized verified display number to exactly one tenant; it does not fan the event out to every tenant sharing the WABA.
- Per-tenant/phone PostgreSQL advisory transaction lock serializes the provider timestamp watermark; exact duplicates are idempotent, stale events are recorded as ignored, and conflicting same-timestamp events return HTTP 409.
- Settings API and UI expose the business messaging limit/throughput tier separately from technical connection status. The tier does not enable/disable dispatch or alter final-send policy.
- HMAC fingerprint is keyed with the existing tenant-bound WhatsApp credential cipher and includes WABA identity; plain unsalted phone hashes are not used.

Files/commits:
- V61 migration: `e4c4e088b3cd935ebfe0fe9f3e2caeb41603a323`
- Phone normalization utility: `f85193630a4b94305ddbebf9a2f0ca7ee8ac4947`
- Tenant webhook processing: `4f9c1a5b3241eeb543bd5581cce9c4a14d254634`
- Shared routing: `e94361125dc129f7d2d5ce7e74e78180ca3d8610`
- Settings summary: `b388214be06810f87af14d60ddcf800a5649ec9d`
- Settings UI: `09cce93fbf999c8ce67ea3f705e367da9f1ab364`
- PostgreSQL tests: `7c42287154c7cbf7ddf108ffb2e71c92248a4723`
- Migration assertions: `2fe4d2870288436ea08cc5d759b45120c224846d`
- Static-brace correction in settings service: `1082ba6e8d928ce385c2ef3a0f25dc7d8420f823`
- Settings-test interaction correction: `c3720210d3b3d31b376b47b87a944d031b38c419`
- Processed-event fingerprint assertion correction: `db482f1037c8aa724a1d312f855d22a2103ecbd3`

Regression coverage authored:
1. Valid throughput signal, duplicate replay and stale timestamp suppression.
2. Unknown event and tier rejection without persistence.
3. Conflicting same-timestamp tier callback returns HTTP 409.
4. Shared WABA routes a phone-level event to exactly one verified tenant.
5. Tenant-specific callback rejects missing or mismatched verified display number.
6. Normalized WABA/display-number uniqueness rejects duplicate tenant ownership.
7. Settings summary returns the latest processed tier while preserving connection status.
8. HMAC assertion verifies the stored phone fingerprint is tenant/WABA-bound.

Verification:
- Raw source brace/parenthesis checks are balanced for all changed Java files after the settings-service correction.
- Initial push #1542 / PR #1544 static job failed on an extra closing brace in `WhatsAppSettingsService.get()`; corrected in `1082ba6e`.
- Push CI #1562 (`46958408523`) and PR CI #1563 (`46958420814`) both passed all four jobs: static, API/PostgreSQL, web, and backend-authenticated browser tenant isolation.
- API: 472/472 tests passed, 0 failures, 0 errors, 0 skipped. `PhaseOnePostgresMigrationTest` passed against PostgreSQL 17.12 with Flyway version 61; the V61 fresh migration/schema assertions passed.
- Frontend unit tests: 38/38 passed. Playwright: 23/23 passed. Real Spring-authenticated browser tenant isolation: 1/1 passed. TypeScript/Vite production build passed.
- Vite emitted a non-blocking large-chunk warning (842.65 kB minified main bundle) and existing MUI `use client` directive warnings; track bundle splitting separately, not as a V61 blocker.
- The initial corrected-head API run exposed two test issues: connection-test mock expected one query after the optional metadata lookup, and a fingerprint assertion selected both processed and stale rows. The connection test now remains independent of optional metadata lookup, and the assertion selects the latest PROCESSED row. Final #1562/#1563 runs pass.
- V61 has not been applied to production. No live Meta callback or delivery is claimed.

Next:
- Obtain full push and PR CI on the corrected branch head.
- Fix any migration/test/runtime failures conservatively and rerun.
- Only after V61 passes, begin M7b-21b account lifecycle signals.


## M7b-21b — Meta account lifecycle / alert contract audit (in progress)

Contract review date: 2026-12-03. Official references:
- `account_update`: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update
- `account_alerts`: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts

Confirmed current payload details:
- `account_update` is WABA/Messaging-account scoped. It includes `ACCOUNT_RESTRICTION`, `ACCOUNT_VIOLATION`, `DISABLED_UPDATE`, `ACCOUNT_DELETED`, `ACCOUNT_OFFBOARDED`, `ACCOUNT_RECONNECTED`, partner install/uninstall/add/remove, and other non-messaging lifecycle/pricing/verification events.
- `ACCOUNT_RESTRICTION.restriction_info` is an array. The event may contain multiple restriction codes and optional expiration values. `remediation` is free text and must not be stored.
- `DISABLED_UPDATE.ban_info.waba_ban_state` values are `DISABLE`, `REINSTATE`, and `SCHEDULE_FOR_DISABLE`; `waba_ban_date` is a display string, not a reliable event watermark.
- `ACCOUNT_VIOLATION` supplies a normalized `violation_type`; a violation event alone is not proof that messaging is currently restricted.
- Some account-update events include a single phone's `phone_number` display value. Those must route by WABA + normalized provider-verified display number; WABA-level events may fan out only to active tenants matching the verified Meta App Secret.
- Partner events can include `waba_info.waba_id` different from `entry.id`, plus `partner_app_id`, `owner_business_id`, `solution_id` and partner IDs. The current shared router discovers candidate App Secrets from `entry.id`; this is not sufficient to safely route all partner events to a customer WABA. Do not implement partner fan-out until an explicit Meta App/WABA relationship mapping is designed.
- `account_alerts` uses `entity_type` = BUSINESS, PHONE_NUMBER or CURRENT_STATUS_ID. BUSINESS alerts identify a business portfolio; PHONE_NUMBER/CURRENT_STATUS_ID alerts identify a phone_number_id. Route phone alerts through V59's WABA + phone_number_id ownership mapping and business alerts at WABA scope. Do not assume `entity_id` is always a WABA ID.
- Alert severity/status/type are normalized fields. `alert_description` is free text and can include business names and remediation instructions; never persist it. Store normalized codes, a tenant-scoped entity fingerprint, provider timestamp and digest only.

Dispatch policy decision:
- Only documented messaging restrictions should block the corresponding outbound action. Calling-only/add-phone restrictions must not accidentally disable messaging.
- `DISABLE`, `ACCOUNT_DELETED`, `ACCOUNT_OFFBOARDED`, confirmed partner-app uninstall/removal and `RESTRICTED_BIZ_INITIATED_MESSAGING` require fail-closed send protection.
- `REINSTATE`, `ACCOUNT_RECONNECTED` and `PARTNER_APP_INSTALLED` must not automatically re-enable local dispatch; require a successful safe connection revalidation and explicit tenant enablement.
- `ACCOUNT_VIOLATION` and account alerts are recorded as operational warnings unless a separate documented restriction is present.
- Utility-template-only restrictions must be checked against the selected template category rather than globally blocking marketing/authentication templates.

Current code finding:
- Shared and tenant webhook processors still ignore `account_update` and `account_alerts` fields; no normalized account-state ledger or final-send restriction revalidation exists yet.
- Partner-event routing is a concrete architecture blocker because `entry.id` and `waba_info.waba_id` can differ and the settings model does not yet persist a Meta App ID / explicit partner mapping.
- No V62 migration or account lifecycle handler has been created in this audit step.

Next:
1. Design V62 normalized account-event ledger and per-tenant operational state without storing raw descriptions or remediation text.
2. Add explicit Meta App ID / partner WABA relationship mapping before processing PARTNER_* events.
3. Implement exact phone-specific vs WABA-wide routing and replay/monotonic protections.
4. Add final-send checks for only the documented messaging restrictions, preserving local enabled/disabled state.
5. Add PostgreSQL tests for disable/reinstate, account deletion/offboarding, calling-only restriction non-blocking, utility-only category behavior, partner mapping, account alerts and cross-tenant routing.


## M7b-21b implementation preflight — 2026-12-03

Status: IN PROGRESS; no account-lifecycle code or V62 migration created in this pass.

Repository state rechecked:
- PR #10 remains open, draft, unmerged and targets `feat/phase-1-auth-access`.
- Head at start of this audit: `73b54f6c5b349a2575da02b6a67768b17fc9c09d`; base SHA: `458fa5628e0cca60500046887c17be3011e731d4`.
- V61 and V60 implementations remain present on the dedicated audit branch.

Interconnected source audit:
- `WhatsAppSharedWebhookService.process` validates and routes template status, template quality/category, phone throughput and messages. It does not currently recognize `account_update` or `account_alerts`; these currently fall through to the ignored/unrouted count. No account restriction is persisted or applied to dispatch.
- Shared callback candidate Meta App Secrets are selected using `entry.id` WABA mappings. Partner events may identify a customer WABA separately in `waba_info.waba_id`; routing by entry WABA alone is insufficient. Partner events must remain unsupported until an explicit Meta App ID ↔ partner WABA ↔ tenant mapping is designed and verified.
- Phone-level throughput routing already uses WABA + normalized provider-verified display number and rejects missing/ambiguous mappings. Account phone-level events should reuse this identity path where the provider payload supplies a display number; PHONE_NUMBER alert entities use the existing WABA + phone_number_id mapping instead.
- `WhatsAppWebhookService.process` currently has separate branches for template status, template signals, phone signals and messages. Account event parsing must be a separate strict branch and must not be mixed into template status/quality.
- `WhatsAppSettingsService.get` joins only ACTIVE tenants and adds the latest processed throughput summary. Any account-health summary must preserve the distinction between local enabled/connection status and provider operational restrictions.

Concrete gap:
- Unknown webhook fields are safely ignored today, but this means Meta account restrictions/disable/delete/offboard events do not currently stop an otherwise eligible outbound send. Until account-state persistence and final-send revalidation are implemented and verified, live dispatch must remain disabled.

Implementation constraints for V62:
1. Use a forward-only migration with preflight checks; never auto-repair or delete ambiguous existing ownership rows.
2. Persist normalized event/restriction/alert codes, timestamps, digest and keyed entity fingerprints only. Do not persist raw `alert_description`, remediation prose, full callback bodies or unnecessary phone/business identifiers.
3. Model account operational state separately from local connection_status, tenant status and tenant WhatsApp enabled flag.
4. Distinguish WABA-level, phone_number_id-level and business-portfolio-level entities. Reject unresolved or ambiguous ownership; never fan out phone alerts to all tenants in a shared WABA.
5. Do not treat ACCOUNT_VIOLATION or an alert alone as proof of a messaging restriction. Only exact documented outbound-messaging restrictions may block corresponding action/category.
6. REINSTATE, ACCOUNT_RECONNECTED and partner install events must not auto-enable the worker or tenant configuration.
7. Add the final-send check in the existing dispatch/preflight path, with a consistent lock order and immediate state revalidation; do not add a second dispatcher.
8. Partner events remain blocked until Meta App ID / partner-WABA ownership is explicit and signature candidate selection is proven for that payload contract.

Verification: source inspection only for this preflight. No V62 code, migration, tests or CI are claimed. Next: design the V62 schema and ownership mapping, then implement one WABA-level non-partner event slice with PostgreSQL replay/tenant tests before adding phone alerts or partner lifecycle events.


## M7b-21b — official account webhook contract re-audit (2026-12-03)

**Status: contract audit complete; V62 implementation not started.** This re-audit used the current audit branch head `286738abd778318896bd08f109e0cce807f37eaf`, not prior summary text.

### Reverified CI on the current code head
- Push workflow #1571 (run 46959926941): all four jobs passed — static, API/PostgreSQL, frontend and backend-authenticated browser tenant isolation.
- PR workflow #1572 (run 46959941610): all four jobs passed.
- API: 472 tests, zero failures/errors/skips; Maven BUILD SUCCESS.
- Frontend unit: 38/38; Playwright: 23/23; backend-authenticated browser scenario: 1/1; TypeScript/Vite build passed.
- `WhatsAppTemplateSignalWebhookPostgresTest` ran 13/13 tests in the API log, including V60 template signal and V61 phone-throughput cases.
- Workflow job logs were inspected. The PostgreSQL duplicate-key/foreign-key/lock-timeout log entries are expected negative/concurrency test cases; the Maven suite completed successfully.

### Source-level account webhook gap
- `WhatsAppSharedWebhookService` and `WhatsAppWebhookService` currently route template status/quality/category, phone throughput and `messages`. `account_update` and `account_alerts` are not persisted or applied; they currently follow the unknown-field/ignored path.
- `WhatsAppDispatchPreparationService` loads only tenant connection credentials, and `WhatsAppDispatchPolicyService` checks tenant enabled/connection state, approved template, variable mapping and consent. There is no provider account restriction state in final-send policy yet.
- The final-send check must be extended in the existing policy/preparation path; do not create a second dispatch engine.

### Current Meta account_update contract
Official reference: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_update

Supported event inventory in the current reference includes:
`ACCOUNT_DELETED`, `ACCOUNT_RESTRICTION`, `ACCOUNT_VIOLATION`, `AD_ACCOUNT_LINKED`, `AUTH_INTL_PRICE_ELIGIBILITY_UPDATE`, `BUSINESS_PRIMARY_LOCATION_COUNTRY_UPDATE`, `DISABLED_UPDATE`, `MM_LITE_TERMS_SIGNED`, `PARTNER_ADDED`, `PARTNER_APP_INSTALLED`, `PARTNER_APP_UNINSTALLED`, `PARTNER_CLIENT_CERTIFICATION_STATUS_UPDATE`, `PARTNER_REMOVED`, `VOLUME_BASED_PRICING_TIER_UPDATE`, `ACCOUNT_OFFBOARDED`, `ACCOUNT_RECONNECTED`, and `CALLING_TIER_UPDATE`.

Important payload rules:
- `entry.id` is the outer Messaging/WABA identifier for ordinary account events.
- For `PARTNER_ADDED` and `PARTNER_REMOVED`, `value.waba_info.waba_id` identifies the customer Messaging account. The outer `entry.id` can identify the partner-side account. Do not route those events by `entry.id` alone.
- `PARTNER_APP_INSTALLED` / `PARTNER_APP_UNINSTALLED` include `partner_app_id`; `PARTNER_REMOVED` may instead require matching the configured partner business ID in `solution_partner_business_ids`.
- `DISABLED_UPDATE` states are `DISABLE`, `REINSTATE`, and `SCHEDULE_FOR_DISABLE`. Use the webhook event timestamp for ordering; `waba_ban_date` is a human-readable date string, not a reliable event watermark.
- `ACCOUNT_RESTRICTION` can include multiple `restriction_info` entries and an optional `phone_number` for phone-scoped events. Preserve scope; do not turn every restriction into an account-wide ban.
- `remediation` is free text and must not be persisted.

### Restriction semantics — do not over-block
Meta lists these restriction types: `RESTRICTED_ADD_PHONE_NUMBER_ACTION`, `RESTRICTED_BIZ_INITIATED_AND_USER_INITIATED_CALLING`, `RESTRICTED_BIZ_INITIATED_MESSAGING`, `RESTRICTED_BUSINESS_INITIATED_CALLING`, `RESTRICTED_CUSTOMER_INITIATED_MESSAGING`, `RESTRICTED_DIRECT_SEND_UTILITY_TEMPLATES`, `RESTRICTED_USER_INITIATED_CALLING`, `RESTRICTED_USER_INITIATED_CALLING_CALL_BUTTON_HIDDEN`, and `RESTRICTED_UTILITY_TEMPLATES`.

- Proactive template dispatch must be blocked by an active `RESTRICTED_BIZ_INITIATED_MESSAGING` restriction at the correct WABA/phone scope.
- Calling-only restrictions and `RESTRICTED_ADD_PHONE_NUMBER_ACTION` must not block existing messaging.
- `RESTRICTED_CUSTOMER_INITIATED_MESSAGING` concerns responses to customer-initiated messaging; do not misclassify it as a blanket proactive-template ban.
- `RESTRICTED_UTILITY_TEMPLATES` describes inability to create utility templates; it is not automatically proof that already-approved utility templates cannot be sent.
- `RESTRICTED_DIRECT_SEND_UTILITY_TEMPLATES` is scoped to Direct Send utility templates; do not apply it to the ordinary Cloud API template path without evidence that the path is affected.
- `ACCOUNT_VIOLATION` and informational/warning alerts are operational signals, not automatically messaging restrictions.
- A `REINSTATE` event must not activate the local worker or override the tenant's own disabled setting.

### Current Meta account_alerts contract
Official reference: https://developers.facebook.com/documentation/business-messaging/whatsapp/webhooks/reference/account_alerts

- `entity_type`: `BUSINESS`, `PHONE_NUMBER`, or `CURRENT_STATUS_ID`.
- `alert_severity`: `CRITICAL`, `INFORMATIONAL`, or `WARNING`.
- `alert_status`: `ACTIVE` or `NONE`.
- Current alert types include `INCREASED_CAPABILITIES_ELIGIBILITY_DEFERRED`, `INCREASED_CAPABILITIES_ELIGIBILITY_FAILED`, `INCREASED_CAPABILITIES_ELIGIBILITY_NEED_MORE_INFO`, `OBA_APPROVED`, `OBA_REJECTED`, and `PROFILE_PICTURE_LOST`.
- `entity_id` is a business portfolio ID or business phone-number ID depending on entity type. Current settings do not store a verified business portfolio ID; BUSINESS alerts must not be guessed onto a tenant. PHONE_NUMBER events may be resolved only against the existing provider-verified phone-number mapping. CURRENT_STATUS_ID requires its documented identity contract before routing.
- Never persist `alert_description`; store normalized type/severity/status and safe timestamps only.

### V62 implementation boundary
1. Implement WABA-level `account_update` events that can be authenticated and mapped using the existing tenant WABA and verified Meta App Secret.
2. Add a normalized restriction ledger with explicit WABA-vs-phone scope, event timestamp, event key/digest, and replay/conflict handling.
3. Add a final-send policy check for only the applicable proactive-messaging restriction. Preserve the existing consent/template/finance checks and tenant/settings lock order.
4. Treat DISABLE and ACCOUNT_DELETED as blocking; treat REINSTATE as a provider-state transition only, never a local enable action. Handle SCHEDULE_FOR_DISABLE conservatively with an explicit pending state and require a fresh provider connection/state check before resuming.
5. Add normalized `account_alerts` only for entities with verified ownership mappings; leave BUSINESS and CURRENT_STATUS_ID unmapped until a verified business-portfolio/status-ID association exists.
6. Keep partner events blocked until explicit Meta App ID and partner-business ownership mappings are available. Do not fan out based on an unverified `waba_info` or `solution_partner_business_ids` value.
7. Add PostgreSQL tests for all restriction scopes, event ordering, duplicate/conflicting events, unmapped alert entities, partner mismatch, and final-send suppression.

**Production boundary:** no V62 migration or account-event code was added in this run. V61 remains verified only in disposable CI PostgreSQL; no production migration, Meta registration, live callback, live delivery or worker activation is claimed. The WhatsApp worker remains default-disabled and finance DUE/OVERDUE queueing remains fail-closed.


## M7b-21a — settings UI messaging-limit contract regression (2026-12-03)

**Status: code committed; full CI verification pending.**

A complete source-to-UI contract check found that the V61 settings API returns `providerMessagingLimitTier`, but `SettingsPage.tsx` guarded the display row with the nonexistent `providerPhoneLimitTier` property. The row therefore remained hidden even when a verified Meta phone-throughput event had been persisted and returned by GET /whatsapp/settings.

Correction:
- Changed the UI guard to use the actual API contract field `providerMessagingLimitTier`.
- Extended the WhatsApp settings Playwright API fixture with an optional throughput summary.
- Added a browser regression asserting the tier, event type and timestamp render together for a WhatsApp-settings-only operator.

Commit: `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`.

This is a UI presentation fix only; it does not change dispatch eligibility, account restrictions, consent, worker enablement or provider calls. The new browser test and production build must pass on this commit before the fix is marked verified.


## Current audit update — 2026-12-03 (Settings/WhatsApp provider metadata re-verification)

- Re-fetched the current audit-branch source for `apps/web/src/features/SettingsPage.tsx`, `WhatsAppSharedWebhookService.java`, `WhatsAppDispatchPolicyService.java` and V61 migration. V61 stores a tenant-bound keyed phone fingerprint and normalized provider tier; its display-number unique index aborts on ambiguous existing ownership rather than rewriting rows.
- **Finding/fix already committed:** Settings UI previously read a field name that did not match the API's `providerMessagingLimitTier`; corrected the contract and added a Playwright regression. Commit: `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`.
- **Verification:** Push CI #1579 (run 46973260605) and PR CI #1580 (run 46973268745) both passed all four jobs: static checks, API/PostgreSQL, frontend unit/E2E/build, and real backend-authenticated browser tenant-isolation. Earlier runs #1576/#1577 for the source correction also passed.
- **Remaining account-lifecycle gap:** Current `WhatsAppSharedWebhookService` still has no account_update/account_alerts handling, and `WhatsAppDispatchPolicyService.evaluate` has no normalized Meta account-restriction check. Do not claim V62 implemented. Add restriction scope-aware final-send evaluation before any account event can affect dispatch.
- **Partner routing blocker:** partner callback identity must be explicitly mapped across Meta App ID, partner WABA and customer WABA/tenant. Never fan out using `entry.id` alone or assume it equals `waba_info.waba_id`.
- **Next milestone:** V62 WABA account event ledger, monotonic DISABLE/REINSTATE processing, normalized alert metadata, and scoped restriction checks under final-send transaction; then PostgreSQL replay/concurrency/wrong-tenant tests and UI state.
- No production migration, secret change, data deletion, merge or live Meta delivery.


## Scheduled audit re-verification — 2026-12-03 04:40 IST

- Rechecked the dedicated branch against `feat/phase-1-auth-access`: 889 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR #10 remains the separate draft review path; no merge was performed.
- Re-fetched and inspected the current source for `WhatsAppDispatchPolicyService.evaluate`, `WhatsAppSharedWebhookService.process`, and `WhatsAppSettingsService`. The dispatch policy currently validates tenant lifecycle/settings, registered approved template metadata, variable mapping and consent. It does not yet query a Meta account operational-state ledger. The shared router currently routes template signals, phone throughput and message callbacks; account_update/account_alerts remain ignored. This independently reconfirms the V62 production-readiness gate rather than treating the roadmap note as proof of implementation.
- Reverified the Settings throughput display contract fix at commit `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`: API response field `providerMessagingLimitTier` is the field the UI must consume. Prior push #1579 and PR #1580 passed all four CI jobs.
- Documentation-only checkpoints: push CI #1582 (run `46986225979`) and PR CI #1583 (run `46986233314`) completed successfully. These runs verify the documentation checkpoint and do not constitute new application-code verification.
- V62 remains NOT STARTED. Required sequence remains: forward-only normalized account-event ledger; exact WABA/phone restriction scope; monotonic DISABLE/SCHEDULE_FOR_DISABLE/REINSTATE processing; account-alert entity ownership; existing final-send policy integration; PostgreSQL replay/concurrency/cross-tenant tests; UI status; full push/PR CI.
- Partner events remain blocked pending explicit Meta App ID ↔ partner WABA ↔ customer WABA/tenant mapping and verified signature-candidate selection. Do not route by outer `entry.id` alone.
- No application code or migration changed in this checkpoint. No production migration, live Meta callback/delivery, secret change, data deletion, branch merge or local checkout operation occurred.


## Scheduled engineering audit — 2026-12-03 05:40 IST

- Rechecked branch comparison against `feat/phase-1-auth-access`: 891 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. No merge or base-branch update.
- Re-fetched the exact current sources for `WhatsAppDispatchPolicyService`, `WhatsAppSharedWebhookService`, `WhatsAppSettingsService`, and V61 migration. The dispatch policy currently validates active tenant/settings, approved template metadata, exact variable mapping and consent; it has no provider account operational-state lookup. The shared webhook router processes template status/quality/category, phone throughput and messages, while `account_update` and `account_alerts` still fall through to ignored-event handling. V62 remains a genuine implementation gap.
- Reverified V61 migration design: duplicate/invalid normalized display-number ownership aborts the migration; unique WABA + normalized display-number mapping is enforced; event ledger stores keyed phone fingerprint and normalized provider tier, not raw display number or callback body.
- Reverified Settings throughput UI field contract: backend field is `providerMessagingLimitTier`; the prior mismatch was corrected at `07a3d4d8a8c22a5fdd81c09570f1028eaa7b822a`. Current documented push CI #1579 and PR CI #1580 passed all four jobs. Docs-only push #1582 and PR #1586 also passed; those runs do not verify new application code.
- V62 remains NOT STARTED. Before implementation, preserve WABA-vs-phone restriction scope, distinguish DISABLE/SCHEDULE_FOR_DISABLE/REINSTATE, avoid blanket blocking for calling/add-phone restrictions, and keep generic violations/alerts as warnings unless a documented messaging restriction exists. REINSTATE must never auto-enable local dispatch.
- Partner callbacks remain blocked pending explicit Meta App ID → partner WABA → customer WABA/tenant mapping and payload-specific signature candidate verification. Never route partner events using outer `entry.id` alone.
- Next: implement V62 forward-only account-event ledger and normalized scoped state, connect applicable restrictions to the existing final-send boundary, add PostgreSQL monotonicity/replay/concurrency/cross-tenant tests, then settings UI and full push/PR CI.
- No application code or migration changed in this audit checkpoint. No production migration, secret change, data deletion, branch merge, local checkout operation, live Meta callback or delivery is claimed.


## Scheduled engineering checkpoint — 2026-12-03 07:04 IST

- **Repository inspection:** Re-fetched the audit-branch source for `WhatsAppDispatchPolicyService.java`, `WhatsAppSharedWebhookService.java`, `WhatsAppWebhookService.java`, `WhatsAppSettingsService.java`, and the V61 migration. The dedicated audit branch exists. The source confirms V61's normalized WABA/display-number unique index, tenant-bound phone fingerprint ledger, timestamp/event uniqueness, and fail-closed handling for missing or ambiguous display-number ownership.
- **Dispatch-policy boundary:** `WhatsAppDispatchPolicyService.evaluate` currently validates E.164 recipient format, active tenant, enabled/connected settings, approved template, exact component-variable mapping, and consent state. It does **not** query Meta account operational restrictions. This method is read-only and must not be mistaken for proof that the worker's final-send transaction enforces all policy checks; the final-send call chain must be traced before adding restriction reads or locks.
- **Shared webhook boundary:** `WhatsAppSharedWebhookService` routes template status/quality/category events by WABA, throughput events by verified display-number mapping, and message events by phone-number ID. Account lifecycle and account-alert fields are not routed to a normalized account-state processor. Unknown fields are counted as ignored, not persisted.
- **New audit decision:** Do not add V62 fields to the policy evaluator alone. First trace the queue claim/dispatch transaction and its lock order, identify whether it reuses the policy evaluator, and define WABA- versus phone-scoped restriction precedence. A phone restriction must not disable sibling phone numbers. Partner callbacks remain blocked until verified Meta App ID → partner WABA → customer WABA → tenant ownership mapping is available.
- **V62 gate:** Implement a forward-only account event ledger only after the final-send transaction and entity ownership contract are confirmed. Required cases: DISABLE/SCHEDULE_FOR_DISABLE/REINSTATE ordering, duplicate and conflicting replay, stale events, WABA/phone scope, account deletion/offboarding, account alerts by verified entity mapping, and restriction-specific dispatch decisions. Keep warnings distinct from hard messaging restrictions; do not persist raw webhook bodies, alert descriptions, or remediation prose.
- **Verification:** This run performed source inspection only. No application code, migration, or tests were changed or executed. Prior V61 CI evidence remains historical and does not verify a new head. No new CI result is claimed.
- **Next action:** Trace `WhatsAppDispatchService`, queue claim/revalidation, message repository locks, and settings/account lifecycle routes together; then write the V62 transaction/locking design and regression tests before implementing the migration.


## V62 final-send transaction trace — 2026-12-03 07:04 IST (follow-up)

- **Actual production worker path:** `WhatsAppDispatchWorker.dispatchFinalSend` delegates to `FinanceInvoiceReminderFinalSendService.sendAny`; the worker's compatibility path is not the production boundary when the proxied final-send service is injected. The worker's initial preparation is not sufficient authorization to send.
- **Observed transaction/lock order:** `sendAny` is `@Transactional(timeout = 16)` and enters `sendLocked`; it sets a local PostgreSQL lock timeout, then locks/validates tenant lifecycle (`FOR SHARE`), tenant WhatsApp settings (`FOR SHARE`), approved template (`FOR SHARE`), recipient consent advisory lock, optional invoice row (`FOR UPDATE`), homework assignment/batch/submission rows as applicable, and finally the fenced queue claim (`FOR UPDATE`). It then reruns preparation, locks current recipient/student/guardian ownership, reserves tenant rate capacity, and calls the provider while the transaction remains open.
- **V62 integration constraint:** account operational state must be re-read and locked in this same final-send transaction before the provider side effect. The webhook state writer must use a compatible row-level lock/update protocol. Do not introduce a lock order that reverses tenant → settings → template/recipient → invoice/homework → queue claim, and do not add a second policy engine. The existing 16-second transaction timeout/provider-call boundary must be considered when selecting lock timeout and retry behavior.
- **Scope requirement:** distinguish WABA-level from phone-number-level restrictions. Current tenant settings contain a single configured phone-number ID per tenant; any account-state schema must key the provider entity identity explicitly and must not infer that a WABA restriction and a phone restriction have identical scope. Unknown or unmapped entity scope must fail closed for that entity's sends without disabling unrelated phones.
- **Verification:** source trace only; no code/migration/test changes in this follow-up. This confirms the exact integration point but does not verify V62 behavior.


## Scheduled engineering checkpoint — 2026-12-03 07:53 IST

- **Repository/PR state revalidated:** PR #10 is open, draft and unmerged; head branch `audit/continuous-bugfix-loop-2026-11` at `390599cbc3933ca75e2e8c6fb044e1f2a0436817`; base `feat/phase-1-auth-access` at `458fa5628e0cca60500046887c17be3011e731d4`. Push workflow run 47012810987 and pull-request workflow run 47012816652 for this exact head both completed successfully. These runs verify the existing head; no new application-code change was made in this checkpoint.
- **Source re-fetch:** current branch versions of `WhatsAppDispatchPolicyService.java`, `FinanceInvoiceReminderFinalSendService.java`, `WhatsAppSharedWebhookService.java`, and `WhatsAppSettingsService.java` were fetched. Dispatch policy still checks active tenant/settings, approved template, exact variable mapping and consent, but has no Meta account operational-state check. Shared webhook still has no `account_update` or `account_alerts` routing branch. V62 is therefore not implemented.
- **Final-send transaction revalidated:** `sendAny` is `@Transactional(timeout = 16)`; `sendLocked` sets a bounded PostgreSQL lock timeout and takes locks in this order: tenant lifecycle `FOR SHARE`, tenant WhatsApp settings `FOR SHARE`, approved template `FOR SHARE`, recipient consent advisory lock, optional invoice `FOR UPDATE`, homework assignment/batch/submission locks, fenced WhatsApp claim `FOR UPDATE`, current recipient/student/guardian ownership locks, then tenant rate reservation and provider request. The provider call currently occurs before this transaction completes. V62 must not extend the transaction with unbounded work or reverse this established order.
- **V62 integration rule:** lock/re-read the exact WABA- or phone-scoped operational-state row in the same final-send transaction before the external provider call. Webhook writers must serialize against that same entity row. A phone-level restriction must not block sibling phone numbers. WABA and phone state must have explicit entity identity; no inference from display text or partner callback IDs.
- **Account events:** keep DISABLE, SCHEDULE_FOR_DISABLE and REINSTATE distinct and monotonic; REINSTATE must not enable the tenant setting or worker. Only documented proactive-messaging restrictions should block the corresponding send. Calling-only/add-phone restrictions and generic warnings/violations are not blanket messaging bans. Account alerts must be applied only where entity ownership is verified; raw alert descriptions/remediation prose must not be persisted.
- **Partner routing:** still blocked until a verified Meta App ID → partner WABA → customer WABA → tenant relationship and signature-candidate selection are available. Never fan out based only on outer `entry.id`.
- **Status:** V61 remains previously verified. V62 remains NOT STARTED. This checkpoint changed documentation only; no migration, application code, tests, production data, secrets, local checkout or branch base was changed. No live Meta callback/delivery or production migration is claimed.
- **Next:** implement the smallest V62 slice first: WABA-level account restriction ledger + event processor + monotonic/replay PostgreSQL tests. Then integrate the state lock into the final-send path; add phone scope and alert types only after entity mapping tests pass. Run full push/PR CI before marking any V62 slice verified.


## Scheduled audit checkpoint — 2026-12-03 08:50 IST

- Revalidated branch head `3f2eb1768fb6532bf436462ad0316cf82d7e3c62`; PR #10 remains open, draft and unmerged against `feat/phase-1-auth-access`.
- Push CI #1597 (run 47019360003) and PR CI #1598 (run 47019363757) both completed successfully with all four jobs: static, Maven/PostgreSQL API, frontend unit/Playwright/build, and real Spring-authenticated backend browser tenant-isolation fixture.
- Direct source inspection of `WhatsAppDispatchPolicyService` confirms preliminary policy currently validates E.164 recipient, active tenant, enabled/connected settings, approved template, exact variable mapping and consent. It does not yet load provider account operational restrictions.
- Direct source inspection of `WhatsAppSharedWebhookService` confirms account_update/account_alerts are not routed; current recognized event families remain template status/quality/category, phone throughput and messages. Unknown event fields increment ignored count.
- Re-fetched `FinanceInvoiceReminderFinalSendService`: `sendAny` delegates to `sendLocked`; final transaction locks tenant, settings, template, consent advisory key, optional invoice, homework assignment/batch, fenced claim, recipient owner and rate reservation before Meta call. Account state must be added to this same final-send boundary and webhook writes must serialize on the same scoped state row; preliminary evaluate() is not send authorization.
- Current source shows no V62 account ledger, migration, webhook branch or final-send restriction check. V62 remains NOT STARTED. Do not claim account restriction support.
- Partner events remain blocked until explicit Meta App ID / partner WABA / customer WABA / tenant mapping and signature-candidate routing are verified. Preserve WABA vs phone restriction scope and never store raw webhook bodies, alert descriptions or remediation prose.
- No application code or migration changed in this checkpoint. No production data/secret change, merge, worker activation or live Meta delivery.


## Scheduled checkpoint — 2026-12-03 09:36 IST

- Re-read the current audit-branch copies of this report, the WhatsApp roadmap, `WhatsAppDispatchPolicyService`, and `WhatsAppSharedWebhookService`. The branch comparison against `feat/phase-1-auth-access` reports 901 commits ahead and 0 behind, with merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Confirmed source gap: dispatch policy checks tenant/settings/template/variable mapping/consent but has no Meta account operational-state check. The shared webhook validates and routes template, phone-throughput and message events but has no `account_update` or `account_alerts` processor.
- Reconfirmed the production worker uses the shared final-send service. Account restriction enforcement must be serialized in that existing transaction before the provider side effect; a preliminary policy check alone is insufficient.
- V62 remains NOT STARTED. No application code, migration, or tests were changed in this checkpoint. No fresh test execution or CI pass is claimed.
- Existing worker and finance reminder gates remain default-disabled/fail-closed. Partner webhook routing remains blocked until a verified Meta App ID → partner WABA → customer WABA → tenant ownership map exists.
- Next: implement the WABA-level event ledger and monotonic restriction processor as one isolated slice, add same-transaction final-send enforcement and PostgreSQL replay/concurrency tests, then proceed to phone-level/alert mappings only after ownership tests pass.


## Scheduled audit checkpoint — 2026-12-03 11:05 IST

- Revalidated branch comparison: `audit/continuous-bugfix-loop-2026-11` is 903 commits ahead and 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. Branch search confirms the requested audit branch exists.
- Retrieved current branch source for `FinanceInvoiceReminderFinalSendService.java`, `WhatsAppSharedWebhookService.java`, `WhatsAppDispatchPolicyService.java`, and V61 migration. Confirmed the code path is under `services/api/` (not `apps/api/`).
- **Final-send source finding:** `sendAny` delegates to `sendLocked` inside a 16-second transaction. It locks tenant lifecycle, settings, approved template, consent advisory key, optional invoice, homework state, fenced claim, then current recipient ownership and rate capacity before calling the provider. No account operational-state row is read/locked. This is the exact missing enforcement point; preliminary `WhatsAppDispatchPolicyService.evaluate` is read-only and is not final authorization.
- **Webhook source finding:** shared router bounds entries/changes and recognizes template status, template quality/category, phone throughput, and messages. It currently has no account_update/account_alerts processing. V61 migration only adds verified display-number uniqueness and phone-throughput event ledger; it does not represent account restriction state.
- **Important transaction risk to preserve:** provider request occurs before transaction completion and transaction timeout is 16 seconds. V62 must not add network calls or unbounded work while holding the new state lock. The account-state writer and final-send reader must serialize on the same explicit entity identity. Do not infer WABA/phone scope from the throughput tier or display text.
- **CI revalidation:** documentation commit `33556195b125ef5cc3190e0de8e4a60e63cf7cf0` has push workflow run `47032777861` completed successfully. This verifies that commit only; it is not V62 application verification. Earlier V61 code CI remains historical evidence, not a new run for this checkpoint.
- **Status:** V61 previously verified; V62 NOT STARTED. No application code, migration, or regression test changed in this checkpoint. No production migration/data/secret change, merge, worker activation, local checkout mutation, or live Meta delivery.
- **Next implementation gate:** fetch and inspect the full webhook event extraction/dispatch and existing migration/test conventions, then implement one WABA-level ledger slice with monotonic event semantics and PostgreSQL tests. Only after that slice is green, wire the locked state lookup into final-send and add race tests. Keep phone-level and partner-account scope separate until ownership contracts are verified.


## Scheduled engineering checkpoint — 2026-12-03 12:18 IST

- Recompared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: 905 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR #10 remains open and draft. No merge or base-branch update.
- Re-fetched the current shared webhook router, final-send transaction and V61 migration. The shared router explicitly recognizes template status, template quality/category, phone throughput and `messages`; other fields fall through to `unroutedIgnored++`. It does not validate, persist or route `account_update` / `account_alerts`. V61 is specifically a verified-display-phone mapping and phone-throughput ledger, not an account-restriction schema.
- Re-fetched `FinanceInvoiceReminderFinalSendService.sendLocked`: current final-send order remains tenant lifecycle `FOR SHARE`, settings `FOR SHARE`, approved template `FOR SHARE`, consent advisory lock, optional invoice `FOR UPDATE`, homework state, fenced claim, recipient ownership, rate reservation, then provider call. There is no account-state read/lock. Preliminary dispatch preparation is not final authorization.
- **Payload-contract correction from Meta's WhatsApp Business Platform Postman collection:** webhook entry carries `id`, `time`, and `changes`; `account_update` is a distinct change field. Its event-specific objects must be parsed by `value.event` and validated before persistence; the older embedded-signup sample documents `ban_info.waba_ban_state` values including `DISABLE` and `REINSTATE`. Reference: https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components . Current source code does not yet implement this field.
- **Restriction semantics must not be over-generalized:** `ACCOUNT_RESTRICTION` contains typed restrictions and expirations. Do not translate every restriction into a blanket send ban. Persist only normalized restriction codes and validated expiry instants; never persist free-text remediation. `SCHEDULE_FOR_DISABLE` is not the same state as an already-effective `DISABLE`; do not block early without a validated effective-time contract. Generic violations/alerts are not themselves proof of a messaging prohibition.
- **Account-alert contract remains unresolved:** no verified account_alerts payload-to-tenant/phone ownership mapping was established in this pass. Keep it explicitly unsupported/ignored with bounded observability until the exact Meta payload schema and entity identity are verified; do not fan out or guess based on display text.
- **Status:** V61 remains a previously CI-verified milestone. V62 account-event ledger, webhook processing and final-send enforcement remain NOT STARTED. This run performed source and schema inspection plus documentation updates only; no application code, migration or tests changed, and no new CI pass is claimed.
- **Next:** implement the smallest WABA-level `account_update` slice only after adding payload fixtures for each supported event discriminator, event timestamp/expiry validation, dedupe/conflict semantics and PostgreSQL replay tests. Then serialize the same WABA state row with `sendLocked`. Defer phone-scoped account alerts and partner callbacks until their identity mapping is proven. Keep the WhatsApp worker and finance DUE/OVERDUE guard disabled/fail-closed.
- No production migration, data deletion, secret change, live Meta delivery, worker activation, local checkout modification or PR merge occurred.


## Scheduled audit checkpoint — 2026-12-03 13:00 IST

### WhatsApp shared webhook / final-send contract re-audit

- **Repository state:** audit branch compared with `feat/phase-1-auth-access`: 907 commits ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`. No branch movement or merge performed by this checkpoint.
- **Source paths verified:** `services/api/src/main/java/com/projexa/coaching/whatsapp/WhatsAppSharedWebhookService.java`, `FinanceInvoiceReminderFinalSendService.java`, and `services/api/src/main/resources/db/migration/V61__whatsapp_phone_throughput_signals.sql`.
- **Confirmed gap:** shared router validates and routes `message_template_status_update`, template quality/category signals, `phone_number_quality_update`, and `messages`; `account_update` and `account_alerts` are not recognized and currently fall through to ignored-event accounting. V61 persists phone throughput signals only; it is not an account-restriction ledger.
- **Final-send boundary:** `sendAny()` delegates to `sendLocked()`. Current locked sequence includes tenant lifecycle, tenant settings, approved template, recipient consent, optional invoice, homework state, fenced message claim, current recipient ownership, homework submission and tenant rate reservation before the provider request. The implementation sets a bounded PostgreSQL lock timeout. Account-state enforcement is not present.
- **Payload-contract caution:** account events must be dispatched by `value.event`, and restriction entries must retain their individual `restriction_type` and expiration. `SCHEDULE_FOR_DISABLE` must not be treated as an already-effective `DISABLE`. Calling-only, add-phone-number, utility-template, business-initiated and customer-initiated restrictions are distinct capabilities; a generic boolean account-disabled flag would over-block or under-block. Partner lifecycle events require their separate `waba_info` identity contract and must not be routed from `entry.id` by assumption.
- **Security decision:** no speculative V62 migration or production code was written in this checkpoint. The account-event schema must first define a canonical WABA key, event identity/digest, source timestamp semantics, restriction capability, expiry and ban transition ordering. Unknown event types should be safely counted/recorded without applying a guessed restriction. Account-state reads and webhook writes must share a deterministic lock order with the existing final-send transaction.
- **Module checklist:** webhook controller/signature verification — existing shared signature path inspected; event schema validation — account fields not yet validated; WABA/tenant mapping — current routing supports WABA + phone mappings but account-event ownership contract not implemented; event ledger/deduplication — existing ledgers cover other event families only; dispatch enforcement — missing; UI account health — missing; PostgreSQL replay/concurrency tests — missing.
- **Verification:** source inspection and branch comparison only. No application code, migration, unit test, database test or CI result was produced in this checkpoint. Prior V61 CI evidence remains historical and is not re-labelled as current verification.
- **Next milestone:** implement V62 in a small vertical slice: schema + parser/normalizer + PostgreSQL replay/ordering tests first; then integrate capability-aware enforcement into `sendLocked()` with concurrent webhook/send tests; then expose safe account-health metadata in settings. Keep worker default-disabled.


## Scheduled audit checkpoint — 2026-12-03 13:59 IST

- Re-fetched the current webhook router, final-send service, dispatch policy, V61 migration, and shared-webhook PostgreSQL tests from the audit branch.
- Confirmed the shared router validates raw-body signatures against encrypted tenant app secrets, locks active tenant/settings rows in deterministic tenant order, and routes currently implemented fields. The inspected routing section still has no explicit `account_update` or `account_alerts` branch; these remain an unimplemented scope item, not a verified production defect in existing supported fields.
- Reconfirmed the final-send transaction revalidates tenant/settings/template/consent and linked finance/homework/claim/recipient state before rate reservation and provider invocation. No V62 account-state read is present in the inspected path.
- Rechecked CI for roadmap commit `0fb0a87a78164d637f0322e3d65bf07192b1fcf6`: push run #1613 completed successfully. All four jobs passed: static source/migration checks, API Maven tests, frontend unit/E2E/build, and backend-authenticated browser tenant-isolation checks. This verifies that commit's source; it does not verify V62 or live Meta delivery.
- No application code, migration, secrets, production data, or local checkout was changed. No merge was performed.
- Next: implement V62 only after the event identity/scope contract and lock order are defined; add PostgreSQL replay, expiry, disable/reinstate, and concurrent-send tests before wiring final-send enforcement.


## Scheduled engineering audit checkpoint — 2026-12-03 15:05 IST

- Reconfirmed branch comparison: `audit/continuous-bugfix-loop-2026-11` is 911 commits ahead and 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR #10 remains open and draft; no merge was performed.
- Re-fetched current source from the audit branch. `WhatsAppSharedWebhookService.java` (blob `f26e3eab`) explicitly routes template status/quality/category events and `phone_number_quality_update`; its remaining field branch increments `unroutedIgnored`. There is no explicit `account_update` or `account_alerts` route in this implementation.
- Re-fetched `WhatsAppSharedWebhookPostgresTest.java` (blob `e8844af4`). The inspected tests cover template signals, signature handling and phone throughput routing; no account restriction replay/expiry/disable/reinstate regression is present.
- Re-fetched `FinanceInvoiceReminderFinalSendService.java` (blob `6faf82fc`). In `sendLocked()`, the current order is tenant row, settings row, template row, consent advisory lock, optional invoice, homework assignment, fenced message claim, preparation/recipient ownership/submission checks, rate reservation, then provider call (lines 84–170). No WABA account operational-state read occurs before the provider call.
- Re-fetched V61 migration (blob `37ccc058`): it creates normalized WABA + verified display-phone uniqueness and a phone-throughput signal ledger. Its event types and tiers are explicitly throughput-only; it is not an account-restriction store.
- Rechecked push workflow for roadmap commit `937ded194164742536a15174fe5a3f9b54831b47`: run #1616 completed successfully. This is verification of that commit only; it does not verify V62 or live Meta behavior.
- **Finding/status:** V62 remains not started. This checkpoint made no application-code or migration changes and ran no new application tests. The evidence supports proceeding with a separate WABA/phone capability-state ledger, but not guessing at unverified Meta account-alert payload fields.
- **Next:** verify the exact account webhook payload contract and event ordering; then implement a forward-only V62 ledger/parser with PostgreSQL dedupe, stale/conflicting timestamp, expiry, scheduled-disable, disable and reinstate tests before connecting the state to `sendLocked()`.
- No production data, secrets, local changes or base-branch refs were modified.


## Scheduled engineering audit checkpoint — 2026-12-03 15:59 IST

### Repository and source verification

- Confirmed the dedicated branch exists and compared it against `feat/phase-1-auth-access`: 913 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-fetched the live shared webhook router, final-send transaction, dispatch policy, V61 migration and PostgreSQL webhook test from the audit branch.
- `WhatsAppSharedWebhookService.process` authenticates the original raw body against tenant-encrypted app secrets, then locks active tenant/settings rows in deterministic tenant order. It explicitly routes template status/quality/category, phone-number throughput and message events. Other fields currently increment `unroutedIgnored`; `account_update` and `account_alerts` have no explicit handler.
- `WhatsAppSharedWebhookPostgresTest` currently covers shared challenge verification, signed multi-WABA routing and existing message/template paths; the inspected fixture contains no account restriction replay/order/expiry/disable/reinstate cases.
- `FinanceInvoiceReminderFinalSendService.sendLocked` (16-second transaction timeout) locks tenant, settings, approved template, consent, optional invoice, homework state, fenced message claim and recipient ownership; reserves rate capacity; then calls the provider. It has no account operational-state lookup.
- `WhatsAppDispatchPolicyService.evaluate` is a preliminary read-only eligibility check (tenant/settings/template/variables/consent), not a final-send authorization boundary.
- V61 remains a phone-throughput signal ledger and verified display-number ownership constraint. It must not be repurposed for account restrictions.

### Security/implementation decision

- Do not add a generic `account_disabled` boolean or infer a ban from free-text alert descriptions.
- Exact account event schema and restriction semantics must be fixture-backed before parser implementation. Preserve WABA versus phone scope, capability scope, effective/expiry time, provider event ordering, duplicate idempotency and conflicting same-time rejection.
- Scheduled disable is not an effective disable. Calling/add-phone restrictions must not automatically block messaging. Unknown restriction codes must not become an unscoped global ban; deny only the affected operation when its scope/semantics can be safely established, otherwise keep the affected entity in a conservative non-send state pending reconciliation.
- Any final-send restriction read must be serialized with webhook state writes using a documented common lock order and bounded lock timeout. No network lookup under the transaction. REINSTATE must not automatically enable local dispatch settings.
- Partner callbacks remain blocked until verified App ID → partner WABA → customer WABA → tenant ownership mapping exists.

### Module checklist and status

| Area | Status | Evidence/next check |
|---|---|---|
| Webhook signature and tenant mapping | Previously implemented; re-inspected | Raw-body HMAC, encrypted tenant secret and deterministic lifecycle/settings locks |
| Account webhook routing | Not started | Add exact account event fixtures and schema validation |
| Account-state ledger/migration | Not started | Forward-only WABA/phone scoped model; no destructive DDL |
| Final-send restriction enforcement | Not started | Integrate into existing `sendLocked` transaction |
| Replay/order/expiry/concurrency tests | Not started | PostgreSQL integration tests including wrong-tenant and concurrent send/update |
| Account-health UI | Not started | Only after stable API contract |
| Partner webhook routing | Blocked | Verified ownership mapping missing |
| Live Meta verification | Blocked | Approved Meta app/WABA credentials and external setup not evidenced |

### Verification and limitations

- Repository comparison verified: 913 ahead / 0 behind; base SHA unchanged.
- Source inspection completed for the files listed above. No application test suite was run in this checkpoint.
- No V62 application code or migration was added. No new application CI pass or live Meta delivery is claimed.
- Existing CI evidence remains tied to its original commits and must not be presented as V62 verification.
- No production data, secrets, local changes, original branch or PR merge state was modified.

### Next milestone

Implement the schema-validated WABA-level account event ledger only after the exact event fixture/contract is confirmed; add duplicate, stale, conflicting timestamp, expiry, scheduled-disable, effective-disable, reinstate and tenant-boundary PostgreSQL tests; then serialize final-send state reads against webhook writes. Keep WhatsApp dispatch default-disabled until those checks pass.


## Audit checkpoint — 2026-12-03 16:29 IST

### Repository state
- Compared `audit/continuous-bugfix-loop-2026-11` with `feat/phase-1-auth-access`: 915 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- No merge, branch rewrite, local checkout operation, secret change, production migration, or data deletion performed.

### WhatsApp shared-webhook/final-send module re-audit
- Inspected `WhatsAppSharedWebhookService.java` (pre-validation, raw-body HMAC, WABA candidate lookup, deterministic tenant/settings locks, routing and unknown-field branch), `FinanceInvoiceReminderFinalSendService.java`, `WhatsAppDispatchPolicyService.java`, `V61__whatsapp_phone_throughput_signals.sql`, and `WhatsAppSharedWebhookPostgresTest.java`.
- Confirmed raw-body signature verification occurs before tenant/settings lifecycle locks. The router maps template status/quality/category events to authorized tenants sharing the WABA, phone quality events by normalized verified display number, and messages by exact phone-number ID.
- **Concrete gap:** every other field, including `account_update` and `account_alerts`, reaches the generic `else { unroutedIgnored++; }` branch. The callback can therefore return normally while an account-state event is silently counted as ignored; no durable account restriction state is written and no final-send enforcement exists.
- V61 is explicitly a phone-throughput signal ledger; it is not a suitable account restriction store. Do not overload its tier/event columns.
- The final-send boundary currently locks tenant, settings, template, consent advisory key, optional invoice, homework state, claim, recipient ownership and rate reservation before calling the provider. Account state is absent. The provider call is made inside the bounded transaction; account-state locking must be designed with webhook lock ordering and this existing boundary in mind.
- Existing integration tests cover signed multi-WABA routing, WABA template fanout, mixed app-secret rejection and V59 phone ownership. No account-event fixtures or replay/expiry/concurrency assertions were found in the inspected test section.

### Decision / limitation
- No application code or migration was changed in this checkpoint. Account event payload discriminators, restriction types, expiry fields and disable/reinstate semantics must be validated against a captured/documented Meta contract before parsing or persisting them. Guessing fields or turning all account events into a blanket disable would be unsafe.
- V62 remains **not started**. Next: establish verified account-event fixtures/schema; design a WABA-scoped event ledger with idempotency and monotonic provider timestamps; add parser/replay/expiry tests; then integrate a capability-aware state check into final-send under a documented lock order; finally add concurrent webhook-versus-send tests and settings UI.
- No fresh API/frontend/CI run was performed for this checkpoint.


## Scheduled engineering checkpoint — 2026-12-03 17:57 IST

### Repository and CI
- Re-fetched PR #10: head `0be042c3ec895c6742ce73fe4f8780f4001a3359`, base `feat/phase-1-auth-access`; PR remains open, draft and unmerged.
- Compared the audit branch with the base: 917 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Push workflow #47091571151 for head `0be042c3ec895c6742ce73fe4f8780f4001a3359` completed with conclusion **success**. This verifies the repository CI workflow at that exact commit; it does not verify new V62 code or live Meta integration.

### Fresh source revalidation
- Re-fetched `WhatsAppSharedWebhookService.java` (blob `f26e3eab`): raw-body signature validation and tenant/app-secret routing precede event dispatch. Explicitly handled fields include template status, template quality/category and phone-number quality. The fallback at approximately line 268 increments `unroutedIgnored`; `account_update` and `account_alerts` remain without explicit durable handling.
- Re-fetched `FinanceInvoiceReminderFinalSendService.java` (blob `6faf82fc`): `sendLocked` revalidates tenant, settings, approved template, consent, invoice/homework state, claim and recipient ownership, reserves rate capacity, then invokes the provider. No account operational-state lookup is present before the provider call.
- Re-fetched `V61__whatsapp_phone_throughput_signals.sql` (blob `37ccc058`): the migration stores throughput tiers/signals and enforces normalized verified display-phone ownership. It is not an account restriction ledger and must not be repurposed.
- Re-fetched `WhatsAppSharedWebhookPostgresTest.java` (blob `e8844af4`): current visible test cases cover shared challenge, signed multi-WABA routing, template fanout, mixed app-secret rejection and V59 phone uniqueness; account restriction replay/order/expiry/disable/reinstate cases are absent.

### Status and next work
- **Confirmed gap:** authenticated account callbacks can still be counted as ignored; final-send has no account restriction check.
- **V62 status: not started.** Do not guess account-specific Meta payload fields or translate free-text alerts into blanket bans. First verify official payload discriminators, restriction scope, effective/expiry semantics and event ordering. Then implement a separate forward-only WABA/phone ledger, parser and PostgreSQL replay/order/tenant/concurrency tests; integrate the resulting capability state into `sendLocked` using a documented shared lock order; only then add account-health UI.
- Partner callback routing remains blocked until App ID → partner WABA → customer WABA → tenant ownership is verified. Live Meta verification remains blocked pending approved external setup and credentials.
- No application code or migration was changed in this checkpoint; no new V62 tests were run. No production data, secrets, local changes, base branch or PR merge state were modified.


## Scheduled engineering checkpoint — 2026-12-03 18:55 IST

- **Repository comparison:** audit branch `audit/continuous-bugfix-loop-2026-11` is 919 commits ahead of `feat/phase-1-auth-access` and 0 behind; merge base is `458fa5628e0cca60500046887c17be3011e731d4`. No base-branch update or merge was performed.
- **Fresh source review:** re-read `WhatsAppSharedWebhookService.java`, `FinanceInvoiceReminderFinalSendService.java`, and `WhatsAppSharedWebhookPostgresTest.java` at the audit branch. The shared router authenticates the original raw-body HMAC, resolves active tenant settings by WABA, requires one matching app secret, locks tenant/settings in tenant order, routes message callbacks by exact phone-number ID, routes phone quality callbacks by normalized verified display number, and fans out template status/quality/category events to tenants authorized for the verified app.
- **Confirmed limitation:** fields other than the explicitly supported template, phone-quality and `messages` branches increment `unroutedIgnored`. This includes unimplemented account event handling; the current service does not durably process `account_update` or `account_alerts`. The integration test suite covers shared challenge verification, multi-WABA message routing, and WABA template fan-out; it does not yet cover account event semantics.
- **Final-send boundary:** `FinanceInvoiceReminderFinalSendService.sendLocked()` locks tenant lifecycle, WhatsApp settings, template, recipient consent, applicable invoice/homework state and fenced message claim, validates recipient ownership, reserves rate capacity, then calls the Meta provider. No WABA/account operational-state read is present in this sequence.
- **Safety decision:** do not infer restriction semantics from arbitrary descriptions or treat every account alert as a global send ban. Before a schema/parser is added, verify the precise Meta account-event payloads and scope, including WABA versus phone identity, restriction capability, effective time/expiry, scheduled disable, actual disable and reinstatement. Preserve current fail-closed worker defaults.
- **Verification:** prior push CI run #1629 for commit `dc37ba39dd066543df2279933db7fd00e1435410` completed successfully. This is historical verification of that commit, not a test of any new code in this checkpoint. No application code or migration was changed in this checkpoint.
- **Next:** verify the official account webhook contract; then implement a forward-only, tenant-safe account-event ledger with deduplication/order/expiry tests, compatible locking, final-send enforcement and PostgreSQL concurrency tests. Only then add account-health UI. Continue the broader module audit without repeating completed slices.


## Scheduled engineering checkpoint — 2026-12-03 20:06 IST

### Repository state
- Compared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: 921 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-fetched the current shared WhatsApp webhook, final-send service, PostgreSQL webhook test, Attendance controller and engineering reports from the audit branch. The earlier account-webhook gap remains; no V62 application change is present in this checkpoint.

### Attendance lifecycle audit — new concurrency finding
- **Coverage reviewed:** session creation, active batch/year/class/stream checks, subject/class-year mapping, teacher/batch and teacher/subject assignment, duplicate-session serialization, roster eligibility, bulk marking, self check-in, session close, summary queries and attendance domain-event publication.
- **Confirmed race in `AttendanceController.requireBatchLocked`:** the eligibility query joins the optional stream row and checks `st.active=true`, but its lock clause is `FOR UPDATE OF b, ay, c`; it does not lock the joined stream row. A concurrent stream deactivation can therefore commit after the active check and before the attendance-session insert. The session may be created against a stream that is inactive by commit time.
- **Fix status:** open; no code change made without first locating the matching controller test and stream lifecycle writer/lock order. Conservative fix should lock the selected stream row in a separate tenant-scoped statement (the stream is on the nullable side of a LEFT JOIN and cannot simply be added to the existing FOR UPDATE OF list), then add a PostgreSQL concurrency regression covering deactivation versus session creation.
- **Other inspected paths:** session close publishes `attendance.session.closed` and absent/late events within the transactional service boundary; bulk marking and self-check-in lock the session before checking OPEN state; record writes include tenant guards. These are source findings, not new runtime tests.
- **Remaining whole-module checklist:** locate and inspect the stream archive/update service and its lock order; add the concurrency test; inspect the actual Attendance frontend route/component and its loading/error/empty/retry states; execute API/frontend checks and CI. A guessed frontend path was not used after GitHub returned 404 for that path.
- **Verification:** source inspection only for this checkpoint; no new application test or CI pass is claimed.

### WhatsApp revalidation
- `WhatsAppSharedWebhookService` still validates the raw-body signature and routes supported messages/template/phone-quality fields. Unhandled fields continue to increment `unroutedIgnored`; account callbacks are not durably processed.
- `FinanceInvoiceReminderFinalSendService.sendLocked` still revalidates tenant/settings/template/consent/domain state/claim/recipient and rate capacity before provider invocation, but has no WABA/phone operational-state gate.
- Existing PostgreSQL webhook test source covers shared challenge, signed multi-WABA message routing and template fan-out; no account restriction replay/order/expiry/disable/reinstate tests were found in the inspected test file.
- V61 remains a throughput/verified-phone-ownership migration, not an account restriction ledger. V62 stays **not started** pending verified Meta account-event fixtures and exact restriction scope/expiry semantics. Keep dispatch default-disabled.

### Next actions
1. Complete the Attendance stream lifecycle lock audit and add the race regression before marking Attendance complete.
2. Verify the official Meta account-event contract; then implement a separate forward-only WABA/phone ledger with replay/order/expiry tests.
3. Integrate capability-aware account state into the existing final-send transaction only after the webhook writer lock order is defined.
4. Run API, frontend and CI checks; record exact run IDs and outcomes.

No application code, migration, production data, secrets, base branch, PR merge state or local checkout was changed in this checkpoint.


## Scheduled engineering checkpoint — 2026-12-03 21:26 IST

### Repository and source verification
- Confirmed both requested refs exist: `audit/continuous-bugfix-loop-2026-11` and `feat/phase-1-auth-access`.
- GitHub compare: audit branch is 923 commits ahead and 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-fetched Attendance controller and unit tests, the Attendance route in `apps/web/src/app/App.tsx`, the academics workspace in `apps/web/src/features/Phase1Pages.tsx`, the stream resource editor, shared WhatsApp webhook, and final-send service.

### Attendance lifecycle finding — confirmed; fix remains gated
- `AttendanceController.requireBatchLocked` joins `streams st` with a LEFT JOIN and requires `st.active=true` when a batch has a stream, but its row lock is only `FOR UPDATE OF b, ay, c`. The optional stream row is therefore checked but not serialized against a concurrent stream deactivation.
- The existing `AttendanceControllerTest.createSessionLocksBatchToSerializeSessionSlotCreation` asserts that stream activity is part of the eligibility query, but it does not assert a stream-row lock or concurrent deactivation behavior.
- Important PostgreSQL constraint: the stream is on the nullable side of a LEFT JOIN, so simply adding `st` to the existing `FOR UPDATE OF` clause is not a safe fix; PostgreSQL disallows locking the nullable side of an outer join. A separate tenant-scoped stream-row lock is the likely approach.
- The stream CRUD UI is in `LiveAcademicsPage` / `AcademicResource` in `Phase1Pages.tsx`; `App.tsx` routes `/owner/attendance` to `LiveAttendancePage`. The inspected `InstituteSetupController` is a setup/readiness controller, not the stream lifecycle writer. The exact backend stream update writer and its lock order are not yet identified. Therefore no code change was made: introducing a second lock without knowing the writer's lock order could create a deadlock or leave the race open.
- **Remaining Attendance checklist:** locate the exact `PUT /streams/{id}` handler/service and inspect transaction/lock order; add a PostgreSQL concurrency test that races archive against create-session; inspect `LiveAttendancePage` loading/error/empty/retry behavior; run targeted API tests and frontend build/CI. Attendance is not marked complete.

### WhatsApp revalidation
- The shared webhook still validates raw-body HMAC, resolves WABA tenant settings, and routes supported messages/template/phone-quality events. Unsupported account callbacks still increment the ignored counter; no durable `account_update` / `account_alerts` processing was found.
- Final-send still revalidates tenant/settings/template/consent/domain state/claim/recipient/rate capacity before provider invocation, but does not enforce WABA/phone operational state.
- V61 is a phone-throughput/ownership signal migration, not an account restriction ledger. V62 remains **not started** pending verified Meta account-event payload fixtures, capability scope, expiry and disable/reinstate semantics. Keep dispatch default-disabled.

### Verification and limitations
- Source and route inspection only. No application code or migration changed; no Maven, frontend, PostgreSQL concurrency test or CI run was executed in this checkpoint.
- No production data, secrets, original base branch, local checkout or uncommitted changes were touched. PR remains unmerged.

### Next actions
1. Identify the backend stream update endpoint and its lock order before changing Attendance locking.
2. Add the concurrent stream-deactivation/session-creation PostgreSQL regression and complete Attendance frontend review.
3. Verify official Meta account-event contracts, then implement a separate forward-only WABA/phone restriction ledger and replay/ordering/expiry tests.
4. Integrate capability-aware state into the existing final-send transaction only after webhook writer lock order is defined; run API/frontend/CI checks.


## 2026-12-03 21:58 IST — Attendance stream lifecycle serialization fix

- Reconfirmed branch comparison before implementation: 925 commits ahead / 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Located the actual lifecycle writer: `academics/controller/StreamController.java` → `StreamService.update/delete`. Before this change, update/delete used tenant-scoped reads followed by save without an explicit pessimistic row lock or service transaction.
- Added `StreamRepository.findByIdAndTenantIdForUpdate` using a tenant-scoped JPQL query and `PESSIMISTIC_WRITE`. Wrapped stream update/delete in transactions and switched both paths to the locked lookup.
- Updated `AttendanceController.requireBatchLocked`: after locking batch/academic-year/class rows, it resolves the optional stream ID and separately locks the active tenant-owned stream row. This avoids PostgreSQL's prohibition on locking the nullable side of a LEFT JOIN. If deactivation wins before the stream lock, the second active-row lookup returns no row and session creation is rejected; if attendance wins, the stream writer waits until the session transaction completes.
- Added `StreamServiceTest` regression tests asserting update and delete use the tenant-scoped locked repository lookup before saving/deactivating.
- **Commits:** repository lock `392595ccfa4b31f6d1f9603a49b4d45d1c040bc7`; transactional service `dd9ed58c81414fef4cf2f82543559e47af7e4dc3`; attendance lock `cb3d32ff8b8c32788c169d0847d0ed370f7257c0`; service regression tests `6c4e7deaba94d8f10494d94a5b8827638e123527`.
- **Verification:** source and diff reviewed through GitHub; no local Maven execution available in this run. CI for the new application commits must complete before marking the fix verified. The added unit tests verify service lock usage; a real PostgreSQL two-transaction archive-vs-session concurrency test remains required.
- **Limitations:** verify all other stream lifecycle writers (including bulk/import paths) use the same repository lock. Current attendance lock order is batch → academic year/class → stream; stream update/delete lock only the stream row, so the inspected writer introduces no reverse batch lock.
- **Next:** add PostgreSQL concurrency test, inspect all stream mutation paths and migration constraints, complete Attendance frontend loading/error/empty/retry audit, then resume WhatsApp V62 account-state ledger discovery and implementation. No destructive migration, production data change, secret change, merge or live provider call.


## 2026-12-03 — Attendance stream-lock regression verification

- **Implementation:** StreamService update/delete acquire the tenant-scoped PESSIMISTIC_WRITE stream lock; AttendanceController locks batch/academic rows, then separately locks the optional stream row (the stream is nullable on the LEFT JOIN and cannot be included in that FOR UPDATE clause).
- **Regression tests:** StreamServiceTest verifies both lifecycle paths use the locked lookup. The first full CI run executed these two tests successfully, but one older AttendanceControllerTest assertion failed because the implementation correctly added two stream-lock queries.
- **Test correction:** Updated createSessionLocksBatchToSerializeSessionSlotCreation to assert the three-query sequence and the separate active stream FOR UPDATE query.
- **Verification:** Initial run #1645: web unit tests, Playwright E2E, production build, static checks and authenticated browser tenant-isolation job passed; API had 474 tests with one stale Mockito query-count/verification assertion failure. Corrected in commit 2f633cf292fdd91ef1bfa775c1c728a1b7a63c90; rerun CI pending.
- **Remaining limitation:** No dedicated two-transaction PostgreSQL test yet exercises archive-versus-session creation. Do not mark Attendance fully verified until that test and frontend state/error review are complete.


## Attendance stream lifecycle locking — CI re-verification (2026-12-04)

- **Implementation:** Stream updates/deactivation use a tenant-scoped pessimistic write lock; attendance session creation separately locks and revalidates the referenced stream after locking batch/academic resources. This avoids attempting to lock the nullable side of a LEFT JOIN.
- **Regression coverage:** StreamService unit tests cover locked update and delete; AttendanceController test was corrected to assert the three-query lock sequence (resource lock, stream-id lookup, stream lock).
- **CI:** Push run #1651 completed successfully. All four jobs passed: API Maven tests, frontend unit + Playwright E2E + production build, static source/migration checks, and backend-authenticated browser tenant-isolation checks. Run: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/47160255146
- **Limitations:** CI passing does not replace a dedicated two-transaction PostgreSQL race test for archive-versus-session creation. That remains required before marking the concurrency scenario fully verified. Recheck all stream mutation paths and UI loading/error/empty/retry behavior in the next Attendance pass.
- **Next module:** Continue the finance/payment lifecycle audit, especially transactional payment verification, invoice balance revalidation, outbox rollback behavior and WhatsApp reminder suppression after full/partial payment.


## Scheduled engineering checkpoint — 2026-12-04 02:36 IST

### Repository integrity
- Compared `audit/continuous-bugfix-loop-2026-11` with `feat/phase-1-auth-access`: 936 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- The audit branch exists. This run did not merge, change the base branch, alter secrets, run migrations, or touch the local checkout.

### Attendance revalidation
- Re-read the current tenant-scoped `StreamRepository.findByIdAndTenantIdForUpdate` implementation and the full `LiveAttendancePage` source in `Phase1Pages.tsx`.
- Attendance UI has explicit batch/subject loading errors with retry, session loading, empty-session state, roster loading/error/retry, empty-roster state, disabled save/close actions while loading or errored, and request/selection fencing for session-list loads. Selected-session roster/summary requests use effect cancellation.
- Stream lifecycle locking and the corrected query-sequence test are present. Push CI #1651 passed all four jobs (API, web unit/E2E/build, static checks, authenticated browser tenant-isolation): https://github.com/projexasolutions/projexa-coaching-software/actions/runs/47160255146.
- **Still not fully verified:** no dedicated two-transaction PostgreSQL test reproduces archive/deactivation racing session creation. Do not mark that concurrency scenario complete based on unit tests and CI alone.

### Finance — new reproducible frontend race
- Re-read `LiveFinancePage` and its `refresh()` implementation. It starts an unsequenced set of summary and pending-payment requests; overlapping refreshes can resolve out of order. An older response can overwrite the newer summary/pending-payment state, and an older completion can clear the shared loading flag while the latest request is still pending.
- This is a confirmed source-level stale-response race. No code fix or regression test was committed in this run; the fix should fence each refresh with a monotonically increasing request ID and guard every state write/finally transition. Add a focused regression test for out-of-order completion before claiming resolution.
- Backend payment verification and reminder safeguards remain as previously audited; no new backend defect was established in this pass.

### Next
1. Add a request-fence regression for Finance summary/pending-payment refresh and guard stale writes.
2. Add the Attendance two-transaction PostgreSQL race test and inspect remaining stream mutation paths.
3. Continue V62 only after official Meta account-event contract evidence is available; do not infer restriction payload semantics.


## Scheduled audit checkpoint — 2026-12-04 04:31 IST

### Repository and branch integrity
- Re-read the audit branch documents and source files through GitHub. Branch remains `audit/continuous-bugfix-loop-2026-11`; PR #10 remains the existing review vehicle and is not merged.
- Compared against `feat/phase-1-auth-access`; branch comparison remains 938 commits ahead / 0 behind, with merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- No merge, base-branch update, migration execution, production data operation, secret change or local checkout operation was performed.

### Finance frontend — stale refresh race reconfirmed
- Re-read `apps/web/src/features/Phase1Pages.tsx`, `LiveFinancePage.refresh()`.
- The function awaits the invoice list loader, then starts summary and pending-payment requests using `Promise.allSettled`. There is no request identity or cancellation guard around any summary/pending-payment state writes or the final `setSummaryLoading(false)`.
- Two overlapping refreshes can complete out of order: the older response can overwrite newer summary/pending-payment data; its finally-like completion can also clear the loading state while a newer refresh remains outstanding. The invoice list loader is separately unsequenced and can exhibit the same last-response-wins problem.
- This is a reproducible source-level race. **No application fix is claimed.** Safe implementation should fence the whole refresh (including invoice-list loading) with a monotonically increasing request generation and ensure only the current generation writes state or clears loading. Add a deterministic deferred-promise component test that resolves request B before request A and asserts B remains visible and loading remains active until B completes. Verify unmount behavior as well.
- The web connector exposes source retrieval but this run did not provide a local package/test runtime. Therefore no test or build was run and no unverified code patch was pushed.

### Attendance lifecycle — writer/lock-order recheck
- Re-read `StreamController` and `StreamService`: PUT and DELETE route to transactional service methods; both acquire `StreamRepository.findByIdAndTenantIdForUpdate` before modifying the stream. Create remains a separate insert path.
- The documented Attendance lock order remains batch/academic resources followed by a separately locked optional stream row. The nullable LEFT JOIN row is not included in the original `FOR UPDATE OF` clause.
- StreamService unit tests cover update/delete use of the locked repository method, and the corrected Attendance controller test asserts the separate stream-lock query sequence.
- **Outstanding:** no dedicated two-transaction PostgreSQL test yet proves archive/deactivation racing attendance-session creation. Inspect all stream writers (including imports/bulk/admin paths) and implement the database race test before marking this lifecycle fully verified. No new test run in this checkpoint.

### WhatsApp
- Roadmap state remains unchanged: account_update/account_alerts are not durably processed; final-send does not yet enforce a WABA/phone restriction ledger; V62 is not started. V61 throughput signals must not be treated as an account restriction ledger.
- Do not infer restriction scope or expiry from alert prose. Obtain authoritative Meta event fixtures and confirm disable/reinstate semantics before designing the forward-only ledger. Preserve final-send checks and keep the worker default-disabled.
- Live Meta account verification, approved templates and delivery remain unverified.

### Next actions
1. Implement Finance refresh-generation fencing with deterministic out-of-order response tests; include invoice list loader and unmount safety.
2. Add Attendance PostgreSQL two-transaction deactivation-versus-session-creation test; enumerate every stream mutation writer.
3. Continue V62 only with verified Meta account-event fixtures and capability scope; then add durable deduplication/order/expiry tests and final-send enforcement.
4. Run targeted API/frontend tests and CI for each application-code change before marking any item verified.


## Finance refresh concurrency fix — 2026-12-04

- **Finding:** Concurrent calls to `LiveFinancePage.refresh()` could complete out of order. A stale summary or pending-payment response could overwrite newer state, and an earlier request could clear the loading indicator while a later refresh was still active.
- **Fix committed:** Added a monotonically increasing refresh sequence. Only the newest invocation may publish summary/pending-payment results or clear the summary loading state. The component cleanup invalidates in-flight refreshes on unmount.
- **Application commit:** `fe82802e13a999c0c5f69d222ff1db4e99407aa0`.
- **Regression test status:** Not yet added. A deferred-promise component test is still required to prove newest-response-wins, stale-error suppression, loading-state ownership and unmount invalidation. This commit is a source-level fix, not a test-verified closure.
- **Related limitation:** The shared `useList` hook used for invoices has its own independent request lifecycle. The refresh sequence fences the Finance summary and pending-payment state; it does not yet prove that overlapping invoice-list requests cannot race.
- **Verification:** No new CI run has been observed for this application commit at the time of this update. Do not treat this finding as fully closed until the regression test and relevant CI pass.
- **Next:** Add focused frontend coverage for overlapping refreshes and separately assess/fence `useList` invoice loading; then run frontend tests and production build.


## Scheduled audit checkpoint — 2026-12-04 07:10 IST

### Repository integrity and prior fix
- Compared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: 941 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-read the Finance source and the previous Finance audit entry. The refresh-generation guard is present in `LiveFinancePage`; only the current generation publishes summary/pending-payment state and clears summary loading. The cleanup invalidates outstanding summary refreshes.
- No merge, migration, production data operation, secret change or base-branch modification was performed.

### Finance — remaining invoice-list race made explicit
- `LiveFinancePage.refresh()` still awaits the shared `useList('/finance/invoices')` loader before fetching summary and pending payments.
- The shared `useList` implementation has no request generation or cancellation fence: every invocation sets loading/error, then unconditionally publishes rows/error and clears loading in its own `finally`. Therefore overlapping initial load, manual retry and refresh-triggered load can complete out of order. A stale invoice response can overwrite a newer invoice list, and an older completion can clear loading while a newer request remains pending.
- The existing Finance refresh sequence does not fence these invoice-list writes because `load()` owns its own state and does not accept the Finance sequence. The Finance refresh guard is therefore a partial fix, not full Finance refresh-race closure.
- Scope is broader than Finance: `useList` is shared by multiple pages in this file. Do not silently alter all consumers without checking their retry, endpoint-change and unmount behavior. Preferred next step: add an optional request-fencing strategy to the shared hook or isolate a fenced invoice loader, then cover stale success, stale failure, overlapping retries, endpoint/enable changes and unmount. Keep other consumers unchanged unless their behavior is separately verified.
- The web package's current `test:unit` script lists standalone state-helper tests but no Finance component/deferred-promise test. No frontend test or build was executed through the available GitHub source connector in this run. No test result or new application-code fix is claimed.

### Attendance and WhatsApp
- Attendance stream lifecycle locking remains in source; dedicated PostgreSQL two-transaction stream-deactivation-versus-session-creation test remains outstanding. Do not mark that concurrency scenario complete.
- WhatsApp V62 remains not started/blocked on verified Meta account-event payload semantics. Existing roadmap still records no durable account_update/account_alerts ledger and no WABA/phone operational-state enforcement in the final-send transaction. Keep dispatch disabled; no live Meta delivery or approval is claimed.

### Next
1. Close the invoice-list request race with scoped fencing and deterministic tests before marking Finance complete.
2. Add and run the Attendance PostgreSQL concurrency regression; inspect every stream writer and lock order.
3. Resume V62 only after authoritative payload fixtures and restriction capability semantics are verified; then implement the forward-only ledger, replay/order/expiry tests and final-send enforcement.


## Scheduled audit checkpoint — 2026-12-04 08:09 IST

### Finance shared-list request fencing
- Re-read the actual audit-branch source. The prior Finance summary/pending refresh sequence remains present, but the shared `useList` implementation still had unconditional asynchronous state publication.
- **Fix committed:** added a per-hook monotonically increasing request sequence. Only the current request may publish rows, publish errors, or clear loading. Effect cleanup invalidates in-flight work on endpoint/enable changes and unmount; disabling the hook also invalidates pending work.
- **Application commit:** `dededa428461caf529aa49edd4362e6cc84bacf6`.
- This is a shared hook used by multiple feature pages, so regression coverage must include overlapping success, stale failure after success, latest failure, endpoint change, enabled-to-disabled transition, and unmount. Existing callers retain their API shape.
- **Verification limitation:** source change committed, but no local test runner is available through the GitHub connector. Do not mark the fix verified until focused tests and frontend unit/build CI pass.
- Finance remains open pending deterministic tests for both the shared invoice loader and summary/pending refresh sequencing.

### Repository and other milestones
- Reconfirmed audit branch comparison against `feat/phase-1-auth-access`: 942 commits ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Attendance stream deactivation/session-creation two-transaction PostgreSQL regression remains outstanding.
- WhatsApp V62 remains gated: no durable account restriction ledger or final-send enforcement is claimed. Keep dispatch worker disabled pending authoritative Meta event fixtures, durable event ordering/replay tests, scope-specific WABA/phone enforcement, and expiry/reinstatement coverage.
- No merge, destructive migration, production data operation, secret change, or base-branch update was performed.

### Next
1. Add focused `useList` deferred-promise tests for the race matrix above.
2. Add Finance page-level refresh tests for summary/pending results and loading ownership.
3. Run frontend unit tests and production build in CI.
4. Complete the Attendance PostgreSQL two-transaction lifecycle race test.
5. Resume V62 only with verified provider event contracts and enforce account operational state immediately before dispatch.


## 2026-12-04 — Finance request-fence regression primitive

- Added a small reusable request-sequence primitive and deterministic Node tests for overlapping requests, stale-result rejection, invalidation after endpoint change/unmount, and a fresh request after invalidation.
- Wired the existing shared `useList` hook to the tested primitive without changing its public API or request behavior.
- Added the regression file to `npm run test:unit`.
- **Status:** implementation committed; GitHub CI must pass before verification. These tests validate the sequencing primitive; they do not replace a React component-level deferred-promise test of Finance summary/pending/invoice state publication.
- **Limitations:** Finance summary refresh still uses its own generation ref; dedicated page-level tests remain outstanding. Attendance PostgreSQL archive-vs-session concurrency test remains outstanding. WhatsApp V62 remains blocked pending authoritative account-event fixtures and final-send state enforcement.
- **Next:** run the frontend unit suite and production build in CI; then add the Attendance two-transaction PostgreSQL regression. Keep WhatsApp dispatch disabled.


## Scheduled audit checkpoint — 2026-12-04 12:23 IST

### Finance request-sequence regression primitive — CI re-verification
- Re-read `requestSequence.js`, `requestSequence.test.js`, the shared hook integration in `Phase1Pages.tsx`, and `apps/web/package.json` on the audit branch.
- The utility maintains a monotonically increasing generation; stale generations are rejected and invalidation advances the generation. Four deterministic Node tests cover newest-request ownership, stale failure rejection, invalidation, and a fresh request after invalidation.
- The unit test script includes `requestSequence.test.js`.
- **CI:** Push workflow run #1678 (run ID 47275416748), for the audit report commit `8f545912c1591c41dad0aed03c005b19e0ae3eaa`, completed with conclusion `success`. This confirms the configured workflow for that commit; it does not prove the missing React component-level Finance race scenarios.
- **Coverage limitation:** the four tests exercise the sequencing primitive, not the actual `useList` React lifecycle or `LiveFinancePage.refresh()` publication/loading behavior. Finance remains partially verified until deferred-promise component tests cover overlapping invoice requests, stale success/failure, latest failure, loading ownership, endpoint changes, disable/unmount and summary/pending-payment refresh interaction.

### Attendance
- The tenant-scoped pessimistic stream locks and service-level tests remain present. The corrected query-sequence controller test is recorded in the previous checkpoint.
- **Still open:** a real PostgreSQL two-transaction test for stream deactivation racing attendance-session creation. Unit tests and general CI are not a substitute for this race reproduction.

### WhatsApp
- The audit report still records V60/V61 as implemented checkpoints, with V62 account restriction lifecycle and final-send WABA/phone operational-state enforcement outstanding.
- Keep the WhatsApp worker default-disabled. No live Meta account callback, approved template, or delivery verification is claimed.

### Next
1. Add component-level deferred-promise tests for `useList` and Finance summary/pending refresh.
2. Add and run the Attendance PostgreSQL two-transaction race regression; enumerate every stream mutation path and confirm lock order.
3. Resume V62 only after authoritative Meta account-event payload fixtures and restriction scope/expiry semantics are verified; then implement durable replay/order protection and final-send enforcement.


## Scheduled engineering checkpoint — 2026-12-04 13:16 IST

### Repository and exact-head CI
- Recompared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`: 950 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- PR #10 remains open, draft and unmerged. Its exact head is `922eb1489994bfb6766414010818c401a962b634`; base SHA remains the merge base above.
- Exact-head push workflow #47284840460 completed successfully. All four jobs passed: API Maven tests, static source/migration checks, web unit tests + Playwright + production build, and backend-authenticated browser tenant-isolation checks. This is the current exact-head CI evidence; it does not add coverage beyond the configured suites.

### Finance request sequencing — source and coverage recheck
- Re-read `requestSequence.js`, `requestSequence.test.js`, `Phase1Pages.tsx`, and `apps/web/package.json` from the audit branch.
- The helper is wired into shared `useList`; current-generation checks guard row/error/loading publication and cleanup invalidates outstanding requests. Four Node tests exercise generation ownership, stale rejection, invalidation and retry generation.
- **Coverage boundary remains:** these are helper-level tests, not deferred-promise React integration tests. They do not execute `useList` with overlapping API promises, nor `LiveFinancePage.refresh()` with invoice, summary and pending-payment requests together. Finance request-race behavior is therefore improved and CI-green but not fully component-verified. Do not mark Finance complete until integration-level tests cover stale success/failure, latest failure, loading ownership, endpoint/enable changes, unmount and summary/pending/invoice interaction.

### Attendance concurrency
- Tenant-scoped pessimistic stream update/deactivation locking remains present in `StreamService`; prior CI #1651 verified the configured API/frontend/static/tenant-isolation suites.
- **Still open:** no dedicated PostgreSQL two-transaction test reproduces stream deactivation racing attendance-session creation. Do not infer full concurrency closure from unit tests or general CI.

### WhatsApp account restrictions
- Rechecked the latest `WHATSAPP_ROADMAP.md` status: V62 remains **NOT STARTED / contract-blocked**. `account_update` / `account_alerts` are not durably processed, and the finance final-send transaction still lacks WABA/phone operational-state enforcement.
- V61 throughput metadata is not an account restriction ledger. Keep dispatch default-disabled. Do not infer restriction scope, expiry, scheduled-disable or reinstatement semantics without authoritative fixtures. No live Meta delivery or production approval is claimed.

### Next
1. Add deferred-promise integration tests around the actual Finance hook/page lifecycle; preserve existing hook consumers and run the complete web suite/build.
2. Add the Attendance PostgreSQL two-transaction lifecycle race test and enumerate every stream mutation writer/lock order.
3. Resume V62 only after authoritative account-event fixtures and scope/expiry semantics are verified; then implement the forward-only tenant-safe ledger, dedupe/order tests, compatible lock order and final-send enforcement.

No merge, production data operation, destructive migration, secret modification, or base-branch update was performed in this checkpoint.


## Scheduled engineering audit — 2026-12-04 14:17 IST

### Repository state and CI
- Re-read PR #10, audit branch ref, compare result and exact-head Actions run. PR #10 remains open/draft/unmerged; base is `feat/phase-1-auth-access`, base/merge-base SHA `458fa5628e0cca60500046887c17be3011e731d4`. Branch is 951 commits ahead and 0 behind at this checkpoint.
- Exact-head PR workflow #1684 (run ID `47292038707`) for `2d5cb0dd6d0131f4b9008cef322580404dad2464` completed successfully. The workflow conclusion is success; this confirms configured CI only and does not close gaps that lack explicit tests.
- PR description records broader verified milestones through M7b-20 (V60 template quality/category) and M7b-21a (V61 phone throughput). Rechecked source for M7b-21b rather than relying on older checkpoint summaries.

### Finance and Attendance coverage correction
- Finance request sequencing remains implemented in `requestSequence.js` and the shared `useList` integration. The four helper-level tests do not exercise React component publication/loading behavior for invoice list and summary/pending-payment refresh. Finance remains partially verified; no new Finance source change or test execution was made in this run.
- Attendance stream writer uses tenant-scoped pessimistic locking; session creation has separate stream locking. The inspected `StreamServiceTest` is Mockito-based and does not prove the two-transaction PostgreSQL race. Dedicated PostgreSQL deactivation-vs-session-creation coverage and a full Attendance UI lifecycle pass remain open.

### WhatsApp M7b-21b contract review
- Re-read `WhatsAppSharedWebhookService`, `FinanceInvoiceReminderFinalSendService`, `WhatsAppSettingsService` and V61 migration at the current head. Account fields are not durably processed; final-send has no WABA/phone account operational-state gate.
- Official Meta WhatsApp Business Platform Postman reference lists `account_update` events including `DISABLED_UPDATE` and `VERIFIED_ACCOUNT`, with `ban_info.waba_ban_state` values `FLAGGED`, `DISABLE`, `REINSTATE`; it also lists `account_alerts`: https://www.postman.com/meta/whatsapp-business-platform/request/j09tht8/components
- Secondary partner documentation shows additional restriction_info examples, but this is not accepted as authoritative Meta contract for scope/expiry semantics: https://partner-docs.gupshup.io/docs/events
- Updated `docs/engineering/WHATSAPP_ROADMAP.md` in commit `e6eee0d3e1aa7bc1fc876712b8f0aff41bec3bfe` to record verified vs unresolved fields and the signed-fixture gate.
- **M7b-21b status: IN PROGRESS / contract-limited.** No parser, ledger migration or final-send enforcement added. Unknown account fields must not change operational state. V61 throughput metadata remains separate from restrictions. Dispatch stays default-disabled.

### Changes and verification in this run
- Documentation-only commit: `e6eee0d3e1aa7bc1fc876712b8f0aff41bec3bfe` (WhatsApp contract boundary).
- No application code, migration, tests, provider request, secret, production data or worker setting changed. CI for the new documentation commit has not yet been observed; the successful exact-head workflow above belongs to the previous head.

### Next
1. Add Finance component-level deferred-promise tests for overlapping invoice list and summary/pending requests, including stale success/failure, latest failure, loading ownership, endpoint change, disable and unmount.
2. Add Attendance PostgreSQL two-transaction stream-deactivation/session-creation test and complete the Attendance screen/state/API error/empty/loading review.
3. Obtain Meta-owned signed account event fixtures for the supported `account_update` / `account_alerts` variants, then implement only verified fields in a tenant/WABA/phone-scoped append-only ledger with dedupe, ordering and expiry tests.
4. Integrate account capabilities into the existing final-send transaction only after lock-order and concurrency tests pass; add account-health UI afterward.
5. Re-run API/PostgreSQL, web unit, Playwright, build and static CI. Keep PR draft/unmerged and production dispatch disabled.

No merge, destructive migration, data deletion, secret alteration or base-branch modification was performed.



## Scheduled engineering audit — 2026-12-04 14:35 IST

### Repository and exact-head verification
- Re-fetched PR #10 and compared the audit branch against `feat/phase-1-auth-access`.
- PR remains open, draft and unmerged. Head: `ff65b0c7f5e5946fc21e53a56f03732b457d6569`; base: `feat/phase-1-auth-access`.
- Comparison: 953 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Exact-head PR workflow run #47300671445 completed successfully. Jobs independently reported success: API, web, static checks, and backend-authenticated browser tenant isolation. This verifies configured suites at this head; it does not substitute for missing targeted concurrency scenarios.

### Finance source recheck
- Re-read `useList`, `requestSequence.js`, `requestSequence.test.js`, and `LiveFinancePage` at the exact head.
- Shared `useList` fences row/error/loading publication by request generation and invalidates on endpoint/enabled effect cleanup. The four tests exercise the generation primitive.
- The Finance page's summary/pending-payment refresh has a separate generation guard and awaits the invoice-list loader. No new source defect was established in this read-only pass.
- **Coverage remains incomplete:** there are still no deferred-promise React integration tests exercising the actual invoice-list hook and Finance summary/pending state together. In particular, stale invoice success/failure, latest failure, loading ownership, endpoint/disable/unmount cleanup and summary/pending response ordering must be tested at the component/hook boundary. Finance is not marked fully verified.

### Attendance lifecycle recheck
- Re-read `StreamService`, `AttendanceController.createSession`, and `StreamServiceTest`.
- Stream update/deactivation obtains a tenant-scoped pessimistic stream lock in `StreamService.getForUpdate`; current service tests are Mockito tests proving that repository method is called.
- Attendance session creation uses a separately locked batch row (`requireBatchLocked`) and performs stream/session validation in its transaction. The existing `StreamServiceTest` does not prove a real PostgreSQL interleaving between stream deactivation and attendance-session creation.
- **Still open:** enumerate the exact stream-to-batch relationship and writer lock order, then add a disposable-PostgreSQL two-transaction regression that deterministically races deactivation with session creation and asserts the invariant. Do not infer the outcome from mocked lock verification.

### WhatsApp M7b-21b
- Re-read the shared Meta webhook parser and final-send transaction. The parser currently handles template, phone quality, inbound message and delivery/status events; it does not durably process account lifecycle restrictions.
- `FinanceInvoiceReminderFinalSendService.sendLocked()` checks tenant, settings, template, consent, invoice/homework linkage, claim, recipient ownership and rate limit, but no WABA/phone account operational-state ledger.
- M7b-21b remains **IN PROGRESS / contract-limited**. The previous official Meta collection reference lists selected account update/ban states, but does not establish enough normalized restriction scope, expiry and capability semantics to safely enforce all account events. No guessed schema or parser was added.
- Keep WhatsApp dispatch default-disabled. Do not treat V61 throughput tier as account restriction state. Obtain Meta-owned signed callback fixtures before designing the append-only account-event ledger and compatible final-send lock order.

### Work performed and limitations
- This checkpoint made no application-code or migration change because no new reproducible defect was established beyond the already documented test gaps. This avoids introducing speculative lock or provider semantics.
- Exact-head CI run #47300671445: API, web, static and backend-authenticated browser tenant-isolation jobs all succeeded.
- No live Meta request/delivery, production migration, production data operation, secret change, worker activation, merge, or base-branch modification.

### Next implementation sequence
1. Add deferred-promise tests at the actual Finance hook/page boundary and include them in the web unit suite; run web unit, Playwright and production build.
2. Add the Attendance PostgreSQL two-transaction deactivation/session-creation test after verifying the relationship and lock order; run the targeted test and full API suite.
3. Resume M7b-21b only with Meta-owned signed account-event fixtures; implement a tenant/WABA/phone-scoped append-only ledger, deduplication/order semantics and final-send enforcement with concurrency tests.
4. Keep PR #10 draft/unmerged and WhatsApp dispatch disabled until all relevant gates pass.


## Scheduled engineering audit — 2026-12-04 15:45 IST

### Exact repository and CI verification
- Re-fetched PR #10 and compared `audit/continuous-bugfix-loop-2026-11` against `feat/phase-1-auth-access`.
- PR remains open, draft and unmerged. Exact head: `d1fd53337f6c10005ceb72089218195f5ef4fb2a`; base: `458fa5628e0cca60500046887c17be3011e731d4`.
- Comparison: 954 commits ahead, 0 behind; merge base unchanged.
- Both exact-head workflow runs completed successfully: PR CI #47303465544 and push CI #47303457939. Each reports successful `api`, `static`, `web`, and `Backend-authenticated browser tenant isolation` jobs. This is configured-suite evidence only; it does not close targeted gaps noted below.

### Attendance lock-order and lifecycle review
- Re-read `AttendanceController.createSession`, `requireBatchLocked`, `StreamService`, and `StreamRepository` at the exact head.
- Session creation locks batch, academic-year and class rows, then separately locks the referenced active stream. The separate stream lock is required because PostgreSQL cannot lock the nullable side of the LEFT JOIN in the same `FOR UPDATE OF` clause.
- Stream update/deactivation obtains the tenant-scoped stream row with `PESSIMISTIC_WRITE`. The code comments and SQL establish the intended common stream-row serialization point; session creation also validates the stream is active after acquiring that lock.
- Existing `StreamServiceTest` is Mockito-only and verifies the service calls the tenant-scoped lock method. It does not prove the interleaving against PostgreSQL. No new PostgreSQL test class for the specific stream-deactivation/session-creation race was confirmed in this pass.
- **Status: implementation lock path reviewed; real PostgreSQL race proof still pending.** Next test should use two independent transactions and a deterministic latch/barrier: hold stream deactivation's lock, start session creation for a batch referencing that stream, commit deactivation, and assert session creation rejects the now-inactive stream. Also test the reverse ordering (session creation obtains stream lock first, deactivation waits) and assert the created session is valid. Use disposable CI PostgreSQL only; no production data.

### Finance re-verification
- The shared request-sequence utility and its four deterministic helper tests remain present and included in the web unit command.
- `LiveFinancePage.refresh` separately fences summary/pending-payment publication by refresh sequence and awaits the invoice-list loader.
- **Coverage gap remains:** helper tests are not React hook/page lifecycle tests. Add deferred-promise tests for the real `useList` and Finance refresh interaction: stale invoice success/failure, latest failure, loading ownership, summary/pending ordering, endpoint/enabled changes and unmount. Do not mark Finance fully verified until these tests execute in CI.

### WhatsApp M7b-21b
- No new Meta account event fixture or authoritative restriction contract was added in this pass. V61 phone throughput signals remain distinct from account restrictions.
- M7b-21b remains **IN PROGRESS / contract-limited**. No guessed account-state schema, parser or enforcement logic was introduced. Keep the worker default-disabled and final-send fail-closed until Meta-owned signed account-event fixtures establish supported scope, event ordering, deduplication and expiry semantics.

### Work performed and next steps
- This was a read-only source/CI re-verification plus audit-record update; no new application-code defect was proven, so no speculative source patch was made.
- Next: (1) add the deterministic two-transaction PostgreSQL Attendance race test; (2) add Finance React-boundary deferred-promise coverage; (3) obtain Meta-owned signed account-event fixtures before implementing M7b-21b ledger and final-send enforcement; (4) run full API/PostgreSQL, web unit, Playwright, build and static workflows.
- No merge, migration, data deletion, secret alteration, production provider request, worker activation or base-branch modification.


## Scheduled engineering audit — 2026-12-04 16:59 IST

### Repository and workflow verification
- Recompared `audit/continuous-bugfix-loop-2026-11` with `feat/phase-1-auth-access`: 955 commits ahead, 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- Branch search confirms the dedicated audit branch exists. PR #10 remains the designated draft/unmerged review path; no merge or base update was requested.
- Both workflow runs associated with the previously recorded audit head completed successfully: push run #47314255498 and PR run #47314263042. Each had four successful jobs: API/Maven, static source and migration checks, web unit + Playwright + production build, and backend-authenticated browser tenant isolation.
- The backend-authenticated job started the real API with disposable PostgreSQL/Redis/RabbitMQ, seeded isolated test tenants and completed browser checks. This is CI fixture evidence, not a production tenant or provider test.
- The current web unit command includes `requestSequence.test.js`; the file contains four request-generation utility tests. These are not component/hook-level deferred-promise tests.

### Finance — exact source/test boundary
- Re-read `requestSequence.js`, `requestSequence.test.js`, `apps/web/package.json`, the shared `useList` implementation and `LiveFinancePage.refresh`.
- Confirmed request generation is used by the shared list hook and the four utility tests are included in `npm run test:unit`.
- Confirmed Finance summary/pending-payment publication has a separate refresh generation guard and awaits the invoice-list loader.
- No additional reproducible application defect was established in this pass; no speculative patch was made.
- **Status remains partially verified:** CI is green, but the suite does not exercise the actual Finance React hook/page with deferred promises. Required cases remain stale invoice success/failure, newest failure, loading ownership, summary/pending response ordering, endpoint/enabled changes and unmount cleanup.

### Attendance — PostgreSQL race still not proven
- Rechecked the documented stream-row serialization path: session creation locks batch/academic-year/class, then locks and validates the referenced active stream; stream deactivation obtains the tenant-scoped stream pessimistic lock.
- Existing service tests prove lock-method invocation but do not establish the two-transaction PostgreSQL interleaving.
- **Status remains implementation-reviewed / database-race-unverified.** Add deterministic disposable-PostgreSQL tests for both orderings: deactivation owns the stream lock first (session creation must wait then reject inactive stream); session creation owns it first (deactivation waits and the created session remains valid). Avoid timing-only sleeps; use transaction barriers/latches and assert persisted state.

### WhatsApp M7b-21b
- No Meta-owned signed account lifecycle fixture was found or supplied in the reviewed source/documentation for this pass.
- Do not infer account restriction scope, expiry or capability from V61 phone throughput signals. No account parser, ledger migration or final-send account restriction gate was added.
- M7b-21b remains **IN PROGRESS / contract-limited**. Keep dispatch default-disabled and final-send fail-closed pending authoritative event fixtures and lock-order/concurrency design.

### Work performed and limitations
- This was an exact-source, test-manifest, branch-comparison and CI-job re-verification. No new concrete defect was established, so no application code or migration was changed.
- Verified push run #47314255498 and PR run #47314263042: all four jobs passed in each workflow.
- No live Meta call/delivery, production migration, production data operation, secret change, worker activation, merge or base-branch modification.

### Next execution sequence
1. Add deferred-promise tests against the actual Finance hook/page boundary and include them in the web unit suite.
2. Add both deterministic Attendance PostgreSQL transaction orderings and run the targeted class plus full API suite.
3. Obtain Meta-owned signed account lifecycle fixtures; only then implement the tenant/WABA/phone-scoped append-only restriction ledger, dedupe/order/expiry behavior and final-send enforcement with concurrency tests.
4. Re-run API/PostgreSQL, web unit, Playwright, production build and static checks; retain PR #10 as draft/unmerged until release gates are satisfied.


## Request-sequencing regression strengthening — 2026-12-04 18:02 IST

- **Scope:** Finance shared-list request sequencing primitive used by `Phase1Pages.tsx`.
- **Finding:** The previous four tests asserted sequence-token predicates only. In particular, the test named for a stale failure did not actually execute a rejected promise, so it could not demonstrate stale completion behavior.
- **Change:** Replaced predicate-only coverage with deferred-promise behavior tests for out-of-order success, out-of-order rejection, latest-request loading ownership, invalidation, and a fresh retry. The production utility and hook API were not changed.
- **Commit:** `f3d600f22d6951ad7bfdf6f8010e7a832b73939a`.- **Verification:** Test source committed; GitHub Actions triggered. No local Node execution was available through this GitHub-only run. This remains utility-level coverage, not a React component lifecycle test.
- **Attendance source recheck:** `AttendanceController.requireBatchLocked` locks batch/academic-year/class rows and then locks the active stream row separately because the stream is on the nullable side of a LEFT JOIN. `StreamService` uses a tenant-scoped pessimistic stream-row lock. This establishes a shared stream lock point, but no two-transaction PostgreSQL race test was executed. The two ordering cases remain required.
- **Repository integrity:** Branch comparison at the start of this run reported 956 commits ahead and 0 behind, with merge base `458fa5628e0cca60500046887c17be3011e731d4`. No base-branch, production-data, secret, or migration operation was performed.
- **Next:** Run the deferred-promise tests in CI; add a real PostgreSQL test for both session-create/deactivation lock orderings; continue V62 only with authoritative Meta account-event fixtures and keep dispatch disabled until final-send restriction enforcement is verified.


## Scheduled engineering audit — 2026-12-04 19:11 IST

### Repository and CI re-verification
- Confirmed the dedicated branch exists and compared it directly with `feat/phase-1-auth-access`: 958 commits ahead, 0 behind; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-read the committed request-sequencing implementation and test manifest. `requestSequence.test.js` is included in `npm run test:unit`; it now contains six tests, including actual deferred-promise completion ordering, stale rejection, loading ownership, invalidation and retry. This remains utility-level testing, not a React hook/page lifecycle test.
- Verified push workflow #47335195802 (run 1695) and PR workflow #47335202976 (run 1696): all four jobs passed in each run — API, static, web (unit/Playwright/build), and backend-authenticated browser tenant isolation.

### Finance
- The shared `useList` request-generation fence is wired into `Phase1Pages.tsx`; the six utility tests are in the configured unit command.
- No React component/hook deferred-promise test was found in the audited branch diff. Invoice-list and `LiveFinancePage.refresh` integration behavior therefore remains partially verified, not complete.

### Attendance
- The branch diff contains no dedicated PostgreSQL stream-deactivation/session-creation race test. Existing locking source review and Mockito verification do not prove transaction interleavings.
- Required next tests remain both deterministic PostgreSQL orderings: deactivation locks first (session creation waits and rejects inactive stream); session creation locks first (deactivation waits and the persisted session remains valid). Use barriers/latches, not timing-only sleeps.

### WhatsApp M7b-21b
- No authoritative Meta-owned signed account-lifecycle fixture was supplied or added in this pass. Do not infer restriction scope, expiry or ordering from V61 phone-throughput signals. No speculative ledger migration/parser/enforcement change was made.
- Keep the worker default-disabled and do not claim live delivery. Implement account restriction ingestion and final-send enforcement only after the provider payload contract and lock ordering are established.

### Work performed, limitations and next steps
- This pass performed branch comparison, source/test-manifest review and workflow-job verification; no new reproducible application defect was established, so no speculative source patch was made.
- CI evidence is limited to the two completed GitHub workflows above. No local checkout, local Node/Maven execution, live browser session, production database, or Meta API call was available/performed.
- Next: add React-boundary Finance deferred-promise tests; add both Attendance PostgreSQL transaction-ordering tests; obtain Meta-owned signed account-event fixtures; then implement and test the tenant/WABA/phone-scoped restriction ledger and final-send enforcement.
- No merge, migration, data deletion, secret change, production provider request, worker activation, or base-branch modification.


## Scheduled engineering audit — 2026-12-04 21:01 IST

### Repository state
- Confirmed `audit/continuous-bugfix-loop-2026-11` exists via branch search.
- Compared the audit branch directly with `feat/phase-1-auth-access`: **959 commits ahead, 0 behind**. Merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- PR metadata lookup was not returned by the connected issue search in this pass; do not infer a changed PR state. No PR/base mutation was performed.

### Finance — source-level boundary confirmed
- Re-read `requestSequence.js`, `requestSequence.test.js`, `apps/web/package.json` and the exact `useList` / `LiveFinancePage` implementations in `Phase1Pages.tsx`.
- Confirmed the six deferred-promise tests are included in `npm run test:unit`. They exercise the sequencing helper's out-of-order success/rejection, loading ownership, invalidation and retry behavior.
- Confirmed `useList` fences each load with a sequence token, invalidates on endpoint/enable changes and cleanup, and only current requests publish rows/errors/loading state. `LiveFinancePage.refresh` separately fences summary/pending-payment publication and awaits the invoice loader.
- **Remaining evidence gap:** no test mounts the React hook/page or exercises the actual component state transitions. The six tests must not be represented as component lifecycle coverage. A React-boundary test should control invoice, summary and pending-payment promises independently and assert stale completions, endpoint changes and unmount behavior.
- No concrete production defect was established from this source review; no speculative application patch was made.

### Attendance — still database-race-unverified
- Re-read `AttendanceControllerTest.java`. The shown test class is Mockito/JdbcTemplate based; it verifies SQL/lock calls but is not a pair of independent PostgreSQL transactions.
- The two required deterministic transaction orderings remain unverified: (1) deactivation locks stream first, then session creation waits and rejects inactive stream; (2) session creation locks stream first, then deactivation waits and the committed session remains valid.
- Add the tests using the repository's disposable PostgreSQL integration-test harness and explicit latches/barriers; avoid timing-only sleeps. No migration is needed for this test-only gate.

### WhatsApp roadmap reconciliation
- Re-read `docs/engineering/WHATSAPP_ROADMAP.md` and the engineering audit. The roadmap records a substantial existing official Meta Cloud API foundation, durable outbound queue, tenant-scoped settings, templates, consent, webhook processing, automation action and homework/finance event work. These are code/CI claims in the repository's own roadmap, not evidence of live Meta credentials, approval or delivery.
- The roadmap explicitly keeps the worker and dispatch feature gates false by default. Preserve that posture.
- M7b-21b account restrictions remain contract-limited: do not infer restriction lifecycle semantics from phone throughput tiers. Obtain Meta-owned signed account lifecycle fixtures before defining event fields, ordering, expiry or account-vs-phone scope. No speculative schema/parser/final-send change was made.

### Verification and limitations
- This run used GitHub source reads and branch comparison. No local checkout or shell runner was available, so no new Node, Maven, PostgreSQL, Playwright or build execution is claimed.
- Previously recorded CI results remain historical evidence only; this run did not establish a new workflow result for the current branch head.
- No code change was justified by the source findings. This checkpoint updates the audit record only.
- No merge, destructive migration, data deletion, secret change, production provider request, worker activation or base-branch modification.

### Next milestone
1. Add and execute React-boundary Finance tests using deferred API responses; keep helper tests as lower-level coverage.
2. Add and execute both PostgreSQL Attendance lock-order tests.
3. Obtain authoritative Meta account lifecycle fixtures; then implement a tenant/WABA/phone-scoped restriction ledger and fail-closed final-send check with idempotency, ordering and concurrency tests.
4. Run targeted suites followed by API/PostgreSQL, web unit, Playwright, production build and static CI; report exact run IDs and outcomes.


## 2026-12-04 — dashboard refresh race and audit checkpoint

- **Reproducible race found:** `LiveDashboard.load()` allowed overlapping initial/manual summary requests to publish in completion order. A slower earlier response could overwrite newer dashboard data; an earlier request's `finally` could also clear the loading indicator while the newer request was still pending. Component cleanup did not invalidate the outstanding summary request.
- **Fix:** Reused the existing `createRequestSequence()` fence in `LiveDashboard`. Only the current request may publish summary data, error state or loading completion; the effect invalidates outstanding work on unmount. No API contract or backend behavior changed.
- **Commit:** `686a1faf3865e9bd198dc312d198c08399a4851d`.
- **Verification:** Source-level patch applied against the fetched current branch blob. The existing request-sequence tests cover stale success, stale failure, loading ownership and invalidation at utility level; they do not mount `LiveDashboard`. No new CI result is claimed yet. A dashboard-specific deferred-promise component test remains desirable if the frontend test harness supports React rendering.
- **Finance:** the six request-sequence tests remain helper-level; Finance component lifecycle coverage remains open.
- **Attendance:** existing locking source is present, but deterministic two-transaction PostgreSQL tests for stream deactivation/session creation remain open.
- **WhatsApp:** V62 account restriction ledger and final-send operational-state enforcement remain blocked pending authoritative Meta-owned signed account-event fixtures. V61 throughput data is not an account restriction. Keep dispatch default-disabled.
- **Next:** run exact-head CI for this dashboard fix; add dashboard component-level overlap/unmount tests where supported; then complete Attendance PostgreSQL race tests. Resume V62 only with verified provider fixtures.



## Scheduled engineering audit — 2026-12-04 23:10 IST

### Repository and exact-head CI
- Reconfirmed the dedicated audit branch exists and compared it with `feat/phase-1-auth-access`: **962 commits ahead, 0 behind**; merge base `458fa5628e0cca60500046887c17be3011e731d4`.
- Re-read the committed `LiveDashboard` implementation. Its summary loader now uses `createRequestSequence()`; only the latest request publishes summary/error/loading state, and effect cleanup invalidates outstanding work.
- Verified exact commit `555e16535a3d6b4f7f55496684a4ac0ec717c3ea` through both GitHub Actions events: push run **#1705** (`47380746497`) and pull-request run **#1706** (`47380758611`). Both completed successfully with all four jobs: API/Maven, static source and migration checks, web (unit tests, Playwright and production build), and backend-authenticated browser tenant isolation.
- The backend-authenticated job used disposable CI services and seeded isolated tenants; this is not production-data or live-provider evidence.

### Dashboard
- The committed fix addresses overlapping `/dashboard/summary` calls: stale success/failure and stale `finally` completion cannot publish after a newer request starts; unmount invalidates the active token.
- The web package's unit command is Node's built-in `node --test` and the dependency manifest does not include a React rendering/hook-testing library. No dashboard component-level deferred-promise test exists. The utility's six deferred-promise tests are lower-level evidence only. A true mounted component test needs an intentional test-harness dependency/fixture decision; no unreviewed dependency was added in this pass.

### Finance
- Re-read `useList` and `LiveFinancePage.refresh`. The shared list hook fences rows/error/loading by request sequence and invalidates on endpoint/enabled changes and cleanup. Finance summary/pending-payment publication has a separate refresh sequence.
- Six deferred-promise tests exercise the sequence helper, not the React hook/page. Finance remains **partially verified** until invoice, summary and pending-payment requests are driven independently through a mounted component/hook test harness, including unmount and stale failure cases.
- No additional concrete Finance production defect was established by this source pass; no speculative code change was made.

### Attendance
- Existing source-level lock review remains valid, but no deterministic two-transaction PostgreSQL stream-deactivation/session-creation race test was verified in this pass.
- Required cases remain: (1) deactivation locks the stream first; session creation waits then rejects the inactive stream; (2) session creation locks first; deactivation waits and the persisted session remains valid. Use the disposable PostgreSQL integration harness with latches/barriers rather than timing-only sleeps. No migration is needed for this test gate.

### WhatsApp M7b-21b
- No authoritative Meta-owned signed account-lifecycle fixture was present in the reviewed evidence. V61 throughput tiers are not account restrictions and must not be used as a substitute.
- M7b-21b remains **IN PROGRESS / contract-limited**. Do not guess restriction scope, event ordering, expiry or reinstatement semantics; do not add a speculative ledger/parser migration or weaken final-send controls.
- Keep the WhatsApp worker/dispatch default-disabled. Live Meta credentials, app/WABA approval, approved templates and delivery have not been verified.

### Limitations and next milestone
- This run used GitHub source reads, branch comparison and Actions results. No local checkout/shell execution, new local Maven/Node run, live production database, live browser session or Meta API call was available/performed.
- Next: add a supported React test harness and mount Finance/Dashboard for deferred API race tests; add both deterministic Attendance PostgreSQL transaction-order tests; obtain Meta-owned signed account-event fixtures before implementing the tenant/WABA/phone restriction ledger and final-send enforcement.
- No merge, base-branch update, production migration, data deletion, secret modification, production provider request or worker activation.

## Scheduled audit checkpoint — 2026-12-05 00:01 IST

- **Repository state:** dedicated branch `audit/continuous-bugfix-loop-2026-11` exists; comparison against `feat/phase-1-auth-access` reports 963 commits ahead / 0 behind. Merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. No merge or base-branch mutation was performed.
- **Dashboard request fencing:** source recheck confirms `LiveDashboard` uses the shared `createRequestSequence()` guard for data, error and loading publication and invalidates pending work on unmount. Prior application commit `686a1faf3865e9bd198dc312d198c08399a4851d` is included in the verified checkpoint; push run #47380746497 and PR run #47380758611 both completed successfully. This verifies CI for that checkpoint, not a newly added component-specific test.
- **Finance test limitation:** `apps/web/package.json` uses Node's built-in `node:test` runner and the six `requestSequence.test.js` cases test the pure sequence helper. They do not mount React or exercise Finance invoice/summary/pending-payment component lifecycles. No extra UI-testing dependency was introduced without a scoped dependency review.
- **Attendance lifecycle:** `AttendanceController.requireBatchLocked()` locks batch/academic-year/class rows and then separately locks the optional active stream row (the stream is nullable in the preceding LEFT JOIN). `StreamService.update/delete` use the tenant-scoped pessimistic stream lock. Existing controller/service tests verify lock calls with mocks; no dedicated two-transaction PostgreSQL stream-deactivation/session-creation test was found in the inspected test files. Both lock-order outcomes remain an explicit verification gap.
- **WhatsApp M7b-21b:** source roadmap still records account_update/account_alerts as unsupported by the shared router and no WABA/phone operational-state check in the final-send transaction. V61 throughput metadata is not an account restriction ledger. The official Meta contract surfaced so far does not fully establish capability scope, effective/expiry semantics and all alert variants; no speculative schema/parser was added. Keep worker default-disabled.
- **Verification:** exact prior CI runs #1705 and #1706 passed (API, static, frontend unit/build and authenticated tenant-isolation browser jobs). This run performed remote source inspection only; no local build, new test execution, new code change, migration or provider request was performed.
- **Next:** add a dedicated Attendance PostgreSQL race test using independent transactions and deterministic latches; design Finance component tests only after selecting/approving a lightweight React DOM harness; obtain Meta-owned signed account lifecycle fixtures before V62 schema/parser and final-send enforcement. Preserve the dispatch default-off gate.


## Scheduled audit checkpoint — 2026-12-05 01:08 IST

- **Exact branch state:** PR #10 head is `591b7a926a70ce965499588bbaa667a660121414`; base remains `feat/phase-1-auth-access`. Direct comparison reports 964 commits ahead / 0 behind; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. PR remains open, draft and unmerged.
- **CI re-verification:** exact-head push run #47398762952 and PR run #47398778172 both completed successfully. Each had four successful jobs: static, API, web, and backend-authenticated browser tenant isolation. This verifies the current documented checkpoint; it does not replace the outstanding Finance component and Attendance concurrency scenarios.
- **Finance source recheck:** `LiveFinancePage.refresh` has a refresh sequence guarding summary and pending-payment publication; invoice loading delegates to the independently fenced `useList` hook. Six existing deferred-promise tests cover the sequence helper only. The web package uses Node `node:test` and has no React DOM test-rendering dependency. Finance remains partially verified; no new production defect was established and no dependency was added without a deliberate test-harness review.
- **Attendance source recheck:** `StreamService.update/delete` acquire the tenant-scoped stream row lock. The controller test inspected remains Mockito/JdbcTemplate based. A guessed PostgreSQL test path was not present, so no test is claimed. Both independent-transaction lock orderings remain unverified and should be added to the existing PostgreSQL integration test convention after inspecting the actual base test harness.
- **WhatsApp M7b-21b:** the roadmap records the official Meta Postman examples for `account_update` / `account_alerts`, but not enough verified semantics for complete capability scope, expiry/effective timing and all alert variants. V61 throughput metadata remains distinct. No speculative schema/parser/migration added; final-send operational-state enforcement remains pending; worker remains default-disabled.
- **Scope of this run:** remote GitHub source/PR/CI inspection and documentation update only. No local Maven/Node execution, live browser session, production database access, Meta API call, credentials change, worker activation, migration, or data operation.
- **Next milestone:** choose and pin a lightweight React DOM test harness after compatibility review, then mount Finance and test invoice/summary/pending-payment races; add both Attendance PostgreSQL lock-order tests using deterministic latches; obtain Meta-owned signed account lifecycle fixtures before V62 ledger/parser/final-send implementation.
- No merge, base-branch mutation, destructive migration, data deletion or secret alteration.


## Scheduled audit checkpoint — 2026-12-05 01:59 IST

- **Repository comparison:** audit branch exists and is 965 commits ahead / 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- **New regression found:** latest branch commit `bd9fb6ef929bd2ce1e4cb28d478e84993354ce8e` deleted `services/api/src/test/java/com/projexa/coaching/auth/PhaseOnePostgresMigrationIT.java`. This removed the disposable PostgreSQL/Flyway fresh-database migration integration test, reducing schema migration verification. The deletion was unrelated to the requested audit and had no replacement test in the commit.
- **Conservative repair:** restored the test file verbatim from the deletion patch on the audit branch. Restoration commit: `c34244fec9151c8076970ee6ff1e7a3d3eb331a0`. This is a test-only restoration; no schema, migration, production data, or secrets were changed. CI has not yet verified the restored test. Its assertion that the current schema version is exactly 35 must be checked against the repository's current migration inventory during CI; do not weaken it without inspecting migration history.
- **CI evidence for pre-restoration head:** push workflow run `42965828784` completed successfully. No pull_request run was returned for that exact SHA. This run predates the restoration and does not verify it.
- **Finance / Dashboard:** latest source confirms Dashboard request fencing and Finance list/summary sequencing protections. The six sequence-helper tests do not mount React components. `apps/web/package.json` uses Node's built-in `node:test`; no React DOM testing library is declared. Component-level race coverage remains pending.
- **Attendance:** source lock review remains; deterministic two-transaction PostgreSQL tests for both stream deactivation/session creation lock orders remain absent/unverified.
- **WhatsApp M7b-21b:** account restriction ledger and final-send enforcement remain contract-limited. V61 throughput tiers are not account restrictions. Do not infer expiry/reinstatement semantics or introduce speculative migration/parser behavior. Keep dispatch disabled by default.
- **Scope and limitations:** this run used remote GitHub source/commit/branch/CI APIs. No local Maven/Node execution, production database access, live Meta API request, credentials change, or worker activation occurred.
- **Next:** verify restored migration test in CI and reconcile its expected schema version with actual migration history; then build Finance component tests with an approved harness, add Attendance PostgreSQL lock-order tests, and obtain authoritative Meta lifecycle fixtures before V62.
- No merge, base-branch update, destructive migration, data deletion, or secret modification.

## Scheduled audit checkpoint — 2026-12-05 02:53 IST

### Migration integration-test restoration: CI failure diagnosed and repaired

- **Exact repository comparison:** audit branch is 967 commits ahead / 0 behind feat/phase-1-auth-access; merge base remains 458fa5628e0cca60500046887c17be3011e731d4. PR #10 is open, draft and unmerged.
- **Restored test failure:** push run #1713 (47419157865) and PR run #1714 (47419166001) failed API compilation; documentation push run #1715 (47419180451) failed the same API compilation and authenticated browser job. Web and static jobs passed. Compiler output: org.testcontainers.containers and org.testcontainers.junit.jupiter packages do not exist, so PhaseOnePostgresMigrationIT was not compilable under the API module dependency graph.
- **Root cause:** services/api/pom.xml declared Spring Boot test and Spring Security test dependencies but no Testcontainers modules, despite the restored test importing PostgreSQLContainer, @Container and @Testcontainers.
- **Fix 1:** added test-scoped org.testcontainers:junit-jupiter and org.testcontainers:postgresql dependencies. Versions remain managed by the existing Spring Boot 3.5.6 dependency management; no version override introduced. Commit: b928c512f10e78ed4fdf796f22a464c8abc9774c.
- **Fix 2:** inspected the actual Flyway migration directory via GitHub Contents API: it contains V1 through V61, with V61 the latest version. Updated the restored integration test's minimum applied count and exact current-version assertion from 35 to 61. Phase 1 table/column/permission assertions remain unchanged. Commit: d4846d0e1380d7355030b9f319af5f12776d5586.
- **Verification status:** source-level cause is addressed, but no post-fix CI result is available at this checkpoint. Do not claim Maven compilation, Testcontainers startup or fresh-database migration success until new push and PR workflows complete. Prior failed runs remain failures.
- **Other job outcome:** web unit tests, Playwright and production build passed on runs #1713/#1714/#1715; static source/migration checks also passed. Authenticated backend browser job failed because Maven API startup hit the same Testcontainers compile errors, not because a browser assertion was reported.
- **Finance:** no new component test harness or Finance React-boundary regression test was introduced. Six helper-level request-sequence tests remain lower-level coverage only.
- **Attendance:** both deterministic PostgreSQL stream-deactivation/session-creation lock-order tests remain open.
- **WhatsApp M7b-21b:** no authoritative signed Meta account-lifecycle fixture was added. V61 throughput metadata remains distinct from account restrictions; no restriction ledger/parser/final-send change was made. Keep dispatch default-disabled.
- **Limitations:** GitHub source/CI APIs only; no local Maven/Node execution, production database access, live Meta request, credential modification, production migration or worker activation.
- **Next milestone:** verify CI for the dependency and assertion fixes; resolve any further Maven or Testcontainers runtime issue from exact logs. Then return to Finance component tests and Attendance PostgreSQL concurrency tests. Obtain provider-owned account lifecycle fixtures before V62 implementation.
- No merge, base-branch mutation, destructive migration, data deletion or secret alteration.

## Scheduled audit checkpoint — 2026-12-05 04:19 IST

### Fresh PostgreSQL migration test repair: CI verified

- **Branch comparison:** `audit/continuous-bugfix-loop-2026-11` is 970 commits ahead / 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`. No base update or merge was performed.
- **Dependency repair:** `services/api/pom.xml` now declares test-scoped `org.testcontainers:junit-jupiter` and `org.testcontainers:postgresql`, with versions inherited from Spring Boot 3.5.6 dependency management. Commit: `b928c512f10e78ed4fdf796f22a464c8abc9774c`.
- **Migration assertion repair:** `PhaseOnePostgresMigrationIT` now expects at least 61 applied migrations and current Flyway version 61, matching the V1–V61 migration inventory inspected in the branch. Existing Phase 1 table, column and permission assertions were preserved. Commit: `d4846d0e1380d7355030b9f319af5f12776d5586`.
- **Exact fix-head CI:** push run #1719 (`47428214483`) completed successfully with all four jobs: web (unit tests, Playwright E2E, production build), static checks, API (`mvn -B test`, with service containers initialized), and backend-authenticated browser tenant isolation. This verifies the code-fix commit and its dependency/test changes.
- **Documentation-head CI:** push run #1721 (`47428254055`) also completed successfully with all four jobs. This verifies the documentation checkpoint present at that run's head. Run links: https://github.com/projexasolutions/projexa-coaching-software/actions/runs/47428214483 and https://github.com/projexasolutions/projexa-coaching-software/actions/runs/47428254055.
- **Verification boundary:** CI shows the API test job succeeded and the real API/browser tenant-isolation job succeeded. The available job summary does not independently expose whether Docker was available to the conditional `disabledWithoutDocker` migration test in every environment; do not overstate that as a separately audited Testcontainers test report. The fresh-database migration assertion is present and included in the API test suite.
- **Finance:** request sequencing utility tests remain; mounted React Finance page/component race tests remain outstanding. No new React test harness was introduced.
- **Attendance:** both deterministic PostgreSQL lock-order tests (deactivation-first and session-creation-first) remain outstanding. Existing mocked controller tests are not concurrency proof.
- **WhatsApp M7b-21b:** account restriction ledger and final-send operational-state enforcement remain blocked on authoritative Meta account lifecycle contract/fixtures. V61 throughput tiers are not restrictions. No speculative parser/schema/migration added; outbound worker remains default-disabled.
- **Next milestone:** implement Attendance's two PostgreSQL concurrency tests using the existing Testcontainers integration-test convention, then add Finance mounted-component race tests after a compatibility-reviewed test harness choice. In parallel, obtain Meta-owned account lifecycle fixtures before V62.
- **Scope:** remote GitHub source, compare and Actions inspection only. No local Maven/Node execution, production database access, live Meta request, secret modification, production migration, worker activation, merge, data deletion or destructive operation.


## Scheduled audit checkpoint — 2026-12-05 05:23 IST

### Migration integration test discovery: Maven was compiling but not executing the restored *IT class

- **Fresh branch comparison:** audit branch is 971 commits ahead / 0 behind `feat/phase-1-auth-access`; merge base remains `458fa5628e0cca60500046887c17be3011e731d4`.
- **Prior CI recheck:** inspected API job logs for push run #1719 (`47428214483`). Maven reported `Tests run: 474, Failures: 0, Errors: 0, Skipped: 0`; the log contained no `PhaseOnePostgresMigrationIT` execution. The job did initialize its PostgreSQL service container, but the test class suffix `IT` is not among Maven Surefire's default test-name patterns. Thus the earlier green API result did not prove that this particular Testcontainers fresh-database test ran.
- **Concrete coverage defect:** the restored `PhaseOnePostgresMigrationIT` compiled after Testcontainers dependencies were added, but `mvn -B test` did not discover/run it because no Failsafe phase or Surefire include covered `*IT.java`.
- **Fix:** configured Maven Surefire to retain its four standard patterns (`Test*.java`, `*Test.java`, `*Tests.java`, `*TestCase.java`) and additionally include `*IT.java`. This preserves existing unit/integration-test discovery while bringing the restored fresh-PostgreSQL migration test into the CI command already used by the API job. No test assertion, schema, migration or production data was changed.
- **Commit:** `16a80838db605bdc9b6cebda3cbe5f33e14ebe9d` — `test(api): include PostgreSQL migration integration tests in Maven test phase`.
- **Verification:** change is committed to the dedicated audit branch. New GitHub Actions results are not yet available at this checkpoint. Next CI log must explicitly contain `PhaseOnePostgresMigrationIT` and show its test result; an overall Maven success without that class appearing is insufficient. Docker absence may cause the class to be skipped by its explicit `disabledWithoutDocker=true` guard; record that as skipped rather than claiming a fresh-container migration run.
- **Attendance:** source recheck confirms `AttendanceController.createSession` locks batch/academic-year/class rows and then the optional stream row; `StreamService.update/delete` use the tenant-scoped pessimistic stream lock. Existing Attendance controller tests assert SQL shape with Mockito. No deterministic two-transaction PostgreSQL test for both lock orderings was found in the reviewed Attendance test path; do not claim those races verified.
- **Finance:** `apps/web/package.json` still uses Node `node:test` and has no React DOM/hook test renderer dependency. Existing request-sequence helper tests do not mount the Finance page; component-level races remain open.
- **WhatsApp:** existing roadmap snapshot still records V61 phone throughput signals and a contract-limited M7b-21b account restriction milestone. V61 throughput is not account restriction state. No authoritative signed account-lifecycle fixture was added, no speculative ledger/migration was introduced, and dispatch remains default-disabled.
- **Scope/limitations:** remote GitHub branch/source/CI APIs only. No local Maven/Node execution, no production database access, no live Meta request, no credentials modification, no production migration, no worker activation, no merge, no data deletion and no destructive operation.
- **Next milestone:** verify the new Surefire discovery by inspecting the exact API job log for `PhaseOnePostgresMigrationIT`; then build the two Attendance PostgreSQL lock-order tests with deterministic transaction synchronization. Finance component tests follow after a compatible React harness is selected. Meta account restriction implementation remains gated on provider-owned lifecycle fixtures.
