-- Новые данные РНО и банка заданий. Выполнять один раз после резервной копии БД.
-- Старые ДЗ получают MANUAL с пустым аналогом и сохраняют прежний сценарий исправления.

ALTER TABLE homework_questions
    ADD COLUMN IF NOT EXISTS solution_start_seconds integer,
    ADD COLUMN IF NOT EXISTS analog_text text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS analog_source varchar(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN IF NOT EXISTS analog_bank_task_id bigint,
    ADD COLUMN IF NOT EXISTS analog_expected_answer text NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS analog_file_key varchar(512),
    ADD COLUMN IF NOT EXISTS analog_content_type varchar(128),
    ADD COLUMN IF NOT EXISTS analog_size_bytes bigint;

CREATE INDEX IF NOT EXISTS homework_questions_analog_bank_task_id
    ON homework_questions (analog_bank_task_id);

CREATE TABLE IF NOT EXISTS homework_solution_videos (
    id bigserial PRIMARY KEY,
    homework_id bigint NOT NULL REFERENCES homeworks(id),
    revision integer NOT NULL,
    file_key varchar(512) NOT NULL,
    content_type varchar(128) NOT NULL,
    size_bytes bigint NOT NULL,
    CONSTRAINT homework_solution_videos_revision_uq UNIQUE (homework_id, revision)
);

CREATE TABLE IF NOT EXISTS control_sessions (
    id bigserial PRIMARY KEY,
    assignment_id bigint NOT NULL REFERENCES homework_assignments(id),
    original_submission_id bigint NOT NULL REFERENCES submissions(id),
    correction_submission_id bigint NOT NULL REFERENCES submissions(id) UNIQUE,
    status varchar(16) NOT NULL DEFAULT 'READY',
    curator_comment text NOT NULL DEFAULT '',
    created_at timestamp without time zone NOT NULL,
    submitted_at timestamp without time zone,
    reviewed_at timestamp without time zone
);

CREATE TABLE IF NOT EXISTS control_answers (
    id bigserial PRIMARY KEY,
    session_id bigint NOT NULL REFERENCES control_sessions(id),
    question_id bigint NOT NULL REFERENCES homework_questions(id),
    answer text NOT NULL DEFAULT '',
    CONSTRAINT control_answers_session_question_uq UNIQUE (session_id, question_id)
);

CREATE TABLE IF NOT EXISTS control_attachments (
    id bigserial PRIMARY KEY,
    session_id bigint NOT NULL REFERENCES control_sessions(id),
    question_id bigint NOT NULL REFERENCES homework_questions(id),
    file_key varchar(512) NOT NULL,
    original_name varchar(255) NOT NULL,
    content_type varchar(128) NOT NULL,
    size_bytes bigint NOT NULL,
    created_at timestamp without time zone NOT NULL
);

CREATE TABLE IF NOT EXISTS bank_tasks (
    id bigserial PRIMARY KEY,
    exam varchar(8) NOT NULL,
    task_number integer NOT NULL,
    difficulty varchar(8) NOT NULL,
    visibility varchar(16) NOT NULL DEFAULT 'PRACTICE',
    topic_id bigint REFERENCES topics(id),
    type varchar(16) NOT NULL,
    text text NOT NULL,
    options text NOT NULL DEFAULT '[]',
    correct_answer text NOT NULL,
    file_key varchar(512),
    content_type varchar(128),
    size_bytes bigint,
    active boolean NOT NULL DEFAULT true,
    created_by bigint NOT NULL REFERENCES users(id),
    created_at timestamp without time zone NOT NULL,
    updated_at timestamp without time zone
);

CREATE INDEX IF NOT EXISTS bank_tasks_filter ON bank_tasks (exam, task_number, difficulty);

CREATE TABLE IF NOT EXISTS bank_attempts (
    id bigserial PRIMARY KEY,
    task_id bigint NOT NULL REFERENCES bank_tasks(id),
    student_id bigint NOT NULL REFERENCES users(id),
    answer text NOT NULL,
    is_correct boolean NOT NULL,
    correct_answer_snapshot text NOT NULL DEFAULT '',
    submitted_at timestamp without time zone NOT NULL
);

CREATE INDEX IF NOT EXISTS bank_attempts_student_task ON bank_attempts (student_id, task_id);
