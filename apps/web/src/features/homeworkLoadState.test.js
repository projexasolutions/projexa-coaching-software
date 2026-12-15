import test from 'node:test';
import assert from 'node:assert/strict';
import { createHomeworkLoadStartState, createHomeworkLoadFailure } from './homeworkLoadState.js';

test('clears old homework rows and resource selectors immediately when a filtered request starts', () => {
  assert.deepEqual(createHomeworkLoadStartState(), {
    items: [], batches: [], teachers: [], loading: true, error: ''
  });
});

test('clears homework and resource selectors while preserving the request error on failure', () => {
  assert.deepEqual(createHomeworkLoadFailure({ response: { data: { message: 'Homework unavailable' } } }), {
    items: [], batches: [], teachers: [], loading: false, error: 'Homework unavailable'
  });
});

test('uses a safe fallback message for network failures', () => {
  assert.deepEqual(createHomeworkLoadFailure(new Error('offline')), {
    items: [], batches: [], teachers: [], loading: false, error: 'Unable to load homework'
  });
});
