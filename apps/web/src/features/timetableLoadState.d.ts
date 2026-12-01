export interface TimetableLoadFailureState {
  entries: [];
  pageError: string;
}
export function createTimetableLoadFailure(error: unknown): TimetableLoadFailureState;
