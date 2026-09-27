package ru.infoschool.routes

import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.TopicRequest
import ru.infoschool.services.TopicService
import ru.infoschool.db.Role
import ru.infoschool.security.requireRole

fun Route.topicRoutes(topicService: TopicService) {
    route("/topics") {
        get {
            call.respond(topicService.list())
        }
        get("/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
            val topic = topicService.findById(id)
            if (topic == null) call.respond(HttpStatusCode.NotFound, ErrorResponse("Тема не найдена"))
            else call.respond(topic)
        }
    }

    route("/admin/topics") {
        requireRole(Role.ADMIN) {
            post {
                val req = call.receive<TopicRequest>()
                call.respond(HttpStatusCode.Created, topicService.create(req))
            }
            put("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val req = call.receive<TopicRequest>()
                if (topicService.update(id, req)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, ErrorResponse("Тема не найдена"))
            }
            delete("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (topicService.delete(id)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, ErrorResponse("Тема не найдена"))
            }
        }
    }
}
