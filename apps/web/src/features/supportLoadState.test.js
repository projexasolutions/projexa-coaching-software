import test from 'node:test';
import assert from 'node:assert/strict';
import { createSupportListStartState, createSupportListFailure, createSupportCreateFailure, createSupportRequestFence } from './supportLoadState.js';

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

test('only the newest support-list request may update state and cleanup invalidates pending requests', () => {
  const fence = createSupportRequestFence();
  const older = fence.next();
  const newer = fence.next();
  assert.equal(fence.isCurrent(older), false);
  assert.equal(fence.isCurrent(newer), true);
  fence.invalidate();
  assert.equal(fence.isCurrent(newer), false);
});
