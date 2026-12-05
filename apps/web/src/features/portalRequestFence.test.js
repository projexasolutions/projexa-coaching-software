import test from 'node:test';
import assert from 'node:assert/strict';
import { createPortalRequestFence } from './portalRequestFence.js';

test('only the newest selected-student request remains current', () => {
  const fence = createPortalRequestFence();
  const firstStudent = fence.next();
  const secondStudent = fence.next();
  assert.equal(fence.isCurrent(firstStudent), false);
  assert.equal(fence.isCurrent(secondStudent), true);
});

test('cleanup invalidates an outstanding portal request', () => {
  const fence = createPortalRequestFence();
  const pending = fence.next();
  fence.invalidate();
  assert.equal(fence.isCurrent(pending), false);
});
