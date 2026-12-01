import test from 'node:test';
import assert from 'node:assert/strict';
import { createNotificationsLoadStartState, createNotificationsLoadFailure } from './notificationsLoadState.js';

test('clears notification rows and error while loading', () => {
  assert.deepEqual(createNotificationsLoadStartState(), { items: [], loading: true, error: '' });
});

test('clears stale rows and exposes a safe error after failed refresh', () => {
  assert.deepEqual(createNotificationsLoadFailure({ response: { data: { message: 'Notification refresh failed' } } }),
    { items: [], loading: false, error: 'Notification refresh failed' });
  assert.deepEqual(createNotificationsLoadFailure(new Error('network failure')),
    { items: [], loading: false, error: 'Unable to load notifications' });
});
