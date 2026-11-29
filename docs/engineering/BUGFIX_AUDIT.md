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
