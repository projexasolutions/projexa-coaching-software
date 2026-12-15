export function createTimetableLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load timetable';
  return {
    entries: [],
    batches: [],
    subjects: [],
    teachers: [],
    classrooms: [],
    pageError: message,
  };
}
