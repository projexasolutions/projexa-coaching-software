import test from 'node:test';
import assert from 'node:assert/strict';
import { createTimetableLoadFailure } from './timetableLoadState.js';

test('clears previous timetable rows and exposes the API error message', () => {
  const state = createTimetableLoadFailure({
    response: { data: { message: 'Batch schedule unavailable' } },
  });
  assert.deepEqual(state.entries, []);
  assert.deepEqual(state.batches, []);
  assert.deepEqual(state.subjects, []);
  assert.deepEqual(state.teachers, []);
  assert.deepEqual(state.classrooms, []);
  assert.equal(state.pageError, 'Batch schedule unavailable');
});

test('clears rows and uses a safe fallback when no API message is available', () => {
  const state = createTimetableLoadFailure(new Error('network failure'));
  assert.deepEqual(state.entries, []);
  assert.deepEqual(state.batches, []);
  assert.deepEqual(state.subjects, []);
  assert.deepEqual(state.teachers, []);
  assert.deepEqual(state.classrooms, []);
  assert.equal(state.pageError, 'Unable to load timetable');
});
