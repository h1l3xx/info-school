package ru.infoschool.db

import org.jetbrains.exposed.dao.id.LongIdTable
import org.jetbrains.exposed.sql.javatime.datetime

enum class Role { ADMIN, CURATOR, STUDENT, PARENT }

enum class SubmissionStatus { SUBMITTED, IN_REVIEW, GRADED, RETURNED, CORRECTED }

enum class ControlStatus { READY, SUBMITTED, MASTERED, NEEDS_HELP }
enum class ExamKind { EGE, OGE }
enum class TaskDifficulty { EASY, MEDIUM, HARD }
enum class BankVisibility { PRACTICE, CONTROL_ONLY }
enum class AnalogSource { MANUAL, BANK_TASK }

/**
 * Типы вопросов ДЗ:
 * SINGLE_CHOICE — выбор одного варианта, проверяется автоматически;
 * MULTIPLE_CHOICE — выбор нескольких вариантов, проверяется автоматически;
 * TEXT_AUTO — короткий ответ, сравнивается с эталоном автоматически;
 * TEXT_OPEN — развёрнутый ответ, проверяется куратором.
 */
enum class QuestionType { SINGLE_CHOICE, MULTIPLE_CHOICE, TEXT_AUTO, TEXT_OPEN }

object Users : LongIdTable("users") {
    val email = varchar("email", 255).uniqueIndex()
    val passwordHash = varchar("password_hash", 100)
    val fullName = varchar("full_name", 255)
    val role = enumerationByName("role", 16, Role::class)
    val active = bool("active").default(true)
    val targetScore = integer("target_score").nullable()
    val createdAt = datetime("created_at")
}

/** Связь родитель — ученик. */
object ParentStudents : LongIdTable("parent_students") {
    val parentId = reference("parent_id", Users)
    val studentId = reference("student_id", Users)

    init {
        uniqueIndex(parentId, studentId)
    }
}

/** Связь куратор — ученик. */
object CuratorStudents : LongIdTable("curator_students") {
    val curatorId = reference("curator_id", Users)
    val studentId = reference("student_id", Users)

    init {
        uniqueIndex(curatorId, studentId)
    }
}

object Courses : LongIdTable("courses") {
    val title = varchar("title", 255)
    val description = text("description")
    val createdBy = reference("created_by", Users)
    val createdAt = datetime("created_at")
}

object CourseEnrollments : LongIdTable("course_enrollments") {
    val courseId = reference("course_id", Courses)
    val studentId = reference("student_id", Users)

    init {
        uniqueIndex(courseId, studentId)
    }
}

object Lectures : LongIdTable("lectures") {
    val courseId = reference("course_id", Courses)
    val title = varchar("title", 255)
    val description = text("description").default("")
    val fileKey = varchar("file_key", 512)
    val contentType = varchar("content_type", 128)
    val sizeBytes = long("size_bytes")
    val createdAt = datetime("created_at")
}

/** Темы/разделы для домашних заданий. */
object Topics : LongIdTable("topics") {
    val name = varchar("name", 255).uniqueIndex()
    val description = text("description").default("")
    val color = varchar("color", 7).nullable()
    val createdAt = datetime("created_at")
}

object Homeworks : LongIdTable("homeworks") {
    val courseId = reference("course_id", Courses)
    /** Понятный пользователю порядковый номер внутри курса. */
    val number = integer("number").nullable()
    val title = varchar("title", 255)
    val description = text("description")
    val dueDate = datetime("due_date").nullable()
    val topicId = reference("topic_id", Topics).nullable()
    val maxAttempts = integer("max_attempts").nullable()
    /** Ограничение времени на одну попытку. null — без таймера. */
    val durationMinutes = integer("duration_minutes").nullable()
    /** Ревизия меняется при каждом редактировании набора вопросов. */
    val revision = integer("revision").default(1)
    val createdBy = reference("created_by", Users)
    val createdAt = datetime("created_at")
    val updatedBy = reference("updated_by", Users).nullable()
    val updatedAt = datetime("updated_at").nullable()

    init {
        uniqueIndex("homeworks_course_number_uq", courseId, number)
    }
}

object HomeworkQuestions : LongIdTable("homework_questions") {
    val homeworkId = reference("homework_id", Homeworks)
    val position = integer("position")
    val type = enumerationByName("type", 16, QuestionType::class)
    val text = text("text")

    /** JSON-массив вариантов для SINGLE_CHOICE, иначе пусто. */
    val options = text("options").default("[]")

    /** Эталонный ответ: индекс варианта (SINGLE_CHOICE) или строка (TEXT_AUTO); для TEXT_OPEN пусто. */
    val correctAnswer = text("correct_answer").default("")
    val points = integer("points").default(1)
    /** Старые ревизии не удаляются: на них ссылаются уже отправленные решения. */
    val revision = integer("revision").default(1)
    val active = bool("active").default(true)
    
    /** Прикрепленный файл к вопросу. */
    val fileKey = varchar("file_key", 512).nullable()
    val contentType = varchar("content_type", 128).nullable()
    val sizeBytes = long("size_bytes").nullable()
    /** Секунда начала разбора вопроса в видео этой ревизии ДЗ. */
    val solutionStartSeconds = integer("solution_start_seconds").nullable()
    /** Контрольный аналог выдаётся после исправления исходных ошибок. */
    val analogText = text("analog_text").default("")
    val analogSource = enumerationByName("analog_source", 16, AnalogSource::class).default(AnalogSource.MANUAL)
    /** ID источника; условие, файл и эталон ниже фиксируются в ревизии ДЗ. */
    val analogBankTaskId = long("analog_bank_task_id").nullable()
    val analogExpectedAnswer = text("analog_expected_answer").default("")
    val analogFileKey = varchar("analog_file_key", 512).nullable()
    val analogContentType = varchar("analog_content_type", 128).nullable()
    val analogSizeBytes = long("analog_size_bytes").nullable()

    init { index("homework_questions_analog_bank_task_id", false, analogBankTaskId) }
}

object HomeworkSolutionVideos : LongIdTable("homework_solution_videos") {
    val homeworkId = reference("homework_id", Homeworks)
    val revision = integer("revision")
    val fileKey = varchar("file_key", 512)
    val contentType = varchar("content_type", 128)
    val sizeBytes = long("size_bytes")

    init {
        uniqueIndex(homeworkId, revision)
    }
}

/** Назначение ДЗ ученику с закреплённым куратором для проверки. */
object HomeworkAssignments : LongIdTable("homework_assignments") {
    val homeworkId = reference("homework_id", Homeworks)
    val studentId = reference("student_id", Users)
    val curatorId = reference("curator_id", Users)
    val active = bool("active").default(true)
    /** Индивидуальный срок ученика; при наличии заменяет общий срок ДЗ. */
    val dueDateOverride = datetime("due_date_override").nullable()
    val assignedAt = datetime("assigned_at")

    init {
        uniqueIndex(homeworkId, studentId)
    }
}

object Submissions : LongIdTable("submissions") {
    val assignmentId = reference("assignment_id", HomeworkAssignments)
    /** Доработки не расходуют лимит обычных попыток и не меняют учебную статистику. */
    val isCorrection = bool("is_correction").default(false)

    /** Приложенный файл — опционален, основное содержимое решения — ответы на вопросы. */
    val fileKey = varchar("file_key", 512).nullable()
    val contentType = varchar("content_type", 128).nullable()
    val sizeBytes = long("size_bytes").nullable()
    val studentComment = text("student_comment").default("")
    val status = enumerationByName("status", 16, SubmissionStatus::class).default(SubmissionStatus.SUBMITTED)

    /** Баллы автопроверки, посчитанные при отправке. */
    val autoScore = integer("auto_score").default(0)
    val autoMaxScore = integer("auto_max_score").default(0)

    /** Итоговая оценка, выставляется куратором. */
    val grade = integer("grade").nullable()
    val curatorComment = text("curator_comment").default("")
    val submittedAt = datetime("submitted_at")
    val gradedAt = datetime("graded_at").nullable()
}

/**
 * Единственный активный черновик по назначению. Он одновременно является
 * серверным автосохранением и серверным источником времени для пробника.
 */
object SubmissionDrafts : LongIdTable("submission_drafts") {
    val assignmentId = reference("assignment_id", HomeworkAssignments).uniqueIndex()
    val homeworkRevision = integer("homework_revision")
    /** Тип попытки фиксируется при старте, даже если статус предыдущей работы изменится. */
    val isCorrection = bool("is_correction").default(false)
    /** Настройка таймера фиксируется в момент старта попытки. */
    val timed = bool("timed").default(false)
    val answersJson = text("answers_json").default("[]")
    val studentComment = text("student_comment").default("")
    /** Монотонная версия не даёт запоздавшему запросу затереть более новый. */
    val saveVersion = long("save_version").default(0)
    val startedAt = datetime("started_at")
    val expiresAt = datetime("expires_at").nullable()
    val updatedAt = datetime("updated_at")

    init {
        index("submission_drafts_expires_at", false, expiresAt)
    }
}

/** Несколько изображений, загруженных в текущую или уже отправленную попытку. */
object SubmissionAttachments : LongIdTable("submission_attachments") {
    val assignmentId = reference("assignment_id", HomeworkAssignments)
    val submissionId = reference("submission_id", Submissions).nullable()
    /** null only for files uploaded before per-question attachments existed. */
    val questionId = reference("question_id", HomeworkQuestions).nullable()
    val fileKey = varchar("file_key", 512)
    val originalName = varchar("original_name", 255)
    val contentType = varchar("content_type", 128)
    val sizeBytes = long("size_bytes")
    val createdAt = datetime("created_at")

    init {
        index("submission_attachments_assignment_id", false, assignmentId)
        index("submission_attachments_submission_id", false, submissionId)
        index("submission_attachments_question_id", false, questionId)
    }
}

object SubmissionAnswers : LongIdTable("submission_answers") {
    val submissionId = reference("submission_id", Submissions)
    val questionId = reference("question_id", HomeworkQuestions)
    val answer = text("answer")

    /** null — открытый вопрос (оценивает куратор), иначе результат автопроверки. */
    val isCorrect = bool("is_correct").nullable()
    val score = integer("score").default(0)

    /** Оценка и комментарий куратора для открытых вопросов. */
    val curatorScore = integer("curator_score").nullable()
    val curatorComment = text("curator_comment").default("")

    init {
        uniqueIndex(submissionId, questionId)
    }
}

object ControlSessions : LongIdTable("control_sessions") {
    val assignmentId = reference("assignment_id", HomeworkAssignments)
    val originalSubmissionId = reference("original_submission_id", Submissions)
    val correctionSubmissionId = reference("correction_submission_id", Submissions).uniqueIndex()
    val status = enumerationByName("status", 16, ControlStatus::class).default(ControlStatus.READY)
    val curatorComment = text("curator_comment").default("")
    val createdAt = datetime("created_at")
    val submittedAt = datetime("submitted_at").nullable()
    val reviewedAt = datetime("reviewed_at").nullable()
}

object ControlAnswers : LongIdTable("control_answers") {
    val sessionId = reference("session_id", ControlSessions)
    val questionId = reference("question_id", HomeworkQuestions)
    val answer = text("answer").default("")

    init { uniqueIndex(sessionId, questionId) }
}

object ControlAttachments : LongIdTable("control_attachments") {
    val sessionId = reference("session_id", ControlSessions)
    val questionId = reference("question_id", HomeworkQuestions)
    val fileKey = varchar("file_key", 512)
    val originalName = varchar("original_name", 255)
    val contentType = varchar("content_type", 128)
    val sizeBytes = long("size_bytes")
    val createdAt = datetime("created_at")
}

object BankTasks : LongIdTable("bank_tasks") {
    val exam = enumerationByName("exam", 8, ExamKind::class)
    val taskNumber = integer("task_number")
    val difficulty = enumerationByName("difficulty", 8, TaskDifficulty::class)
    val visibility = enumerationByName("visibility", 16, BankVisibility::class).default(BankVisibility.PRACTICE)
    val topicId = reference("topic_id", Topics).nullable()
    val type = enumerationByName("type", 16, QuestionType::class)
    val text = text("text")
    val options = text("options").default("[]")
    val correctAnswer = text("correct_answer")
    val fileKey = varchar("file_key", 512).nullable()
    val contentType = varchar("content_type", 128).nullable()
    val sizeBytes = long("size_bytes").nullable()
    val active = bool("active").default(true)
    val createdBy = reference("created_by", Users)
    val createdAt = datetime("created_at")
    val updatedAt = datetime("updated_at").nullable()

    init {
        index("bank_tasks_filter", false, exam, taskNumber, difficulty)
    }
}

object BankAttempts : LongIdTable("bank_attempts") {
    val taskId = reference("task_id", BankTasks)
    val studentId = reference("student_id", Users)
    val answer = text("answer")
    val isCorrect = bool("is_correct")
    val correctAnswerSnapshot = text("correct_answer_snapshot").default("")
    val submittedAt = datetime("submitted_at")

    init {
        index("bank_attempts_student_task", false, studentId, taskId)
    }
}
