package ru.infoschool.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.transactions.TransactionManager
import ru.infoschool.config.DatabaseConfig

object DatabaseFactory {
    private lateinit var dataSource: HikariDataSource
    private lateinit var readinessDataSource: HikariDataSource

    suspend fun isReady(): Boolean = withContext(Dispatchers.IO) {
        readinessDataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.queryTimeout = 2
                statement.executeQuery("SELECT 1").use { it.next() && it.getInt(1) == 1 }
            }
        }
    }

    fun close() {
        readinessDataSource.close()
        dataSource.close()
    }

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
        // A dedicated one-connection pool keeps readiness timeouts from shortening
        // normal application queries, migrations or file-upload transactions.
        readinessDataSource = HikariDataSource(HikariConfig().apply {
            jdbcUrl = config.url
            username = config.user
            password = config.password
            maximumPoolSize = 1
            minimumIdle = 0
            initializationFailTimeout = -1
            isReadOnly = true
            connectionTimeout = 1_000
            validationTimeout = 500
            poolName = "infoschool-readiness"
            if (config.url.startsWith("jdbc:postgresql:")) {
                addDataSourceProperty("connectTimeout", "1")
                addDataSourceProperty("socketTimeout", "1")
            }
        })
        dataSource = HikariDataSource(hikari)
        Database.connect(dataSource)
        transaction {
            SchemaUtils.createMissingTablesAndColumns(
                Users, ParentStudents, CuratorStudents, Courses, CourseEnrollments,
                Lectures, Topics, Homeworks, HomeworkQuestions, HomeworkSolutionVideos, HomeworkAssignments,
                Submissions, SubmissionAnswers, SubmissionDrafts, SubmissionAttachments,
                ControlSessions, ControlAnswers, ControlAttachments,
                BankTasks, BankAttempts,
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
    newSuspendedTransaction(Dispatchers.IO, db = TransactionManager.defaultDatabase) { block() }
