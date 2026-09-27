package ru.infoschool.services

import org.jetbrains.exposed.sql.selectAll
import ru.infoschool.db.CourseEnrollments
import ru.infoschool.db.Courses
import ru.infoschool.db.HomeworkAssignments
import ru.infoschool.db.Lectures
import ru.infoschool.db.Role
import ru.infoschool.db.SubmissionStatus
import ru.infoschool.db.Submissions
import ru.infoschool.db.Homeworks
import ru.infoschool.db.Users
import ru.infoschool.db.dbQuery
import ru.infoschool.models.StudentStatsDto
import ru.infoschool.models.SystemStatsDto

class StatsService {

    suspend fun studentStats(studentId: Long): StudentStatsDto? = dbQuery {
        val student = Users.selectAll().where { Users.id eq studentId }.singleOrNull()
            ?: return@dbQuery null

        val enrolled = CourseEnrollments.selectAll()
            .where { CourseEnrollments.studentId eq studentId }.count()

        val assignmentIds = HomeworkAssignments.selectAll()
            .where { HomeworkAssignments.studentId eq studentId }
            .map { it[HomeworkAssignments.id].value }

        val submissions = if (assignmentIds.isEmpty()) emptyList() else
            Submissions.selectAll()
                .where { Submissions.assignmentId inList assignmentIds }
                .toList()

        val firstSubmissions = submissions
            .groupBy { it[Submissions.assignmentId].value }
            .values
            .mapNotNull { attempts -> attempts.minByOrNull { it[Submissions.id].value } }
        val submittedAssignments = firstSubmissions.map { it[Submissions.assignmentId].value }.toSet()
        val grades = firstSubmissions
            .filter { it[Submissions.status] == SubmissionStatus.GRADED }
            .mapNotNull { it[Submissions.grade] }

        StudentStatsDto(
            studentId = studentId,
            studentName = student[Users.fullName],
            enrolledCourses = enrolled,
            assignedHomeworks = assignmentIds.size.toLong(),
            submittedHomeworks = submittedAssignments.size.toLong(),
            gradedHomeworks = grades.size.toLong(),
            averageGrade = grades.takeIf { it.isNotEmpty() }?.average(),
        )
    }

    suspend fun systemStats(): SystemStatsDto = dbQuery {
        val grades = Submissions.selectAll().toList()
            .groupBy { it[Submissions.assignmentId].value }
            .values
            .mapNotNull { attempts -> attempts.minByOrNull { it[Submissions.id].value } }
            .filter { it[Submissions.status] == SubmissionStatus.GRADED }
            .mapNotNull { it[Submissions.grade] }
        SystemStatsDto(
            totalUsers = Users.selectAll().count(),
            totalStudents = Users.selectAll().where { Users.role eq Role.STUDENT }.count(),
            totalCurators = Users.selectAll().where { Users.role eq Role.CURATOR }.count(),
            totalCourses = Courses.selectAll().count(),
            totalLectures = Lectures.selectAll().count(),
            totalHomeworks = Homeworks.selectAll().count(),
            totalSubmissions = Submissions.selectAll().count(),
            averageGrade = grades.takeIf { it.isNotEmpty() }?.average(),
        )
    }
}
