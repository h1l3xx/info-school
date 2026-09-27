package ru.infoschool.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.sql.transactions.transaction
import ru.infoschool.config.DatabaseConfig

object DatabaseFactory {
    fun init(config: DatabaseConfig) {
        val hikari = HikariConfig().apply {
            jdbcUrl = config.url
            username = config.user
            password = config.password
            maximumPoolSize = config.maxPoolSize
            isAutoCommit = false
            transactionIsolation = "TRANSACTION_REPEATABLE_READ"
            poolName = "infoschool-pool"
        }
        Database.connect(HikariDataSource(hikari))
        transaction {
            SchemaUtils.createMissingTablesAndColumns(
                Users, ParentStudents, CuratorStudents, Courses, CourseEnrollments,
                Lectures, Topics, Homeworks, HomeworkQuestions, HomeworkAssignments,
                Submissions, SubmissionAnswers, SubmissionDrafts, SubmissionAttachments,
            )
            // Для старых установок заполняем добавленный бизнес-номер ДЗ внутри курса.
            Homeworks.selectAll()
                .groupBy { it[Homeworks.courseId].value }
                .values
                .forEach { rows ->
                    val used = rows.mapNotNull { it[Homeworks.number] }.toMutableSet()
                    var candidate = 1
                    rows.sortedBy { it[Homeworks.id].value }.forEach { row ->
                        if (row[Homeworks.number] == null) {
                            while (candidate in used) candidate++
                            val assigned = candidate++
                            Homeworks.update({ Homeworks.id eq row[Homeworks.id].value }) {
                                it[Homeworks.number] = assigned
                            }
                            used += assigned
                        }
                    }
                }

            // Старые полностью автоматические решения могли оставаться в SUBMITTED,
            // хотя участие куратора для них не требуется. Миграция идемпотентна.
            val questionTypesBySubmission = (SubmissionAnswers innerJoin HomeworkQuestions)
                .selectAll()
                .groupBy { it[SubmissionAnswers.submissionId].value }
                .mapValues { (_, rows) -> rows.map { it[HomeworkQuestions.type] } }
            Submissions.selectAll()
                .where { Submissions.status inList listOf(SubmissionStatus.SUBMITTED, SubmissionStatus.IN_REVIEW) }
                .filter { row ->
                    questionTypesBySubmission[row[Submissions.id].value]
                        ?.let { types -> types.isNotEmpty() && types.none { it == QuestionType.TEXT_OPEN } } == true
                }
                .forEach { row ->
                    Submissions.update({ Submissions.id eq row[Submissions.id] }) {
                        it[status] = SubmissionStatus.GRADED
                        it[grade] = row[Submissions.autoScore]
                        it[gradedAt] = row[Submissions.submittedAt]
                    }
                }
        }
    }
}

/** Все обращения к БД выполняются в IO-пуле, чтобы не блокировать корутины Ktor. */
suspend fun <T> dbQuery(block: () -> T): T =
    newSuspendedTransaction(Dispatchers.IO) { block() }
