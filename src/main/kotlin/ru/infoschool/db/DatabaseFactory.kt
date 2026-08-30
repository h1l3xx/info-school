package ru.infoschool.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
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
                Submissions, SubmissionAnswers,
            )
        }
    }
}

/** Все обращения к БД выполняются в IO-пуле, чтобы не блокировать корутины Ktor. */
suspend fun <T> dbQuery(block: () -> T): T =
    newSuspendedTransaction(Dispatchers.IO) { block() }
