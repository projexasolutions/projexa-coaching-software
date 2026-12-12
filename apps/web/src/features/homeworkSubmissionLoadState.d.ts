export interface HomeworkSubmissionLoadStartState {
  items: [];
  loading: true;
  error: '';
}
export interface HomeworkSubmissionLoadFailureState {
  items: [];
  loading: false;
  error: string;
}
export function createHomeworkSubmissionLoadStartState(): HomeworkSubmissionLoadStartState;
export function createHomeworkSubmissionLoadFailure(error: unknown): HomeworkSubmissionLoadFailureState;
export function isCurrentHomeworkSubmissionRequest(requestId: number, currentRequestId: number): boolean;
