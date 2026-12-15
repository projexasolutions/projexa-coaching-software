export type ReportsLoadState = {
  dashboard: any;
  dashboardLoading: boolean;
  dashboardError: string;
  attendance: any[];
  attendanceLoading: boolean;
  attendanceError: string;
};
export function createReportsInitialState(): ReportsLoadState;
export function unwrapReportsResponse(response: any, fallback: any): any;
export function reportsLoadReducer(state: ReportsLoadState, action: any): ReportsLoadState;
