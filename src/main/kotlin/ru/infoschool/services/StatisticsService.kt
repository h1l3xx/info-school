package ru.infoschool.services

import org.jetbrains.exposed.sql.selectAll
import ru.infoschool.db.Topics
import ru.infoschool.db.Users
import ru.infoschool.db.dbQuery
import ru.infoschool.models.StudentStatisticsDto
import ru.infoschool.models.TopicDto

class StatisticsService(@Suppress("UNUSED_PARAMETER") topicService: TopicService) {
    suspend fun getAggregatedStatistics(topicIdFilter: Long? = null): StudentStatisticsDto =
        statistics(null, topicIdFilter)

    suspend fun getStudentStatistics(studentId: Long, topicIdFilter: Long? = null): StudentStatisticsDto =
        statistics(studentId, topicIdFilter)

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
