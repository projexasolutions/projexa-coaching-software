DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM attempt_answers
    GROUP BY attempt_id, question_id
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'V37 blocked: duplicate attempt_answers rows exist; resolve duplicates without automatic data deletion before retrying';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_attempt_answers_attempt_question
  ON attempt_answers(attempt_id, question_id);
