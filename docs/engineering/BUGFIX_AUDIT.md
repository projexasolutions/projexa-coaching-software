# Projexa Coaching OS — Continuous Engineering Audit

**Date:** 2026-11-29  
**Audit branch:** \`audit/continuous-bugfix-loop-2026-11\`  
**Base:** \`feat/phase-1-auth-access\`

## Authentication — login stuck state

- **Finding:** Persisted Zustand state could restore transient \`loading=true\` after a page refresh and leave the sign-in button disabled.
- **Fix:** Persist only the session, version the persisted state, and force \`loading=false\` during hydration.
- **Commit:** \`2684fed0f8ad5a145954567909dde9d9ec39371a\`
- **Verification:** Source reviewed. The audit-branch CI API tests and frontend build passed in run #373; browser/runtime reproduction on the user's machine remains unverified.

## Authentication — request resilience

- **Fixes previously committed:** 15-second Axios timeout, guarded refresh retry, auth endpoints excluded from auto-refresh, response validation, duplicate-submit guard, and clearer network/timeout error messaging.
- **Verification:** Source review and CI build/tests. No local browser session was available.

## Dashboard — retry action after load failure

- **Finding:** An early error-state return could remove the dashboard refresh action after the summary request failed.
- **Fix:** Keep the dashboard header and refresh action visible while displaying the error in the content state.
- **Commit:** \`17dd0a891fd74974f2c0c60f43bf1022d6b3be2b\`
- **Verification:** Source reviewed; CI runs #373–#375 completed successfully (static checks, API Maven tests and frontend build).

## CI branch coverage

- **Fix:** Include \`audit/**\` in the CI push branch list.
- **Commit:** \`b55ad3adfa47e03b3cccf0fe0c231d4182871770\`
- **Verification:** Runs #371–#375 completed successfully. The workflow executes source/migration checks, Maven tests and the web build.

## Students — CSV import validation and normalization

- **Finding 1:** Status values were validated case-insensitively but written as supplied. Lowercase values could diverge from the uppercase values used by the UI and other workflows.
- **Fix 1:** Normalize nonblank status values to uppercase during CSV canonicalization, so the preview and committed import agree.
- **Finding 2:** CSV import accepted future dates of birth, while the student service rejects future dates.
- **Fix 2:** Reject future dates during CSV preview validation.
- **Finding 3:** Unterminated quoted fields were silently accepted by the CSV parser, potentially merging cells/rows and producing misleading previews.
- **Fix 3:** Fail fast with a validation error for an unterminated quoted field.
- **Regression tests:** Added \`StudentImportControllerTest\` for status normalization, future DOB rejection, and malformed quoted CSV.
- **Commits:** \`189607620e5e937000ba7b593f737c94ed60afe0\` (controller); \`4d0002ed55456f677f2bbb6d22fc96601f7d4b75\` (tests); \`7be4a774079e66440146edbdb437995f9aaa8263\` (date-parse cleanup).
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
- **Architecture reviewed:** \`FinanceController\` exposes \`GET /finance/invoices\`, \`POST /finance/invoices\`, \`POST /finance/payments\`, \`POST /finance/payments/{id}/verify\`, \`GET /finance/payments/pending\`, and \`GET /finance/summary\`. The frontend finance workspace is \`LiveFinancePage\` in \`Phase1Pages.tsx\`; student/parent portal fee totals are read from \`PortalController\` and displayed in \`PortalPage\`. Payment gateway interface and manual gateway are placeholders; no provider/webhook integration is wired into this controller.
- **Finding — finance permissions did not match the access helper:** method security allowed custom \`finance.manage\` and \`dashboard.read\` users to read all invoices, but the controller's no-student-ID check relied only on owner/admin roles. The payment resource-access check similarly treated only owner/admin as finance staff. **Fix:** invoice-list access now recognizes the granted finance-read/manage permissions; payment resource access recognizes \`finance.manage\` in addition to the existing owner/admin roles, without bypassing student/parent resource checks for ordinary portal users.
- **Finding — idempotency-key reuse could return a payment for a different invoice or gateway:** existing-key checks compared only amount, so the same key and amount could be reused across invoices or payment methods and return the prior payment. **Fix:** normalize keys, enforce the existing 200-character column limit, and compare invoice ID, amount and gateway in both the initial lookup and unique-index conflict path. A mismatch returns an idempotency conflict.
- **Finding — monetary validation used floating-point values:** amounts with more than two non-zero decimal places could be rounded by the NUMERIC column (including small values becoming zero), and values outside its precision could fail at the database. **Fix:** request records use \`BigDecimal\`; positive amounts are normalized exactly to two decimals, rounding is not allowed, and the NUMERIC(12,2) precision is checked before writes.
- **Finding — successful verification did not issue a receipt and verification retries were not idempotent:** the existing \`receipts\` table was unused by the controller. **Fix:** verification now creates a tenant-bound receipt row with a deterministic \`RCPT-<payment UUID>\` number inside the transaction and returns it. Repeated verification of a SUCCESS payment returns the existing receipt (and backfills a missing receipt row for legacy success records) without reapplying the invoice balance.
- **Frontend integrity/UX:** payment submission now has a busy guard and retains the same idempotency key across retry attempts, so a response-loss retry cannot create a fresh payment. Finance summary and pending-list failures are surfaced with retry; invoices show an explicit empty state; invoice creation prevents duplicate submissions and exposes student-list loading/error/retry; verification confirmation displays the receipt number. Each request path remains tenant-bound.
- **Regression tests:** added \`FinanceControllerTest\` for finance permission-based invoice listing, idempotency key mismatch across invoice/gateway, receipt creation on verification, repeated-verification behavior, and exact amount validation.
- **Verification:** CI #455 on commit `19c5cb27` passed all three jobs: static source/migration checks, API Maven tests (92 tests, including the 7 new FinanceControllerTest cases and fresh-PostgreSQL migration tests), and frontend build. CI #451–#454 failed only during test-source compilation due Mockito generic authority stubbing; that test setup was corrected and #455 passed. No local Maven, live browser, payment-provider or receipt-download session was performed.
- **Limitations:** fee-plan/installment CRUD and student/batch fee-plan assignment are not implemented; the invoice form currently creates standalone invoices. Receipt rows are issued, but there is no receipt retrieval/PDF/download UI. UPI_QR/RAZORPAY labels are accepted but are not connected to provider verification; pending payments are manually verified by institute staff. The portal shows invoice balances but does not offer a payment-history or receipt view. No concurrent PostgreSQL stress test was performed.
- **Next module plan — Admissions CRM:** audit lead CRUD/pipeline transitions, source and contact validation, tenant and role permissions, conversion to student/parent/enrollment and deduplication, schema/migrations V3/V19, frontend lead list/form/detail states, request races, errors/retry/empty states, and regression tests. Review its student-import/enrollment dependencies before any conversion changes.
