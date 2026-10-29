package ru.infoschool.services

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.SqlExpressionBuilder.lessEq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import ru.infoschool.db.HomeworkAssignments
import ru.infoschool.db.HomeworkQuestions
import ru.infoschool.db.Homeworks
import ru.infoschool.db.QuestionType
import ru.infoschool.db.SubmissionAnswers
import ru.infoschool.db.SubmissionAttachments
import ru.infoschool.db.SubmissionDrafts
import ru.infoschool.db.SubmissionStatus
import ru.infoschool.db.Submissions
import ru.infoschool.db.Users
import ru.infoschool.db.dbQuery
import ru.infoschool.models.AnswerRequest
import ru.infoschool.models.AnswerResultDto
import ru.infoschool.models.AssignmentDto
import ru.infoschool.models.AttachmentDto
import ru.infoschool.models.AttemptAvailabilityDto
import ru.infoschool.models.AttemptStateDto
import ru.infoschool.models.DraftSavedDto
import ru.infoschool.models.HomeworkDetailsDto
import ru.infoschool.models.HomeworkDto
import ru.infoschool.models.HomeworkRequest
import ru.infoschool.models.QuestionDto
import ru.infoschool.models.QuestionFullDto
import ru.infoschool.models.ReviewRequest
import ru.infoschool.models.SaveDraftRequest
import ru.infoschool.models.SubmissionDetailsDto
import ru.infoschool.models.SubmissionDto
import ru.infoschool.storage.HomeworkStorage
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class HomeworkActionError {
    NOT_FOUND,
    REVISION_CONFLICT,
    DEADLINE_PASSED,
    ATTEMPT_LIMIT,
    TIMER_EXPIRED,
    ATTEMPT_NOT_STARTED,
    ATTEMPT_ALREADY_PENDING,
    ATTACHMENT_LIMIT,
    INVALID_PAYLOAD,
}

class HomeworkActionException(
    val reason: HomeworkActionError,
    override val message: String,
) : RuntimeException(message)

class HomeworkService(
    private val storage: HomeworkStorage,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val dateFormat = DateTimeFormatter.ISO_LOCAL_DATE_TIME
    private val optionsSerializer = ListSerializer(String.serializer())
    private val answersSerializer = ListSerializer(AnswerRequest.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    private fun now(): LocalDateTime = LocalDateTime.now(clock)

    // Autosave timestamps cross browser/server time zones; unlike due dates they
    // must carry an offset so a local fallback can be compared correctly.
    private fun draftTimestamp(value: LocalDateTime): String =
        value.atZone(clock.zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    private fun parseOptions(value: String): List<String> =
        runCatching { json.decodeFromString(optionsSerializer, value) }.getOrDefault(emptyList())

    private fun parseAnswers(value: String): List<AnswerRequest> =
        runCatching { json.decodeFromString(answersSerializer, value) }.getOrDefault(emptyList())

    private fun encodeAnswers(value: List<AnswerRequest>): String =
        json.encodeToString(answersSerializer, value)

    private fun toSubmissionDto(row: ResultRow, hasAttachments: Boolean = false) = SubmissionDto(
        id = row[Submissions.id].value,
        assignmentId = row[Submissions.assignmentId].value,
        status = row[Submissions.status].name,
        autoScore = row[Submissions.autoScore],
        autoMaxScore = row[Submissions.autoMaxScore],
        grade = row[Submissions.grade],
        studentComment = row[Submissions.studentComment],
        curatorComment = row[Submissions.curatorComment],
        submittedAt = row[Submissions.submittedAt].format(dateFormat),
        gradedAt = row[Submissions.gradedAt]?.format(dateFormat),
        hasFile = row[Submissions.fileKey] != null || hasAttachments,
        isCorrection = row[Submissions.isCorrection],
    )

    // ---------- Создание и безопасное редактирование ДЗ ----------

    suspend fun createHomework(req: HomeworkRequest, adminId: Long): HomeworkDto {
        val due = parseDueDate(req.dueDate)
        return dbQuery {
            val usedNumbers = Homeworks.selectAll().where { Homeworks.courseId eq req.courseId }
                .mapNotNull { it[Homeworks.number] }.toSet()
            var homeworkNumber = 1
            while (homeworkNumber in usedNumbers) homeworkNumber++
            val id = Homeworks.insertAndGetId {
                it[courseId] = req.courseId
                it[number] = homeworkNumber
                it[title] = req.title.trim()
                it[description] = req.description
                it[dueDate] = due
                it[topicId] = req.topicId
                it[maxAttempts] = req.maxAttempts
                it[durationMinutes] = req.durationMinutes
                it[revision] = 1
                it[createdBy] = adminId
                it[createdAt] = now()
            }.value
            insertQuestions(id, revision = 1, req = req, previous = emptyMap())
            homeworkDto(id, homeworkNumber, req, revision = 1)
        }
    }

    /** Старые вопросы остаются неизменными для уже отправленных решений. */
    suspend fun updateHomework(homeworkId: Long, req: HomeworkRequest, adminId: Long): HomeworkDto? {
        val due = parseDueDate(req.dueDate)
        return dbQuery {
            val homework = Homeworks.selectAll().where { Homeworks.id eq homeworkId }.singleOrNull()
                ?: return@dbQuery null
            if (homework[Homeworks.courseId].value != req.courseId) return@dbQuery null
            if (req.expectedRevision != null && homework[Homeworks.revision] != req.expectedRevision) {
                throw HomeworkActionException(
                    HomeworkActionError.REVISION_CONFLICT,
                    "Домашнее задание уже изменено. Обновите страницу перед сохранением",
                )
            }

            val previous = HomeworkQuestions.selectAll()
                .where { (HomeworkQuestions.homeworkId eq homeworkId) and (HomeworkQuestions.active eq true) }
                .associateBy { it[HomeworkQuestions.id].value }
            val newRevision = homework[Homeworks.revision] + 1

            val updated = Homeworks.update({
                (Homeworks.id eq homeworkId) and (Homeworks.revision eq homework[Homeworks.revision])
            }) {
                it[title] = req.title.trim()
                it[description] = req.description
                it[dueDate] = due
                it[topicId] = req.topicId
                it[maxAttempts] = req.maxAttempts
                it[durationMinutes] = req.durationMinutes
                it[revision] = newRevision
                it[updatedBy] = adminId
                it[updatedAt] = now()
            }
            if (updated == 0) {
                throw HomeworkActionException(
                    HomeworkActionError.REVISION_CONFLICT,
                    "Домашнее задание уже изменено. Обновите страницу перед сохранением",
                )
            }
            HomeworkQuestions.update({
                (HomeworkQuestions.homeworkId eq homeworkId) and (HomeworkQuestions.active eq true)
            }) { it[active] = false }
            insertQuestions(homeworkId, newRevision, req, previous)

            homeworkDto(homeworkId, homework[Homeworks.number] ?: homeworkId.toInt(), req, newRevision)
        }
    }

    private fun parseDueDate(value: String?): LocalDateTime? =
        value?.takeIf { it.isNotBlank() }?.let { LocalDateTime.parse(it, dateFormat) }

    private fun homeworkDto(id: Long, number: Int, req: HomeworkRequest, revision: Int) = HomeworkDto(
        id = id,
        courseId = req.courseId,
        number = number,
        title = req.title.trim(),
        description = req.description,
        dueDate = req.dueDate,
        topicId = req.topicId,
        maxAttempts = req.maxAttempts,
        durationMinutes = req.durationMinutes,
        revision = revision,
        questionCount = req.questions.size,
    )

    private fun insertQuestions(
        homeworkId: Long,
        revision: Int,
        req: HomeworkRequest,
        previous: Map<Long, ResultRow>,
    ) {
        req.questions.forEachIndexed { index, question ->
            val old = question.id?.let(previous::get)
            HomeworkQuestions.insert {
                it[this.homeworkId] = homeworkId
                it[position] = index
                it[type] = QuestionType.valueOf(question.type.uppercase())
                it[text] = question.text
                it[options] = json.encodeToString(optionsSerializer, question.options)
                it[correctAnswer] = question.correctAnswer
                it[points] = question.points
                it[this.revision] = revision
                it[active] = true
                if (old != null && question.keepExistingFile) {
                    it[fileKey] = old[HomeworkQuestions.fileKey]
                    it[contentType] = old[HomeworkQuestions.contentType]
                    it[sizeBytes] = old[HomeworkQuestions.sizeBytes]
                }
            }
        }
    }

    suspend fun homeworksOfCourse(courseId: Long): List<HomeworkDto> = dbQuery {
        val counts = HomeworkQuestions.selectAll()
            .where { HomeworkQuestions.active eq true }
            .groupBy { it[HomeworkQuestions.homeworkId].value }
            .mapValues { it.value.size }
        Homeworks.selectAll().where { Homeworks.courseId eq courseId }.orderBy(Homeworks.id).map {
            HomeworkDto(
                id = it[Homeworks.id].value,
                courseId = it[Homeworks.courseId].value,
                number = it[Homeworks.number] ?: it[Homeworks.id].value.toInt(),
                title = it[Homeworks.title],
                description = it[Homeworks.description],
                dueDate = it[Homeworks.dueDate]?.format(dateFormat),
                topicId = it[Homeworks.topicId]?.value,
                maxAttempts = it[Homeworks.maxAttempts],
                durationMinutes = it[Homeworks.durationMinutes],
                revision = it[Homeworks.revision],
                questionCount = counts[it[Homeworks.id].value] ?: 0,
            )
        }
    }

    suspend fun homeworkDetails(homeworkId: Long, revision: Int? = null): HomeworkDetailsDto? {
        data class QuestionData(
            val id: Long,
            val type: String,
            val text: String,
            val options: List<String>,
            val points: Int,
            val fileKey: String?,
            val fileContentType: String?,
        )

        val data = dbQuery {
            val homework = Homeworks.selectAll().where { Homeworks.id eq homeworkId }.singleOrNull()
                ?: return@dbQuery null
            val selectedRevision = revision ?: homework[Homeworks.revision]
            val questions = HomeworkQuestions.selectAll()
                .where {
                    (HomeworkQuestions.homeworkId eq homeworkId) and
                        (HomeworkQuestions.revision eq selectedRevision)
                }
                .orderBy(HomeworkQuestions.position)
                .map {
                    QuestionData(
                        id = it[HomeworkQuestions.id].value,
                        type = it[HomeworkQuestions.type].name,
                        text = it[HomeworkQuestions.text],
                        options = parseOptions(it[HomeworkQuestions.options]),
                        points = it[HomeworkQuestions.points],
                        fileKey = it[HomeworkQuestions.fileKey],
                        fileContentType = it[HomeworkQuestions.contentType],
                    )
                }
            Triple(homework, selectedRevision, questions)
        } ?: return null

        val (homework, selectedRevision, questions) = data
        return HomeworkDetailsDto(
            id = homework[Homeworks.id].value,
            courseId = homework[Homeworks.courseId].value,
            number = homework[Homeworks.number] ?: homework[Homeworks.id].value.toInt(),
            title = homework[Homeworks.title],
            description = homework[Homeworks.description],
            dueDate = homework[Homeworks.dueDate]?.format(dateFormat),
            topicId = homework[Homeworks.topicId]?.value,
            maxAttempts = homework[Homeworks.maxAttempts],
            durationMinutes = homework[Homeworks.durationMinutes],
            revision = selectedRevision,
            questions = questions.map { question ->
                QuestionDto(
                    id = question.id,
                    type = question.type,
                    text = question.text,
                    options = question.options,
                    points = question.points,
                    fileUrl = question.fileKey?.let { storage.presignedGetUrl(storage.homeworksBucket, it) },
                    fileContentType = question.fileContentType,
                )
            },
        )
    }

    suspend fun homeworkQuestionsFull(homeworkId: Long): List<QuestionFullDto> {
        val questions = dbQuery {
            HomeworkQuestions.selectAll()
                .where { (HomeworkQuestions.homeworkId eq homeworkId) and (HomeworkQuestions.active eq true) }
                .orderBy(HomeworkQuestions.position)
                .map {
                    QuestionFullDto(
                        id = it[HomeworkQuestions.id].value,
                        type = it[HomeworkQuestions.type].name,
                        text = it[HomeworkQuestions.text],
                        options = parseOptions(it[HomeworkQuestions.options]),
                        correctAnswer = it[HomeworkQuestions.correctAnswer],
                        points = it[HomeworkQuestions.points],
                        fileUrl = null,
                        fileContentType = it[HomeworkQuestions.contentType],
                    ) to it[HomeworkQuestions.fileKey]
                }
        }
        return questions.map { (question, key) ->
            question.copy(fileUrl = key?.let { storage.presignedGetUrl(storage.homeworksBucket, it) })
        }
    }

    suspend fun getHomework(id: Long): HomeworkDto? = dbQuery {
        Homeworks.selectAll().where { Homeworks.id eq id }.singleOrNull()?.let {
            val count = HomeworkQuestions.selectAll()
                .where { (HomeworkQuestions.homeworkId eq id) and (HomeworkQuestions.active eq true) }
                .count().toInt()
            HomeworkDto(
                id = it[Homeworks.id].value,
                courseId = it[Homeworks.courseId].value,
                number = it[Homeworks.number] ?: it[Homeworks.id].value.toInt(),
                title = it[Homeworks.title],
                description = it[Homeworks.description],
                dueDate = it[Homeworks.dueDate]?.format(dateFormat),
                topicId = it[Homeworks.topicId]?.value,
                maxAttempts = it[Homeworks.maxAttempts],
                durationMinutes = it[Homeworks.durationMinutes],
                revision = it[Homeworks.revision],
                questionCount = count,
            )
        }
    }

    suspend fun attachFileToQuestion(
        questionId: Long,
        fileKey: String,
        contentType: String,
        sizeBytes: Long,
    ): Boolean = dbQuery {
        HomeworkQuestions.update({ (HomeworkQuestions.id eq questionId) and (HomeworkQuestions.active eq true) }) {
            it[this.fileKey] = fileKey
            it[this.contentType] = contentType
            it[this.sizeBytes] = sizeBytes
        } > 0
    }

    // ---------- Назначения ----------

    suspend fun assign(homeworkId: Long, studentId: Long, curatorId: Long): Long? = dbQuery {
        val exists = HomeworkAssignments.selectAll()
            .where { (HomeworkAssignments.homeworkId eq homeworkId) and (HomeworkAssignments.studentId eq studentId) }
            .any()
        if (exists) return@dbQuery null
        HomeworkAssignments.insertAndGetId {
            it[this.homeworkId] = homeworkId
            it[this.studentId] = studentId
            it[this.curatorId] = curatorId
            it[assignedAt] = now()
        }.value
    }

    private fun assignmentRows(condition: Op<Boolean>): List<AssignmentDto> {
        val latestSubmission = Submissions.selectAll().orderBy(Submissions.id)
            .associateBy { it[Submissions.assignmentId].value }
        val allQuestions = HomeworkQuestions.selectAll().toList()
        val homeworkMaxScores = allQuestions.filter { it[HomeworkQuestions.active] }
            .groupBy { it[HomeworkQuestions.homeworkId].value }
            .mapValues { (_, questions) -> questions.sumOf { it[HomeworkQuestions.points] } }
        val historicalMaxScores = allQuestions
            .groupBy { it[HomeworkQuestions.homeworkId].value to it[HomeworkQuestions.revision] }
            .mapValues { (_, questions) -> questions.sumOf { it[HomeworkQuestions.points] } }
        val submissionMaxScores = (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
            .groupBy { it[SubmissionAnswers.submissionId].value }
            .mapValues { (_, answers) ->
                answers.map { it[HomeworkQuestions.homeworkId].value to it[HomeworkQuestions.revision] }
                    .distinct().singleOrNull()?.let { historicalMaxScores[it] }
            }

        return (HomeworkAssignments innerJoin Homeworks)
            .join(Users, JoinType.INNER, HomeworkAssignments.studentId, Users.id)
            .selectAll().where { condition }
            .orderBy(HomeworkAssignments.assignedAt to SortOrder.DESC, HomeworkAssignments.id to SortOrder.DESC)
            .map { row ->
                val submission = latestSubmission[row[HomeworkAssignments.id].value]
                val homeworkId = row[Homeworks.id].value
                val baseDueDate = row[Homeworks.dueDate]
                val dueDateOverride = row[HomeworkAssignments.dueDateOverride]
                AssignmentDto(
                    id = row[HomeworkAssignments.id].value,
                    homeworkId = homeworkId,
                    homeworkNumber = row[Homeworks.number] ?: homeworkId.toInt(),
                    homeworkTitle = row[Homeworks.title],
                    studentId = row[HomeworkAssignments.studentId].value,
                    studentName = row[Users.fullName],
                    curatorId = row[HomeworkAssignments.curatorId].value,
                    status = submission?.get(Submissions.status)?.name ?: "NOT_SUBMITTED",
                    grade = submission?.get(Submissions.grade),
                    maxScore = if (submission == null) homeworkMaxScores[homeworkId]
                        else submissionMaxScores[submission[Submissions.id].value],
                    dueDate = (dueDateOverride ?: baseDueDate)?.format(dateFormat),
                    baseDueDate = baseDueDate?.format(dateFormat),
                    dueDateOverride = dueDateOverride?.format(dateFormat),
                    correctionAvailable = isCorrectionAvailable(submission),
                )
            }
    }

    suspend fun assignmentsOfCurator(curatorId: Long): List<AssignmentDto> = dbQuery {
        assignmentRows(HomeworkAssignments.curatorId eq curatorId)
    }

    suspend fun assignmentsOfStudent(studentId: Long): List<AssignmentDto> = dbQuery {
        assignmentRows(HomeworkAssignments.studentId eq studentId)
    }

    suspend fun assignmentOwner(assignmentId: Long): Pair<Long, Long>? = dbQuery {
        HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq assignmentId }.singleOrNull()
            ?.let { it[HomeworkAssignments.studentId].value to it[HomeworkAssignments.curatorId].value }
    }

    suspend fun assignmentHomeworkId(assignmentId: Long): Long? = dbQuery {
        HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq assignmentId }.singleOrNull()
            ?.get(HomeworkAssignments.homeworkId)?.value
    }

    suspend fun homeworkDetailsForAssignment(assignmentId: Long): HomeworkDetailsDto? {
        val data = dbQuery {
            val assignment = HomeworkAssignments.selectAll()
                .where { HomeworkAssignments.id eq assignmentId }
                .singleOrNull() ?: return@dbQuery null
            val homework = Homeworks.selectAll()
                .where { Homeworks.id eq assignment[HomeworkAssignments.homeworkId].value }
                .singleOrNull() ?: return@dbQuery null
            val revision = SubmissionDrafts.selectAll()
                .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
                ?.get(SubmissionDrafts.homeworkRevision)
            Triple(
                homework[Homeworks.id].value,
                revision,
                effectiveDueDate(assignment, homework)?.format(dateFormat),
            )
        } ?: return null
        return homeworkDetails(data.first, data.second)?.copy(dueDate = data.third)
    }

    suspend fun updateAssignmentDeadline(
        assignmentId: Long,
        curatorId: Long,
        dueDateOverride: LocalDateTime?,
    ): Boolean = dbQuery {
        if (dueDateOverride != null && !dueDateOverride.isAfter(now())) {
            throw HomeworkActionException(
                HomeworkActionError.INVALID_PAYLOAD,
                "Новый срок сдачи должен быть в будущем",
            )
        }
        val assignment = HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.id eq assignmentId }
            .singleOrNull() ?: return@dbQuery false
        if (assignment[HomeworkAssignments.curatorId].value != curatorId) return@dbQuery false
        val homework = Homeworks.selectAll()
            .where { Homeworks.id eq assignment[HomeworkAssignments.homeworkId].value }
            .singleOrNull() ?: return@dbQuery false
        HomeworkAssignments.update({ HomeworkAssignments.id eq assignmentId }) {
            it[HomeworkAssignments.dueDateOverride] = dueDateOverride
        }

        val draft = SubmissionDrafts.selectAll()
            .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
        if (draft != null && draft[SubmissionDrafts.timed]) {
            val timerEnd = homework[Homeworks.durationMinutes]
                ?.let { draft[SubmissionDrafts.startedAt].plusMinutes(it.toLong()) }
            val effectiveDeadline = dueDateOverride ?: homework[Homeworks.dueDate]
            val expiresAt = when {
                timerEnd == null -> effectiveDeadline
                effectiveDeadline == null -> timerEnd
                else -> minOf(timerEnd, effectiveDeadline)
            }
            SubmissionDrafts.update({ SubmissionDrafts.id eq draft[SubmissionDrafts.id] }) {
                it[SubmissionDrafts.expiresAt] = expiresAt
            }
        }
        true
    }

    // ---------- Черновик, автосохранение и таймер ----------

    suspend fun startAttempt(assignmentId: Long): AttemptStateDto {
        dbQuery {
            val (assignment, homework) = assignmentAndHomework(assignmentId)
            val existing = SubmissionDrafts.selectAll()
                .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
            if (existing != null) return@dbQuery

            val decision = validateCanStart(assignmentId, assignment, homework)
            val previousSubmissionId = decision.previousSubmission?.get(Submissions.id)?.value
            val currentRevision = if (decision.isCorrection && previousSubmissionId != null) {
                submissionRevision(previousSubmissionId) ?: homework[Homeworks.revision]
            } else {
                homework[Homeworks.revision]
            }
            val initialAnswers = if (decision.isCorrection && previousSubmissionId != null) {
                SubmissionAnswers.selectAll()
                    .where { SubmissionAnswers.submissionId eq previousSubmissionId }
                    .map { AnswerRequest(it[SubmissionAnswers.questionId].value, it[SubmissionAnswers.answer]) }
            } else emptyList()
            val initialComment = if (decision.isCorrection) {
                decision.previousSubmission?.get(Submissions.studentComment).orEmpty()
            } else ""
            val startedAt = now()
            val byDuration = homework[Homeworks.durationMinutes]?.let { startedAt.plusMinutes(it.toLong()) }
            val dueDate = effectiveDueDate(assignment, homework)
            // A due date closes an ordinary homework, but must not auto-submit
            // a blank draft simply because the student once opened its form.
            val expiresAt = byDuration?.let { durationEnd ->
                dueDate?.let { minOf(durationEnd, it) } ?: durationEnd
            }
            SubmissionDrafts.insert {
                it[this.assignmentId] = assignment[HomeworkAssignments.id].value
                it[homeworkRevision] = currentRevision
                it[isCorrection] = decision.isCorrection
                it[timed] = byDuration != null
                it[answersJson] = encodeAnswers(initialAnswers)
                it[studentComment] = initialComment
                it[saveVersion] = 0
                it[this.startedAt] = startedAt
                it[this.expiresAt] = expiresAt
                it[updatedAt] = startedAt
            }
        }
        return currentAttempt(assignmentId)
            ?: throw HomeworkActionException(HomeworkActionError.NOT_FOUND, "Не удалось начать работу")
    }

    suspend fun currentAttempt(assignmentId: Long): AttemptStateDto? {
        val draft = dbQuery {
            SubmissionDrafts.selectAll().where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
        } ?: return null
        return attemptState(draft)
    }

    suspend fun currentAttemptRevision(assignmentId: Long): Int? = dbQuery {
        SubmissionDrafts.selectAll().where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
            ?.get(SubmissionDrafts.homeworkRevision)
    }

    suspend fun saveDraft(assignmentId: Long, request: SaveDraftRequest): DraftSavedDto = dbQuery {
        val (assignment, homework) = assignmentAndHomework(assignmentId)
        val draft = SubmissionDrafts.selectAll()
            .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
            ?: throw HomeworkActionException(
                HomeworkActionError.ATTEMPT_NOT_STARTED,
                "Сначала начните выполнение задания",
            )
        if (draft[SubmissionDrafts.homeworkRevision] != request.revision) {
            throw HomeworkActionException(
                HomeworkActionError.REVISION_CONFLICT,
                "Задание было изменено. Обновите страницу перед продолжением",
            )
        }
        if (!draft[SubmissionDrafts.timed] &&
            effectiveDueDate(assignment, homework)?.let { !now().isBefore(it) } == true
        ) {
            throw HomeworkActionException(HomeworkActionError.DEADLINE_PASSED, "Срок сдачи задания истёк")
        }
        if (draft[SubmissionDrafts.expiresAt]?.let { !now().isBefore(it) } == true) {
            throw HomeworkActionException(HomeworkActionError.TIMER_EXPIRED, "Время выполнения истекло")
        }
        val requestedVersion = if (request.saveVersion <= 0) {
            draft[SubmissionDrafts.saveVersion] + 1
        } else {
            request.saveVersion
        }
        if (requestedVersion <= draft[SubmissionDrafts.saveVersion]) {
            return@dbQuery DraftSavedDto(
                updatedAt = draftTimestamp(draft[SubmissionDrafts.updatedAt]),
                saveVersion = draft[SubmissionDrafts.saveVersion],
            )
        }
        validateAnswerPayload(
            homeworkId = assignment[HomeworkAssignments.homeworkId].value,
            revision = request.revision,
            answers = request.answers,
            comment = request.comment,
        )
        val savedAt = now()
        val updated = SubmissionDrafts.update({
            (SubmissionDrafts.id eq draft[SubmissionDrafts.id]) and
                (SubmissionDrafts.saveVersion less requestedVersion)
        }) {
            it[answersJson] = encodeAnswers(request.answers)
            it[studentComment] = request.comment
            it[saveVersion] = requestedVersion
            it[updatedAt] = savedAt
        }
        if (updated > 0) DraftSavedDto(draftTimestamp(savedAt), requestedVersion)
        else {
            val current = SubmissionDrafts.selectAll()
                .where { SubmissionDrafts.id eq draft[SubmissionDrafts.id] }.single()
            DraftSavedDto(
                draftTimestamp(current[SubmissionDrafts.updatedAt]),
                current[SubmissionDrafts.saveVersion],
            )
        }
    }

    private fun assignmentAndHomework(assignmentId: Long): Pair<ResultRow, ResultRow> {
        val assignment = HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.id eq assignmentId }.singleOrNull()
            ?: throw HomeworkActionException(HomeworkActionError.NOT_FOUND, "Назначение не найдено")
        val homework = Homeworks.selectAll()
            .where { Homeworks.id eq assignment[HomeworkAssignments.homeworkId].value }.single()
        return assignment to homework
    }

    private fun effectiveDueDate(assignment: ResultRow, homework: ResultRow): LocalDateTime? =
        assignment[HomeworkAssignments.dueDateOverride] ?: homework[Homeworks.dueDate]

    private fun latestSubmission(assignmentId: Long): ResultRow? = Submissions.selectAll()
        .where { Submissions.assignmentId eq assignmentId }
        .orderBy(Submissions.id, SortOrder.DESC)
        .limit(1)
        .singleOrNull()

    private fun submissionRevision(submissionId: Long): Int? =
        (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
            .where { SubmissionAnswers.submissionId eq submissionId }
            .limit(1)
            .singleOrNull()
            ?.get(HomeworkQuestions.revision)

    private fun isCorrectionAvailable(submission: ResultRow?): Boolean {
        submission ?: return false
        if (submission[Submissions.status] == SubmissionStatus.RETURNED) return true
        if (submission[Submissions.status] != SubmissionStatus.GRADED ||
            submission[Submissions.autoScore] >= submission[Submissions.autoMaxScore]
        ) return false
        val types = (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
            .where { SubmissionAnswers.submissionId eq submission[Submissions.id].value }
            .map { it[HomeworkQuestions.type] }
        return types.isNotEmpty() && types.none { it == QuestionType.TEXT_OPEN }
    }

    private data class StartDecision(
        val isCorrection: Boolean,
        val previousSubmission: ResultRow?,
    )

    private fun validateCanStart(
        assignmentId: Long,
        assignment: ResultRow,
        homework: ResultRow,
    ): StartDecision {
        val currentTime = now()
        if (effectiveDueDate(assignment, homework)?.let { !currentTime.isBefore(it) } == true) {
            throw HomeworkActionException(HomeworkActionError.DEADLINE_PASSED, "Срок сдачи задания истёк")
        }
        val latest = latestSubmission(assignmentId)
        if (latest?.get(Submissions.status) in listOf(SubmissionStatus.SUBMITTED, SubmissionStatus.IN_REVIEW)) {
            throw HomeworkActionException(
                HomeworkActionError.ATTEMPT_ALREADY_PENDING,
                "Предыдущая работа ещё находится на проверке",
            )
        }
        if (isCorrectionAvailable(latest)) return StartDecision(true, latest)

        val ordinaryAttempts = Submissions.selectAll().where {
            (Submissions.assignmentId eq assignmentId) and (Submissions.isCorrection eq false)
        }.count()
        if (homework[Homeworks.maxAttempts]?.let { ordinaryAttempts >= it } == true) {
            throw HomeworkActionException(HomeworkActionError.ATTEMPT_LIMIT, "Количество попыток исчерпано")
        }
        return StartDecision(false, latest)
    }

    suspend fun attemptAvailability(assignmentId: Long): AttemptAvailabilityDto = dbQuery {
        val existing = SubmissionDrafts.selectAll()
            .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
        if (existing != null) {
            return@dbQuery AttemptAvailabilityDto(
                canStart = true,
                isCorrection = existing[SubmissionDrafts.isCorrection],
            )
        }
        try {
            val (assignment, homework) = assignmentAndHomework(assignmentId)
            val decision = validateCanStart(assignmentId, assignment, homework)
            AttemptAvailabilityDto(canStart = true, isCorrection = decision.isCorrection)
        } catch (error: HomeworkActionException) {
            AttemptAvailabilityDto(
                canStart = false,
                reasonCode = error.reason.name,
                reason = error.message,
            )
        }
    }

    private data class AttachmentData(
        val id: Long,
        val questionId: Long?,
        val originalName: String,
        val contentType: String,
        val sizeBytes: Long,
        val fileKey: String,
    )

    private suspend fun attemptState(draft: ResultRow): AttemptStateDto {
        val assignmentId = draft[SubmissionDrafts.assignmentId].value
        val attachments = attachmentDtos(attachmentData(assignmentId = assignmentId, submissionId = null))
        return AttemptStateDto(
            assignmentId = assignmentId,
            homeworkRevision = draft[SubmissionDrafts.homeworkRevision],
            isCorrection = draft[SubmissionDrafts.isCorrection],
            startedAt = draft[SubmissionDrafts.startedAt].format(dateFormat),
            expiresAt = draft[SubmissionDrafts.expiresAt]?.format(dateFormat),
            serverNow = now().format(dateFormat),
            remainingSeconds = draft[SubmissionDrafts.expiresAt]
                ?.let { java.time.Duration.between(now(), it).seconds.coerceAtLeast(0) },
            updatedAt = draftTimestamp(draft[SubmissionDrafts.updatedAt]),
            saveVersion = draft[SubmissionDrafts.saveVersion],
            answers = parseAnswers(draft[SubmissionDrafts.answersJson]),
            comment = draft[SubmissionDrafts.studentComment],
            attachments = attachments,
        )
    }

    /** Check before accepting the multipart body, then check again under a row lock at insert. */
    suspend fun checkDraftAttachmentAllowed(assignmentId: Long, questionId: Long) = dbQuery {
        assertDraftAttachmentAllowed(assignmentId, questionId, lockDraft = false)
    }

    private fun assertDraftAttachmentAllowed(assignmentId: Long, questionId: Long, lockDraft: Boolean) {
        val (assignment, homework) = assignmentAndHomework(assignmentId)
        val draftQuery = SubmissionDrafts.selectAll().where { SubmissionDrafts.assignmentId eq assignmentId }
        val draft = (if (lockDraft) draftQuery.forUpdate() else draftQuery).singleOrNull()
            ?: throw HomeworkActionException(HomeworkActionError.ATTEMPT_NOT_STARTED, "Сначала начните работу")
        if (!draft[SubmissionDrafts.timed] &&
            effectiveDueDate(assignment, homework)?.let { !now().isBefore(it) } == true
        ) {
            throw HomeworkActionException(HomeworkActionError.DEADLINE_PASSED, "Срок сдачи задания истёк")
        }
        if (draft[SubmissionDrafts.expiresAt]?.let { !now().isBefore(it) } == true) {
            throw HomeworkActionException(HomeworkActionError.TIMER_EXPIRED, "Время выполнения истекло")
        }
        val belongsToAttempt = HomeworkQuestions.selectAll().where {
            (HomeworkQuestions.id eq questionId) and
                (HomeworkQuestions.homeworkId eq assignment[HomeworkAssignments.homeworkId].value) and
                (HomeworkQuestions.revision eq draft[SubmissionDrafts.homeworkRevision])
        }.count() > 0
        if (!belongsToAttempt) {
            throw HomeworkActionException(HomeworkActionError.INVALID_PAYLOAD, "Вопрос не принадлежит этой попытке")
        }
        val count = SubmissionAttachments.selectAll().where {
            (SubmissionAttachments.assignmentId eq assignmentId) and
                SubmissionAttachments.submissionId.isNull() and
                (SubmissionAttachments.questionId eq questionId)
        }.count()
        if (count >= MAX_ATTACHMENTS_PER_QUESTION) {
            throw HomeworkActionException(
                HomeworkActionError.ATTACHMENT_LIMIT,
                "К одному вопросу можно прикрепить не более $MAX_ATTACHMENTS_PER_QUESTION изображений",
            )
        }
    }

    suspend fun addDraftAttachment(
        assignmentId: Long,
        questionId: Long,
        fileKey: String,
        originalName: String,
        contentType: String,
        sizeBytes: Long,
    ): AttachmentDto {
        if (sizeBytes !in 1L..MAX_ATTACHMENT_BYTES) {
            throw HomeworkActionException(HomeworkActionError.INVALID_PAYLOAD, "Размер изображения должен быть от 1 байта до 10 МБ")
        }
        val id = dbQuery {
            assertDraftAttachmentAllowed(assignmentId, questionId, lockDraft = true)
            SubmissionAttachments.insertAndGetId {
                it[this.assignmentId] = assignmentId
                it[this.questionId] = questionId
                it[this.fileKey] = fileKey
                it[this.originalName] = originalName.take(255)
                it[this.contentType] = contentType
                it[this.sizeBytes] = sizeBytes
                it[createdAt] = now()
            }.value
        }
        return AttachmentDto(
            id = id,
            questionId = questionId,
            originalName = originalName.take(255),
            contentType = contentType,
            sizeBytes = sizeBytes,
            url = storage.presignedGetUrl(storage.submissionsBucket, fileKey),
        )
    }

    suspend fun removeDraftAttachment(assignmentId: Long, attachmentId: Long): String? = dbQuery {
        val (assignment, homework) = assignmentAndHomework(assignmentId)
        val draft = SubmissionDrafts.selectAll()
            .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
            ?: return@dbQuery null
        if (!draft[SubmissionDrafts.timed] &&
            effectiveDueDate(assignment, homework)?.let { !now().isBefore(it) } == true
        ) {
            throw HomeworkActionException(HomeworkActionError.DEADLINE_PASSED, "Срок сдачи задания истёк")
        }
        if (draft[SubmissionDrafts.expiresAt]?.let { !now().isBefore(it) } == true) {
            throw HomeworkActionException(HomeworkActionError.TIMER_EXPIRED, "Время выполнения истекло")
        }
        val row = SubmissionAttachments.selectAll().where {
            (SubmissionAttachments.id eq attachmentId) and
                (SubmissionAttachments.assignmentId eq assignmentId) and
                SubmissionAttachments.submissionId.isNull()
        }.singleOrNull() ?: return@dbQuery null
        val key = row[SubmissionAttachments.fileKey]
        SubmissionAttachments.deleteWhere { SubmissionAttachments.id eq attachmentId }
        key
    }

    /**
     * Фоновая серверная отправка гарантирует завершение пробника даже при
     * закрытом браузере. Удаление черновика используется как атомарный claim,
     * поэтому несколько инстансов приложения не создадут две попытки.
     */
    suspend fun finalizeExpiredDrafts(): Int = dbQuery {
        val currentTime = now()
        val expired = SubmissionDrafts.selectAll().where {
            SubmissionDrafts.expiresAt.isNotNull() and
                (SubmissionDrafts.expiresAt lessEq currentTime)
        }.toList()
        var finalized = 0
        expired.forEach { draft ->
            val claimed = SubmissionDrafts.deleteWhere { SubmissionDrafts.id eq draft[SubmissionDrafts.id] }
            if (claimed == 0) return@forEach
            val assignmentId = draft[SubmissionDrafts.assignmentId].value
            val (_, homework) = assignmentAndHomework(assignmentId)
            val revision = draft[SubmissionDrafts.homeworkRevision]
            val questions = HomeworkQuestions.selectAll().where {
                (HomeworkQuestions.homeworkId eq homework[Homeworks.id].value) and
                    (HomeworkQuestions.revision eq revision)
            }.orderBy(HomeworkQuestions.position).associateBy { it[HomeworkQuestions.id].value }
            val submissionId = createSubmission(
                assignmentId = assignmentId,
                isCorrection = draft[SubmissionDrafts.isCorrection],
                answers = parseAnswers(draft[SubmissionDrafts.answersJson]),
                comment = draft[SubmissionDrafts.studentComment],
                questions = questions,
                fileKey = null,
                contentType = null,
                sizeBytes = null,
            )
            SubmissionAttachments.update({
                (SubmissionAttachments.assignmentId eq assignmentId) and SubmissionAttachments.submissionId.isNull()
            }) {
                it[SubmissionAttachments.submissionId] = EntityID(submissionId, Submissions)
            }
            finalized++
        }
        finalized
    }

    // ---------- Отправка решения с автопроверкой ----------

    suspend fun submitAnswers(
        assignmentId: Long,
        answers: List<AnswerRequest>,
        comment: String,
        fileKey: String? = null,
        contentType: String? = null,
        sizeBytes: Long? = null,
    ): SubmissionDetailsDto {
        val submissionId = dbQuery {
            val (assignment, homework) = assignmentAndHomework(assignmentId)
            val draft = SubmissionDrafts.selectAll()
                .where { SubmissionDrafts.assignmentId eq assignmentId }.singleOrNull()
            val currentTime = now()
            if (homework[Homeworks.durationMinutes] != null && draft == null) {
                val justFinalized = Submissions.selectAll()
                    .where { Submissions.assignmentId eq assignmentId }
                    .orderBy(Submissions.id, SortOrder.DESC)
                    .limit(1)
                    .singleOrNull()
                if (justFinalized != null && justFinalized[Submissions.submittedAt].isAfter(currentTime.minusMinutes(2))) {
                    return@dbQuery justFinalized[Submissions.id].value
                }
                throw HomeworkActionException(
                    HomeworkActionError.ATTEMPT_NOT_STARTED,
                    "Сначала начните выполнение задания",
                )
            }

            val decision = if (draft == null) validateCanStart(assignmentId, assignment, homework) else null
            val isCorrection = draft?.get(SubmissionDrafts.isCorrection) ?: decision!!.isCorrection
            val previousSubmissionId = decision?.previousSubmission?.get(Submissions.id)?.value
            val revision = draft?.get(SubmissionDrafts.homeworkRevision)
                ?: if (isCorrection && previousSubmissionId != null) {
                    submissionRevision(previousSubmissionId) ?: homework[Homeworks.revision]
                } else homework[Homeworks.revision]
            val expired = draft?.get(SubmissionDrafts.expiresAt)?.let { !currentTime.isBefore(it) } == true
            if (draft != null && !draft[SubmissionDrafts.timed] &&
                effectiveDueDate(assignment, homework)?.let { !currentTime.isBefore(it) } == true
            ) {
                throw HomeworkActionException(HomeworkActionError.DEADLINE_PASSED, "Срок сдачи задания истёк")
            }
            val effectiveAnswers = if (expired) parseAnswers(draft!![SubmissionDrafts.answersJson]) else answers
            val effectiveComment = if (expired) draft!![SubmissionDrafts.studentComment] else comment

            val questions = HomeworkQuestions.selectAll()
                .where {
                    (HomeworkQuestions.homeworkId eq homework[Homeworks.id].value) and
                        (HomeworkQuestions.revision eq revision)
                }
                .orderBy(HomeworkQuestions.position)
                .associateBy { it[HomeworkQuestions.id].value }
            validateAnswerPayload(
                homeworkId = homework[Homeworks.id].value,
                revision = revision,
                answers = effectiveAnswers,
                comment = effectiveComment,
            )
            val newSubmissionId = createSubmission(
                assignmentId = assignmentId,
                isCorrection = isCorrection,
                answers = effectiveAnswers,
                comment = effectiveComment,
                questions = questions,
                fileKey = fileKey,
                contentType = contentType,
                sizeBytes = sizeBytes,
            )
            SubmissionAttachments.update({
                (SubmissionAttachments.assignmentId eq assignmentId) and SubmissionAttachments.submissionId.isNull()
            }) {
                it[submissionId] = EntityID(newSubmissionId, Submissions)
            }
            SubmissionDrafts.deleteWhere { SubmissionDrafts.assignmentId eq assignmentId }
            newSubmissionId
        }
        return submissionDetails(submissionId, includeCorrect = false)!!
    }

    private fun validateAnswerPayload(
        homeworkId: Long,
        revision: Int,
        answers: List<AnswerRequest>,
        comment: String,
    ) {
        if (comment.length > MAX_COMMENT_LENGTH || answers.any { it.answer.length > MAX_ANSWER_LENGTH }) {
            throw HomeworkActionException(
                HomeworkActionError.INVALID_PAYLOAD,
                "Ответ или комментарий превышает допустимую длину",
            )
        }
        if (answers.map { it.questionId }.distinct().size != answers.size) {
            throw HomeworkActionException(HomeworkActionError.INVALID_PAYLOAD, "Вопрос не должен повторяться в ответах")
        }
        val questionIds = HomeworkQuestions.selectAll().where {
            (HomeworkQuestions.homeworkId eq homeworkId) and (HomeworkQuestions.revision eq revision)
        }.map { it[HomeworkQuestions.id].value }.toSet()
        if (answers.any { it.questionId !in questionIds }) {
            throw HomeworkActionException(HomeworkActionError.INVALID_PAYLOAD, "Ответ содержит неизвестный вопрос")
        }
    }

    private data class CheckedAnswer(
        val questionId: Long,
        val answer: String,
        val isCorrect: Boolean?,
        val score: Int,
    )

    private fun createSubmission(
        assignmentId: Long,
        isCorrection: Boolean,
        answers: List<AnswerRequest>,
        comment: String,
        questions: Map<Long, ResultRow>,
        fileKey: String?,
        contentType: String?,
        sizeBytes: Long?,
    ): Long {
        val answerByQuestion = answers.associateBy { it.questionId }
        var autoScore = 0
        var autoMax = 0
        val checked = questions.values.map { question ->
            val questionId = question[HomeworkQuestions.id].value
            val given = answerByQuestion[questionId]?.answer.orEmpty()
            val points = question[HomeworkQuestions.points]
            when (question[HomeworkQuestions.type]) {
                QuestionType.SINGLE_CHOICE, QuestionType.TEXT_AUTO -> {
                    autoMax += points
                    val correct = answersMatch(given, question[HomeworkQuestions.correctAnswer]) && given.isNotBlank()
                    if (correct) autoScore += points
                    CheckedAnswer(questionId, given, correct, if (correct) points else 0)
                }
                QuestionType.MULTIPLE_CHOICE -> {
                    autoMax += points
                    val correct = multipleChoiceMatch(given, question[HomeworkQuestions.correctAnswer]) && given.isNotBlank()
                    if (correct) autoScore += points
                    CheckedAnswer(questionId, given, correct, if (correct) points else 0)
                }
                QuestionType.TEXT_OPEN -> CheckedAnswer(questionId, given, null, 0)
            }
        }
        val submittedAt = now()
        val fullyAutomatic = checked.isNotEmpty() && checked.none { it.isCorrect == null }
        val submissionId = Submissions.insertAndGetId {
            it[this.assignmentId] = assignmentId
            it[this.isCorrection] = isCorrection
            it[this.fileKey] = fileKey
            it[this.contentType] = contentType
            it[this.sizeBytes] = sizeBytes
            it[studentComment] = comment
            it[status] = if (fullyAutomatic) SubmissionStatus.GRADED else SubmissionStatus.SUBMITTED
            it[this.autoScore] = autoScore
            it[autoMaxScore] = autoMax
            if (fullyAutomatic) {
                it[grade] = autoScore
                it[gradedAt] = submittedAt
            }
            it[this.submittedAt] = submittedAt
        }.value
        checked.forEach { answer ->
            SubmissionAnswers.insert {
                it[this.submissionId] = submissionId
                it[questionId] = answer.questionId
                it[this.answer] = answer.answer
                it[isCorrect] = answer.isCorrect
                it[score] = answer.score
            }
        }
        return submissionId
    }

    internal fun normalizeAnswer(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")

    internal fun multipleChoiceMatch(given: String, correct: String): Boolean {
        val givenSet = given.split(",").map(String::trim).filter(String::isNotEmpty).toSet()
        val correctSet = correct.split(",").map(String::trim).filter(String::isNotEmpty).toSet()
        return givenSet == correctSet
    }

    internal fun answersMatch(given: String, correct: String): Boolean {
        val normalizedGiven = normalizeAnswer(given)
        val normalizedCorrect = normalizeAnswer(correct)
        val numberRegex = Regex("-?\\d+(?:[.,]\\d+)?")
        fun numericSet(value: String): Set<String>? {
            val matches = numberRegex.findAll(value).toList()
            if (matches.isEmpty()) return null
            val remainder = numberRegex.replace(value, "").replace(Regex("[,;\\s–—-]+"), "")
            if (remainder.isNotEmpty()) return null
            return matches.map { it.value.replace(',', '.') }.toSet()
        }
        val givenNumbers = numericSet(normalizedGiven)
        val correctNumbers = numericSet(normalizedCorrect)
        if (givenNumbers != null && correctNumbers != null) return givenNumbers == correctNumbers
        return normalizedGiven == normalizedCorrect
    }

    private fun answerResults(
        submissionId: Long,
        questions: Map<Long, ResultRow>,
        includeCorrect: Boolean,
    ): List<AnswerResultDto> = SubmissionAnswers.selectAll()
        .where { SubmissionAnswers.submissionId eq submissionId }
        .mapNotNull { row ->
            val question = questions[row[SubmissionAnswers.questionId].value] ?: return@mapNotNull null
            AnswerResultDto(
                questionId = row[SubmissionAnswers.questionId].value,
                questionText = question[HomeworkQuestions.text],
                questionType = question[HomeworkQuestions.type].name,
                answer = row[SubmissionAnswers.answer],
                isCorrect = row[SubmissionAnswers.isCorrect],
                score = row[SubmissionAnswers.score],
                maxPoints = question[HomeworkQuestions.points],
                correctAnswer = if (includeCorrect) question[HomeworkQuestions.correctAnswer] else null,
                curatorScore = row[SubmissionAnswers.curatorScore],
                curatorComment = row[SubmissionAnswers.curatorComment],
            )
        }
        .sortedBy { questions[it.questionId]?.get(HomeworkQuestions.position) ?: 0 }

    suspend fun submissionDetails(submissionId: Long, includeCorrect: Boolean): SubmissionDetailsDto? {
        val core = dbQuery {
            val submission = Submissions.selectAll().where { Submissions.id eq submissionId }.singleOrNull()
                ?: return@dbQuery null
            val assignment = HomeworkAssignments.selectAll()
                .where { HomeworkAssignments.id eq submission[Submissions.assignmentId].value }.singleOrNull()
                ?: return@dbQuery null
            val questions = HomeworkQuestions.selectAll()
                .where { HomeworkQuestions.homeworkId eq assignment[HomeworkAssignments.homeworkId].value }
                .associateBy { it[HomeworkQuestions.id].value }
            toSubmissionDto(submission) to answerResults(submissionId, questions, includeCorrect)
        } ?: return null
        val attachments = attachmentDtos(attachmentData(submissionId = submissionId))
        return SubmissionDetailsDto(
            submission = core.first.copy(hasFile = core.first.hasFile || attachments.isNotEmpty()),
            answers = core.second,
            attachments = attachments,
        )
    }

    suspend fun submissionsOfAssignment(assignmentId: Long): List<SubmissionDto> = dbQuery {
        val withAttachments = SubmissionAttachments.selectAll()
            .where { SubmissionAttachments.assignmentId eq assignmentId }
            .mapNotNull { it[SubmissionAttachments.submissionId]?.value }.toSet()
        Submissions.selectAll().where { Submissions.assignmentId eq assignmentId }.orderBy(Submissions.id)
            .map { toSubmissionDto(it, it[Submissions.id].value in withAttachments) }
    }

    private suspend fun attachmentData(
        assignmentId: Long? = null,
        submissionId: Long? = null,
    ): List<AttachmentData> = dbQuery {
        val condition = when {
            submissionId != null -> SubmissionAttachments.submissionId eq submissionId
            assignmentId != null -> (SubmissionAttachments.assignmentId eq assignmentId) and
                SubmissionAttachments.submissionId.isNull()
            else -> Op.FALSE
        }
        SubmissionAttachments.selectAll().where { condition }.orderBy(SubmissionAttachments.id).map {
            AttachmentData(
                id = it[SubmissionAttachments.id].value,
                questionId = it[SubmissionAttachments.questionId]?.value,
                originalName = it[SubmissionAttachments.originalName],
                contentType = it[SubmissionAttachments.contentType],
                sizeBytes = it[SubmissionAttachments.sizeBytes],
                fileKey = it[SubmissionAttachments.fileKey],
            )
        }
    }

    private suspend fun attachmentDtos(data: List<AttachmentData>): List<AttachmentDto> = data.map {
        AttachmentDto(
            id = it.id,
            questionId = it.questionId,
            originalName = it.originalName,
            contentType = it.contentType,
            sizeBytes = it.sizeBytes,
            url = storage.presignedGetUrl(storage.submissionsBucket, it.fileKey),
        )
    }

    suspend fun submissionAssignmentId(submissionId: Long): Long? = dbQuery {
        Submissions.selectAll().where { Submissions.id eq submissionId }.singleOrNull()
            ?.get(Submissions.assignmentId)?.value
    }

    suspend fun submissionFileKey(submissionId: Long): Pair<Long, String>? = dbQuery {
        Submissions.selectAll().where { Submissions.id eq submissionId }.singleOrNull()?.let { row ->
            row[Submissions.fileKey]?.let { key -> row[Submissions.assignmentId].value to key }
        }
    }

    suspend fun review(submissionId: Long, curatorId: Long, req: ReviewRequest): Boolean {
        val newStatus = runCatching { SubmissionStatus.valueOf(req.status.uppercase()) }.getOrNull()
            ?: return false
        if (newStatus == SubmissionStatus.SUBMITTED) return false
        return dbQuery {
            val submission = Submissions.selectAll().where { Submissions.id eq submissionId }.forUpdate().singleOrNull()
                ?: return@dbQuery false
            val assignment = HomeworkAssignments.selectAll()
                .where { HomeworkAssignments.id eq submission[Submissions.assignmentId].value }.singleOrNull()
                ?: return@dbQuery false
            if (assignment[HomeworkAssignments.curatorId].value != curatorId) return@dbQuery false

            val answers = (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
                .where { SubmissionAnswers.submissionId eq submissionId }.toList()
            val byQuestion = answers.associateBy { it[SubmissionAnswers.questionId].value }
            val reviews = req.questionReviews.associateBy { it.questionId }
            if (reviews.size != req.questionReviews.size) return@dbQuery false
            // Validate the complete payload BEFORE updating any answer (false must not commit partial edits).
            for (review in req.questionReviews) {
                val answer = byQuestion[review.questionId] ?: return@dbQuery false
                if (answer[HomeworkQuestions.type] != QuestionType.TEXT_OPEN) return@dbQuery false
                if (review.curatorScore != null && review.curatorScore !in 0..answer[HomeworkQuestions.points])
                    return@dbQuery false
            }
            val points = answers.map { answer ->
                val review = reviews[answer[SubmissionAnswers.questionId].value]
                if (review != null) review.curatorScore else assessedAnswerPoints(answer)
            }
            val revision = answers.map { it[HomeworkQuestions.revision] }.distinct().singleOrNull()
            val expectedQuestions = if (revision == null) emptyList() else HomeworkQuestions.selectAll()
                .where { (HomeworkQuestions.homeworkId eq assignment[HomeworkAssignments.homeworkId].value) and
                    (HomeworkQuestions.revision eq revision) }
                .toList()
            val expectedQuestionIds = expectedQuestions.map { it[HomeworkQuestions.id].value }.toSet()
            val completelyAssessed = answers.isNotEmpty() && points.all { it != null } &&
                answers.map { it[HomeworkQuestions.id].value }.toSet() == expectedQuestionIds
            val derivedGrade = if (completelyAssessed) points.sumOf { it!!.toLong() }
                .takeIf { it <= Int.MAX_VALUE }?.toInt() else null
            if (newStatus == SubmissionStatus.GRADED && derivedGrade == null) return@dbQuery false
            // Legacy clients may send a total, but cannot override authoritative answer scores.
            if (req.grade != null && (req.grade < 0 || req.grade > expectedQuestions.sumOf { it[HomeworkQuestions.points].toLong() } ||
                    (derivedGrade != null && req.grade != derivedGrade))) return@dbQuery false
            // For a partial RETURNED/IN_REVIEW assessment an old client's total is discarded,
            // not turned into an artificial final grade. This keeps old open tabs compatible.
            req.questionReviews.forEach { review ->
                SubmissionAnswers.update({
                    (SubmissionAnswers.submissionId eq submissionId) and
                        (SubmissionAnswers.questionId eq review.questionId)
                }) {
                    it[curatorScore] = review.curatorScore
                    it[curatorComment] = review.curatorComment
                }
            }
            Submissions.update({ Submissions.id eq submissionId }) {
                it[status] = newStatus
                it[grade] = derivedGrade
                req.comment?.let { comment -> it[curatorComment] = comment }
                it[gradedAt] = if (derivedGrade != null && newStatus != SubmissionStatus.IN_REVIEW) now() else null
            } > 0
        }
    }

    suspend fun deleteHomework(homeworkId: Long): Boolean = dbQuery {
        val assignmentIds = HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.homeworkId eq homeworkId }
            .map { it[HomeworkAssignments.id].value }
        if (assignmentIds.isNotEmpty()) {
            val submissionIds = Submissions.selectAll()
                .where { Submissions.assignmentId inList assignmentIds }
                .map { it[Submissions.id].value }
            SubmissionAttachments.deleteWhere { assignmentId inList assignmentIds }
            SubmissionDrafts.deleteWhere { assignmentId inList assignmentIds }
            if (submissionIds.isNotEmpty()) {
                SubmissionAnswers.deleteWhere { submissionId inList submissionIds }
                Submissions.deleteWhere { assignmentId inList assignmentIds }
            }
            HomeworkAssignments.deleteWhere { HomeworkAssignments.homeworkId eq homeworkId }
        }
        HomeworkQuestions.deleteWhere { HomeworkQuestions.homeworkId eq homeworkId }
        Homeworks.deleteWhere { Homeworks.id eq homeworkId } > 0
    }

    companion object {
        const val MAX_ATTACHMENTS_PER_QUESTION = 5L
        const val MAX_ATTACHMENT_BYTES = 10L * 1024 * 1024
        const val MAX_COMMENT_LENGTH = 5_000
        const val MAX_ANSWER_LENGTH = 20_000
    }
}
