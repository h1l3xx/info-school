package ru.infoschool.routes

import io.ktor.http.*
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.*
import io.ktor.server.routing.*
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.StatisticsService
import ru.infoschool.services.UserService
import java.time.LocalDate

private fun ApplicationCall.invalidTopicFilter(): Boolean {
    val raw = request.queryParameters["topicId"] ?: return false
    return raw.toLongOrNull()?.let { it <= 0 } ?: true
}

fun Route.statisticsRoutes(statisticsService: StatisticsService, userService: UserService) {
    route("/statistics") {
        requireRole(Role.STUDENT) {
            get("/my") {
                if (call.invalidTopicFilter()) return@get call.respond(
                    HttpStatusCode.BadRequest, ErrorResponse("Некорректный topicId"))
                call.respond(statisticsService.getStudentStatistics(
                    call.userPrincipal().userId, call.request.queryParameters["topicId"]?.toLong()))
            }
        }
        get("/student/{studentId}") {
            val studentId = call.parameters["studentId"]?.toLongOrNull()?.takeIf { it > 0 }
                ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный studentId"))
            val principal = call.userPrincipal()
            val allowed = when (principal.role) {
                Role.ADMIN -> true
                Role.STUDENT -> principal.userId == studentId
                Role.PARENT -> userService.isParentOf(principal.userId, studentId)
                Role.CURATOR -> userService.isCuratorOf(principal.userId, studentId)
            }
            if (!allowed) return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Недостаточно прав"))
            if (userService.findById(studentId)?.role != Role.STUDENT.name)
                return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не найден"))
            if (call.invalidTopicFilter()) return@get call.respond(
                HttpStatusCode.BadRequest, ErrorResponse("Некорректный topicId"))
            call.respond(statisticsService.getStudentStatistics(
                studentId, call.request.queryParameters["topicId"]?.toLong()))
        }
        requireRole(Role.ADMIN) {
            get("/aggregated") {
                if (call.invalidTopicFilter()) return@get call.respond(
                    HttpStatusCode.BadRequest, ErrorResponse("Некорректный topicId"))
                call.respond(statisticsService.getAggregatedStatistics(call.request.queryParameters["topicId"]?.toLong()))
            }
            get("/period") {
                val query = call.request.queryParameters
                val from = query["from"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val to = query["to"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (from == null || to == null || from.isAfter(to)) return@get call.respond(
                    HttpStatusCode.BadRequest, ErrorResponse("Укажите корректный период: from не позже to"))
                if (call.invalidTopicFilter()) return@get call.respond(
                    HttpStatusCode.BadRequest, ErrorResponse("Некорректный topicId"))
                val studentRaw = query["studentId"]
                val studentId = studentRaw?.toLongOrNull()?.takeIf { it > 0 }
                if (studentRaw != null && studentId == null) return@get call.respond(
                    HttpStatusCode.BadRequest, ErrorResponse("Некорректный studentId"))
                if (studentId != null && userService.findById(studentId)?.role != Role.STUDENT.name)
                    return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не найден"))
                call.respond(statisticsService.getPeriodStatistics(from, to, studentId, query["topicId"]?.toLong()))
            }
        }
    }
}
