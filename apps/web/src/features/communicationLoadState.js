export function createCommunicationLoadStartState() {
  return { items: [], loading: true, error: '', errorScope: 'list' };
}

export function createCommunicationLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load conversations';
  return { items: [], loading: false, error: message, errorScope: 'list' };
}
