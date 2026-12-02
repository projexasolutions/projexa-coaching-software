export function feeAttendanceRestrictionEnabled(settings) {
  const value = settings?.feeAttendanceRestriction;
  if (value && typeof value === 'object') return value.enabled === true;
  return value === true;
}

export function withFeeAttendanceRestrictionEnabled(settings, enabled) {
  const current = settings?.feeAttendanceRestriction;
  const restriction = current && typeof current === 'object' ? current : {};
  return { ...settings, feeAttendanceRestriction: { ...restriction, enabled: Boolean(enabled) } };
}

export function studentRanksEnabled(settings) {
  const visibility = settings?.ranking?.visibility;
  if (typeof visibility === 'string') return visibility !== 'HIDDEN';
  return settings?.showRanks !== false;
}

export function withStudentRanksEnabled(settings, enabled) {
  const current = settings?.ranking;
  const ranking = current && typeof current === 'object' ? current : {};
  return { ...settings, ranking: { ...ranking, visibility: enabled ? 'STUDENT_PARENT' : 'HIDDEN' } };
}

export function settingsCanSave({ tenantId, ready, loading, saving }) {
  return Boolean(tenantId && ready && !loading && !saving);
}
