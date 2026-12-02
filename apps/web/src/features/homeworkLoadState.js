export function createHomeworkLoadStartState() {
  return { items: [], batches: [], teachers: [], loading: true, error: '' };
}
export function createHomeworkLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load homework';
  return { items: [], batches: [], teachers: [], loading: false, error: message };
}
