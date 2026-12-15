export function createHomeworkSubmissionLoadStartState() {
  return { items: [], loading: true, error: '' };
}

export function createHomeworkSubmissionLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load submissions';
  return { items: [], loading: false, error: message };
}

export function isCurrentHomeworkSubmissionRequest(requestId, currentRequestId) {
  return requestId === currentRequestId;
}
