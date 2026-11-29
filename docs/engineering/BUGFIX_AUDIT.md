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

## Next audit area

Continue student-enrollment lifecycle and integrity checks: archived academic years, inactive class/stream/program states, student status, capacity/concurrency and tenant-bound relationships. Confirm intended lifecycle rules before implementing further validation.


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

## Next module plan — Student Management lifecycle

Complete the Student Management module in one scope: CRUD/archive/profile/list/search; tenant isolation and authorization; enrollment/re-enrollment lifecycle and capacity; academic-year/class/stream/program/batch consistency and inactive/archived dependencies; CSV preview/validation/import and idempotency/conflicts; frontend forms/dialogs/loading/empty/error states; integrations with finance/profile data; regression tests and migration/schema audit. Reverify the already-fixed `students.manage` enrollment permission and CSV import normalization against the current branch before adding further fixes.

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
- **Verification:** CI runs #394–#396 completed successfully for the related student service/import and frontend changes; static checks, API Maven tests and frontend builds passed. No live browser or production-data test was performed.
- **Next:** Continue the student module audit through profile finance tenant-scope verification, student CRUD/archive/list/search behavior and frontend retry/empty-state coverage, then check enrollment capacity/re-enrollment concurrency and integration references.
