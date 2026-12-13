import test from 'node:test';
import assert from 'node:assert/strict';
import { createTenantRequestFence } from './tenantRequestFence.js';

test('a tenant switch invalidates pending requests even when permissions are unchanged', () => {
  const fence = createTenantRequestFence();
  fence.setTenant('tenant-a');
  const pendingA = fence.capture();

  fence.setTenant('tenant-b');

  assert.equal(fence.isCurrent(pendingA), false);
  assert.equal(fence.isCurrent(fence.capture()), true);
});

test('effect cleanup invalidates a pending request before the next effect starts', () => {
  const fence = createTenantRequestFence();
  fence.setTenant('tenant-a');
  const pending = fence.capture();

  fence.invalidate();

  assert.equal(fence.isCurrent(pending), false);
  const nextEffect = fence.setTenant('tenant-a');
  assert.equal(fence.isCurrent(nextEffect), true);
});

test('requests remain scoped to the current tenant and cannot be reused after logout', () => {
  const fence = createTenantRequestFence();
  fence.setTenant('tenant-a');
  const pending = fence.capture();

  fence.setTenant(null);

  assert.equal(fence.isCurrent(pending), false);
  assert.equal(fence.capture().tenantId, null);
});


test('automation rule loads cannot publish rows after switching tenants', () => {
  const fence = createTenantRequestFence();
  const tenantARequest = fence.setTenant('tenant-a');
  fence.setTenant('tenant-b');

  assert.equal(fence.isCurrent(tenantARequest), false);
  assert.equal(fence.isCurrent(fence.capture()), true);
});

test('automation mutations cannot publish completion after logout or tenant switch', () => {
  const fence = createTenantRequestFence();
  fence.setTenant('tenant-a');
  const pendingMutation = fence.capture();

  fence.setTenant(null);

  assert.equal(fence.isCurrent(pendingMutation), false);
});
