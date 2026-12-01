import test from 'node:test';
import assert from 'node:assert/strict';
import { createSupportListStartState, createSupportListFailure, createSupportCreateFailure } from './supportLoadState.js';

test('clears old ticket rows and errors when a list load starts', () => {
  assert.deepEqual(createSupportListStartState(), { items: [], loading: true, error: '' });
});

test('clears stale ticket rows and extracts a safe list error on failure', () => {
  assert.deepEqual(createSupportListFailure({ response: { data: { message: 'Ticket list unavailable' } } }),
    { items: [], loading: false, error: 'Ticket list unavailable' });
  assert.deepEqual(createSupportListFailure(new Error('network failure')),
    { items: [], loading: false, error: 'Unable to load tickets' });
});

test('keeps creation errors separate with a safe fallback message', () => {
  assert.equal(createSupportCreateFailure({ response: { data: { message: 'Ticket rejected' } } }), 'Ticket rejected');
  assert.equal(createSupportCreateFailure(new Error('network failure')), 'Unable to create ticket');
});
