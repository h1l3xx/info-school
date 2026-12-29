package ru.infoschool.services

import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.selectAll
import ru.infoschool.db.*
import ru.infoschool.models.HomeworkResultDto
import ru.infoschool.models.TopicDto
import ru.infoschool.models.TopicStatsDto
import java.time.LocalDateTime
import java.time.ZoneOffset

/** One transaction, first submission for learning scores and latest for status.
 * Immutable answer/question references preserve percentages across homework edits. */
internal data class StatisticsAssignment(
    val id: Long,
    val studentId: Long,
    val homeworkId: Long,
    val title: String,
    val topicId: Long?,
    val deadline: LocalDateTime?,
)

internal data class StatisticsAttempt(
    val id: Long,
    val assignmentId: Long,
    val status: SubmissionStatus,
    val submittedAt: LocalDateTime,
    val percentage: Double?,
    val evaluatedAnswers: List<Pair<Int, Int>>,
)

internal fun assessedAnswerPoints(row: ResultRow): Int? {
    val maximum = row[HomeworkQuestions.points]
    if (maximum <= 0) return null
    if (row[HomeworkQuestions.type] != QuestionType.TEXT_OPEN && row[SubmissionAnswers.isCorrect] == null)
        return null
    val points = if (row[HomeworkQuestions.type] == QuestionType.TEXT_OPEN)
        row[SubmissionAnswers.curatorScore] else row[SubmissionAnswers.score]
    return points?.takeIf { it in 0..maximum }
}

internal fun List<Double>.meanOrNull(): Double? =
    takeIf { it.isNotEmpty() }?.average()?.takeIf { it.isFinite() }

internal fun pointsRate(answers: List<Pair<Int, Int>>): Double? {
    val maximum = answers.sumOf { it.second.toLong() }
    return if (maximum > 0) 100.0 * answers.sumOf { it.first.toLong() } / maximum else null
}

internal class StatisticsSnapshot(
    val assignments: List<StatisticsAssignment>,
    val attempts: List<StatisticsAttempt>,
    val now: LocalDateTime,
) {
    private val byAssignment = attempts.groupBy { it.assignmentId }
    val first = byAssignment.mapValues { (_, rows) -> rows.minBy { it.id } }
    val latest = byAssignment.mapValues { (_, rows) -> rows.maxBy { it.id } }
    val averagePercentage = first.values.mapNotNull { it.percentage }.meanOrNull()
    val evaluatedAnswers = first.values.flatMap { it.evaluatedAnswers }
    val assessedCount = first.values.count { it.percentage != null }
    val gradedCount = first.values.count { it.status == SubmissionStatus.GRADED }
    val pendingCount = latest.values.count {
        it.status == SubmissionStatus.SUBMITTED || it.status == SubmissionStatus.IN_REVIEW
    }
    val returnedCount = latest.values.count { it.status == SubmissionStatus.RETURNED }
    val due = assignments.filter { it.deadline != null && !it.deadline.isAfter(now) }
    val overdueCount = due.count { it.id !in first }
    val completionRate = rate(first.size, assignments.size) ?: 0.0
    val dueCompletionRate = rate(due.count { it.id in first }, due.size)
    val onTimeRate = rate(due.count { assignment ->
        first[assignment.id]?.let { !it.submittedAt.isAfter(assignment.deadline) } == true
    }, due.size)

    fun history(selected: Map<Long, StatisticsAttempt> = first): List<HomeworkResultDto> = assignments
        .filter { selected[it.id]?.percentage != null }
        .groupBy { it.homeworkId }
        .map { (homeworkId, rows) ->
            val submissions = rows.map { selected.getValue(it.id) }
            HomeworkResultDto(
                id = homeworkId,
                homeworkTitle = rows.first().title,
                score = submissions.mapNotNull { it.percentage }.meanOrNull()!!,
                submittedAt = submissions.maxOf { it.submittedAt }.atOffset(ZoneOffset.UTC).toString(),
                topicId = rows.first().topicId,
                assessedAssignments = submissions.size,
            )
        }.sortedWith(compareBy({ it.submittedAt }, { it.id }))

    fun topics(topics: List<TopicDto>): List<TopicStatsDto> = topics.map { topic ->
        val rows = assignments.filter { it.topicId == topic.id }
        val initial = rows.mapNotNull { first[it.id] }
        val answers = initial.flatMap { it.evaluatedAnswers }
        TopicStatsDto(
            topic = topic,
            totalAssignments = rows.size,
            completedAssignments = rows.count { first[it.id]?.status == SubmissionStatus.GRADED },
            averageScore = initial.mapNotNull { it.percentage }.meanOrNull(),
            correctRate = pointsRate(answers),
            evaluatedAnswers = answers.size,
            assessedAssignments = initial.count { it.percentage != null },
        )
    }

    private fun rate(numerator: Int, denominator: Int): Double? =
        if (denominator > 0) 100.0 * numerator / denominator else null
}

/** Must be called in an Exposed transaction. */
internal fun loadStatisticsSnapshot(
    studentId: Long? = null,
    topicId: Long? = null,
    now: LocalDateTime = LocalDateTime.now(ZoneOffset.UTC),
): StatisticsSnapshot {
    val query = HomeworkAssignments
        .join(Homeworks, JoinType.INNER, HomeworkAssignments.homeworkId, Homeworks.id)
        .join(Users, JoinType.INNER, HomeworkAssignments.studentId, Users.id)
        .selectAll().where { Users.role eq Role.STUDENT }
    if (studentId != null) query.andWhere { HomeworkAssignments.studentId eq studentId }
    if (topicId != null) query.andWhere { Homeworks.topicId eq topicId }
    val assignments = query.map { row ->
        StatisticsAssignment(
            id = row[HomeworkAssignments.id].value,
            studentId = row[HomeworkAssignments.studentId].value,
            homeworkId = row[Homeworks.id].value,
            title = row[Homeworks.title],
            topicId = row[Homeworks.topicId]?.value,
            deadline = row[HomeworkAssignments.dueDateOverride] ?: row[Homeworks.dueDate],
        )
    }
    if (assignments.isEmpty()) return StatisticsSnapshot(assignments, emptyList(), now)
    val submissions = Submissions.selectAll()
        .where { Submissions.assignmentId inList assignments.map { it.id } }.toList()
    if (submissions.isEmpty()) return StatisticsSnapshot(assignments, emptyList(), now)
    val answers = (SubmissionAnswers innerJoin HomeworkQuestions).selectAll()
        .where { SubmissionAnswers.submissionId inList submissions.map { it[Submissions.id].value } }
        .groupBy { it[SubmissionAnswers.submissionId].value }
    val historicalQuestionSets = HomeworkQuestions.selectAll()
        .where { HomeworkQuestions.homeworkId inList assignments.map { it.homeworkId }.distinct() }
        .groupBy { it[HomeworkQuestions.homeworkId].value to it[HomeworkQuestions.revision] }
        .mapValues { (_, rows) -> rows.map { it[HomeworkQuestions.id].value }.toSet() }
    val assignmentHomework = assignments.associate { it.id to it.homeworkId }
    val attempts = submissions.map { submission ->
        val id = submission[Submissions.id].value
        val rows = answers[id].orEmpty()
        val homeworkId = assignmentHomework.getValue(submission[Submissions.assignmentId].value)
        val revision = rows.map { it[HomeworkQuestions.revision] }.distinct().singleOrNull()
        val fullQuestionSet = revision?.let { historicalQuestionSets[homeworkId to it] }
        val complete = fullQuestionSet != null &&
            rows.map { it[HomeworkQuestions.id].value }.toSet() == fullQuestionSet
        // Auto answers are already checked while the open part is in the review queue.
        val assessed = rows.mapNotNull { row ->
            if (row[HomeworkQuestions.homeworkId].value != homeworkId) null
            else assessedAnswerPoints(row)?.let { it to row[HomeworkQuestions.points] }
        }
        val finalStatus = submission[Submissions.status] in
            listOf(SubmissionStatus.GRADED, SubmissionStatus.RETURNED)
        StatisticsAttempt(
            id = id,
            assignmentId = submission[Submissions.assignmentId].value,
            status = submission[Submissions.status],
            submittedAt = submission[Submissions.submittedAt],
            percentage = if (finalStatus && complete && rows.isNotEmpty() && assessed.size == rows.size)
                pointsRate(assessed) else null,
            evaluatedAnswers = assessed,
        )
    }
    return StatisticsSnapshot(assignments, attempts, now)
}
