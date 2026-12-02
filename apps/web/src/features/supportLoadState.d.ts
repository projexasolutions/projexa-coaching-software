export interface SupportListStartState {
  items: [];
  loading: true;
  error: '';
}
export interface SupportListFailureState {
  items: [];
  loading: false;
  error: string;
}
export function createSupportListStartState(): SupportListStartState;
export function createSupportListFailure(error: unknown): SupportListFailureState;
export function createSupportCreateFailure(error: unknown): string;

export interface SupportRequestFence {
  next(): number;
  isCurrent(requestId: number): boolean;
  invalidate(): void;
}
export function createSupportRequestFence(): SupportRequestFence;
