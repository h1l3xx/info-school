package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.infoschool.models.ChangePasswordRequest
import ru.infoschool.models.ErrorResponse
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.CourseService
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.UserService

/** Общие эндпоинты, доступные всем аутентифицированным пользователям. */
fun Route.commonRoutes(
    courseService: CourseService,
    homeworkService: HomeworkService,
    userService: UserService,
) {
    route("/courses") {
        get {
            call.respond(courseService.listCourses())
        }
        get("/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
            val course = courseService.getCourse(id)
            if (course == null) call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
            else call.respond(course)
        }
        get("/{id}/homeworks") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
            call.respond(homeworkService.homeworksOfCourse(id))
        }
    }
    
    post("/change-password") {
        val req = call.receive<ChangePasswordRequest>()
        
        if (req.newPassword.length < 8) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Новый пароль должен быть не менее 8 символов"))
            return@post
        }
        
        if (req.currentPassword == req.newPassword) {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Новый пароль должен отличаться от текущего"))
            return@post
        }
        
        val userId = call.userPrincipal().userId
        val success = userService.changePassword(userId, req.currentPassword, req.newPassword)
        
        if (success) {
            call.respond(HttpStatusCode.NoContent)
        } else {
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неверный текущий пароль"))
        }
    }
}
