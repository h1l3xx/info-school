package ru.infoschool.services

import org.jetbrains.exposed.sql.selectAll
import ru.infoschool.db.Topics
import ru.infoschool.db.Users
import ru.infoschool.db.dbQuery
import ru.infoschool.models.StudentStatisticsDto
import ru.infoschool.models.PeriodStatisticsDto
import ru.infoschool.models.TopicDto
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class StatisticsService(@Suppress("UNUSED_PARAMETER") topicService: TopicService) {
    private val reportingZone = ZoneId.of("Europe/Moscow")

    suspend fun getAggregatedStatistics(topicIdFilter: Long? = null): StudentStatisticsDto =
        statistics(null, topicIdFilter)

    suspend fun getStudentStatistics(studentId: Long, topicIdFilter: Long? = null): StudentStatisticsDto =
        statistics(studentId, topicIdFilter)

    suspend fun getPeriodStatistics(
        from: LocalDate,
        to: LocalDate,
        studentId: Long? = null,
        topicId: Long? = null,
    ): PeriodStatisticsDto = dbQuery {
        val start = from.atStartOfDay(reportingZone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime()
        val end = to.plusDays(1).atStartOfDay(reportingZone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime()
        val snapshot = loadStatisticsSnapshot(studentId, topicId)
        val attempts = snapshot.attempts.filter { !it.submittedAt.isBefore(start) && it.submittedAt.isBefore(end) }
        val first = snapshot.first.filterValues { !it.submittedAt.isBefore(start) && it.submittedAt.isBefore(end) }
        val studentsByAssignment = snapshot.assignments.associate { it.id to it.studentId }
        PeriodStatisticsDto(
            from = from.toString(),
            to = to.toString(),
            totalSubmissions = attempts.size,
            firstSubmissions = first.size,
            assessedFirstSubmissions = first.values.count { it.percentage != null },
            averageTrialScore = first.values.mapNotNull { it.percentage }.meanOrNull(),
            activeStudents = attempts.mapNotNull { studentsByAssignment[it.assignmentId] }.distinct().size,
            trialHistory = snapshot.history(first),
        )
    }

    private suspend fun statistics(studentId: Long?, topicId: Long?): StudentStatisticsDto = dbQuery {
        val snapshot = loadStatisticsSnapshot(studentId, topicId)
        val targetScore = studentId?.let { id ->
            Users.selectAll().where { Users.id eq id }.singleOrNull()?.get(Users.targetScore)
        }
        val topics = if (topicId == null) Topics.selectAll().orderBy(Topics.id).map {
            TopicDto(it[Topics.id].value, it[Topics.name], it[Topics.description], it[Topics.color])
        } else emptyList()
        val topicStats = snapshot.topics(topics)
        // Require 3 checked answers in each of at least two topics. Equal results
        // cannot be labelled strong and weak; unattempted topics have no score.
        val comparable = topicStats.filter { it.evaluatedAnswers >= 3 && it.correctRate != null }
        val ranked = comparable.size >= 2 && comparable.map { it.correctRate }.distinct().size > 1
        StudentStatisticsDto(
            averageTrialScore = snapshot.averagePercentage,
            completionRate = snapshot.completionRate,
            correctAnswersRate = pointsRate(snapshot.evaluatedAnswers),
            weakestTopic = if (ranked) comparable.minBy { it.correctRate!! } else null,
            strongestTopic = if (ranked) comparable.maxBy { it.correctRate!! } else null,
            topicStats = topicStats,
            trialHistory = snapshot.history(),
            targetScore = targetScore,
            totalAssignments = snapshot.assignments.size,
            submittedAssignments = snapshot.first.size,
            gradedAssignments = snapshot.gradedCount,
            pendingAssignments = snapshot.pendingCount,
            returnedAssignments = snapshot.returnedCount,
            overdueAssignments = snapshot.overdueCount,
            assessedAssignments = snapshot.assessedCount,
            evaluatedAnswers = snapshot.evaluatedAnswers.size,
            dueAssignments = snapshot.due.size,
            dueCompletionRate = snapshot.dueCompletionRate,
            onTimeRate = snapshot.onTimeRate,
            unthemedAssignments = snapshot.assignments.count { it.topicId == null },
        )
    }
}
