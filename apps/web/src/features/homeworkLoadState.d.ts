export interface HomeworkLoadStartState {
  items: [];
  loading: true;
  error: '';
}
export interface HomeworkLoadFailureState {
  items: [];
  loading: false;
  error: string;
}
export function createHomeworkLoadStartState(): HomeworkLoadStartState;
export function createHomeworkLoadFailure(error: unknown): HomeworkLoadFailureState;
