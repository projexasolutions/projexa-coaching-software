import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequestSequence } from './requestSequence.js';

test('only the newest overlapping request may publish state', () => {
  const requests = createRequestSequence();
  const older = requests.begin();
  const newer = requests.begin();
  assert.equal(requests.isCurrent(older), false);
  assert.equal(requests.isCurrent(newer), true);
});

test('a stale failure cannot replace a newer successful result', () => {
  const requests = createRequestSequence();
  const stale = requests.begin();
  const latest = requests.begin();
  assert.equal(requests.isCurrent(latest), true);
  assert.equal(requests.isCurrent(stale), false);
});

test('invalidation fences pending work after endpoint change or unmount', () => {
  const requests = createRequestSequence();
  const pending = requests.begin();
  requests.invalidate();
  assert.equal(requests.isCurrent(pending), false);
});

test('a request started after invalidation becomes the only current request', () => {
  const requests = createRequestSequence();
  const pending = requests.begin();
  requests.invalidate();
  const retry = requests.begin();
  assert.equal(requests.isCurrent(pending), false);
  assert.equal(requests.isCurrent(retry), true);
});
