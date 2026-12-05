import test from 'node:test';
import assert from 'node:assert/strict';
import { createCommunicationLoadStartState, createCommunicationLoadFailure } from './communicationLoadState.js';

test('clears previous conversation rows immediately while loading', () => {
  assert.deepEqual(createCommunicationLoadStartState(), { items: [], loading: true, error: '', errorScope: 'list' });
});

test('clears stale conversation rows and exposes a safe list error on failure', () => {
  assert.deepEqual(createCommunicationLoadFailure({ response: { data: { message: 'Conversation list unavailable' } } }),
    { items: [], loading: false, error: 'Conversation list unavailable', errorScope: 'list' });
  assert.deepEqual(createCommunicationLoadFailure(new Error('network failure')),
    { items: [], loading: false, error: 'Unable to load conversations', errorScope: 'list' });
});
