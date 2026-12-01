const message = (error, fallback) => error?.response?.data?.message
  || error?.response?.data?.error?.message
  || fallback;

export function createReportsInitialState() {
  return {
    dashboard: null,
    dashboardLoading: true,
    dashboardError: '',
    attendance: [],
    attendanceLoading: true,
    attendanceError: '',
  };
}

export function unwrapReportsResponse(response, fallback) {
  return response?.data?.data ?? response?.data ?? fallback;
}

export function reportsLoadReducer(state, action) {
  switch (action.type) {
    case 'dashboard-start':
      return { ...state, dashboard: null, dashboardLoading: true, dashboardError: '' };
    case 'dashboard-success':
      return { ...state, dashboard: action.data ?? null, dashboardLoading: false, dashboardError: '' };
    case 'dashboard-failure':
      return { ...state, dashboard: null, dashboardLoading: false, dashboardError: message(action.error, 'Unable to load dashboard report') };
    case 'attendance-start':
      return { ...state, attendance: [], attendanceLoading: true, attendanceError: '' };
    case 'attendance-success':
      return { ...state, attendance: Array.isArray(action.data) ? action.data : [], attendanceLoading: false, attendanceError: '' };
    case 'attendance-failure':
      return { ...state, attendance: [], attendanceLoading: false, attendanceError: message(action.error, 'Unable to load attendance report') };
    default:
      return state;
  }
}
