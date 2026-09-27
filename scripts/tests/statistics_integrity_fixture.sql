-- Synthetic disposable PostgreSQL only; never run this fixture on production.
CREATE TABLE submissions (id bigint PRIMARY KEY, assignment_id bigint NOT NULL,
    status text NOT NULL, auto_score int NOT NULL, auto_max_score int NOT NULL,
    grade int, is_correction boolean NOT NULL DEFAULT false);
CREATE TABLE homework_questions (id bigint PRIMARY KEY, type text NOT NULL, points int NOT NULL);
CREATE TABLE submission_answers (id bigint PRIMARY KEY, submission_id bigint NOT NULL,
    question_id bigint NOT NULL, score int NOT NULL, is_correct boolean, curator_score int);

INSERT INTO homework_questions VALUES (1,'TEXT_AUTO',2), (2,'TEXT_OPEN',3);
INSERT INTO submissions VALUES
    (1,1,'RETURNED',99,99,999,false),
    (2,1,'GRADED',2,2,5,false),
    (3,2,'RETURNED',0,0,42,false),
    (4,2,'GRADED',0,0,3,false),
    (5,3,'GRADED',0,2,0,false),
    (6,3,'GRADED',2,2,2,false),
    (7,4,'SUBMITTED',0,2,NULL,false);
INSERT INTO submission_answers VALUES
    (1,1,1,99,true,NULL), (2,1,2,0,NULL,1),
    (3,2,1,2,true,NULL), (4,2,2,0,NULL,3),
    (5,3,2,0,NULL,NULL), (6,4,2,0,NULL,3),
    (7,5,1,0,false,NULL), (8,6,1,2,true,NULL),
    (9,7,1,0,NULL,NULL);
