package ru.infoschool.routes

import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import ru.infoschool.models.ErrorResponse
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.StatisticsService

fun Route.statisticsRoutes(statisticsService: StatisticsService) {
    route("/statistics") {
        // Студент может получить свою статистику
        get("/my") {
            val userId = call.userPrincipal().userId
            val topicIdFilter = call.request.queryParameters["topicId"]?.toLongOrNull()
            call.respond(statisticsService.getStudentStatistics(userId, topicIdFilter))
        }

        // Куратор/Админ/Родитель может получить статистику студента
        get("/student/{studentId}") {
            val studentId = call.parameters["studentId"]?.toLongOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный studentId"))
            val topicIdFilter = call.request.queryParameters["topicId"]?.toLongOrNull()
            println("DEBUG: GET /statistics/student/$studentId?topicId=$topicIdFilter")
            call.respond(statisticsService.getStudentStatistics(studentId, topicIdFilter))
        }

        // Админ может получить агрегированную статистику по всем студентам
        get("/aggregated") {
            val topicIdFilter = call.request.queryParameters["topicId"]?.toLongOrNull()
            call.respond(statisticsService.getAggregatedStatistics(topicIdFilter))
        }
    }
}
