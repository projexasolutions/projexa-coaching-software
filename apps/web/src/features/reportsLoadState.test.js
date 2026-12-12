import test from 'node:test';
import assert from 'node:assert/strict';
import { createReportsInitialState, reportsLoadReducer, unwrapReportsResponse } from './reportsLoadState.js';

test('initial state independently marks both report requests loading', () => {
  assert.deepEqual(createReportsInitialState(), {
    dashboard: null, dashboardLoading: true, dashboardError: '',
    attendance: [], attendanceLoading: true, attendanceError: '',
  });
});

test('dashboard success unwraps the API envelope and leaves attendance state unchanged', () => {
  const state = { ...createReportsInitialState(), attendance: [{ id: 1 }], attendanceLoading: false };
  const next = reportsLoadReducer(state, { type: 'dashboard-success', data: { students: { active: 3 } } });
  assert.deepEqual(next.dashboard, { students: { active: 3 } });
  assert.deepEqual(next.attendance, [{ id: 1 }]);
  assert.equal(next.dashboardLoading, false);
  assert.equal(next.dashboardError, '');
});

test('dashboard failure is scoped and uses a safe fallback', () => {
  const state = { ...createReportsInitialState(), attendance: [{ id: 1 }], attendanceLoading: false };
  const next = reportsLoadReducer(state, { type: 'dashboard-failure', error: new Error('network failure') });
  assert.equal(next.dashboard, null);
  assert.equal(next.dashboardLoading, false);
  assert.equal(next.dashboardError, 'Unable to load dashboard report');
  assert.deepEqual(next.attendance, [{ id: 1 }]);
});

test('dashboard failure extracts API message without affecting attendance', () => {
  const next = reportsLoadReducer(createReportsInitialState(), {
    type: 'dashboard-failure', error: { response: { data: { message: 'Dashboard unavailable' } } },
  });
  assert.equal(next.dashboardError, 'Dashboard unavailable');
  assert.equal(next.attendanceLoading, true);
});

test('attendance success accepts arrays and clears only its loading/error state', () => {
  const state = { ...createReportsInitialState(), dashboard: { students: { active: 5 } }, dashboardLoading: false };
  const next = reportsLoadReducer(state, { type: 'attendance-success', data: [{ id: 2, present: 1, total: 2 }] });
  assert.equal(next.attendanceLoading, false);
  assert.equal(next.attendanceError, '');
  assert.deepEqual(next.attendance, [{ id: 2, present: 1, total: 2 }]);
  assert.deepEqual(next.dashboard, { students: { active: 5 } });
});

test('attendance failure clears rows and preserves a safe fallback', () => {
  const state = { ...createReportsInitialState(), attendance: [{ id: 1 }] };
  const next = reportsLoadReducer(state, { type: 'attendance-failure', error: new Error('offline') });
  assert.deepEqual(next.attendance, []);
  assert.equal(next.attendanceLoading, false);
  assert.equal(next.attendanceError, 'Unable to load attendance report');
  assert.equal(next.dashboardLoading, true);
});

test('request start clears stale data and error only for that report', () => {
  const state = {
    dashboard: { students: { active: 8 } }, dashboardLoading: false, dashboardError: 'old',
    attendance: [{ id: 9 }], attendanceLoading: false, attendanceError: 'old',
  };
  const next = reportsLoadReducer(state, { type: 'attendance-start' });
  assert.deepEqual(next.attendance, []);
  assert.equal(next.attendanceLoading, true);
  assert.equal(next.attendanceError, '');
  assert.deepEqual(next.dashboard, state.dashboard);
  assert.equal(next.dashboardError, 'old');
});

test('response envelope unwraps safely', () => {
  assert.deepEqual(unwrapReportsResponse({ data: { data: [{ id: 1 }] } }, []), [{ id: 1 }]);
  assert.deepEqual(unwrapReportsResponse({ data: [{ id: 2 }] }, []), [{ id: 2 }]);
  assert.deepEqual(unwrapReportsResponse(null, []), []);
});
