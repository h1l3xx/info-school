package ru.infoschool.services

import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import ru.infoschool.db.*
import ru.infoschool.models.CreateUserRequest
import ru.infoschool.models.UpdateUserRequest
import ru.infoschool.models.UserDto
import ru.infoschool.security.PasswordService
import java.time.LocalDateTime

class UserService {

    private fun toDto(row: ResultRow) = UserDto(
        id = row[Users.id].value,
        email = row[Users.email],
        fullName = row[Users.fullName],
        role = row[Users.role].name,
        active = row[Users.active],
        targetScore = row[Users.targetScore],
    )

    suspend fun findByEmail(email: String): Pair<UserDto, String>? = dbQuery {
        Users.selectAll().where { Users.email eq email }.singleOrNull()
            ?.let { toDto(it) to it[Users.passwordHash] }
    }

    suspend fun findById(id: Long): UserDto? = dbQuery {
        Users.selectAll().where { Users.id eq id }.singleOrNull()?.let(::toDto)
    }

    suspend fun list(role: Role? = null): List<UserDto> = dbQuery {
        val query = Users.selectAll()
        if (role != null) query.where { Users.role eq role }
        query.orderBy(Users.id).map(::toDto)
    }

    suspend fun create(req: CreateUserRequest): UserDto {
        require(req.targetScore == null || req.targetScore in 0..100) { "Цель ЕГЭ должна быть от 0 до 100" }
        val role = Role.valueOf(req.role.uppercase())
        val hash = PasswordService.hash(req.password)
        val id = dbQuery {
            Users.insertAndGetId {
                it[email] = req.email.lowercase().trim()
                it[passwordHash] = hash
                it[fullName] = req.fullName
                it[this.role] = role
                it[targetScore] = req.targetScore
                it[createdAt] = LocalDateTime.now()
            }.value
        }
        return UserDto(id, req.email.lowercase().trim(), req.fullName, role.name, active = true, targetScore = req.targetScore)
    }

    suspend fun update(id: Long, req: UpdateUserRequest): Boolean = dbQuery {
        require(req.targetScore == null || req.targetScore in 0..100) { "Цель ЕГЭ должна быть от 0 до 100" }
        Users.update({ Users.id eq id }) {
            req.fullName?.let { name -> it[fullName] = name }
            req.password?.let { pwd -> it[passwordHash] = PasswordService.hash(pwd) }
            req.active?.let { a -> it[active] = a }
            req.targetScore?.let { ts -> it[targetScore] = ts }
            if (req.clearTargetScore) it[targetScore] = null
        } > 0
    }

    suspend fun deactivate(id: Long): Boolean = dbQuery {
        Users.update({ Users.id eq id }) { it[active] = false } > 0
    }

    suspend fun delete(id: Long): Boolean = dbQuery {
        // Удаляем связи с родителями
        ParentStudents.deleteWhere { (ParentStudents.parentId eq id) or (ParentStudents.studentId eq id) }
        
        // Удаляем связи с кураторами
        CuratorStudents.deleteWhere { (CuratorStudents.curatorId eq id) or (CuratorStudents.studentId eq id) }
        
        // Удаляем записи на курсы
        CourseEnrollments.deleteWhere { CourseEnrollments.studentId eq id }
        
        // Для удаления назначений нужно сначала удалить связанные submission answers и submissions
        val assignments = HomeworkAssignments.selectAll()
            .where { (HomeworkAssignments.studentId eq id) or (HomeworkAssignments.curatorId eq id) }
            .map { it[HomeworkAssignments.id].value }
        
        if (assignments.isNotEmpty()) {
            val submissions = Submissions.selectAll()
                .where { Submissions.assignmentId inList assignments }
                .map { it[Submissions.id].value }
            
            if (submissions.isNotEmpty()) {
                SubmissionAnswers.deleteWhere { SubmissionAnswers.submissionId inList submissions }
                Submissions.deleteWhere { Submissions.id inList submissions }
            }
            
            HomeworkAssignments.deleteWhere { HomeworkAssignments.id inList assignments }
        }
        
        // Удаляем пользователя
        Users.deleteWhere { Users.id eq id } > 0
    }

    suspend fun linkParent(parentId: Long, studentId: Long): Boolean = dbQuery {
        val parentOk = Users.selectAll()
            .where { (Users.id eq parentId) and (Users.role eq Role.PARENT) }.any()
        val studentOk = Users.selectAll()
            .where { (Users.id eq studentId) and (Users.role eq Role.STUDENT) }.any()
        if (!parentOk || !studentOk) return@dbQuery false
        val exists = ParentStudents.selectAll()
            .where { (ParentStudents.parentId eq parentId) and (ParentStudents.studentId eq studentId) }
            .any()
        if (!exists) {
            ParentStudents.insert {
                it[this.parentId] = parentId
                it[this.studentId] = studentId
            }
        }
        true
    }

    suspend fun unlinkParent(parentId: Long, studentId: Long): Boolean = dbQuery {
        ParentStudents.deleteWhere {
            (ParentStudents.parentId eq parentId) and (ParentStudents.studentId eq studentId)
        } > 0
    }

    suspend fun childrenOf(parentId: Long): List<UserDto> = dbQuery {
        ParentStudents
            .join(Users, JoinType.INNER, ParentStudents.studentId, Users.id)
            .selectAll()
            .where { ParentStudents.parentId eq parentId }
            .map(::toDto)
    }

    suspend fun parentsOf(studentId: Long): List<UserDto> = dbQuery {
        ParentStudents
            .join(Users, JoinType.INNER, ParentStudents.parentId, Users.id)
            .selectAll()
            .where { ParentStudents.studentId eq studentId }
            .map(::toDto)
    }

    suspend fun isParentOf(parentId: Long, studentId: Long): Boolean = dbQuery {
        ParentStudents.selectAll()
            .where { (ParentStudents.parentId eq parentId) and (ParentStudents.studentId eq studentId) }
            .any()
    }

    suspend fun isCuratorOf(curatorId: Long, studentId: Long): Boolean = dbQuery {
        CuratorStudents.selectAll().where {
            (CuratorStudents.curatorId eq curatorId) and (CuratorStudents.studentId eq studentId)
        }.any() || HomeworkAssignments.selectAll().where {
            (HomeworkAssignments.curatorId eq curatorId) and (HomeworkAssignments.studentId eq studentId)
        }.any()
    }

    suspend fun assignCurator(studentId: Long, curatorId: Long): Boolean = dbQuery {
        val curatorOk = Users.selectAll()
            .where { (Users.id eq curatorId) and (Users.role eq Role.CURATOR) }.any()
        val studentOk = Users.selectAll()
            .where { (Users.id eq studentId) and (Users.role eq Role.STUDENT) }.any()
        if (!curatorOk || !studentOk) return@dbQuery false
        val exists = CuratorStudents.selectAll()
            .where { (CuratorStudents.curatorId eq curatorId) and (CuratorStudents.studentId eq studentId) }
            .any()
        if (!exists) {
            CuratorStudents.insert {
                it[this.curatorId] = curatorId
                it[this.studentId] = studentId
            }
        }
        true
    }

    suspend fun unassignCurator(studentId: Long, curatorId: Long): Boolean = dbQuery {
        CuratorStudents.deleteWhere {
            (CuratorStudents.curatorId eq curatorId) and (CuratorStudents.studentId eq studentId)
        } > 0
    }

    suspend fun curatorsOf(studentId: Long): List<UserDto> = dbQuery {
        CuratorStudents
            .join(Users, JoinType.INNER, CuratorStudents.curatorId, Users.id)
            .selectAll()
            .where { CuratorStudents.studentId eq studentId }
            .map(::toDto)
    }

    suspend fun studentsOf(curatorId: Long): List<UserDto> = dbQuery {
        CuratorStudents
            .join(Users, JoinType.INNER, CuratorStudents.studentId, Users.id)
            .selectAll()
            .where { CuratorStudents.curatorId eq curatorId }
            .map(::toDto)
    }

    suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String): Boolean = dbQuery {
        val user = Users.selectAll().where { Users.id eq userId }.singleOrNull() ?: return@dbQuery false
        
        // Проверка текущего пароля
        if (!PasswordService.verify(currentPassword, user[Users.passwordHash])) {
            return@dbQuery false
        }
        
        // Обновление пароля
        val newHash = PasswordService.hash(newPassword)
        Users.update({ Users.id eq userId }) {
            it[passwordHash] = newHash
        } > 0
    }

    suspend fun seedAdmin(email: String, password: String) {
        val exists = dbQuery {
            Users.selectAll().where { Users.role eq Role.ADMIN }.any()
        }
        if (!exists) {
            create(CreateUserRequest(email, password, "Администратор", Role.ADMIN.name))
        }
    }
}
