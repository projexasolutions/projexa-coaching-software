export function createTenantRequestFence() {
  let tenantId = null;
  let epoch = 0;

  return {
    setTenant(nextTenantId) {
      if (nextTenantId !== tenantId) {
        tenantId = nextTenantId;
        epoch += 1;
      }
      return { tenantId, epoch };
    },
    capture() {
      return { tenantId, epoch };
    },
    isCurrent(request) {
      return Boolean(request)
        && request.tenantId === tenantId
        && request.epoch === epoch;
    },
    invalidate() {
      epoch += 1;
    }
  };
}
