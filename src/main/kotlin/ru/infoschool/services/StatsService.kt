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

        val snapshot = loadStatisticsSnapshot(studentId)

        StudentStatsDto(
            studentId = studentId,
            studentName = student[Users.fullName],
            enrolledCourses = enrolled,
            assignedHomeworks = snapshot.assignments.size.toLong(),
            submittedHomeworks = snapshot.first.size.toLong(),
            gradedHomeworks = snapshot.gradedCount.toLong(),
            averageGrade = snapshot.averagePercentage,
        )
    }

    suspend fun systemStats(): SystemStatsDto = dbQuery {
        val snapshot = loadStatisticsSnapshot()
        SystemStatsDto(
            totalUsers = Users.selectAll().count(),
            totalStudents = Users.selectAll().where { Users.role eq Role.STUDENT }.count(),
            totalCurators = Users.selectAll().where { Users.role eq Role.CURATOR }.count(),
            totalCourses = Courses.selectAll().count(),
            totalLectures = Lectures.selectAll().count(),
            totalHomeworks = Homeworks.selectAll().count(),
            totalSubmissions = Submissions.selectAll().count(),
            averageGrade = snapshot.averagePercentage,
        )
    }
}
