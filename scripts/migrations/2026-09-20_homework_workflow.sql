BEGIN;

ALTER TABLE homeworks ADD COLUMN IF NOT EXISTS duration_minutes INTEGER;
ALTER TABLE homeworks ADD COLUMN IF NOT EXISTS number INTEGER;
ALTER TABLE homeworks ADD COLUMN IF NOT EXISTS revision INTEGER NOT NULL DEFAULT 1;
ALTER TABLE homeworks ADD COLUMN IF NOT EXISTS updated_by BIGINT REFERENCES users(id);
ALTER TABLE homeworks ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;

ALTER TABLE homework_questions ADD COLUMN IF NOT EXISTS revision INTEGER NOT NULL DEFAULT 1;
ALTER TABLE homework_questions ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

WITH numbered AS (
    SELECT h.id,
           (COALESCE((SELECT MAX(existing.number)
                      FROM homeworks existing
                      WHERE existing.course_id = h.course_id), 0)
            + ROW_NUMBER() OVER (PARTITION BY h.course_id ORDER BY h.id))::INTEGER AS value
    FROM homeworks h
    WHERE h.number IS NULL
)
UPDATE homeworks SET number = numbered.value
FROM numbered
WHERE homeworks.id = numbered.id;

CREATE UNIQUE INDEX IF NOT EXISTS homeworks_course_number_uq
    ON homeworks(course_id, number);

CREATE TABLE IF NOT EXISTS submission_drafts (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT NOT NULL UNIQUE REFERENCES homework_assignments(id),
    homework_revision INTEGER NOT NULL,
    timed BOOLEAN NOT NULL DEFAULT FALSE,
    answers_json TEXT NOT NULL DEFAULT '[]',
    student_comment TEXT NOT NULL DEFAULT '',
    save_version BIGINT NOT NULL DEFAULT 0,
    started_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP,
    updated_at TIMESTAMP NOT NULL
);

ALTER TABLE submission_drafts ADD COLUMN IF NOT EXISTS save_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE submission_drafts ADD COLUMN IF NOT EXISTS timed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS submission_attachments (
    id BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT NOT NULL REFERENCES homework_assignments(id),
    submission_id BIGINT REFERENCES submissions(id),
    file_key VARCHAR(512) NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    size_bytes BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS submission_drafts_expires_at
    ON submission_drafts(expires_at);
CREATE INDEX IF NOT EXISTS submission_attachments_assignment_id
    ON submission_attachments(assignment_id);
CREATE INDEX IF NOT EXISTS submission_attachments_submission_id
    ON submission_attachments(submission_id);

COMMIT;
