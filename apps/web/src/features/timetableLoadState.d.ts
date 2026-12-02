export type TimetableResource = {
  id: string;
  name: string;
  [key: string]: unknown;
};

export interface TimetableLoadFailureState {
  entries: [];
  batches: TimetableResource[];
  subjects: TimetableResource[];
  teachers: TimetableResource[];
  classrooms: TimetableResource[];
  pageError: string;
}

export function createTimetableLoadFailure(error: unknown): TimetableLoadFailureState;
