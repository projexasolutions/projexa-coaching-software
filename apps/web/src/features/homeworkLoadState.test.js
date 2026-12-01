import test from 'node:test';
import assert from 'node:assert/strict';
import { createHomeworkLoadStartState, createHomeworkLoadFailure } from './homeworkLoadState.js';

test('clears old homework rows immediately when a filtered request starts', () => {
  assert.deepEqual(createHomeworkLoadStartState(), { items: [], loading: true, error: '' });
});

test('clears rows and preserves the request error on failure', () => {
  assert.deepEqual(createHomeworkLoadFailure({ response: { data: { message: 'Homework unavailable' } } }),
    { items: [], loading: false, error: 'Homework unavailable' });
});
