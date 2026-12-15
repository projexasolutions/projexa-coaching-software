export interface FacultyLoadFailureState {
  teachers: [];
  classrooms: [];
  batches: [];
  subjects: [];
  error: string;
}
export function createFacultyLoadFailure(error: unknown): FacultyLoadFailureState;
