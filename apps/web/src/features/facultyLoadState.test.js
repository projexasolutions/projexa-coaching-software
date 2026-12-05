import test from 'node:test';
import assert from 'node:assert/strict';
import { createFacultyLoadFailure } from './facultyLoadState.js';

test('clears all faculty and classroom resources and exposes API error', () => {
  const state = createFacultyLoadFailure({
    response: { data: { message: 'Faculty resources unavailable' } },
  });
  assert.deepEqual(state.teachers, []);
  assert.deepEqual(state.classrooms, []);
  assert.deepEqual(state.batches, []);
  assert.deepEqual(state.subjects, []);
  assert.equal(state.error, 'Faculty resources unavailable');
});

test('uses a safe fallback when faculty load has no API message', () => {
  const state = createFacultyLoadFailure(new Error('network failure'));
  assert.deepEqual(state.teachers, []);
  assert.deepEqual(state.classrooms, []);
  assert.deepEqual(state.batches, []);
  assert.deepEqual(state.subjects, []);
  assert.equal(state.error, 'Unable to load faculty data');
});
