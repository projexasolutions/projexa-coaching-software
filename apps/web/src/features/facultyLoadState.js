export function createFacultyLoadFailure(error) {
  const message = error?.response?.data?.message
    || error?.response?.data?.error?.message
    || 'Unable to load faculty data';
  return {
    teachers: [],
    classrooms: [],
    batches: [],
    subjects: [],
    error: message,
  };
}
