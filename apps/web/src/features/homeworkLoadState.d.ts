export interface HomeworkResource {
  id: string;
  name?: string;
  first_name?: string;
  last_name?: string;
  code?: string;
}
export interface HomeworkLoadStartState {
  items: [];
  batches: HomeworkResource[];
  teachers: HomeworkResource[];
  loading: true;
  error: '';
}
export interface HomeworkLoadFailureState {
  items: [];
  batches: HomeworkResource[];
  teachers: HomeworkResource[];
  loading: false;
  error: string;
}
export function createHomeworkLoadStartState(): HomeworkLoadStartState;
export function createHomeworkLoadFailure(error: unknown): HomeworkLoadFailureState;
