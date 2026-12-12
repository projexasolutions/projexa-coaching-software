import test from 'node:test';
import assert from 'node:assert/strict';
import { createHomeworkSubmissionLoadStartState, createHomeworkSubmissionLoadFailure, isCurrentHomeworkSubmissionRequest } from './homeworkSubmissionLoadState.js';

test('submission request start clears prior rows and error', () => {
  assert.deepEqual(createHomeworkSubmissionLoadStartState(), { items: [], loading: true, error: '' });
});

test('submission request failure clears stale rows and extracts a safe message', () => {
  assert.deepEqual(createHomeworkSubmissionLoadFailure({ response: { data: { message: 'Submission list unavailable' } } }),
    { items: [], loading: false, error: 'Submission list unavailable' });
  assert.deepEqual(createHomeworkSubmissionLoadFailure(new Error('offline')),
    { items: [], loading: false, error: 'Unable to load submissions' });
});

test('only the latest submission request may update the selected homework', () => {
  assert.equal(isCurrentHomeworkSubmissionRequest(2, 2), true);
  assert.equal(isCurrentHomeworkSubmissionRequest(1, 2), false);
});
