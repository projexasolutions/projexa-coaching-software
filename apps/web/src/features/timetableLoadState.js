export function createTimetableLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load timetable';
  return { entries: [], pageError: message };
}
