package ru.infoschool.services

import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.transactions.TransactionManager
import ru.infoschool.config.JwtConfig
import ru.infoschool.db.*
import ru.infoschool.models.*
import ru.infoschool.routes.statisticsRoutes
import ru.infoschool.routes.topicRoutes
import ru.infoschool.security.JwtService
import ru.infoschool.storage.HomeworkStorage
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.*

class StatisticsServiceTest {
    private val time = LocalDateTime.of(2026, 9, 28, 10, 0)
    private val detailed = StatisticsService(TopicService())
    private val summary = StatsService()
    private var admin = 0L
    private var curator = 0L
    private var student = 0L
    private var course = 0L

    @BeforeTest
    fun setUp() {
        val database = Database.connect(
            "jdbc:h2:mem:statistics-regression-only;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            driver = "org.h2.Driver",
        )
        TransactionManager.defaultDatabase = database
        transaction(database) {
            SchemaUtils.drop(
                ControlAttachments, ControlAnswers, ControlSessions, SubmissionAttachments, SubmissionDrafts,
                SubmissionAnswers, Submissions, HomeworkAssignments, HomeworkSolutionVideos,
                HomeworkQuestions, Homeworks, Topics, Lectures,
                CourseEnrollments, Courses, CuratorStudents, ParentStudents, Users,
            )
            SchemaUtils.create(
                Users, ParentStudents, CuratorStudents, Courses, CourseEnrollments, Lectures,
                Topics, Homeworks, HomeworkQuestions, HomeworkSolutionVideos, HomeworkAssignments, Submissions,
                SubmissionAnswers, SubmissionDrafts, SubmissionAttachments, ControlSessions, ControlAnswers, ControlAttachments,
            )
            admin = addUser(Role.ADMIN)
            curator = addUser(Role.CURATOR)
            student = addUser(Role.STUDENT)
            course = Courses.insertAndGetId {
                it[title] = "Audit course"
                it[description] = ""
                it[createdBy] = admin
                it[createdAt] = time
            }.value
        }
    }


    private val homeworkService = HomeworkService(object : HomeworkStorage {
        override val submissionsBucket = "submissions"
        override val homeworksBucket = "homeworks"
        override suspend fun presignedGetUrl(bucket: String, key: String) = "https://test.invalid/" + key
    })

    @Test
    fun mixed_and_open_questions_use_full_historical_maximum() = runBlocking {
        val topic = addTopic("Mixed")
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1, QuestionType.TEXT_OPEN to 3), topic)),
            SubmissionStatus.GRADED, 1, setOf(0), mapOf(1 to 0))
        val stats = detailed.getStudentStatistics(student)
        assertEquals(25.0, stats.trialHistory.single().score)
        assertEquals(25.0, stats.correctAnswersRate)
        assertEquals(25.0, stats.topicStats.single().averageScore)
        assertEquals(25.0, detailed.getAggregatedStatistics().averageTrialScore)
        assertEquals(25.0, summary.studentStats(student)!!.averageGrade)
    }

    @Test
    fun entirely_open_homework_has_a_real_percentage() = runBlocking {
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_OPEN to 2), addTopic("Open"))),
            SubmissionStatus.GRADED, 2, curatorScores = mapOf(0 to 2))
        val stats = detailed.getStudentStatistics(student)
        assertEquals(100.0, stats.averageTrialScore)
        assertEquals(100.0, stats.correctAnswersRate)
        assertNull(stats.weakestTopic)
        assertNull(stats.strongestTopic)
    }

    @Test
    fun ungraded_return_is_missing_evidence_not_zero_or_NaN() = runBlocking {
        val assignment = addAssignment(addHomework(listOf(QuestionType.TEXT_OPEN to 2), addTopic("Open")))
        val submission = addSubmission(assignment, SubmissionStatus.SUBMITTED, null)
        assertTrue(homeworkService.review(submission, curator, ReviewRequest(status = "RETURNED")))
        val stats = detailed.getStudentStatistics(student)
        assertNull(stats.averageTrialScore)
        assertNull(stats.correctAnswersRate)
        assertNull(stats.topicStats.single().averageScore)
        assertNull(stats.topicStats.single().correctRate)
        assertEquals(100.0, stats.completionRate)
        assertEquals(1, stats.returnedAssignments)
        Json.encodeToString(stats)
        Json.encodeToString(detailed.getAggregatedStatistics())
        Unit
    }

    @Test
    fun pending_mixed_homework_counts_checked_answers_without_faking_a_final_result() = runBlocking {
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 2, QuestionType.TEXT_OPEN to 3))),
            SubmissionStatus.IN_REVIEW, null, setOf(0))
        val stats = detailed.getStudentStatistics(student)
        assertNull(stats.averageTrialScore)
        assertEquals(100.0, stats.correctAnswersRate)
        assertEquals(1, stats.evaluatedAnswers)
        assertEquals(1, stats.pendingAssignments)
        assertEquals(100.0, stats.completionRate)
    }

    @Test
    fun normalised_means_match_across_detailed_summary_and_system_statistics() = runBlocking {
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))), SubmissionStatus.GRADED, 1, setOf(0))
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 100))), SubmissionStatus.GRADED, 100, setOf(0))
        assertEquals(100.0, summary.studentStats(student)!!.averageGrade)
        assertEquals(100.0, summary.systemStats().averageGrade)
        assertEquals(100.0, detailed.getStudentStatistics(student).averageTrialScore)
        assertEquals(100.0, detailed.getAggregatedStatistics().averageTrialScore)
    }

    @Test
    fun aggregate_weights_assignments_not_homework_groups() = runBlocking {
        val popular = addHomework(listOf(QuestionType.TEXT_AUTO to 1))
        listOf(student, transaction { addUser(Role.STUDENT) }, transaction { addUser(Role.STUDENT) })
            .forEach { sid -> addSubmission(addAssignment(popular, sid), SubmissionStatus.GRADED, 1, setOf(0)) }
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))), SubmissionStatus.GRADED, 0)
        val stats = detailed.getAggregatedStatistics()
        assertEquals(75.0, stats.averageTrialScore)
        assertEquals(2, stats.trialHistory.size)
        assertEquals(3, stats.trialHistory.first { it.id == popular }.assessedAssignments)
        assertEquals(75.0, summary.systemStats().averageGrade)
    }

    @Test
    fun scores_keep_precision_until_display() = runBlocking {
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1, QuestionType.TEXT_AUTO to 2))),
            SubmissionStatus.GRADED, 1, setOf(0))
        val stats = detailed.getStudentStatistics(student)
        assertEquals(100.0 / 3, stats.trialHistory.single().score, 0.000001)
        assertEquals(stats.trialHistory.single().score, stats.averageTrialScore)
    }

    @Test
    fun first_result_stays_fixed_and_learning_correction_does_not_create_a_grade() = runBlocking {
        val topic = addTopic("Initial")
        val assignment = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 2), topic))
        addSubmission(assignment, SubmissionStatus.RETURNED, 0)
        addSubmission(assignment, SubmissionStatus.CORRECTED, 2, setOf(0), correction = true)
        val stats = detailed.getStudentStatistics(student)
        assertEquals(0.0, stats.averageTrialScore)
        assertEquals(0, stats.gradedAssignments)
        assertEquals(0, stats.returnedAssignments)
        assertEquals(0L, summary.studentStats(student)!!.gradedHomeworks)
        assertEquals(0.0, summary.studentStats(student)!!.averageGrade)
        assertEquals(0.0, summary.systemStats().averageGrade)
        assertEquals(0.0, detailed.getStudentStatistics(student, topic).averageTrialScore)
        assertEquals(0.0, detailed.getAggregatedStatistics(topic).averageTrialScore)
        assertEquals(2L, summary.systemStats().totalSubmissions)
    }

    @Test
    fun pending_correction_is_not_counted_as_currently_graded() = runBlocking {
        val assignment = addAssignment(addHomework(listOf(QuestionType.TEXT_OPEN to 3)))
        addSubmission(assignment, SubmissionStatus.RETURNED, 1, curatorScores = mapOf(0 to 1))
        addSubmission(assignment, SubmissionStatus.SUBMITTED, null, correction = true)
        val stats = detailed.getStudentStatistics(student)
        assertEquals(100.0 / 3, stats.averageTrialScore!!, 0.000001)
        assertEquals(1, stats.pendingAssignments)
        assertEquals(0L, summary.studentStats(student)!!.gradedHomeworks)
    }

    @Test
    fun current_homework_edit_cannot_change_old_scores_or_assignment_maximum() = runBlocking {
        val homework = addHomework(listOf(QuestionType.TEXT_AUTO to 2))
        addSubmission(addAssignment(homework), SubmissionStatus.GRADED, 2, setOf(0))
        transaction {
            HomeworkQuestions.update({ HomeworkQuestions.homeworkId eq homework }) { it[active] = false }
            HomeworkQuestions.insertAndGetId {
                it[homeworkId] = homework
                it[position] = 0
                it[type] = QuestionType.TEXT_AUTO
                it[text] = "New revision"
                it[points] = 100
                it[revision] = 2
            }
        }
        assertEquals(100.0, detailed.getStudentStatistics(student).averageTrialScore)
        assertEquals(2, homeworkService.assignmentsOfStudent(student).single().maxScore)
    }

    @Test
    fun future_assignments_and_personal_extensions_do_not_reduce_due_completion() = runBlocking {
        val submitted = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        addSubmission(submitted, SubmissionStatus.GRADED, 1, setOf(0))
        val extended = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        val expired = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        val future = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        transaction {
            val old = time.minusDays(1)
            Homeworks.update({ Homeworks.id inList listOf(
                HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq submitted }.single()[HomeworkAssignments.homeworkId].value,
                HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq extended }.single()[HomeworkAssignments.homeworkId].value,
                HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq expired }.single()[HomeworkAssignments.homeworkId].value
            ) }) { it[dueDate] = old }
            HomeworkAssignments.update({ HomeworkAssignments.id eq submitted }) { it[dueDateOverride] = time }
            HomeworkAssignments.update({ HomeworkAssignments.id eq extended }) { it[dueDateOverride] = time.plusDays(1) }
            HomeworkAssignments.update({ HomeworkAssignments.id eq future }) { it[dueDateOverride] = time.plusDays(1) }
        }
        val snapshot = dbQuery { loadStatisticsSnapshot(student, now = time) }
        assertEquals(25.0, snapshot.completionRate)
        assertEquals(50.0, snapshot.dueCompletionRate)
        assertEquals(50.0, snapshot.onTimeRate)
        assertEquals(1, snapshot.overdueCount)
        assertEquals(2, snapshot.due.size)
    }

    @Test
    fun unthemed_assignments_remain_in_overall_results() = runBlocking {
        addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))), SubmissionStatus.GRADED, 1, setOf(0))
        val stats = detailed.getStudentStatistics(student)
        assertEquals(1, stats.unthemedAssignments)
        assertEquals(100.0, stats.averageTrialScore)
        assertTrue(stats.topicStats.isEmpty())
    }

    @Test
    fun period_uses_moscow_calendar_days_and_keeps_first_attempt_global() = runBlocking {
        val first = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))),
            SubmissionStatus.GRADED, 1, setOf(0))
        val last = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))),
            SubmissionStatus.GRADED, 0)
        val outside = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1))),
            SubmissionStatus.GRADED, 1, setOf(0))
        val olderAssignment = addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        val older = addSubmission(olderAssignment, SubmissionStatus.GRADED, 1, setOf(0))
        val correction = addSubmission(olderAssignment, SubmissionStatus.CORRECTED, null, correction = true)
        transaction {
            Submissions.update({ Submissions.id eq first }) { it[Submissions.submittedAt] = LocalDateTime.of(2026, 10, 14, 21, 0) }
            Submissions.update({ Submissions.id eq last }) { it[Submissions.submittedAt] = LocalDateTime.of(2026, 11, 15, 20, 59) }
            Submissions.update({ Submissions.id eq outside }) { it[Submissions.submittedAt] = LocalDateTime.of(2026, 11, 15, 21, 0) }
            Submissions.update({ Submissions.id eq older }) { it[Submissions.submittedAt] = LocalDateTime.of(2026, 10, 14, 20, 59) }
            Submissions.update({ Submissions.id eq correction }) { it[Submissions.submittedAt] = LocalDateTime.of(2026, 10, 15, 9, 0) }
        }
        val period = detailed.getPeriodStatistics(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 11, 15))
        assertEquals(3, period.totalSubmissions)
        assertEquals(2, period.firstSubmissions)
        assertEquals(2, period.assessedFirstSubmissions)
        assertEquals(1, period.activeStudents)
        assertEquals(50.0, period.averageTrialScore)
        assertEquals(2, period.trialHistory.size)
    }

    @Test
    fun empty_statistics_and_unattempted_topics_have_null_scores() = runBlocking {
        val a = addTopic("Unattempted")
        addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1), a))
        val stats = detailed.getStudentStatistics(student)
        assertNull(stats.averageTrialScore)
        assertNull(stats.correctAnswersRate)
        assertNull(stats.topicStats.single().correctRate)
        assertNull(stats.weakestTopic)
        assertNull(stats.strongestTopic)
        assertNull(stats.dueCompletionRate)
        assertEquals(0.0, stats.completionRate)
        Json.encodeToString(stats)
        Unit
    }

    @Test
    fun topic_ranking_requires_sufficient_distinct_evidence_and_excludes_no_data() = runBlocking {
        val good = addTopic("Good")
        val weak = addTopic("Weak")
        val empty = addTopic("No data")
        val questions = List(3) { QuestionType.TEXT_AUTO to 1 }
        addSubmission(addAssignment(addHomework(questions, good)), SubmissionStatus.GRADED, 3, setOf(0, 1, 2))
        addSubmission(addAssignment(addHomework(questions, weak)), SubmissionStatus.GRADED, 0)
        addAssignment(addHomework(questions, empty))
        val stats = detailed.getStudentStatistics(student)
        assertEquals(good, stats.strongestTopic!!.topic.id)
        assertEquals(weak, stats.weakestTopic!!.topic.id)
        assertNull(stats.topicStats.first { it.topic.id == empty }.correctRate)
        assertEquals(100.0, detailed.getStudentStatistics(student, good).averageTrialScore)
        assertTrue(detailed.getStudentStatistics(student, good).topicStats.isEmpty())
    }

    @Test
    fun equal_topic_results_are_not_labelled_strong_and_weak() = runBlocking {
        for (name in listOf("A", "B")) {
            addSubmission(addAssignment(addHomework(List(3) { QuestionType.TEXT_AUTO to 1 }, addTopic(name))),
                SubmissionStatus.GRADED, 3, setOf(0, 1, 2))
        }
        val stats = detailed.getStudentStatistics(student)
        assertNull(stats.strongestTopic)
        assertNull(stats.weakestTopic)
    }

    @Test
    fun review_derives_grade_from_all_answers_and_rejects_forged_totals() = runBlocking {
        val submission = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 2, QuestionType.TEXT_OPEN to 3))),
            SubmissionStatus.SUBMITTED, null, setOf(0))
        val openId = transaction { (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
            .where { SubmissionAnswers.submissionId eq submission }.first { it[HomeworkQuestions.type] == QuestionType.TEXT_OPEN }[HomeworkQuestions.id].value }
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("GRADED", grade = 999)))
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("GRADED", grade = -5)))
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("GRADED")))
        assertTrue(homeworkService.review(submission, curator, ReviewRequest("GRADED",
            questionReviews = listOf(QuestionReview(openId, 1)))))
        assertEquals(3, homeworkService.submissionDetails(submission, true)!!.submission.grade)
        assertEquals(60.0, detailed.getStudentStatistics(student).averageTrialScore)
    }

    @Test
    fun review_validation_is_atomic_and_checks_membership_type_duplicates_and_bounds() = runBlocking {
        val homework = addHomework(listOf(QuestionType.TEXT_AUTO to 1, QuestionType.TEXT_OPEN to 3))
        val submission = addSubmission(addAssignment(homework), SubmissionStatus.SUBMITTED, null)
        val answers = homeworkService.submissionDetails(submission, true)!!.answers
        val openId = answers.first { it.questionType == "TEXT_OPEN" }.questionId
        val autoId = answers.first { it.questionType == "TEXT_AUTO" }.questionId
        val foreignHomework = addHomework(listOf(QuestionType.TEXT_OPEN to 3))
        val foreignId = transaction { HomeworkQuestions.selectAll().where { HomeworkQuestions.homeworkId eq foreignHomework }.single()[HomeworkQuestions.id].value }
        for (reviews in listOf(
            listOf(QuestionReview(openId, 2), QuestionReview(foreignId, 1)),
            listOf(QuestionReview(openId, 2), QuestionReview(autoId, 1)),
            listOf(QuestionReview(openId, 2), QuestionReview(openId, 1)),
            listOf(QuestionReview(openId, 4)),
            listOf(QuestionReview(openId, -1)),
        )) {
            assertFalse(homeworkService.review(submission, curator, ReviewRequest("RETURNED", questionReviews = reviews)))
            assertNull(homeworkService.submissionDetails(submission, true)!!.answers.first { it.questionId == openId }.curatorScore)
        }
        assertFalse(homeworkService.review(submission, admin, ReviewRequest("RETURNED")))
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("SUBMITTED")))
        assertTrue(homeworkService.review(submission, curator, ReviewRequest("RETURNED", questionReviews = listOf(QuestionReview(openId, null)))))
        assertNull(homeworkService.submissionDetails(submission, true)!!.submission.grade)
    }

    @Test
    fun target_score_range_and_explicit_clear_preserve_unrelated_updates() = runBlocking {
        val users = UserService()
        assertFailsWith<IllegalArgumentException> { users.update(student, UpdateUserRequest(targetScore = 101)) }
        assertFailsWith<IllegalArgumentException> { users.update(student, UpdateUserRequest(targetScore = -1)) }
        assertTrue(users.update(student, UpdateUserRequest(targetScore = 0)))
        assertEquals(0, users.findById(student)!!.targetScore)
        assertTrue(users.update(student, UpdateUserRequest(fullName = "Renamed")))
        assertEquals(0, users.findById(student)!!.targetScore)
        assertTrue(users.update(student, UpdateUserRequest(clearTargetScore = true)))
        assertNull(users.findById(student)!!.targetScore)
    }

    @Test
    fun routes_enforce_roles_relationships_and_parameter_validation() = testApplication {
        environment { config = MapApplicationConfig() }
        val jwtService = JwtService(JwtConfig("statistics-tests-only", "test", "test", "test", 10, 1))
        val parent = transaction { addUser(Role.PARENT) }
        val stranger = transaction { addUser(Role.STUDENT) }
        val strangerCurator = transaction { addUser(Role.CURATOR) }
        application {
            install(ContentNegotiation) { json() }
            install(Authentication) {
                jwt("jwt") {
                    verifier(jwtService.verifier)
                    validate { JWTPrincipal(it.payload) }
                }
            }
            routing { route("/api") { authenticate("jwt") {
                statisticsRoutes(detailed, UserService())
                topicRoutes(TopicService())
            } } }
        }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/statistics/aggregated").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/statistics/period?from=2026-10-15&to=2026-11-15").status)
        for ((id, role) in listOf(stranger to Role.STUDENT, parent to Role.PARENT, strangerCurator to Role.CURATOR)) {
            val token = jwtService.issueAccessToken(id, role)
            assertEquals(HttpStatusCode.Forbidden, client.get("/api/statistics/student/" + student) { bearerAuth(token) }.status)
            assertEquals(HttpStatusCode.Forbidden, client.get("/api/statistics/aggregated") { bearerAuth(token) }.status)
            assertEquals(HttpStatusCode.Forbidden, client.get("/api/statistics/period?from=2026-10-15&to=2026-11-15") { bearerAuth(token) }.status)
            assertEquals(if (role == Role.STUDENT) HttpStatusCode.OK else HttpStatusCode.Forbidden,
                client.get("/api/statistics/my") { bearerAuth(token) }.status)
            assertEquals(HttpStatusCode.Forbidden, client.post("/api/admin/topics") {
                bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"name":"Forbidden"}""")
            }.status)
            for (method in listOf(HttpMethod.Put, HttpMethod.Delete)) {
                assertEquals(HttpStatusCode.Forbidden, client.request("/api/admin/topics/1") {
                    this.method = method; bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"name":"Forbidden"}""")
                }.status)
            }
        }
        transaction { ParentStudents.insert { it[parentId] = parent; it[studentId] = student } }
        assertEquals(HttpStatusCode.OK, client.get("/api/statistics/student/" + student) { bearerAuth(jwtService.issueAccessToken(parent, Role.PARENT)) }.status)
        transaction { CuratorStudents.insert { it[curatorId] = curator; it[studentId] = student } }
        assertEquals(HttpStatusCode.OK, client.get("/api/statistics/student/" + student) { bearerAuth(jwtService.issueAccessToken(curator, Role.CURATOR)) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/statistics/student/" + student) { bearerAuth(jwtService.issueAccessToken(student, Role.STUDENT)) }.status)
        val adminToken = jwtService.issueAccessToken(admin, Role.ADMIN)
        assertEquals(HttpStatusCode.OK, client.get("/api/statistics/aggregated") { bearerAuth(adminToken) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/statistics/period?from=2026-10-15&to=2026-11-15") { bearerAuth(adminToken) }.status)
        for (dates in listOf("from=invalid&to=2026-11-15", "from=2026-11-16&to=2026-11-15", "from=2026-10-15")) {
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/statistics/period?$dates") { bearerAuth(adminToken) }.status)
        }
        assertEquals(HttpStatusCode.NotFound, client.get("/api/statistics/student/999999") { bearerAuth(adminToken) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/statistics/student/" + admin) { bearerAuth(adminToken) }.status)
        for (topic in listOf("abc", "-1", "0", "")) {
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/statistics/aggregated?topicId=" + topic) { bearerAuth(adminToken) }.status)
            assertEquals(HttpStatusCode.BadRequest, client.get("/api/statistics/my?topicId=" + topic) { bearerAuth(jwtService.issueAccessToken(student, Role.STUDENT)) }.status)
        }
        assertEquals(HttpStatusCode.Created, client.post("/api/admin/topics") {
            bearerAuth(adminToken); contentType(ContentType.Application.Json); setBody("""{"name":"Allowed"}""")
        }.status)
    }

    @Test
    fun curator_with_assigned_homework_can_read_the_students_statistics() = runBlocking {
        addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 1)))
        assertTrue(UserService().isCuratorOf(curator, student))
        assertFalse(UserService().isCuratorOf(admin, student))
    }

    @Test
    fun missing_historical_answers_and_unchecked_auto_answers_do_not_fake_a_final_result() = runBlocking {
        val submission = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_AUTO to 2, QuestionType.TEXT_OPEN to 3))),
            SubmissionStatus.GRADED, 2, setOf(0), mapOf(1 to 0))
        transaction {
            val openId = HomeworkQuestions.selectAll().first { it[HomeworkQuestions.type] == QuestionType.TEXT_OPEN }[HomeworkQuestions.id].value
            SubmissionAnswers.deleteWhere { SubmissionAnswers.questionId eq openId }
        }
        assertNull(detailed.getStudentStatistics(student).averageTrialScore)
        assertEquals(5, homeworkService.assignmentsOfStudent(student).single().maxScore)
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("GRADED")))
        transaction { SubmissionAnswers.update({ SubmissionAnswers.submissionId eq submission }) { it[isCorrect] = null } }
        assertNull(detailed.getStudentStatistics(student).correctAnswersRate)
    }

    @Test
    fun legacy_partial_total_is_discarded_on_return_instead_of_faking_zero() = runBlocking {
        val submission = addSubmission(addAssignment(addHomework(listOf(QuestionType.TEXT_OPEN to 3))), SubmissionStatus.SUBMITTED, null)
        assertFalse(homeworkService.review(submission, curator, ReviewRequest("RETURNED", grade = 999)))
        assertTrue(homeworkService.review(submission, curator, ReviewRequest("RETURNED", grade = 0)))
        assertNull(homeworkService.submissionDetails(submission, true)!!.submission.grade)
        assertNull(detailed.getStudentStatistics(student).averageTrialScore)
    }

    private fun addUser(role: Role): Long = Users.insertAndGetId {
        val email = "${role.name}-${System.nanoTime()}@audit.invalid"
        it[Users.email] = email
        it[passwordHash] = "unused"
        it[fullName] = email
        it[Users.role] = role
        it[createdAt] = time
    }.value

    private fun addTopic(name: String): Long = transaction {
        Topics.insertAndGetId {
            it[Topics.name] = name
            it[description] = ""
            it[createdAt] = time
        }.value
    }

    private fun addHomework(types: List<Pair<QuestionType, Int>>, topic: Long? = null): Long = transaction {
        val id = Homeworks.insertAndGetId {
            it[courseId] = course
            it[title] = "Audit homework"
            it[description] = ""
            it[topicId] = topic
            it[createdBy] = admin
            it[createdAt] = time
        }.value
        types.forEachIndexed { index, (type, points) ->
            HomeworkQuestions.insertAndGetId {
                it[homeworkId] = id
                it[position] = index
                it[HomeworkQuestions.type] = type
                it[text] = "Question $index"
                it[HomeworkQuestions.points] = points
            }
        }
        id
    }

    private fun addAssignment(homework: Long, sid: Long = student): Long = transaction {
        HomeworkAssignments.insertAndGetId {
            it[homeworkId] = homework
            it[studentId] = sid
            it[curatorId] = curator
            it[assignedAt] = time
        }.value
    }

    private fun addSubmission(
        assignment: Long,
        status: SubmissionStatus,
        grade: Int?,
        correct: Set<Int> = emptySet(),
        curatorScores: Map<Int, Int> = emptyMap(),
        correction: Boolean = false,
    ): Long = transaction {
        val homework = HomeworkAssignments.selectAll().where { HomeworkAssignments.id eq assignment }
            .single()[HomeworkAssignments.homeworkId].value
        val questions = HomeworkQuestions.selectAll().where { HomeworkQuestions.homeworkId eq homework }
            .orderBy(HomeworkQuestions.position, SortOrder.ASC).toList()
        val automatic = questions.filter { it[HomeworkQuestions.type] != QuestionType.TEXT_OPEN }
        val autoMax = automatic.sumOf { it[HomeworkQuestions.points] }
        val autoScore = questions.mapIndexed { index, q ->
            if (index in correct && q[HomeworkQuestions.type] != QuestionType.TEXT_OPEN) q[HomeworkQuestions.points] else 0
        }.sum()
        val id = Submissions.insertAndGetId {
            it[assignmentId] = assignment
            it[Submissions.status] = status
            it[Submissions.grade] = grade
            it[Submissions.autoScore] = autoScore
            it[autoMaxScore] = autoMax
            it[isCorrection] = correction
            it[submittedAt] = time
        }.value
        questions.forEachIndexed { index, question ->
            SubmissionAnswers.insertAndGetId {
                it[submissionId] = id
                it[questionId] = question[HomeworkQuestions.id]
                it[answer] = "audit"
                val isOpen = question[HomeworkQuestions.type] == QuestionType.TEXT_OPEN
                it[isCorrect] = if (isOpen) null else index in correct
                it[score] = if (!isOpen && index in correct) question[HomeworkQuestions.points] else 0
                it[curatorScore] = curatorScores[index]
            }
        }
        id
    }
}
