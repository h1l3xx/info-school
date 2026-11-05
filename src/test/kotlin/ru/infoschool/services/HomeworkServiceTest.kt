package ru.infoschool.services

import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.transactions.TransactionManager
import ru.infoschool.db.CourseEnrollments
import ru.infoschool.db.BankTasks
import ru.infoschool.db.BankVisibility
import ru.infoschool.db.ExamKind
import ru.infoschool.db.TaskDifficulty
import ru.infoschool.db.QuestionType
import ru.infoschool.db.Courses
import ru.infoschool.db.HomeworkAssignments
import ru.infoschool.db.HomeworkQuestions
import ru.infoschool.db.HomeworkSolutionVideos
import ru.infoschool.db.ControlSessions
import ru.infoschool.db.ControlAnswers
import ru.infoschool.db.ControlAttachments
import ru.infoschool.db.Homeworks
import ru.infoschool.db.Lectures
import ru.infoschool.db.ParentStudents
import ru.infoschool.db.CuratorStudents
import ru.infoschool.db.Role
import ru.infoschool.db.SubmissionAnswers
import ru.infoschool.db.SubmissionAttachments
import ru.infoschool.db.SubmissionDrafts
import ru.infoschool.db.Submissions
import ru.infoschool.db.Topics
import ru.infoschool.db.Users
import ru.infoschool.models.AnswerRequest
import ru.infoschool.models.BankTaskRequest
import ru.infoschool.models.HomeworkRequest
import ru.infoschool.models.QuestionRequest
import ru.infoschool.models.ReviewRequest
import ru.infoschool.models.SaveDraftRequest
import ru.infoschool.models.SubmitControlRequest
import ru.infoschool.models.ReviewControlRequest
import ru.infoschool.storage.HomeworkStorage
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeworkServiceTest {
    private lateinit var service: HomeworkService
    private lateinit var clock: MutableClock
    private var adminId = 0L
    private var studentId = 0L
    private var curatorId = 0L
    private var courseId = 0L

    @BeforeTest
    fun setUp() {
        val database = Database.connect(
            url = "jdbc:h2:mem:homework-${System.nanoTime()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            driver = "org.h2.Driver",
        )
        TransactionManager.defaultDatabase = database
        transaction(database) {
            SchemaUtils.create(
                Users, ParentStudents, CuratorStudents, Courses, CourseEnrollments, Lectures, Topics,
                Homeworks, HomeworkQuestions, HomeworkSolutionVideos, HomeworkAssignments, Submissions, SubmissionAnswers,
                SubmissionDrafts, SubmissionAttachments, ControlSessions, ControlAnswers, ControlAttachments,
                BankTasks,
            )
            adminId = createUser("admin@test", Role.ADMIN)
            studentId = createUser("student@test", Role.STUDENT)
            curatorId = createUser("curator@test", Role.CURATOR)
            courseId = Courses.insertAndGetId {
                it[title] = "Курс"
                it[description] = ""
                it[createdBy] = adminId
                it[createdAt] = LocalDateTime.of(2026, 9, 20, 10, 0)
            }.value
        }
        clock = MutableClock(Instant.parse("2026-09-20T07:00:00Z"))
        service = HomeworkService(FakeHomeworkStorage(), clock)
    }

    @Test
    fun `editing creates immutable question revision for submitted work`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val oldQuestion = service.homeworkQuestionsFull(homework.id).single()
        val submission = service.submitAnswers(
            assignmentId,
            listOf(AnswerRequest(oldQuestion.id, "старый ответ")),
            "",
        )

        service.updateHomework(
            homework.id,
            homework(questionText = "Исправленный вопрос", correctAnswer = "новый ответ").copy(
                questions = listOf(
                    QuestionRequest(
                        id = oldQuestion.id,
                        type = "TEXT_AUTO",
                        text = "Исправленный вопрос",
                        correctAnswer = "новый ответ",
                    ),
                ),
            ),
            adminId,
        )

        val historical = service.submissionDetails(submission.submission.id, includeCorrect = true)!!
        assertEquals("Исходный вопрос", historical.answers.single().questionText)
        assertEquals("старый ответ", historical.answers.single().correctAnswer)
        val current = service.homeworkQuestionsFull(homework.id).single()
        assertEquals("Исправленный вопрос", current.text)
        assertTrue(current.id != oldQuestion.id)
    }

    @Test
    fun `homework gets stable sequential number inside course`() = runBlocking {
        val first = service.createHomework(homework(), adminId)
        val second = service.createHomework(homework(questionText = "Второй"), adminId)
        assertEquals(1, first.number)
        assertEquals(2, second.number)
        assertEquals(listOf(1, 2), service.homeworksOfCourse(courseId).map { it.number })
    }

    @Test
    fun `student assignments include new work and recent preview shows newest first`() = runBlocking {
        val homeworks = (1..12).map { service.createHomework(homework(questionText = "Вопрос $it"), adminId) }
        homeworks.take(10).forEach { service.assign(it.id, studentId, curatorId) }
        clock.advanceSeconds(60)
        homeworks.drop(10).forEach { service.assign(it.id, studentId, curatorId) }

        val assignments = service.assignmentsOfStudent(studentId)
        assertEquals(12, assignments.size)
        assertEquals((12 downTo 1).toList(), assignments.map { it.homeworkNumber })
        assertEquals((12 downTo 3).toList(), assignments.take(10).map { it.homeworkNumber })
        assertNull(service.assign(homeworks.last().id, studentId, curatorId))
    }

    @Test
    fun `expired timer submits last server draft instead of late client answer`() = runBlocking {
        val homework = service.createHomework(homework(durationMinutes = 1), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        val attempt = service.startAttempt(assignmentId)
        assertEquals(60, attempt.remainingSeconds)
        service.saveDraft(
            assignmentId,
            SaveDraftRequest(homework.revision, listOf(AnswerRequest(question.id, "старый ответ"))),
        )
        clock.advanceSeconds(61)

        val submission = service.submitAnswers(
            assignmentId,
            listOf(AnswerRequest(question.id, "ответ после таймера")),
            "слишком поздно",
        )

        assertEquals(1, submission.submission.autoScore)
        assertEquals("старый ответ", submission.answers.single().answer)
        assertEquals("", submission.submission.studentComment)
        assertNull(service.currentAttempt(assignmentId))
    }

    @Test
    fun `attempt limit and deadline are enforced on server`() = runBlocking {
        val limited = service.createHomework(homework(maxAttempts = 1), adminId)
        val assignmentId = service.assign(limited.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(limited.id).single()
        service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "старый ответ")), "")
        val limitError = assertFailsWith<HomeworkActionException> { service.startAttempt(assignmentId) }
        assertEquals(HomeworkActionError.ATTEMPT_LIMIT, limitError.reason)

        val expired = service.createHomework(
            homework(dueDate = "2026-09-20T09:59:59"),
            adminId,
        )
        val expiredAssignment = service.assign(expired.id, studentId, curatorId)!!
        val deadlineError = assertFailsWith<HomeworkActionException> { service.startAttempt(expiredAssignment) }
        assertEquals(HomeworkActionError.DEADLINE_PASSED, deadlineError.reason)
    }

    @Test
    fun `curator return grants correction despite exhausted ordinary attempt limit`() = runBlocking {
        val homework = service.createHomework(
            homework(maxAttempts = 1).copy(
                questions = listOf(QuestionRequest(type = "TEXT_OPEN", text = "Решение", points = 2)),
            ),
            adminId,
        )
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        val first = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "первая версия")), "")
        assertEquals("SUBMITTED", first.submission.status)
        assertEquals(HomeworkActionError.ATTEMPT_ALREADY_PENDING.name, service.attemptAvailability(assignmentId).reasonCode)
        assertTrue(service.review(first.submission.id, curatorId, ReviewRequest(status = "RETURNED")))

        val availability = service.attemptAvailability(assignmentId)
        assertTrue(availability.canStart)
        assertTrue(availability.isCorrection)
        val correction = service.startAttempt(assignmentId)
        assertTrue(correction.isCorrection)
        assertEquals("первая версия", correction.answers.single().answer)
    }

    @Test
    fun `failed automatic homework immediately offers correction but statistics keep first attempt`() = runBlocking {
        val request = homework(maxAttempts = 1)
        val homework = service.createHomework(request.copy(questions = request.questions.map { it.copy(analogText = "Контрольный аналог") }), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()

        val first = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "ошибка")), "")
        assertEquals("GRADED", first.submission.status)
        assertEquals(0, first.submission.grade)
        assertTrue(service.attemptAvailability(assignmentId).isCorrection)

        val correction = service.startAttempt(assignmentId)
        assertTrue(correction.isCorrection)
        assertEquals("ошибка", correction.answers.single().answer)
        val corrected = service.submitAnswers(
            assignmentId,
            listOf(AnswerRequest(question.id, "старый ответ")),
            "",
        )
        assertTrue(corrected.submission.isCorrection)
        assertEquals("CORRECTED", corrected.submission.status)
        assertNull(corrected.submission.grade)

        val statistics = StatisticsService(TopicService()).getStudentStatistics(studentId)
        assertEquals(0.0, statistics.averageTrialScore)
        assertEquals(0.0, statistics.correctAnswersRate)
        assertEquals(100.0, statistics.completionRate)
        assertEquals(1, statistics.trialHistory.size)
        assertEquals(0.0, statistics.trialHistory.single().score)
    }

    @Test
    fun `perfect automatic homework closes without curator review`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        val result = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "старый ответ")), "")
        assertEquals("GRADED", result.submission.status)
        assertEquals(1, result.submission.grade)
        assertFalse(service.review(result.submission.id, curatorId, ReviewRequest(status = "RETURNED")))
        assertFalse(service.attemptAvailability(assignmentId).canStart)
        assertNull(service.latestControlSession(assignmentId))
    }

    @Test
    fun `video unlocks after first submission and control result is separate from grade`() = runBlocking {
        val request = homework(maxAttempts = 1).copy(questions = listOf(
            QuestionRequest(type = "TEXT_AUTO", text = "Исходная задача", correctAnswer = "42", analogText = "Похожая задача с другими числами", solutionStartSeconds = 75),
        ))
        val homework = service.createHomework(request, adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.attachSolutionVideo(homework.id, homework.revision, "solution.mp4", "video/mp4", 100)
        assertNull(service.solutionVideoForAssignment(assignmentId))

        val first = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "0")), "")
        assertEquals(0, first.submission.grade)
        val video = service.solutionVideoForAssignment(assignmentId)
        assertEquals("https://files.test/homeworks/solution.mp4", video?.url)
        assertEquals(75, video?.startSecondsByQuestion?.get(question.id))

        service.startAttempt(assignmentId)
        val corrected = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "42")), "")
        assertNull(corrected.submission.grade)
        assertEquals("CORRECTED", corrected.submission.status)
        val control = service.latestControlSession(assignmentId)!!
        assertEquals("READY", control.status)
        assertEquals(listOf(question.id), control.questions.map { it.questionId })
        assertTrue(service.submitControl(control.id, SubmitControlRequest(listOf(AnswerRequest(question.id, "Самостоятельное решение")))))
        assertTrue(service.reviewControl(control.id, curatorId, ReviewControlRequest("MASTERED", "Понял принцип")))
        assertEquals("MASTERED", service.latestControlSession(assignmentId)?.status)
        assertEquals(0, service.assignmentsOfStudent(studentId).single().grade)
        assertTrue(service.deleteHomework(homework.id))
    }

    @Test
    fun `control task can be submitted with a file and no text`() = runBlocking {
        val request = homework(maxAttempts = 1).copy(questions = listOf(
            QuestionRequest(type = "TEXT_AUTO", text = "Исходная задача", correctAnswer = "42", analogText = "Новый вариант"),
        ))
        val homework = service.createHomework(request, adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val questionId = service.homeworkQuestionsFull(homework.id).single().id
        service.submitAnswers(assignmentId, listOf(AnswerRequest(questionId, "ошибка")), "")
        service.startAttempt(assignmentId)
        service.submitAnswers(assignmentId, listOf(AnswerRequest(questionId, "42")), "")
        val controlId = service.latestControlSession(assignmentId)!!.id
        val fileOnly = SubmitControlRequest(listOf(AnswerRequest(questionId, "")))
        assertFalse(service.submitControl(controlId, fileOnly))

        service.addControlAttachment(controlId, questionId, "solution.py", "solution.py", "text/plain", 123)
        assertTrue(service.submitControl(controlId, fileOnly))
        val curatorView = service.controlSession(controlId, includeExpectedAnswer = true)!!
        assertEquals("SUBMITTED", curatorView.status)
        assertEquals("", curatorView.questions.single().answer)
        assertEquals("solution.py", curatorView.questions.single().attachments.single().originalName)
        assertTrue(service.reviewControl(controlId, curatorId, ReviewControlRequest("MASTERED")))
    }

    @Test
    fun `bank analog is private and stays fixed across bank edits and homework revisions`() = runBlocking {
        val bankId = transaction {
            BankTasks.insertAndGetId {
                it[exam] = ExamKind.EGE
                it[taskNumber] = 24
                it[difficulty] = TaskDifficulty.HARD
                it[visibility] = BankVisibility.CONTROL_ONLY
                it[type] = QuestionType.TEXT_OPEN
                it[text] = "Напишите программу для новых данных"
                it[correctAnswer] = "Эталонное решение"
                it[fileKey] = "bank-input.txt"
                it[contentType] = "text/plain"
                it[sizeBytes] = 10
                it[createdBy] = adminId
                it[createdAt] = LocalDateTime.now()
            }.value
        }
        val request = homework(maxAttempts = 1).copy(questions = listOf(
            QuestionRequest(type = "TEXT_AUTO", text = "Исходная задача", correctAnswer = "42", analogSource = "BANK_TASK", analogBankTaskId = bankId),
        ))
        val homework = service.createHomework(request, adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        assertEquals(bankId, question.analogBankTaskId)
        assertEquals("Напишите программу для новых данных", question.analogText)
        assertEquals("Эталонное решение", question.analogExpectedAnswer)
        assertEquals("https://files.test/homeworks/bank-input.txt", question.analogFileUrl)
        assertFailsWith<IllegalArgumentException> {
            TaskBankService(FakeHomeworkStorage()).update(
                bankId,
                BankTaskRequest("EGE", 24, "HARD", visibility = "PRACTICE", type = "TEXT_AUTO", text = "Напишите программу", correctAnswer = "42"),
            )
        }

        service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "0")), "")
        service.startAttempt(assignmentId)
        service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "42")), "")
        val studentControl = service.latestControlSession(assignmentId)!!
        assertNull(studentControl.questions.single().expectedAnswer)
        assertEquals("Эталонное решение", service.controlSession(studentControl.id, includeExpectedAnswer = true)?.questions?.single()?.expectedAnswer)

        transaction {
            BankTasks.update({ BankTasks.id eq bankId }) {
                it[text] = "Позже переписали условие"
                it[correctAnswer] = "Другой ответ"
                it[active] = false
            }
        }
        val edited = service.updateHomework(homework.id, request.copy(questions = listOf(request.questions.single().copy(id = question.id))), adminId)!!
        assertEquals(2, edited.revision)
        val latest = service.homeworkQuestionsFull(homework.id).single()
        assertEquals("Напишите программу для новых данных", latest.analogText)
        assertEquals("Эталонное решение", latest.analogExpectedAnswer)
        assertEquals("https://files.test/homeworks/bank-input.txt", latest.analogFileUrl)
    }

    @Test
    fun `legacy homework without analog keeps graded correction without control session`() = runBlocking {
        val homework = service.createHomework(homework(maxAttempts = 1), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "ошибка")), "")
        service.startAttempt(assignmentId)
        val corrected = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "старый ответ")), "")
        assertEquals("GRADED", corrected.submission.status)
        assertEquals(1, corrected.submission.grade)
        assertNull(service.latestControlSession(assignmentId))
    }

    @Test
    fun `rno remains available after original deadline without a timer`() = runBlocking {
        val request = homework(dueDate = "2026-09-20T10:01:00", durationMinutes = 1)
        val homework = service.createHomework(request.copy(questions = request.questions.map { it.copy(analogText = "Контрольный аналог") }), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.startAttempt(assignmentId)
        service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "ошибка")), "")
        clock.advanceSeconds(61)
        assertTrue(service.attemptAvailability(assignmentId).isCorrection)
        val correction = service.startAttempt(assignmentId)
        assertNull(correction.expiresAt)
        service.saveDraft(assignmentId, SaveDraftRequest(homework.revision, listOf(AnswerRequest(question.id, "старый ответ"))))
        assertEquals("CORRECTED", service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "старый ответ")), "").submission.status)
    }

    @Test
    fun `inactive assignment is inaccessible to student but remains in history`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        transaction {
            CourseEnrollments.insert {
                it[courseId] = this@HomeworkServiceTest.courseId
                it[this.studentId] = this@HomeworkServiceTest.studentId
            }
        }
        assertEquals(studentId, service.assignmentOwner(assignmentId, activeOnly = true)?.first)
        transaction {
            HomeworkAssignments.update({ HomeworkAssignments.id eq assignmentId }) { it[active] = false }
        }
        assertNull(service.assignmentOwner(assignmentId, activeOnly = true))
        assertEquals(studentId, service.assignmentOwner(assignmentId)?.first)
        assertTrue(service.assignmentsOfStudent(studentId).isEmpty())
    }

    @Test
    fun `curator can extend an expired assignment for one student`() = runBlocking {
        val homework = service.createHomework(homework(dueDate = "2026-09-20T09:59:59"), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        assertEquals(HomeworkActionError.DEADLINE_PASSED.name, service.attemptAvailability(assignmentId).reasonCode)

        val extended = LocalDateTime.of(2026, 9, 20, 12, 0)
        assertTrue(service.updateAssignmentDeadline(assignmentId, curatorId, extended))
        assertEquals("2026-09-20T12:00:00", service.assignmentsOfStudent(studentId).single().dueDate)
        assertEquals("2026-09-20T12:00:00", service.assignmentsOfCurator(curatorId).single().dueDateOverride)
        assertEquals("2026-09-20T12:00:00", service.homeworkDetailsForAssignment(assignmentId)?.dueDate)
        assertTrue(service.attemptAvailability(assignmentId).canStart)
        service.startAttempt(assignmentId)

        assertEquals(false, service.updateAssignmentDeadline(assignmentId, adminId, extended.plusHours(1)))
        val past = assertFailsWith<HomeworkActionException> {
            service.updateAssignmentDeadline(assignmentId, curatorId, LocalDateTime.of(2026, 9, 20, 9, 0))
        }
        assertEquals(HomeworkActionError.INVALID_PAYLOAD, past.reason)
    }

    @Test
    fun `attachments are limited per question and move to submitted attempt`() = runBlocking {
        val homework = service.createHomework(homework().copy(questions = listOf(
            QuestionRequest(type = "TEXT_AUTO", text = "Первый вопрос", correctAnswer = "один"),
            QuestionRequest(type = "TEXT_AUTO", text = "Второй вопрос", correctAnswer = "два"),
        )), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val questions = service.homeworkQuestionsFull(homework.id)
        service.startAttempt(assignmentId)
        repeat(5) { index ->
            service.addDraftAttachment(
                assignmentId,
                questions[0].id,
                "key-$index",
                "solution-$index.png",
                "image/png",
                100,
            )
        }
        val secondQuestionImage = service.addDraftAttachment(
            assignmentId, questions[1].id, "second", "second.png", "image/png", 100,
        )
        assertEquals(questions[1].id, secondQuestionImage.questionId)
        val limitError = assertFailsWith<HomeworkActionException> {
            service.addDraftAttachment(assignmentId, questions[0].id, "six", "six.png", "image/png", 100)
        }
        assertEquals(HomeworkActionError.ATTACHMENT_LIMIT, limitError.reason)
        assertEquals(6, service.currentAttempt(assignmentId)?.attachments?.size)

        val submission = service.submitAnswers(
            assignmentId,
            listOf(AnswerRequest(questions[0].id, "один"), AnswerRequest(questions[1].id, "два")),
            "",
        )
        assertEquals(6, submission.attachments.size)
        assertEquals(5, submission.attachments.count { it.questionId == questions[0].id })
        assertEquals(1, submission.attachments.count { it.questionId == questions[1].id })
        assertTrue(submission.submission.hasFile)
    }

    @Test
    fun `attachment rejects foreign question and oversized file`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val otherHomework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        val foreignQuestion = service.homeworkQuestionsFull(otherHomework.id).single()
        service.startAttempt(assignmentId)

        val foreign = assertFailsWith<HomeworkActionException> {
            service.addDraftAttachment(assignmentId, foreignQuestion.id, "foreign", "foreign.png", "image/png", 100)
        }
        assertEquals(HomeworkActionError.INVALID_PAYLOAD, foreign.reason)
        for (size in listOf(0L, HomeworkService.MAX_ATTACHMENT_BYTES + 1)) {
            val invalidSize = assertFailsWith<HomeworkActionException> {
                service.addDraftAttachment(assignmentId, question.id, "invalid", "invalid.png", "image/png", size)
            }
            assertEquals(HomeworkActionError.INVALID_PAYLOAD, invalidSize.reason)
        }
        assertTrue(service.currentAttempt(assignmentId)?.attachments?.isEmpty() == true)
    }

    @Test
    fun `rework can attach images to a question without changing previous submission`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.startAttempt(assignmentId)
        service.addDraftAttachment(assignmentId, question.id, "first", "first.png", "image/png", 100)
        val first = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "первый")), "")
        assertTrue(service.attemptAvailability(assignmentId).isCorrection)

        service.startAttempt(assignmentId)
        service.addDraftAttachment(assignmentId, question.id, "rework", "rework.png", "image/png", 100)
        val second = service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "старый ответ")), "")
        assertEquals(listOf("first.png"), service.submissionDetails(first.submission.id, false)?.attachments?.map { it.originalName })
        assertEquals(listOf("rework.png"), second.attachments.map { it.originalName })
        assertEquals(question.id, second.attachments.single().questionId)
    }

    @Test
    fun `server finalizes expired draft without browser`() = runBlocking {
        val homework = service.createHomework(homework(durationMinutes = 1), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.startAttempt(assignmentId)
        service.saveDraft(
            assignmentId,
            SaveDraftRequest(homework.revision, listOf(AnswerRequest(question.id, "старый ответ")), "авто"),
        )
        clock.advanceSeconds(61)

        assertEquals(1, service.finalizeExpiredDrafts())
        assertEquals(0, service.finalizeExpiredDrafts())
        val submission = service.submissionsOfAssignment(assignmentId).single()
        assertEquals(1, submission.autoScore)
        assertEquals("авто", submission.studentComment)
        assertNull(service.currentAttempt(assignmentId))
    }

    @Test
    fun `ordinary due date blocks late work without creating a blank submission`() = runBlocking {
        val homework = service.createHomework(homework(dueDate = "2026-09-20T10:01:00"), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        val attempt = service.startAttempt(assignmentId)
        assertNull(attempt.expiresAt)
        service.saveDraft(assignmentId, SaveDraftRequest(homework.revision, listOf(AnswerRequest(question.id, "ответ"))))
        clock.advanceSeconds(61)

        assertEquals(0, service.finalizeExpiredDrafts())
        assertTrue(service.submissionsOfAssignment(assignmentId).isEmpty())
        val saveError = assertFailsWith<HomeworkActionException> {
            service.saveDraft(assignmentId, SaveDraftRequest(homework.revision, listOf(AnswerRequest(question.id, "новый"))))
        }
        assertEquals(HomeworkActionError.DEADLINE_PASSED, saveError.reason)
        val submitError = assertFailsWith<HomeworkActionException> {
            service.submitAnswers(assignmentId, listOf(AnswerRequest(question.id, "ответ")), "")
        }
        assertEquals(HomeworkActionError.DEADLINE_PASSED, submitError.reason)
        assertEquals("ответ", service.currentAttempt(assignmentId)?.answers?.single()?.answer)
    }

    @Test
    fun `editing timer does not change rules of an already started attempt`() = runBlocking {
        val timedHomework = service.createHomework(homework(durationMinutes = 1), adminId)
        val timedAssignment = service.assign(timedHomework.id, studentId, curatorId)!!
        service.startAttempt(timedAssignment)
        service.updateHomework(timedHomework.id, homework(durationMinutes = null), adminId)

        val ordinaryHomework = service.createHomework(homework(dueDate = "2026-09-20T10:01:00"), adminId)
        val ordinaryAssignment = service.assign(ordinaryHomework.id, studentId, curatorId)!!
        service.startAttempt(ordinaryAssignment)
        service.updateHomework(ordinaryHomework.id, homework(durationMinutes = 1, dueDate = "2026-09-20T10:01:00"), adminId)
        clock.advanceSeconds(61)

        assertEquals(1, service.finalizeExpiredDrafts())
        assertEquals(1, service.submissionsOfAssignment(timedAssignment).size)
        assertTrue(service.submissionsOfAssignment(ordinaryAssignment).isEmpty())
        val error = assertFailsWith<HomeworkActionException> {
            service.submitAnswers(ordinaryAssignment, emptyList(), "")
        }
        assertEquals(HomeworkActionError.DEADLINE_PASSED, error.reason)
    }

    @Test
    fun `editing preserves in-progress attempt on its original revision`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        service.startAttempt(assignmentId)
        service.updateHomework(homework.id, homework(questionText = "Новая версия"), adminId)
        val attempt = service.currentAttempt(assignmentId)!!
        assertEquals(1, attempt.homeworkRevision)
        assertEquals("Исходный вопрос", service.homeworkDetails(homework.id, attempt.homeworkRevision)!!.questions.single().text)
        assertEquals("Новая версия", service.homeworkDetails(homework.id)!!.questions.single().text)
    }

    @Test
    fun `stale administrator edit cannot overwrite newer revision`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        service.updateHomework(homework.id, homework(questionText = "Новая версия").copy(expectedRevision = 1), adminId)

        val error = assertFailsWith<HomeworkActionException> {
            service.updateHomework(homework.id, homework(questionText = "Устаревшая форма").copy(expectedRevision = 1), adminId)
        }
        assertEquals(HomeworkActionError.REVISION_CONFLICT, error.reason)
        assertEquals("Новая версия", service.homeworkQuestionsFull(homework.id).single().text)
        assertEquals(2, service.getHomework(homework.id)?.revision)
    }

    @Test
    fun `expired attempt cannot change its attachments`() = runBlocking {
        val homework = service.createHomework(homework(durationMinutes = 1), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        service.startAttempt(assignmentId)
        val questionId = service.homeworkQuestionsFull(homework.id).single().id
        val attachment = service.addDraftAttachment(assignmentId, questionId, "key", "solution.png", "image/png", 100)
        clock.advanceSeconds(61)

        val removeError = assertFailsWith<HomeworkActionException> {
            service.removeDraftAttachment(assignmentId, attachment.id)
        }
        assertEquals(HomeworkActionError.TIMER_EXPIRED, removeError.reason)
        val addError = assertFailsWith<HomeworkActionException> {
            service.addDraftAttachment(assignmentId, questionId, "another", "another.png", "image/png", 100)
        }
        assertEquals(HomeworkActionError.TIMER_EXPIRED, addError.reason)
        assertEquals(1, service.finalizeExpiredDrafts())
        assertEquals(1, service.submissionDetails(service.submissionsOfAssignment(assignmentId).single().id, false)?.attachments?.size)
    }

    @Test
    fun `answer comparison handles case whitespace numbers and multiple choice`() {
        assertTrue(service.answersMatch("  ТеСт   ответ ", "тест ответ"))
        assertTrue(service.answersMatch("1; 2,5", "2.5 1"))
        assertTrue(service.multipleChoiceMatch("3,1", "1,3"))
    }

    @Test
    fun `draft rejects unknown duplicate and oversized answers`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.startAttempt(assignmentId)

        val unknown = assertFailsWith<HomeworkActionException> {
            service.saveDraft(
                assignmentId,
                SaveDraftRequest(homework.revision, listOf(AnswerRequest(999_999, "x"))),
            )
        }
        assertEquals(HomeworkActionError.INVALID_PAYLOAD, unknown.reason)
        val duplicate = assertFailsWith<HomeworkActionException> {
            service.saveDraft(
                assignmentId,
                SaveDraftRequest(
                    homework.revision,
                    listOf(AnswerRequest(question.id, "x"), AnswerRequest(question.id, "y")),
                ),
            )
        }
        assertEquals(HomeworkActionError.INVALID_PAYLOAD, duplicate.reason)
        val oversized = assertFailsWith<HomeworkActionException> {
            service.saveDraft(
                assignmentId,
                SaveDraftRequest(
                    homework.revision,
                    listOf(AnswerRequest(question.id, "x".repeat(HomeworkService.MAX_ANSWER_LENGTH + 1))),
                ),
            )
        }
        assertEquals(HomeworkActionError.INVALID_PAYLOAD, oversized.reason)
    }

    @Test
    fun `late autosave request cannot overwrite newer draft`() = runBlocking {
        val homework = service.createHomework(homework(), adminId)
        val assignmentId = service.assign(homework.id, studentId, curatorId)!!
        val question = service.homeworkQuestionsFull(homework.id).single()
        service.startAttempt(assignmentId)
        service.saveDraft(
            assignmentId,
            SaveDraftRequest(
                revision = homework.revision,
                answers = listOf(AnswerRequest(question.id, "новый")),
                saveVersion = 2,
            ),
        )
        service.saveDraft(
            assignmentId,
            SaveDraftRequest(
                revision = homework.revision,
                answers = listOf(AnswerRequest(question.id, "старый")),
                saveVersion = 1,
            ),
        )
        val attempt = service.currentAttempt(assignmentId)!!
        assertEquals(2, attempt.saveVersion)
        assertEquals("новый", attempt.answers.single().answer)
    }

    private fun homework(
        questionText: String = "Исходный вопрос",
        correctAnswer: String = "старый ответ",
        durationMinutes: Int? = null,
        maxAttempts: Int? = null,
        dueDate: String? = null,
    ) = HomeworkRequest(
        courseId = courseId,
        title = "ДЗ",
        description = "",
        dueDate = dueDate,
        maxAttempts = maxAttempts,
        durationMinutes = durationMinutes,
        questions = listOf(
            QuestionRequest(
                type = "TEXT_AUTO",
                text = questionText,
                correctAnswer = correctAnswer,
            ),
        ),
    )

    private fun createUser(email: String, role: Role): Long = Users.insertAndGetId {
        it[Users.email] = email
        it[passwordHash] = "hash"
        it[fullName] = email
        it[Users.role] = role
        it[active] = true
        it[createdAt] = LocalDateTime.of(2026, 9, 20, 10, 0)
    }.value
}

private class MutableClock(
    private var current: Instant,
    private val currentZone: ZoneId = ZoneId.of("Europe/Moscow"),
) : Clock() {
    override fun getZone(): ZoneId = currentZone
    override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)
    override fun instant(): Instant = current
    fun advanceSeconds(seconds: Long) {
        current = current.plusSeconds(seconds)
    }
}

private class FakeHomeworkStorage : HomeworkStorage {
    override val submissionsBucket = "submissions"
    override val homeworksBucket = "homeworks"
    override suspend fun presignedGetUrl(bucket: String, key: String): String = "https://files.test/$bucket/$key"
}
