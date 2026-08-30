package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.StatsService
import ru.infoschool.services.UserService

fun Route.parentRoutes(
    userService: UserService,
    homeworkService: HomeworkService,
    statsService: StatsService,
) {
    requireRole(Role.PARENT) {
        route("/parent") {

            get("/children") {
                call.respond(userService.childrenOf(call.userPrincipal().userId))
            }

            get("/children/{id}/stats") {
                val studentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (!userService.isParentOf(call.userPrincipal().userId, studentId)) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Ученик не закреплён за этим родителем"))
                    return@get
                }
                val stats = statsService.studentStats(studentId)
                if (stats == null) call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не найден"))
                else call.respond(stats)
            }

            get("/children/{id}/assignments") {
                val studentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (!userService.isParentOf(call.userPrincipal().userId, studentId)) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Ученик не закреплён за этим родителем"))
                    return@get
                }
                call.respond(homeworkService.assignmentsOfStudent(studentId))
            }
        }
    }
}
