export function createPortalRequestFence() {
  let latest = 0;
  return {
    next() {
      latest += 1;
      return latest;
    },
    isCurrent(requestId) {
      return requestId === latest;
    },
    invalidate() {
      latest += 1;
    }
  };
}
