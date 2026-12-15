-- Attendance slot uniqueness must treat nullable subject IDs as equal.
-- Fail safely before replacing the old index if historical duplicates exist.
DO $$
BEGIN
  IF EXISTS (
    SELECT 1
    FROM attendance_sessions
    GROUP BY tenant_id, batch_id, session_date, subject_id,
             COALESCE(start_time, TIME '00:00:00')
    HAVING COUNT(*) > 1
  ) THEN
    RAISE EXCEPTION
      'Cannot enforce attendance slot uniqueness: duplicate tenant/batch/date/subject/start-time slots exist. Resolve duplicates explicitly before retrying this migration.'
      USING ERRCODE = '23505';
  END IF;
END $$;

DROP INDEX IF EXISTS uq_attendance_session_slot;

-- PostgreSQL 15+ NULLS NOT DISTINCT closes the NULL-subject concurrency gap.
-- Keep the same NULL-start-time normalization used by createSession validation.
CREATE UNIQUE INDEX uq_attendance_session_slot
  ON attendance_sessions (
    tenant_id,
    batch_id,
    session_date,
    subject_id,
    COALESCE(start_time, TIME '00:00:00')
  ) NULLS NOT DISTINCT;
