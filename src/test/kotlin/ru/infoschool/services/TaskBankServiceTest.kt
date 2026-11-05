package ru.infoschool.services

import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction
import ru.infoschool.db.BankAttempts
import ru.infoschool.db.BankTasks
import ru.infoschool.db.Courses
import ru.infoschool.db.Homeworks
import ru.infoschool.db.HomeworkQuestions
import ru.infoschool.db.ExamKind
import ru.infoschool.db.Role
import ru.infoschool.db.TaskDifficulty
import ru.infoschool.db.Topics
import ru.infoschool.db.Users
import ru.infoschool.models.BankTaskRequest
import ru.infoschool.storage.HomeworkStorage
import java.time.LocalDateTime
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskBankServiceTest {
    private lateinit var service: TaskBankService
    private var adminId = 0L
    private var studentId = 0L

    @BeforeTest
    fun setUp() {
        val database = Database.connect(
            "jdbc:h2:mem:bank-${System.nanoTime()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            driver = "org.h2.Driver",
        )
        TransactionManager.defaultDatabase = database
        transaction(database) {
            SchemaUtils.create(Users, Topics, Courses, Homeworks, HomeworkQuestions, BankTasks, BankAttempts)
            fun user(email: String, role: Role) = Users.insertAndGetId {
                it[Users.email] = email
                it[passwordHash] = "hash"
                it[fullName] = email
                it[Users.role] = role
                it[active] = true
                it[createdAt] = LocalDateTime.now()
            }.value
            adminId = user("admin@bank.test", Role.ADMIN)
            studentId = user("student@bank.test", Role.STUDENT)
        }
        service = TaskBankService(object : HomeworkStorage {
            override val submissionsBucket = "submissions"
            override val homeworksBucket = "homeworks"
            override suspend fun presignedGetUrl(bucket: String, key: String): String = "https://files.test/$bucket/$key"
        })
    }

    @Test
    fun `exam range and automatic answer validation`() {
        val oge = BankTaskRequest("OGE", 17, "EASY", type = "TEXT_AUTO", text = "Задача", correctAnswer = "4")
        assertNotNull(service.validate(oge))
        assertNull(service.validate(oge.copy(taskNumber = 16)))
        val choice = oge.copy(taskNumber = 1, type = "MULTIPLE_CHOICE", options = listOf("A", "B"), correctAnswer = "0,2")
        assertNotNull(service.validate(choice))
    }

    @Test
    fun `student attempts stay attributed to the original answer after task edit`() = runBlocking {
        val request = BankTaskRequest("EGE", 24, "HARD", type = "TEXT_AUTO", text = "Сколько?", correctAnswer = "42")
        val id = service.create(request, adminId)
        assertEquals(1, service.studentPage(studentId, ExamKind.EGE, 24, TaskDifficulty.HARD, null, 1, 50).total)
        val wrong = service.submit(id, studentId, "41")!!
        assertFalse(wrong.isCorrect)
        val right = service.submit(id, studentId, "42")!!
        assertTrue(right.isCorrect)
        assertTrue(service.update(id, request.copy(correctAnswer = "43")))
        val details = service.task(id, studentId)!!
        assertEquals(listOf("42", "42"), details.attempts.map { it.correctAnswer })
        assertEquals(2, details.task.attemptCount)
        assertTrue(details.task.lastCorrect == true)
        assertTrue(service.archive(id))
        assertEquals(0, service.studentPage(studentId, ExamKind.EGE, null, null, null, 1, 50).total)
    }

    @Test
    fun `closed RNO task is searchable by admin but absent from student APIs`() = runBlocking {
        val request = BankTaskRequest("EGE", 24, "HARD", visibility = "CONTROL_ONLY", type = "TEXT_OPEN", text = "Напишите программу", correctAnswer = "")
        assertNull(service.validate(request))
        val id = service.create(request, adminId)
        assertEquals(0, service.studentPage(studentId, null, null, null, null, 1, 50).total)
        assertNull(service.task(id, studentId))
        assertNull(service.submit(id, studentId, "ответ"))
        assertEquals(id, service.controlOptions("программу").single().id)
        assertEquals("CONTROL_ONLY", service.adminTask(id)?.task?.visibility)
        assertNotNull(service.validate(request.copy(visibility = "PRACTICE")))
        Unit
    }
}
