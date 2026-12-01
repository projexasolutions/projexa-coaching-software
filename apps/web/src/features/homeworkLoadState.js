export function createHomeworkLoadStartState() {
  return { items: [], loading: true, error: '' };
}
export function createHomeworkLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load homework';
  return { items: [], loading: false, error: message };
}
