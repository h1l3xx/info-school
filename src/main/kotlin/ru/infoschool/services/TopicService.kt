package ru.infoschool.services

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import ru.infoschool.db.Topics
import ru.infoschool.db.dbQuery
import ru.infoschool.models.TopicDto
import ru.infoschool.models.TopicRequest
import java.time.LocalDateTime

class TopicService {

    private fun toDto(row: ResultRow) = TopicDto(
        id = row[Topics.id].value,
        name = row[Topics.name],
        description = row[Topics.description],
        color = row[Topics.color],
    )

    suspend fun list(): List<TopicDto> = dbQuery {
        Topics.selectAll().orderBy(Topics.name).map(::toDto)
    }

    suspend fun findById(id: Long): TopicDto? = dbQuery {
        Topics.selectAll().where { Topics.id eq id }.singleOrNull()?.let(::toDto)
    }

    suspend fun create(req: TopicRequest): TopicDto {
        val id = dbQuery {
            Topics.insertAndGetId {
                it[name] = req.name
                it[description] = req.description
                it[color] = req.color
                it[createdAt] = LocalDateTime.now()
            }.value
        }
        return TopicDto(id, req.name, req.description, req.color)
    }

    suspend fun update(id: Long, req: TopicRequest): Boolean = dbQuery {
        Topics.update({ Topics.id eq id }) {
            it[name] = req.name
            it[description] = req.description
            it[color] = req.color
        } > 0
    }

    suspend fun delete(id: Long): Boolean = dbQuery {
        Topics.deleteWhere { Topics.id eq id } > 0
    }
}
