package ru.infoschool.services

import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.selectAll
import ru.infoschool.db.*
import ru.infoschool.models.HomeworkResultDto
import ru.infoschool.models.StudentStatisticsDto
import ru.infoschool.models.TopicStatsDto
import java.time.LocalDateTime

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

class StatisticsService(
    private val topicService: TopicService,
) {

    suspend fun getAggregatedStatistics(topicIdFilter: Long? = null): StudentStatisticsDto {
        // Получаем всех студентов
        val allStudentIds = dbQuery {
            Users.selectAll()
                .where { Users.role eq Role.STUDENT }
                .map { it[Users.id].value }
        }

        if (allStudentIds.isEmpty()) {
            return StudentStatisticsDto(
                averageTrialScore = null,
                completionRate = 0.0,
                correctAnswersRate = 0.0,
                weakestTopic = null,
                strongestTopic = null,
                topicStats = emptyList(),
                trialHistory = emptyList(),
                targetScore = null,
            )
        }

        // Получаем все назначения для всех студентов (с учетом фильтра по теме)
        val allAssignments = dbQuery {
            val query = HomeworkAssignments
                .join(Homeworks, JoinType.INNER, HomeworkAssignments.homeworkId, Homeworks.id)
                .selectAll()
                .where { HomeworkAssignments.studentId inList allStudentIds }
            
            val filtered = if (topicIdFilter != null) {
                query.andWhere { Homeworks.topicId eq topicIdFilter }
            } else {
                query
            }
            
            filtered.map { it[HomeworkAssignments.id].value }
        }

        val totalAssignments = allAssignments.size

        // Получаем все решения с их assignmentId и временем отправки
        val submissions = dbQuery {
            Submissions.selectAll()
                .where { Submissions.assignmentId inList allAssignments }
                .map {
                    Quad(
                        it[Submissions.id].value,
                        it[Submissions.assignmentId].value,
                        it[Submissions.status],
                        it[Submissions.submittedAt]
                    )
                }
        }

        // Берем только последнее решение для каждого назначения
        val latestSubmissions = submissions
            .groupBy { it.second } // группируем по assignmentId
            .mapValues { (_, subs) -> subs.maxByOrNull { it.fourth } } // берем последнее по времени
            .values
            .filterNotNull()

        val completedSubmissions = latestSubmissions.filter {
            it.third == SubmissionStatus.GRADED || it.third == SubmissionStatus.RETURNED
        }

        // % выполнения ДЗ - считаем уникальные назначения с завершенными решениями
        val uniqueCompletedAssignments = completedSubmissions.map { it.second }.toSet().size
        val completionRate = if (totalAssignments > 0) {
            (uniqueCompletedAssignments.toDouble() / totalAssignments) * 100
        } else 0.0

        // % правильных ответов (только из последних решений)
        val allAnswers = dbQuery {
            SubmissionAnswers.selectAll()
                .where { SubmissionAnswers.submissionId inList completedSubmissions.map { it.first } }
                .map {
                    Triple(
                        it[SubmissionAnswers.isCorrect],
                        it[SubmissionAnswers.score],
                        it[SubmissionAnswers.questionId].value
                    )
                }
        }

        val correctAnswersCount = allAnswers.count { it.first == true }
        val totalAnswersCount = allAnswers.filter { it.first != null }.size
        val correctAnswersRate = if (totalAnswersCount > 0) {
            (correctAnswersCount.toDouble() / totalAnswersCount) * 100
        } else 0.0

        // История выполнения ДЗ (агрегированная по всем студентам)
        val homeworkHistory = getAggregatedHomeworkHistory(topicIdFilter)

        // Средний балл
        val averageTrialScore = if (homeworkHistory.isNotEmpty()) {
            homeworkHistory.mapNotNull { it.score }.average()
        } else null

        // Статистика по темам (агрегированная) - не показываем при фильтрации по конкретной теме
        val topicStats = if (topicIdFilter == null) getAggregatedTopicStatistics() else emptyList()

        // Самая слабая и сильная тема - только если нет фильтра
        val weakestTopic = if (topicIdFilter == null) topicStats.minByOrNull { it.correctRate } else null
        val strongestTopic = if (topicIdFilter == null) topicStats.maxByOrNull { it.correctRate } else null

        return StudentStatisticsDto(
            averageTrialScore = averageTrialScore,
            completionRate = completionRate,
            correctAnswersRate = correctAnswersRate,
            weakestTopic = weakestTopic,
            strongestTopic = strongestTopic,
            topicStats = topicStats,
            trialHistory = homeworkHistory,
            targetScore = null,
        )
    }

    suspend fun getStudentStatistics(studentId: Long, topicIdFilter: Long? = null): StudentStatisticsDto {
        val sid = studentId

        // 1. Целевой балл
        val targetScore = dbQuery {
            Users.selectAll()
                .where { Users.id eq sid }
                .singleOrNull()?.get(Users.targetScore)
        }

        // 2. Получаем все назначения для студента (с учетом фильтра по теме)
        val assignments = dbQuery {
            val query = HomeworkAssignments
                .join(Homeworks, JoinType.INNER, HomeworkAssignments.homeworkId, Homeworks.id)
                .selectAll()
                .where { HomeworkAssignments.studentId eq sid }
            
            val filtered = if (topicIdFilter != null) {
                query.andWhere { Homeworks.topicId eq topicIdFilter }
            } else {
                query
            }
            
            filtered.map { it[HomeworkAssignments.id].value }
        }

        val totalAssignments = assignments.size

        // 3. Получаем все решения студента через assignmentId и берем только последнее для каждого
        val submissions = dbQuery {
            Submissions.selectAll()
                .where { Submissions.assignmentId inList assignments }
                .map {
                    Quad(
                        it[Submissions.id].value,
                        it[Submissions.assignmentId].value,
                        it[Submissions.status],
                        it[Submissions.submittedAt]
                    )
                }
        }

        // Берем только последнее решение для каждого назначения
        val latestSubmissions = submissions
            .groupBy { it.second } // группируем по assignmentId
            .mapValues { (_, subs) -> subs.maxByOrNull { it.fourth } } // берем последнее по времени
            .values
            .filterNotNull()

        val completedSubmissions = latestSubmissions.filter {
            it.third == SubmissionStatus.GRADED || it.third == SubmissionStatus.RETURNED
        }

        // 4. % выполнения ДЗ - считаем уникальные назначения с завершенными решениями
        val uniqueCompletedAssignments = completedSubmissions.map { it.second }.toSet().size
        val completionRate = if (totalAssignments > 0) {
            (uniqueCompletedAssignments.toDouble() / totalAssignments) * 100
        } else 0.0

        // 5. % правильных ответов (только из последних решений)
        val allAnswers = dbQuery {
            SubmissionAnswers.selectAll()
                .where { SubmissionAnswers.submissionId inList completedSubmissions.map { it.first } }
                .map {
                    Triple(
                        it[SubmissionAnswers.isCorrect],
                        it[SubmissionAnswers.score],
                        it[SubmissionAnswers.questionId].value
                    )
                }
        }

        val correctAnswersCount = allAnswers.count { it.first == true }
        val totalAnswersCount = allAnswers.filter { it.first != null }.size
        val correctAnswersRate = if (totalAnswersCount > 0) {
            (correctAnswersCount.toDouble() / totalAnswersCount) * 100
        } else 0.0

        // 6. История выполнения ДЗ по теме (или по всем темам)
        val homeworkHistory = getHomeworkHistory(sid, topicIdFilter)

        // 7. Средний балл по отфильтрованной истории
        val averageTrialScore = if (homeworkHistory.isNotEmpty()) {
            homeworkHistory.mapNotNull { it.score }.average()
        } else null

        // 8. Статистика по темам - не показываем при фильтрации по конкретной теме
        val topicStats = if (topicIdFilter == null) getTopicStatistics(sid) else emptyList()

        // 9. Самая слабая и сильная тема - только если нет фильтра
        val weakestTopic = if (topicIdFilter == null) topicStats.minByOrNull { it.correctRate } else null
        val strongestTopic = if (topicIdFilter == null) topicStats.maxByOrNull { it.correctRate } else null

        return StudentStatisticsDto(
            averageTrialScore = averageTrialScore,
            completionRate = completionRate,
            correctAnswersRate = correctAnswersRate,
            weakestTopic = weakestTopic,
            strongestTopic = strongestTopic,
            topicStats = topicStats,
            trialHistory = homeworkHistory,
            targetScore = targetScore,
        )
    }

    private suspend fun getAggregatedHomeworkHistory(topicIdFilter: Long? = null): List<HomeworkResultDto> {
        return dbQuery {
            // Получаем все выполненные домашние задания от всех студентов
            val query = Homeworks
                .join(HomeworkAssignments, JoinType.INNER, Homeworks.id, HomeworkAssignments.homeworkId)
                .join(Submissions, JoinType.INNER, HomeworkAssignments.id, Submissions.assignmentId)
                .selectAll()

            val filtered = if (topicIdFilter != null) {
                query.andWhere { Homeworks.topicId eq topicIdFilter }
            } else {
                query
            }

            val allRows = filtered
                .filter {
                    val status = it[Submissions.status]
                    status == SubmissionStatus.GRADED || status == SubmissionStatus.RETURNED
                }
                .map {
                    mapOf(
                        "homeworkId" to it[Homeworks.id].value,
                        "assignmentId" to it[Submissions.assignmentId].value,
                        "submissionId" to it[Submissions.id].value,
                        "submittedAt" to it[Submissions.submittedAt],
                        "autoScore" to it[Submissions.autoScore],
                        "autoMaxScore" to it[Submissions.autoMaxScore],
                        "grade" to it[Submissions.grade],
                        "title" to it[Homeworks.title],
                        "topicId" to it[Homeworks.topicId]?.value
                    )
                }

            // Группируем по assignmentId и берем только последнее решение для каждого назначения
            val latestByAssignment = allRows
                .groupBy { it["assignmentId"] as Long }
                .mapValues { (_, rows) -> rows.maxByOrNull { it["submittedAt"] as LocalDateTime }!! }
                .values

            // Теперь группируем по домашнему заданию и считаем средний ПРОЦЕНТ только последних попыток
            latestByAssignment
                .groupBy { it["homeworkId"] as Long }
                .map { (homeworkId, rows) ->
                    val firstRow = rows.first()
                    
                    // Для каждого студента сначала считаем его процент, затем берем среднее
                    val studentScores = rows.mapNotNull { row ->
                        val grade = row["grade"] as Int?
                        val autoScore = row["autoScore"] as Int
                        val autoMaxScore = row["autoMaxScore"] as Int
                        
                        if (autoMaxScore > 0) {
                            val studentScore = grade ?: autoScore
                            // Ограничиваем балл максимумом на случай багов
                            val clampedScore = minOf(studentScore, autoMaxScore)
                            (clampedScore.toDouble() / autoMaxScore) * 100
                        } else 0.0
                    }
                    
                    val avgScore = if (studentScores.isNotEmpty()) {
                        studentScores.average()
                    } else 0.0

                    val latestSubmission = rows.maxByOrNull { it["submittedAt"] as LocalDateTime }!!

                    HomeworkResultDto(
                        id = homeworkId,
                        homeworkTitle = firstRow["title"] as String,
                        score = avgScore.toInt().coerceIn(0, 100),
                        submittedAt = (latestSubmission["submittedAt"] as LocalDateTime).toString(),
                        topicId = firstRow["topicId"] as Long?,
                    )
                }
                .sortedBy { LocalDateTime.parse(it.submittedAt) }
        }
    }

    private suspend fun getAggregatedTopicStatistics(): List<TopicStatsDto> {
        val topics = topicService.list()

        return topics.mapNotNull { topic ->
            dbQuery {
                // Получаем все домашние задания по этой теме
                val homeworkIds = Homeworks.selectAll()
                    .where { Homeworks.topicId eq topic.id }
                    .map { it[Homeworks.id].value }

                if (homeworkIds.isEmpty()) return@dbQuery null

                // Получаем все назначения для этих ДЗ
                val assignments = HomeworkAssignments.selectAll()
                    .where { HomeworkAssignments.homeworkId inList homeworkIds }
                    .map { it[HomeworkAssignments.id].value }

                val totalAssignments = assignments.size
                if (totalAssignments == 0) return@dbQuery null

                // Получаем ВСЕ решения для этих назначений с их временем отправки
                val allSubmissions = Submissions.selectAll()
                    .where { Submissions.assignmentId inList assignments }
                    .filter {
                        val status = it[Submissions.status]
                        status == SubmissionStatus.GRADED || status == SubmissionStatus.RETURNED
                    }
                    .map {
                        Triple(
                            it[Submissions.id].value,
                            it[Submissions.assignmentId].value,
                            it[Submissions.submittedAt]
                        ) to Pair(
                            it[Submissions.id].value,
                            it[Submissions.grade]
                        )
                    }

                // Группируем по assignmentId и берем только последнее решение для каждого
                val latestSubmissions = allSubmissions
                    .groupBy { it.first.second } // группируем по assignmentId
                    .mapValues { (_, subs) -> 
                        subs.maxByOrNull { it.first.third }!!.second // берем последнее по времени
                    }
                    .values
                    .toList()

                val completedAssignments = latestSubmissions.size

                // Получаем ответы только для последних решений
                val answers = SubmissionAnswers.selectAll()
                    .where { SubmissionAnswers.submissionId inList latestSubmissions.map { it.first } }
                    .map {
                        Pair(
                            it[SubmissionAnswers.isCorrect],
                            it[SubmissionAnswers.score]
                        )
                    }

                val correctAnswers = answers.count { it.first == true }
                val totalAnswers = answers.filter { it.first != null }.size
                val correctRate = if (totalAnswers > 0) {
                    (correctAnswers.toDouble() / totalAnswers) * 100
                } else 0.0

                val averageScore = if (latestSubmissions.isNotEmpty()) {
                    latestSubmissions.mapNotNull { it.second?.toDouble() }.average()
                } else 0.0

                TopicStatsDto(
                    topic = topic,
                    totalAssignments = totalAssignments,
                    completedAssignments = completedAssignments,
                    averageScore = averageScore,
                    correctRate = correctRate,
                )
            }
        }
    }

    private suspend fun getHomeworkHistory(studentId: Long, topicIdFilter: Long? = null): List<HomeworkResultDto> {
        return dbQuery {
            // Объединяем Homeworks, HomeworkAssignments и Submissions
            val query = Homeworks
                .join(HomeworkAssignments, JoinType.INNER, Homeworks.id, HomeworkAssignments.homeworkId)
                .join(Submissions, JoinType.INNER, HomeworkAssignments.id, Submissions.assignmentId)
                .selectAll()
                .where { HomeworkAssignments.studentId eq studentId }

            val filtered = if (topicIdFilter != null) {
                query.andWhere { Homeworks.topicId eq topicIdFilter }
            } else {
                query
            }

            val allRows = filtered
                .filter {
                    val status = it[Submissions.status]
                    status == SubmissionStatus.GRADED || status == SubmissionStatus.RETURNED
                }
                .map {
                    mapOf(
                        "submissionId" to it[Submissions.id].value,
                        "assignmentId" to it[Submissions.assignmentId].value,
                        "homeworkTitle" to it[Homeworks.title],
                        "autoScore" to it[Submissions.autoScore],
                        "autoMaxScore" to it[Submissions.autoMaxScore],
                        "grade" to it[Submissions.grade],
                        "submittedAt" to it[Submissions.submittedAt],
                        "topicId" to it[Homeworks.topicId]?.value
                    )
                }

            // Группируем по assignmentId и берем только последнее решение для каждого назначения
            allRows
                .groupBy { it["assignmentId"] as Long }
                .mapValues { (_, rows) -> rows.maxByOrNull { it["submittedAt"] as LocalDateTime }!! }
                .values
                .map { row ->
                    val autoScore = row["autoScore"] as Int
                    val autoMaxScore = row["autoMaxScore"] as Int
                    val grade = row["grade"] as Int?
                    val submittedAt = row["submittedAt"] as LocalDateTime

                    // Вычисляем процент как (полученные баллы / максимальные баллы) * 100
                    val actualScore = grade ?: autoScore
                    // Защита от багов: обрезаем балл до максимума
                    val clampedScore = minOf(actualScore, autoMaxScore)
                    val score = if (autoMaxScore > 0) {
                        (clampedScore.toDouble() / autoMaxScore) * 100
                    } else 0.0

                    HomeworkResultDto(
                        id = row["submissionId"] as Long,
                        homeworkTitle = row["homeworkTitle"] as String,
                        score = score.toInt().coerceIn(0, 100),
                        submittedAt = submittedAt.toString(),
                        topicId = row["topicId"] as Long?,
                    )
                }
                .sortedBy { LocalDateTime.parse(it.submittedAt) }
        }
    }

    private suspend fun getTopicStatistics(studentId: Long): List<TopicStatsDto> {
        val sid = studentId
        // Получаем все темы
        val topics = topicService.list()

        return topics.mapNotNull { topic ->
            dbQuery {
                // Получаем все домашние задания по этой теме
                val homeworkIds = Homeworks.selectAll()
                    .where { Homeworks.topicId eq topic.id }
                    .map { it[Homeworks.id].value }

                if (homeworkIds.isEmpty()) return@dbQuery null

                // Получаем назначения для этих ДЗ для студента
                val assignments = HomeworkAssignments.selectAll()
                    .where { HomeworkAssignments.studentId eq sid }
                    .andWhere { HomeworkAssignments.homeworkId inList homeworkIds }
                    .map { it[HomeworkAssignments.id].value }

                val totalAssignments = assignments.size
                if (totalAssignments == 0) return@dbQuery null

                // Получаем ВСЕ решения для этих назначений с их временем отправки
                val allSubmissions = Submissions.selectAll()
                    .where { Submissions.assignmentId inList assignments }
                    .filter {
                        val status = it[Submissions.status]
                        status == SubmissionStatus.GRADED || status == SubmissionStatus.RETURNED
                    }
                    .map {
                        Triple(
                            it[Submissions.id].value,
                            it[Submissions.assignmentId].value,
                            it[Submissions.submittedAt]
                        ) to Pair(
                            it[Submissions.id].value,
                            it[Submissions.grade]
                        )
                    }

                // Группируем по assignmentId и берем только последнее решение для каждого
                val latestSubmissions = allSubmissions
                    .groupBy { it.first.second } // группируем по assignmentId
                    .mapValues { (_, subs) -> 
                        subs.maxByOrNull { it.first.third }!!.second // берем последнее по времени
                    }
                    .values
                    .toList()

                val completedAssignments = latestSubmissions.size

                // Получаем ответы только для последних решений
                val answers = SubmissionAnswers.selectAll()
                    .where { SubmissionAnswers.submissionId inList latestSubmissions.map { it.first } }
                    .map {
                        Pair(
                            it[SubmissionAnswers.isCorrect],
                            it[SubmissionAnswers.score]
                        )
                    }

                val correctAnswers = answers.count { it.first == true }
                val totalAnswers = answers.filter { it.first != null }.size
                val correctRate = if (totalAnswers > 0) {
                    (correctAnswers.toDouble() / totalAnswers) * 100
                } else 0.0

                val averageScore = if (latestSubmissions.isNotEmpty()) {
                    latestSubmissions.mapNotNull { it.second?.toDouble() }.average()
                } else 0.0

                TopicStatsDto(
                    topic = topic,
                    totalAssignments = totalAssignments,
                    completedAssignments = completedAssignments,
                    averageScore = averageScore,
                    correctRate = correctRate,
                )
            }
        }
    }
}
