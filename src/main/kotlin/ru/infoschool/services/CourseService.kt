package ru.infoschool.services

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import ru.infoschool.db.CourseEnrollments
import ru.infoschool.db.Courses
import ru.infoschool.db.HomeworkAssignments
import ru.infoschool.db.Homeworks
import ru.infoschool.db.Lectures
import ru.infoschool.db.Users
import ru.infoschool.db.Role
import ru.infoschool.db.dbQuery
import ru.infoschool.models.CourseDto
import ru.infoschool.models.CourseRequest
import ru.infoschool.models.LectureDto
import ru.infoschool.models.UserDto
import ru.infoschool.redis.RedisService
import java.time.Duration
import java.time.LocalDateTime

class CourseService(private val redis: RedisService) {

    private val cacheTtl = Duration.ofMinutes(5)
    private val coursesCacheKey = "courses:all"

    private fun toUserDto(row: ResultRow) = UserDto(
        id = row[Users.id].value,
        email = row[Users.email],
        fullName = row[Users.fullName],
        role = row[Users.role].name,
        active = row[Users.active],
    )

    private fun toCourseDto(row: ResultRow) = CourseDto(
        id = row[Courses.id].value,
        title = row[Courses.title],
        description = row[Courses.description],
    )

    private fun toLectureDto(row: ResultRow) = LectureDto(
        id = row[Lectures.id].value,
        courseId = row[Lectures.courseId].value,
        title = row[Lectures.title],
        description = row[Lectures.description],
        contentType = row[Lectures.contentType],
        sizeBytes = row[Lectures.sizeBytes],
    )

    /** Список курсов кэшируется в Redis — это самый частый запрос. */
    suspend fun listCourses(): List<CourseDto> {
        redis.cacheGet(coursesCacheKey)?.let {
            return Json.decodeFromString(ListSerializer(CourseDto.serializer()), it)
        }
        val courses = dbQuery { Courses.selectAll().orderBy(Courses.id).map(::toCourseDto) }
        redis.cacheSet(coursesCacheKey, Json.encodeToString(ListSerializer(CourseDto.serializer()), courses), cacheTtl)
        return courses
    }

    suspend fun getCourse(id: Long): CourseDto? = dbQuery {
        Courses.selectAll().where { Courses.id eq id }.singleOrNull()?.let(::toCourseDto)
    }

    suspend fun createCourse(req: CourseRequest, adminId: Long): CourseDto {
        val id = dbQuery {
            Courses.insertAndGetId {
                it[title] = req.title
                it[description] = req.description
                it[createdBy] = adminId
                it[createdAt] = LocalDateTime.now()
            }.value
        }
        redis.cacheEvict(coursesCacheKey)
        return CourseDto(id, req.title, req.description)
    }

    suspend fun updateCourse(id: Long, req: CourseRequest): Boolean {
        val updated = dbQuery {
            Courses.update({ Courses.id eq id }) {
                it[title] = req.title
                it[description] = req.description
            } > 0
        }
        if (updated) redis.cacheEvict(coursesCacheKey)
        return updated
    }

    suspend fun deleteCourse(id: Long): Boolean {
        val deleted = dbQuery {
            CourseEnrollments.deleteWhere { courseId eq id }
            Lectures.deleteWhere { courseId eq id }
            Courses.deleteWhere { Courses.id eq id } > 0
        }
        if (deleted) redis.cacheEvict(coursesCacheKey)
        return deleted
    }

    suspend fun enroll(courseId: Long, studentId: Long): Boolean = dbQuery {
        val exists = CourseEnrollments.selectAll()
            .where { (CourseEnrollments.courseId eq courseId) and (CourseEnrollments.studentId eq studentId) }
            .any()
        if (!exists) {
            CourseEnrollments.insert {
                it[this.courseId] = courseId
                it[this.studentId] = studentId
            }
        }
        true
    }

    /** Убираем доступ к курсу и открытым назначениям, сохраняя оценки и историю работ. */
    suspend fun unenroll(courseId: Long, studentId: Long): Boolean = dbQuery {
        val removed = CourseEnrollments.deleteWhere {
            (CourseEnrollments.courseId eq courseId) and (CourseEnrollments.studentId eq studentId)
        }
        if (removed > 0) {
            val homeworkIds = Homeworks.selectAll().where { Homeworks.courseId eq courseId }
                .map { it[Homeworks.id].value }
            if (homeworkIds.isNotEmpty()) {
                HomeworkAssignments.update({
                    (HomeworkAssignments.studentId eq studentId) and
                        (HomeworkAssignments.homeworkId inList homeworkIds)
                }) { it[active] = false }
            }
        }
        removed > 0
    }

    suspend fun isEnrolled(courseId: Long, studentId: Long): Boolean = dbQuery {
        CourseEnrollments.selectAll()
            .where { (CourseEnrollments.courseId eq courseId) and (CourseEnrollments.studentId eq studentId) }
            .any()
    }

    suspend fun coursesOfStudent(studentId: Long): List<CourseDto> = dbQuery {
        (CourseEnrollments innerJoin Courses)
            .selectAll()
            .where { CourseEnrollments.studentId eq studentId }
            .map(::toCourseDto)
    }

    suspend fun studentsOfCourse(courseId: Long): List<UserDto> = dbQuery {
        val join = CourseEnrollments.join(Users, JoinType.INNER, CourseEnrollments.studentId, Users.id)
        join.selectAll()
            .where { CourseEnrollments.courseId eq courseId }
            .map { toUserDto(it) }
    }

    // ---------- Лекции ----------

    suspend fun addLecture(
        courseId: Long,
        title: String,
        description: String,
        fileKey: String,
        contentType: String,
        sizeBytes: Long,
    ): LectureDto {
        val id = dbQuery {
            Lectures.insertAndGetId {
                it[this.courseId] = courseId
                it[this.title] = title
                it[this.description] = description
                it[this.fileKey] = fileKey
                it[this.contentType] = contentType
                it[this.sizeBytes] = sizeBytes
                it[createdAt] = LocalDateTime.now()
            }.value
        }
        return LectureDto(id, courseId, title, description, contentType, sizeBytes)
    }

    suspend fun lecturesOfCourse(courseId: Long): List<LectureDto> = dbQuery {
        Lectures.selectAll().where { Lectures.courseId eq courseId }.orderBy(Lectures.id).map(::toLectureDto)
    }

    suspend fun lectureFileKey(lectureId: Long): Pair<Long, String>? = dbQuery {
        Lectures.selectAll().where { Lectures.id eq lectureId }.singleOrNull()
            ?.let { it[Lectures.courseId].value to it[Lectures.fileKey] }
    }

    suspend fun deleteLecture(lectureId: Long): String? = dbQuery {
        val row = Lectures.selectAll().where { Lectures.id eq lectureId }.singleOrNull() ?: return@dbQuery null
        Lectures.deleteWhere { Lectures.id eq lectureId }
        row[Lectures.fileKey]
    }
}
