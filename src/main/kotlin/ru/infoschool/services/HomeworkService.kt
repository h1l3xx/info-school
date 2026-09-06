package ru.infoschool.services

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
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
import ru.infoschool.db.SubmissionStatus
import ru.infoschool.db.Submissions
import ru.infoschool.db.Users
import ru.infoschool.db.dbQuery
import ru.infoschool.models.AnswerRequest
import ru.infoschool.models.AnswerResultDto
import ru.infoschool.models.AssignmentDto
import ru.infoschool.models.HomeworkDetailsDto
import ru.infoschool.models.HomeworkDto
import ru.infoschool.models.HomeworkRequest
import ru.infoschool.models.QuestionDto
import ru.infoschool.models.QuestionFullDto
import ru.infoschool.models.ReviewRequest
import ru.infoschool.models.SubmissionDetailsDto
import ru.infoschool.models.SubmissionDto
import ru.infoschool.storage.StorageService
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class HomeworkService(private val storage: StorageService) {

    private val dateFormat = DateTimeFormatter.ISO_LOCAL_DATE_TIME
    private val optionsSerializer = ListSerializer(String.serializer())

    private fun parseOptions(json: String): List<String> =
        runCatching { Json.decodeFromString(optionsSerializer, json) }.getOrDefault(emptyList())

    private fun toSubmissionDto(row: ResultRow) = SubmissionDto(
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
        hasFile = row[Submissions.fileKey] != null,
    )

    // ---------- Создание ДЗ с вопросами ----------

    suspend fun createHomework(req: HomeworkRequest, adminId: Long): HomeworkDto {
        val due = req.dueDate?.takeIf { it.isNotBlank() }?.let { LocalDateTime.parse(it, dateFormat) }
        return dbQuery {
            val id = Homeworks.insertAndGetId {
                it[courseId] = req.courseId
                it[title] = req.title
                it[description] = req.description
                it[dueDate] = due
                it[topicId] = req.topicId
                it[maxAttempts] = req.maxAttempts
                it[createdBy] = adminId
                it[createdAt] = LocalDateTime.now()
            }.value
            req.questions.forEachIndexed { index, q ->
                HomeworkQuestions.insert {
                    it[homeworkId] = id
                    it[position] = index
                    it[type] = QuestionType.valueOf(q.type.uppercase())
                    it[text] = q.text
                    it[options] = Json.encodeToString(optionsSerializer, q.options)
                    it[correctAnswer] = q.correctAnswer
                    it[points] = q.points
                }
            }
            HomeworkDto(id, req.courseId, req.title, req.description, req.dueDate, req.topicId, req.maxAttempts, req.questions.size)
        }
    }

    suspend fun homeworksOfCourse(courseId: Long): List<HomeworkDto> = dbQuery {
        val counts = HomeworkQuestions.selectAll()
            .groupBy { it[HomeworkQuestions.homeworkId].value }
            .mapValues { it.value.size }
        Homeworks.selectAll().where { Homeworks.courseId eq courseId }.orderBy(Homeworks.id).map {
            HomeworkDto(
                id = it[Homeworks.id].value,
                courseId = it[Homeworks.courseId].value,
                title = it[Homeworks.title],
                description = it[Homeworks.description],
                dueDate = it[Homeworks.dueDate]?.format(dateFormat),
                topicId = it[Homeworks.topicId]?.value,
                maxAttempts = it[Homeworks.maxAttempts],
                questionCount = counts[it[Homeworks.id].value] ?: 0,
            )
        }
    }

    /** Вопросы для ученика — без эталонных ответов. */
    suspend fun homeworkDetails(homeworkId: Long): HomeworkDetailsDto? {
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
            val hw = Homeworks.selectAll().where { Homeworks.id eq homeworkId }.singleOrNull()
                ?: return@dbQuery null
            val questions = HomeworkQuestions.selectAll()
                .where { HomeworkQuestions.homeworkId eq homeworkId }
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
            Pair(hw, questions)
        } ?: return null
        
        val (hw, questions) = data
        val questionsWithUrls = questions.map { q ->
            val fileUrl = q.fileKey?.let { storage.presignedGetUrl(storage.homeworksBucket, it) }
            QuestionDto(
                id = q.id,
                type = q.type,
                text = q.text,
                options = q.options,
                points = q.points,
                fileUrl = fileUrl,
                fileContentType = q.fileContentType,
            )
        }
        
        return HomeworkDetailsDto(
            id = hw[Homeworks.id].value,
            courseId = hw[Homeworks.courseId].value,
            title = hw[Homeworks.title],
            description = hw[Homeworks.description],
            dueDate = hw[Homeworks.dueDate]?.format(dateFormat),
            topicId = hw[Homeworks.topicId]?.value,
            maxAttempts = hw[Homeworks.maxAttempts],
            questions = questionsWithUrls,
        )
    }

    /** Вопросы с эталонами — для админа/куратора. */
    suspend fun homeworkQuestionsFull(homeworkId: Long): List<QuestionFullDto> {
        val questions = dbQuery {
            HomeworkQuestions.selectAll()
                .where { HomeworkQuestions.homeworkId eq homeworkId }
                .orderBy(HomeworkQuestions.position)
                .map {
                    Pair(
                        QuestionFullDto(
                            id = it[HomeworkQuestions.id].value,
                            type = it[HomeworkQuestions.type].name,
                            text = it[HomeworkQuestions.text],
                            options = parseOptions(it[HomeworkQuestions.options]),
                            correctAnswer = it[HomeworkQuestions.correctAnswer],
                            points = it[HomeworkQuestions.points],
                            fileUrl = null, // Will be filled below
                            fileContentType = it[HomeworkQuestions.contentType],
                        ),
                        it[HomeworkQuestions.fileKey]
                    )
                }
        }
        
        return questions.map { (question, fileKey) ->
            val fileUrl = fileKey?.let { storage.presignedGetUrl(storage.homeworksBucket, it) }
            question.copy(fileUrl = fileUrl)
        }
    }

    suspend fun getHomework(id: Long): HomeworkDto? = dbQuery {
        Homeworks.selectAll().where { Homeworks.id eq id }.singleOrNull()?.let {
            HomeworkDto(
                id = it[Homeworks.id].value,
                courseId = it[Homeworks.courseId].value,
                title = it[Homeworks.title],
                description = it[Homeworks.description],
                dueDate = it[Homeworks.dueDate]?.format(dateFormat),
                topicId = it[Homeworks.topicId]?.value,
                maxAttempts = it[Homeworks.maxAttempts],
            )
        }
    }
    
    /** Добавить файл к конкретному вопросу. */
    suspend fun attachFileToQuestion(questionId: Long, fileKey: String, contentType: String, sizeBytes: Long): Boolean = dbQuery {
        HomeworkQuestions.update({ HomeworkQuestions.id eq questionId }) {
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
            it[assignedAt] = LocalDateTime.now()
        }.value
    }

    private fun assignmentRows(condition: Op<Boolean>): List<AssignmentDto> {
        val latestSubmission = Submissions
            .selectAll()
            .orderBy(Submissions.id)
            .associateBy { it[Submissions.assignmentId].value }
        
        // Получаем полный максимум для каждого домашнего задания (сумма всех points вопросов)
        val homeworkMaxScores = HomeworkQuestions
            .selectAll()
            .groupBy { it[HomeworkQuestions.homeworkId].value }
            .mapValues { (_, questions) -> questions.sumOf { it[HomeworkQuestions.points] } }
        
        return (HomeworkAssignments innerJoin Homeworks)
            .join(Users, JoinType.INNER, HomeworkAssignments.studentId, Users.id)
            .selectAll()
            .where { condition }
            .map { row ->
                val submission = latestSubmission[row[HomeworkAssignments.id].value]
                val homeworkId = row[Homeworks.id].value
                AssignmentDto(
                    id = row[HomeworkAssignments.id].value,
                    homeworkId = homeworkId,
                    homeworkTitle = row[Homeworks.title],
                    studentId = row[HomeworkAssignments.studentId].value,
                    studentName = row[Users.fullName],
                    curatorId = row[HomeworkAssignments.curatorId].value,
                    status = submission?.get(Submissions.status)?.name ?: "NOT_SUBMITTED",
                    grade = submission?.get(Submissions.grade),
                    maxScore = homeworkMaxScores[homeworkId],
                    dueDate = row[Homeworks.dueDate]?.toString(),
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
        HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.id eq assignmentId }
            .singleOrNull()
            ?.let { it[HomeworkAssignments.studentId].value to it[HomeworkAssignments.curatorId].value }
    }

    suspend fun assignmentHomeworkId(assignmentId: Long): Long? = dbQuery {
        HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.id eq assignmentId }
            .singleOrNull()
            ?.get(HomeworkAssignments.homeworkId)?.value
    }

    // ---------- Отправка решения с автопроверкой ----------

    /**
     * Сохраняет ответы и выполняет автопроверку закрытых вопросов.
     * SINGLE_CHOICE — сравнение индекса варианта, TEXT_AUTO — сравнение
     * нормализованных строк, TEXT_OPEN — остаётся куратору (isCorrect = null).
     */
    suspend fun submitAnswers(
        assignmentId: Long,
        answers: List<AnswerRequest>,
        comment: String,
        fileKey: String? = null,
        contentType: String? = null,
        sizeBytes: Long? = null,
    ): SubmissionDetailsDto? {
        val now = LocalDateTime.now()
        return dbQuery {
            val assignment = HomeworkAssignments.selectAll()
                .where { HomeworkAssignments.id eq assignmentId }.singleOrNull()
                ?: return@dbQuery null
            val homeworkId = assignment[HomeworkAssignments.homeworkId].value
            val questions = HomeworkQuestions.selectAll()
                .where { HomeworkQuestions.homeworkId eq homeworkId }
                .orderBy(HomeworkQuestions.position)
                .associateBy { it[HomeworkQuestions.id].value }

            val answerByQuestion = answers.associateBy { it.questionId }
            var autoScore = 0
            var autoMax = 0

            data class Checked(
                val questionId: Long,
                val answer: String,
                val isCorrect: Boolean?,
                val score: Int,
            )

            val checked = questions.values.map { q ->
                val qId = q[HomeworkQuestions.id].value
                val given = answerByQuestion[qId]?.answer.orEmpty()
                val points = q[HomeworkQuestions.points]
                when (q[HomeworkQuestions.type]) {
                    QuestionType.SINGLE_CHOICE, QuestionType.TEXT_AUTO -> {
                        autoMax += points
                        val correct = answersMatch(given, q[HomeworkQuestions.correctAnswer]) && given.isNotBlank()
                        if (correct) autoScore += points
                        Checked(qId, given, correct, if (correct) points else 0)
                    }
                    QuestionType.MULTIPLE_CHOICE -> {
                        autoMax += points
                        val correct = multipleChoiceMatch(given, q[HomeworkQuestions.correctAnswer]) && given.isNotBlank()
                        if (correct) autoScore += points
                        Checked(qId, given, correct, if (correct) points else 0)
                    }
                    QuestionType.TEXT_OPEN -> Checked(qId, given, null, 0)
                }
            }

            val submissionId = Submissions.insertAndGetId {
                it[this.assignmentId] = assignmentId
                it[this.fileKey] = fileKey
                it[this.contentType] = contentType
                it[this.sizeBytes] = sizeBytes
                it[studentComment] = comment
                it[status] = SubmissionStatus.SUBMITTED
                it[this.autoScore] = autoScore
                it[autoMaxScore] = autoMax
                it[submittedAt] = now
            }.value

            checked.forEach { c ->
                SubmissionAnswers.insert {
                    it[this.submissionId] = submissionId
                    it[questionId] = c.questionId
                    it[answer] = c.answer
                    it[isCorrect] = c.isCorrect
                    it[score] = c.score
                }
            }

            val dto = SubmissionDto(
                id = submissionId,
                assignmentId = assignmentId,
                status = SubmissionStatus.SUBMITTED.name,
                autoScore = autoScore,
                autoMaxScore = autoMax,
                grade = null,
                studentComment = comment,
                curatorComment = "",
                submittedAt = now.format(dateFormat),
                gradedAt = null,
                hasFile = fileKey != null,
            )
            SubmissionDetailsDto(dto, answerResults(submissionId, questions, includeCorrect = false))
        }
    }

    private fun normalize(s: String): String = s.trim().lowercase().replace(Regex("\\s+"), " ")

    /**
     * Проверяет совпадение для вопросов с множественным выбором (MULTIPLE_CHOICE).
     * Оба ответа должны быть строками с индексами через запятую (например: "0,2,3").
     * Сравнивает как множества — порядок не имеет значения.
     */
    private fun multipleChoiceMatch(given: String, correct: String): Boolean {
        val givenSet = given.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val correctSet = correct.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return givenSet == correctSet
    }

    /**
     * Проверяет равенство двух ответов с учётом наборов чисел.
     * Если оба ответа содержат только числа (целые или дробные), разделённые запятыми,
     * точками с запятой, пробелами или тире, они сравниваются как множества.
     * Иначе выполняется обычное нормализованное сравнение.
     */
    private fun answersMatch(given: String, correct: String): Boolean {
        val normalizedGiven = normalize(given)
        val normalizedCorrect = normalize(correct)
        
        // Регулярное выражение для извлечения чисел (целых и дробных)
        val numberRegex = Regex("-?\\d+(?:[.,]\\d+)?")
        
        val givenNumbers = numberRegex.findAll(normalizedGiven).map { it.value.replace(',', '.') }.toSet()
        val correctNumbers = numberRegex.findAll(normalizedCorrect).map { it.value.replace(',', '.') }.toSet()
        
        // Если оба содержат хотя бы одно число и количество чисел совпадает с количеством слов после разделения
        val givenTokens = normalizedGiven.split(Regex("[,;\\s-]+")).filter { it.isNotEmpty() }
        val correctTokens = normalizedCorrect.split(Regex("[,;\\s-]+")).filter { it.isNotEmpty() }
        
        if (givenNumbers.isNotEmpty() && correctNumbers.isNotEmpty() && 
            givenNumbers.size == givenTokens.size && correctNumbers.size == correctTokens.size) {
            // Оба ответа являются наборами чисел
            return givenNumbers == correctNumbers
        }
        
        // Обычное сравнение
        return normalizedGiven == normalizedCorrect
    }

    private fun answerResults(
        submissionId: Long,
        questions: Map<Long, ResultRow>,
        includeCorrect: Boolean,
    ): List<AnswerResultDto> =
        SubmissionAnswers.selectAll()
            .where { SubmissionAnswers.submissionId eq submissionId }
            .mapNotNull { row ->
                val q = questions[row[SubmissionAnswers.questionId].value] ?: return@mapNotNull null
                AnswerResultDto(
                    questionId = row[SubmissionAnswers.questionId].value,
                    questionText = q[HomeworkQuestions.text],
                    questionType = q[HomeworkQuestions.type].name,
                    answer = row[SubmissionAnswers.answer],
                    isCorrect = row[SubmissionAnswers.isCorrect],
                    score = row[SubmissionAnswers.score],
                    maxPoints = q[HomeworkQuestions.points],
                    correctAnswer = if (includeCorrect) q[HomeworkQuestions.correctAnswer] else null,
                    curatorScore = row[SubmissionAnswers.curatorScore],
                    curatorComment = row[SubmissionAnswers.curatorComment],
                )
            }
            .sortedBy { r -> questions[r.questionId]?.get(HomeworkQuestions.position) ?: 0 }

    /** Детали решения: ответы + результаты автопроверки. Эталоны — только для куратора. */
    suspend fun submissionDetails(submissionId: Long, includeCorrect: Boolean): SubmissionDetailsDto? = dbQuery {
        val submission = Submissions.selectAll()
            .where { Submissions.id eq submissionId }.singleOrNull() ?: return@dbQuery null
        val assignment = HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.id eq submission[Submissions.assignmentId].value }
            .singleOrNull() ?: return@dbQuery null
        val questions = HomeworkQuestions.selectAll()
            .where { HomeworkQuestions.homeworkId eq assignment[HomeworkAssignments.homeworkId].value }
            .associateBy { it[HomeworkQuestions.id].value }
        SubmissionDetailsDto(
            submission = toSubmissionDto(submission),
            answers = answerResults(submissionId, questions, includeCorrect),
        )
    }

    suspend fun submissionsOfAssignment(assignmentId: Long): List<SubmissionDto> = dbQuery {
        Submissions.selectAll()
            .where { Submissions.assignmentId eq assignmentId }
            .orderBy(Submissions.id)
            .map(::toSubmissionDto)
    }

    suspend fun submissionAssignmentId(submissionId: Long): Long? = dbQuery {
        Submissions.selectAll().where { Submissions.id eq submissionId }.singleOrNull()
            ?.get(Submissions.assignmentId)?.value
    }

    suspend fun submissionFileKey(submissionId: Long): Pair<Long, String>? = dbQuery {
        Submissions.selectAll().where { Submissions.id eq submissionId }.singleOrNull()
            ?.let { row ->
                row[Submissions.fileKey]?.let { key -> row[Submissions.assignmentId].value to key }
            }
    }

    /** Куратор: смена статуса, итоговая оценка, комментарий, оценки по вопросам. */
    suspend fun review(submissionId: Long, curatorId: Long, req: ReviewRequest): Boolean {
        val newStatus = SubmissionStatus.valueOf(req.status.uppercase())
        return dbQuery {
            val submission = Submissions.selectAll()
                .where { Submissions.id eq submissionId }.singleOrNull() ?: return@dbQuery false
            val assignment = HomeworkAssignments.selectAll()
                .where { HomeworkAssignments.id eq submission[Submissions.assignmentId].value }
                .singleOrNull() ?: return@dbQuery false
            if (assignment[HomeworkAssignments.curatorId].value != curatorId) return@dbQuery false

            // Получить максимальные баллы для вопросов
            val questionPoints = HomeworkQuestions.selectAll()
                .where { HomeworkQuestions.id inList req.questionReviews.map { it.questionId } }
                .associate { it[HomeworkQuestions.id].value to it[HomeworkQuestions.points] }

            // Валидация и обновление оценок по открытым вопросам
            req.questionReviews.forEach { qr ->
                val maxPoints = questionPoints[qr.questionId] ?: return@dbQuery false
                // Проверка: баллы куратора не могут превышать максимум вопроса
                if (qr.curatorScore != null && (qr.curatorScore < 0 || qr.curatorScore > maxPoints)) {
                    return@dbQuery false
                }
                
                SubmissionAnswers.update({
                    (SubmissionAnswers.submissionId eq submissionId) and
                            (SubmissionAnswers.questionId eq qr.questionId)
                }) {
                    it[curatorScore] = qr.curatorScore
                    it[curatorComment] = qr.curatorComment
                }
            }

            // Обновить статус и общую оценку
            Submissions.update({ Submissions.id eq submissionId }) {
                it[status] = newStatus
                req.grade?.let { g -> it[grade] = g }
                req.comment?.let { c -> it[curatorComment] = c }
                if (newStatus == SubmissionStatus.GRADED) it[gradedAt] = LocalDateTime.now()
            } > 0
        }
    }

    suspend fun deleteHomework(homeworkId: Long): Boolean = dbQuery {
        // Получить все назначения для этого домашнего задания
        val assignmentIds = HomeworkAssignments
            .selectAll()
            .where { HomeworkAssignments.homeworkId eq homeworkId }
            .map { it[HomeworkAssignments.id].value }
        
        // Удалить ответы на вопросы для всех сабмитов этих назначений
        if (assignmentIds.isNotEmpty()) {
            val submissionIds = Submissions
                .selectAll()
                .where { Submissions.assignmentId inList assignmentIds }
                .map { it[Submissions.id].value }
            
            if (submissionIds.isNotEmpty()) {
                SubmissionAnswers.deleteWhere { submissionId inList submissionIds }
                // Удалить сабмиты
                Submissions.deleteWhere { assignmentId inList assignmentIds }
            }
            
            // Удалить назначения
            HomeworkAssignments.deleteWhere { HomeworkAssignments.homeworkId eq homeworkId }
        }
        
        // Удалить вопросы
        HomeworkQuestions.deleteWhere { HomeworkQuestions.homeworkId eq homeworkId }
        
        // Удалить само домашнее задание
        Homeworks.deleteWhere { Homeworks.id eq homeworkId } > 0
    }
}
