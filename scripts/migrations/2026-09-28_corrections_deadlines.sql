BEGIN;

ALTER TABLE homework_assignments
    ADD COLUMN IF NOT EXISTS due_date_override TIMESTAMP;

ALTER TABLE submission_drafts
    ADD COLUMN IF NOT EXISTS is_correction BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE submissions
    ADD COLUMN IF NOT EXISTS is_correction BOOLEAN NOT NULL DEFAULT FALSE;

-- Решения без открытых вопросов больше не должны ждать куратора.
UPDATE submissions submission
SET status = 'GRADED',
    grade = submission.auto_score,
    graded_at = COALESCE(submission.graded_at, submission.submitted_at)
WHERE submission.status IN ('SUBMITTED', 'IN_REVIEW')
  AND EXISTS (
      SELECT 1 FROM submission_answers answer
      WHERE answer.submission_id = submission.id
  )
  AND NOT EXISTS (
      SELECT 1
      FROM submission_answers answer
      JOIN homework_questions question ON question.id = answer.question_id
      WHERE answer.submission_id = submission.id
        AND question.type = 'TEXT_OPEN'
  );

COMMIT;
