import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequestSequence } from './requestSequence.js';

function deferred() {
  let resolve;
  let reject;
  const promise = new Promise((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

test('only the newest overlapping request may publish state', () => {
  const requests = createRequestSequence();
  const older = requests.begin();
  const newer = requests.begin();
  assert.equal(requests.isCurrent(older), false);
  assert.equal(requests.isCurrent(newer), true);
});

test('an older success completing last cannot replace the newer result', async () => {
  const requests = createRequestSequence();
  const olderResponse = deferred();
  const newerResponse = deferred();
  let published;
  const publish = (sequence, value) => {
    if (requests.isCurrent(sequence)) published = value;
  };

  const older = requests.begin();
  const olderWork = olderResponse.promise.then(value => publish(older, value));
  const newer = requests.begin();
  const newerWork = newerResponse.promise.then(value => publish(newer, value));

  newerResponse.resolve('new result');
  await newerWork;
  olderResponse.resolve('stale result');
  await olderWork;

  assert.equal(published, 'new result');
});

test('an older rejection completing last cannot replace a newer success', async () => {
  const requests = createRequestSequence();
  const olderResponse = deferred();
  const newerResponse = deferred();
  let published;
  let error;
  const older = requests.begin();
  const olderWork = olderResponse.promise.then(
    value => { if (requests.isCurrent(older)) published = value; },
    reason => { if (requests.isCurrent(older)) error = reason.message; },
  );
  const newer = requests.begin();
  const newerWork = newerResponse.promise.then(
    value => { if (requests.isCurrent(newer)) published = value; },
    reason => { if (requests.isCurrent(newer)) error = reason.message; },
  );

  newerResponse.resolve('new result');
  await newerWork;
  olderResponse.reject(new Error('stale failure'));
  await olderWork;

  assert.equal(published, 'new result');
  assert.equal(error, undefined);
});

test('only the latest request may release the shared loading state', async () => {
  const requests = createRequestSequence();
  const olderResponse = deferred();
  const newerResponse = deferred();
  let loading = false;
  const older = requests.begin();
  loading = true;
  const olderWork = olderResponse.promise.finally(() => {
    if (requests.isCurrent(older)) loading = false;
  });
  const newer = requests.begin();
  const newerWork = newerResponse.promise.finally(() => {
    if (requests.isCurrent(newer)) loading = false;
  });

  olderResponse.resolve();
  await olderWork;
  assert.equal(loading, true);

  newerResponse.resolve();
  await newerWork;
  assert.equal(loading, false);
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
