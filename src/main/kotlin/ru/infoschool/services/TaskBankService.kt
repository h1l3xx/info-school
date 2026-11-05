package ru.infoschool.services

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import ru.infoschool.db.BankAttempts
import ru.infoschool.db.BankTasks
import ru.infoschool.db.BankVisibility
import ru.infoschool.db.HomeworkQuestions
import ru.infoschool.db.ExamKind
import ru.infoschool.db.QuestionType
import ru.infoschool.db.TaskDifficulty
import ru.infoschool.db.Topics
import ru.infoschool.db.dbQuery
import ru.infoschool.models.BankAttemptDto
import ru.infoschool.models.BankTaskDetailsDto
import ru.infoschool.models.BankTaskDto
import ru.infoschool.models.BankTaskFullDto
import ru.infoschool.models.BankTaskPageDto
import ru.infoschool.models.BankTaskPageFullDto
import ru.infoschool.models.BankTaskRequest
import ru.infoschool.models.BankTaskOptionDto
import ru.infoschool.storage.HomeworkStorage
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class TaskBankService(private val storage: HomeworkStorage) {
    private val json = Json
    private val optionsSerializer = ListSerializer(String.serializer())
    private val dateFormat = DateTimeFormatter.ISO_LOCAL_DATE_TIME

    fun validate(request: BankTaskRequest): String? {
        val exam = runCatching { ExamKind.valueOf(request.exam.uppercase()) }.getOrNull()
            ?: return "Выберите ЕГЭ или ОГЭ"
        val range = if (exam == ExamKind.EGE) 1..27 else 1..16
        if (request.taskNumber !in range) return "Номер задания для ${exam.name} должен быть в диапазоне ${range.first}–${range.last}"
        if (runCatching { TaskDifficulty.valueOf(request.difficulty.uppercase()) }.isFailure) return "Неизвестная сложность"
        if (runCatching { BankVisibility.valueOf(request.visibility.uppercase()) }.isFailure) return "Неизвестный доступ к задаче"
        val type = runCatching { QuestionType.valueOf(request.type.uppercase()) }.getOrNull()
            ?: return "Неизвестный тип ответа"
        val visibility = BankVisibility.valueOf(request.visibility.uppercase())
        if (type == QuestionType.TEXT_OPEN && visibility != BankVisibility.CONTROL_ONLY) return "Открытые задания доступны только для контрольного РНО"
        if (request.text.isBlank()) return "Укажите условие задачи"
        if (type != QuestionType.TEXT_OPEN && request.correctAnswer.isBlank()) return "Укажите правильный ответ"
        if (request.text.length > 20_000 || request.correctAnswer.length > 2_000 ||
            request.options.size > 20 || request.options.any { it.length > 2_000 }
        ) return "Условие, ответ или варианты слишком длинные"
        if (type in setOf(QuestionType.SINGLE_CHOICE, QuestionType.MULTIPLE_CHOICE)) {
            if (request.options.size < 2 || request.options.any { it.isBlank() }) return "Добавьте минимум два непустых варианта"
            val choices = request.correctAnswer.split(',').map { it.trim().toIntOrNull() }
            if (choices.isEmpty() || choices.any { it == null || it !in request.options.indices } ||
                choices.distinct().size != choices.size ||
                (type == QuestionType.SINGLE_CHOICE && choices.size != 1)
            ) return "Проверьте правильные варианты"
        }
        return null
    }

    suspend fun create(request: BankTaskRequest, adminId: Long): Long = dbQuery {
        val topicId = request.topicId?.takeIf { id -> Topics.selectAll().where { Topics.id eq id }.any() }
        if (request.topicId != null && topicId == null) throw IllegalArgumentException("Тема не найдена")
        BankTasks.insertAndGetId {
            it[exam] = ExamKind.valueOf(request.exam.uppercase())
            it[taskNumber] = request.taskNumber
            it[difficulty] = TaskDifficulty.valueOf(request.difficulty.uppercase())
            it[visibility] = BankVisibility.valueOf(request.visibility.uppercase())
            it[this.topicId] = topicId
            it[type] = QuestionType.valueOf(request.type.uppercase())
            it[text] = request.text.trim()
            it[options] = json.encodeToString(optionsSerializer, request.options)
            it[correctAnswer] = request.correctAnswer.trim()
            it[active] = true
            it[createdBy] = adminId
            it[createdAt] = LocalDateTime.now()
        }.value
    }

    suspend fun update(id: Long, request: BankTaskRequest): Boolean = dbQuery {
        val existing = BankTasks.selectAll().where { (BankTasks.id eq id) and (BankTasks.active eq true) }.singleOrNull()
            ?: return@dbQuery false
        if (existing[BankTasks.visibility] == BankVisibility.CONTROL_ONLY &&
            request.visibility.uppercase() == BankVisibility.PRACTICE.name &&
            HomeworkQuestions.selectAll().where { HomeworkQuestions.analogBankTaskId eq id }.any()
        ) throw IllegalArgumentException("Задача уже используется для РНО и не может стать открытой практикой")
        val topicId = request.topicId?.takeIf { topic -> Topics.selectAll().where { Topics.id eq topic }.any() }
        if (request.topicId != null && topicId == null) throw IllegalArgumentException("Тема не найдена")
        BankTasks.update({ BankTasks.id eq id }) {
            it[exam] = ExamKind.valueOf(request.exam.uppercase())
            it[taskNumber] = request.taskNumber
            it[difficulty] = TaskDifficulty.valueOf(request.difficulty.uppercase())
            it[visibility] = BankVisibility.valueOf(request.visibility.uppercase())
            it[this.topicId] = topicId
            it[type] = QuestionType.valueOf(request.type.uppercase())
            it[text] = request.text.trim()
            it[options] = json.encodeToString(optionsSerializer, request.options)
            it[correctAnswer] = request.correctAnswer.trim()
            if (!request.keepExistingFile) {
                it[fileKey] = null
                it[contentType] = null
                it[sizeBytes] = null
            }
            it[updatedAt] = LocalDateTime.now()
        } > 0
    }

    suspend fun archive(id: Long): Boolean = dbQuery {
        BankTasks.update({ (BankTasks.id eq id) and (BankTasks.active eq true) }) { it[active] = false } > 0
    }

    suspend fun attachFile(id: Long, key: String, contentType: String, size: Long): Boolean = dbQuery {
        BankTasks.update({ (BankTasks.id eq id) and (BankTasks.active eq true) }) {
            it[fileKey] = key
            it[this.contentType] = contentType
            it[sizeBytes] = size
        } > 0
    }

    private fun filteredQuery(exam: ExamKind?, number: Int?, difficulty: TaskDifficulty?, topicId: Long?, student: Boolean): Op<Boolean> {
        var filter: Op<Boolean> = BankTasks.active eq true
        if (student) filter = filter and (BankTasks.visibility eq BankVisibility.PRACTICE)
        if (exam != null) filter = filter and (BankTasks.exam eq exam)
        if (number != null) filter = filter and (BankTasks.taskNumber eq number)
        if (difficulty != null) filter = filter and (BankTasks.difficulty eq difficulty)
        if (topicId != null) filter = filter and (BankTasks.topicId eq topicId)
        return filter
    }

    private data class PageData(val rows: List<ResultRow>, val total: Long, val topics: Map<Long, String>)

    private suspend fun pageData(exam: ExamKind?, number: Int?, difficulty: TaskDifficulty?, topicId: Long?, page: Int, size: Int, student: Boolean): PageData = dbQuery {
        val condition = filteredQuery(exam, number, difficulty, topicId, student)
        val total = BankTasks.selectAll().where { condition }.count()
        val rows = BankTasks.selectAll().where { condition }
            .orderBy(BankTasks.id, SortOrder.DESC).limit(size).offset((page - 1).toLong() * size).toList()
        val topics = Topics.selectAll().associate { it[Topics.id].value to it[Topics.name] }
        PageData(rows, total, topics)
    }

    private suspend fun toDto(row: ResultRow, topics: Map<Long, String>, attemptCount: Int = 0, lastCorrect: Boolean? = null) = BankTaskDto(
        id = row[BankTasks.id].value,
        exam = row[BankTasks.exam].name,
        taskNumber = row[BankTasks.taskNumber],
        difficulty = row[BankTasks.difficulty].name,
        visibility = row[BankTasks.visibility].name,
        topicId = row[BankTasks.topicId]?.value,
        topicName = row[BankTasks.topicId]?.value?.let(topics::get),
        type = row[BankTasks.type].name,
        text = row[BankTasks.text],
        options = json.decodeFromString(optionsSerializer, row[BankTasks.options]),
        fileUrl = row[BankTasks.fileKey]?.let { storage.presignedGetUrl(storage.homeworksBucket, it) },
        fileContentType = row[BankTasks.contentType],
        attemptCount = attemptCount,
        lastCorrect = lastCorrect,
    )

    suspend fun adminPage(exam: ExamKind?, number: Int?, difficulty: TaskDifficulty?, topicId: Long?, page: Int, size: Int): BankTaskPageFullDto {
        val data = pageData(exam, number, difficulty, topicId, page, size, false)
        return BankTaskPageFullDto(data.rows.map { BankTaskFullDto(toDto(it, data.topics), it[BankTasks.correctAnswer]) }, data.total, page, size)
    }

    suspend fun studentPage(studentId: Long, exam: ExamKind?, number: Int?, difficulty: TaskDifficulty?, topicId: Long?, page: Int, size: Int): BankTaskPageDto {
        val data = pageData(exam, number, difficulty, topicId, page, size, true)
        val ids = data.rows.map { it[BankTasks.id].value }
        val attempts = if (ids.isEmpty()) emptyMap() else dbQuery {
            BankAttempts.selectAll().where { (BankAttempts.studentId eq studentId) and (BankAttempts.taskId inList ids) }
                .orderBy(BankAttempts.id).groupBy { it[BankAttempts.taskId].value }
        }
        return BankTaskPageDto(data.rows.map { row ->
            val own = attempts[row[BankTasks.id].value].orEmpty()
            toDto(row, data.topics, own.size, own.lastOrNull()?.get(BankAttempts.isCorrect))
        }, data.total, page, size)
    }

    suspend fun task(id: Long, studentId: Long): BankTaskDetailsDto? {
        val data = dbQuery {
            val row = BankTasks.selectAll().where { (BankTasks.id eq id) and (BankTasks.active eq true) and (BankTasks.visibility eq BankVisibility.PRACTICE) }.singleOrNull()
                ?: return@dbQuery null
            val topics = Topics.selectAll().associate { it[Topics.id].value to it[Topics.name] }
            val attempts = BankAttempts.selectAll().where { (BankAttempts.taskId eq id) and (BankAttempts.studentId eq studentId) }
                .orderBy(BankAttempts.id, SortOrder.DESC).toList()
            Triple(row, topics, attempts)
        } ?: return null
        val task = toDto(data.first, data.second, data.third.size, data.third.firstOrNull()?.get(BankAttempts.isCorrect))
        return BankTaskDetailsDto(task, data.third.map { toAttemptDto(it, data.first[BankTasks.correctAnswer]) })
    }

    suspend fun adminTask(id: Long): BankTaskFullDto? {
        val data = dbQuery {
            val row = BankTasks.selectAll().where { (BankTasks.id eq id) and (BankTasks.active eq true) }.singleOrNull()
                ?: return@dbQuery null
            row to Topics.selectAll().associate { it[Topics.id].value to it[Topics.name] }
        } ?: return null
        return BankTaskFullDto(toDto(data.first, data.second), data.first[BankTasks.correctAnswer])
    }

    suspend fun controlOptions(query: String): List<BankTaskOptionDto> = dbQuery {
        val term = query.trim().take(100)
        val base = (BankTasks.active eq true) and (BankTasks.visibility eq BankVisibility.CONTROL_ONLY)
        val condition = if (term.isBlank()) base else {
            val search = BankTasks.text like "%$term%"
            base and (term.toLongOrNull()?.let { search or (BankTasks.id eq it) } ?: search)
        }
        val topics = Topics.selectAll().associate { it[Topics.id].value to it[Topics.name] }
        BankTasks.selectAll().where { condition }.orderBy(BankTasks.id, SortOrder.DESC).limit(20).map { row ->
            BankTaskOptionDto(
                id = row[BankTasks.id].value,
                exam = row[BankTasks.exam].name,
                taskNumber = row[BankTasks.taskNumber],
                difficulty = row[BankTasks.difficulty].name,
                topicName = row[BankTasks.topicId]?.value?.let(topics::get),
                text = row[BankTasks.text].take(180),
            )
        }
    }

    suspend fun submit(id: Long, studentId: Long, answer: String): BankAttemptDto? = dbQuery {
        val task = BankTasks.selectAll().where { (BankTasks.id eq id) and (BankTasks.active eq true) and (BankTasks.visibility eq BankVisibility.PRACTICE) }.singleOrNull()
            ?: return@dbQuery null
        if (answer.isBlank() || answer.length > 20_000) throw IllegalArgumentException("Введите ответ до 20 000 символов")
        if (BankAttempts.selectAll().where {
            (BankAttempts.taskId eq id) and (BankAttempts.studentId eq studentId)
        }.count() >= 100) throw IllegalArgumentException("Лимит попыток для этой задачи исчерпан")
        val correct = when (task[BankTasks.type]) {
            QuestionType.MULTIPLE_CHOICE -> {
                val selected = answer.split(',').map { it.trim().toIntOrNull() }
                selected.isNotEmpty() && selected.all { it != null } &&
                    selected.filterNotNull().sorted() == task[BankTasks.correctAnswer].split(',').mapNotNull { it.trim().toIntOrNull() }.sorted()
            }
            else -> answer.trim().replace(Regex("\\s+"), " ").equals(task[BankTasks.correctAnswer].trim().replace(Regex("\\s+"), " "), ignoreCase = true)
        }
        val submittedAt = LocalDateTime.now()
        val attemptId = BankAttempts.insertAndGetId {
            it[taskId] = id
            it[this.studentId] = studentId
            it[this.answer] = answer.trim()
            it[isCorrect] = correct
            it[correctAnswerSnapshot] = task[BankTasks.correctAnswer]
            it[this.submittedAt] = submittedAt
        }.value
        BankAttemptDto(attemptId, id, answer.trim(), correct, task[BankTasks.correctAnswer], submittedAt.format(dateFormat))
    }

    private fun toAttemptDto(row: ResultRow, correct: String) = BankAttemptDto(
        row[BankAttempts.id].value,
        row[BankAttempts.taskId].value,
        row[BankAttempts.answer],
        row[BankAttempts.isCorrect],
        row[BankAttempts.correctAnswerSnapshot].ifBlank { correct },
        row[BankAttempts.submittedAt].format(dateFormat),
    )
}
