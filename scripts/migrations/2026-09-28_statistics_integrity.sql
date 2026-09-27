-- Run after a pg_dump backup, with psql -v ON_ERROR_STOP=1. Idempotent.
-- Statistics are computed on demand: aggregates themselves are not stored.
-- Only provably derivable scores and returned-work correction flags are repaired.
-- Neither answers nor the identity/order of first attempts are changed.
BEGIN;
SET LOCAL statement_timeout = '30s';
SET LOCAL lock_timeout = '5s';
LOCK TABLE submissions, submission_answers IN SHARE ROW EXCLUSIVE MODE;

CREATE TABLE IF NOT EXISTS statistics_repair_audit_20260928 (
    submission_id bigint PRIMARY KEY,
    previous_row jsonb NOT NULL,
    repaired_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS statistics_answer_repair_audit_20260928 (
    answer_id bigint PRIMARY KEY,
    previous_row jsonb NOT NULL,
    repaired_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO statistics_answer_repair_audit_20260928 (answer_id, previous_row)
SELECT a.id, to_jsonb(a) FROM submission_answers a
JOIN homework_questions q ON q.id = a.question_id
WHERE q.type <> 'TEXT_OPEN' AND q.points > 0 AND a.is_correct IS NOT NULL
AND a.score IS DISTINCT FROM CASE WHEN a.is_correct THEN q.points ELSE 0 END
ON CONFLICT (answer_id) DO NOTHING;

UPDATE submission_answers a SET score = CASE WHEN a.is_correct THEN q.points ELSE 0 END
FROM homework_questions q WHERE q.id = a.question_id AND q.type <> 'TEXT_OPEN'
AND q.points > 0 AND a.is_correct IS NOT NULL
AND a.score IS DISTINCT FROM CASE WHEN a.is_correct THEN q.points ELSE 0 END;

CREATE TEMP TABLE statistics_score_repair ON COMMIT DROP AS
SELECT s.id,
    coalesce(sum(q.points) FILTER (WHERE q.type <> 'TEXT_OPEN'), 0)::int AS auto_max,
    coalesce(sum(CASE WHEN a.is_correct THEN q.points ELSE 0 END)
        FILTER (WHERE q.type <> 'TEXT_OPEN'), 0)::int AS auto_score,
    sum(CASE WHEN q.type = 'TEXT_OPEN' THEN a.curator_score
        WHEN a.is_correct THEN q.points ELSE 0 END)::int AS total_score,
    bool_and(q.points > 0 AND CASE WHEN q.type = 'TEXT_OPEN'
        THEN a.curator_score IS NOT NULL AND a.curator_score BETWEEN 0 AND q.points
        ELSE a.is_correct IS NOT NULL END) AS fully_assessed,
    bool_and(q.type = 'TEXT_OPEN' OR a.is_correct IS NOT NULL) AS auto_proven
FROM submissions s JOIN submission_answers a ON a.submission_id = s.id
JOIN homework_questions q ON q.id = a.question_id
GROUP BY s.id;

CREATE TEMP TABLE statistics_correction_repair ON COMMIT DROP AS
SELECT id FROM (
    SELECT id, is_correction, lag(status) OVER (PARTITION BY assignment_id ORDER BY id) AS previous_status
    FROM submissions
) attempts WHERE previous_status = 'RETURNED' AND NOT is_correction;

INSERT INTO statistics_repair_audit_20260928 (submission_id, previous_row)
SELECT s.id, to_jsonb(s) FROM submissions s
LEFT JOIN statistics_score_repair r ON r.id = s.id
WHERE (r.auto_proven AND (s.auto_score IS DISTINCT FROM r.auto_score OR s.auto_max_score IS DISTINCT FROM r.auto_max))
   OR (r.fully_assessed AND s.status IN ('GRADED','RETURNED') AND s.grade IS DISTINCT FROM r.total_score)
   OR s.id IN (SELECT id FROM statistics_correction_repair)
ON CONFLICT (submission_id) DO NOTHING;

UPDATE submissions s SET auto_score = r.auto_score, auto_max_score = r.auto_max
FROM statistics_score_repair r WHERE s.id = r.id AND r.auto_proven
AND (s.auto_score IS DISTINCT FROM r.auto_score OR s.auto_max_score IS DISTINCT FROM r.auto_max);

UPDATE submissions s SET grade = r.total_score
FROM statistics_score_repair r WHERE s.id = r.id AND r.fully_assessed
AND s.status IN ('GRADED','RETURNED') AND s.grade IS DISTINCT FROM r.total_score;

UPDATE submissions SET is_correction = true
WHERE id IN (SELECT id FROM statistics_correction_repair);

SELECT count(*) AS recorded_repaired_submissions FROM statistics_repair_audit_20260928;
SELECT count(*) AS recorded_repaired_answers FROM statistics_answer_repair_audit_20260928;
COMMIT;
