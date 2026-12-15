export interface CommunicationLoadStartState {
  items: [];
  loading: true;
  error: '';
  errorScope: 'list';
}
export interface CommunicationLoadFailureState {
  items: [];
  loading: false;
  error: string;
  errorScope: 'list';
}
export function createCommunicationLoadStartState(): CommunicationLoadStartState;
export function createCommunicationLoadFailure(error: unknown): CommunicationLoadFailureState;
