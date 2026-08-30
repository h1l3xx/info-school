package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.infoschool.config.AppConfig
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.FileLinkDto
import ru.infoschool.models.SubmitAnswersRequest
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.CourseService
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.StatsService
import ru.infoschool.storage.StorageService

fun Route.studentRoutes(
    config: AppConfig,
    courseService: CourseService,
    homeworkService: HomeworkService,
    statsService: StatsService,
    storage: StorageService,
) {
    requireRole(Role.STUDENT) {
        route("/student") {

            get("/courses") {
                call.respond(courseService.coursesOfStudent(call.userPrincipal().userId))
            }

            get("/courses/{id}/lectures") {
                val courseId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (!courseService.isEnrolled(courseId, call.userPrincipal().userId)) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Вы не записаны на этот курс"))
                    return@get
                }
                call.respond(courseService.lecturesOfCourse(courseId))
            }

            /**
             * Получение ссылки на лекцию: backend проверяет права
             * и возвращает presigned-ссылку, файл отдаёт Nginx + MinIO.
             */
            get("/lectures/{id}/file") {
                val lectureId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val lecture = courseService.lectureFileKey(lectureId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Лекция не найдена"))
                if (!courseService.isEnrolled(lecture.first, call.userPrincipal().userId)) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Вы не записаны на этот курс"))
                    return@get
                }
                val url = storage.presignedGetUrl(storage.lecturesBucket, lecture.second)
                call.respond(FileLinkDto(url, storage.presignTtlSeconds))
            }

            get("/assignments") {
                call.respond(homeworkService.assignmentsOfStudent(call.userPrincipal().userId))
            }

            /** Вопросы теста по назначению (без эталонных ответов). */
            get("/assignments/{id}/homework") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                    return@get
                }
                val homeworkId = homeworkService.assignmentHomeworkId(assignmentId)!!
                val details = homeworkService.homeworkDetails(homeworkId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Задание не найдено"))
                call.respond(details)
            }

            /**
             * Отправка решения: JSON с ответами на вопросы.
             * Закрытые вопросы проверяются автоматически, открытые — куратором.
             */
            post("/assignments/{id}/submissions") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                    return@post
                }
                val req = call.receive<SubmitAnswersRequest>()
                val result = homeworkService.submitAnswers(assignmentId, req.answers, req.comment)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Назначение не найдено"))
                call.respond(HttpStatusCode.Created, result)
            }

            get("/assignments/{id}/submissions") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(id)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                    return@get
                }
                call.respond(homeworkService.submissionsOfAssignment(id))
            }

            /** Детали своего решения — без эталонных ответов. */
            get("/submissions/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val assignmentId = homeworkService.submissionAssignmentId(id)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Решение не найдено"))
                val owner = homeworkService.assignmentOwner(assignmentId)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к этому решению"))
                    return@get
                }
                call.respond(homeworkService.submissionDetails(id, includeCorrect = false)!!)
            }

            get("/stats") {
                val stats = statsService.studentStats(call.userPrincipal().userId)
                if (stats == null) call.respond(HttpStatusCode.NotFound, ErrorResponse("Статистика не найдена"))
                else call.respond(stats)
            }
        }
    }
}
