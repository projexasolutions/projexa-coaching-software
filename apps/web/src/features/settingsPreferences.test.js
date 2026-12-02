import test from 'node:test';
import assert from 'node:assert/strict';
import {
  feeAttendanceRestrictionEnabled,
  withFeeAttendanceRestrictionEnabled,
  studentRanksEnabled,
  withStudentRanksEnabled
} from './settingsPreferences.js';

test('nested fee restriction reads the enabled flag rather than object truthiness', () => {
  assert.equal(feeAttendanceRestrictionEnabled({ feeAttendanceRestriction: { enabled: false, overdueDays: 3 } }), false);
  assert.equal(feeAttendanceRestrictionEnabled({ feeAttendanceRestriction: { enabled: true } }), true);
});

test('fee restriction update preserves overdue and grace configuration', () => {
  const settings = { feeAttendanceRestriction: { enabled: false, overdueDays: 5, graceAmount: 250 }, branding: { primaryColor: '#0f766e' } };
  const updated = withFeeAttendanceRestrictionEnabled(settings, true);
  assert.deepEqual(updated.feeAttendanceRestriction, { enabled: true, overdueDays: 5, graceAmount: 250 });
  assert.deepEqual(updated.branding, settings.branding);
});

test('rank visibility maps to the nested ranking schema', () => {
  assert.equal(studentRanksEnabled({ ranking: { visibility: 'STUDENT_PARENT' } }), true);
  assert.equal(studentRanksEnabled({ ranking: { visibility: 'HIDDEN' } }), false);
  const hidden = withStudentRanksEnabled({ ranking: { visibility: 'STAFF_ONLY', mode: 'PERCENTILE' } }, false);
  assert.deepEqual(hidden.ranking, { visibility: 'HIDDEN', mode: 'PERCENTILE' });
});

test('legacy flat preferences remain readable during rollout', () => {
  assert.equal(feeAttendanceRestrictionEnabled({ feeAttendanceRestriction: true }), true);
  assert.equal(studentRanksEnabled({ showRanks: false }), false);
});
