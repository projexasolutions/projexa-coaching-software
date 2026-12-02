const message = (error, fallback) => error?.response?.data?.message
  || error?.response?.data?.error?.message
  || fallback;

export function createSupportListStartState() {
  return { items: [], loading: true, error: '' };
}

export function createSupportListFailure(error) {
  return { items: [], loading: false, error: message(error, 'Unable to load tickets') };
}

export function createSupportCreateFailure(error) {
  return message(error, 'Unable to create ticket');
}

export function createSupportRequestFence() {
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
