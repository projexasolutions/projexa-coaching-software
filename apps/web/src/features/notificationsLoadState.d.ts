export interface NotificationsLoadStartState {
  items: [];
  loading: true;
  error: '';
}
export interface NotificationsLoadFailureState {
  items: [];
  loading: false;
  error: string;
}
export function createNotificationsLoadStartState(): NotificationsLoadStartState;
export function createNotificationsLoadFailure(error: unknown): NotificationsLoadFailureState;
