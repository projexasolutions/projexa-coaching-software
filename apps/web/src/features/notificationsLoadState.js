export function createNotificationsLoadStartState() {
  return { items: [], loading: true, error: '' };
}

export function createNotificationsLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load notifications';
  return { items: [], loading: false, error: message };
}
