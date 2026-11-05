package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import ru.infoschool.db.Role
import ru.infoschool.db.SubmissionStatus
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.FileLinkDto
import ru.infoschool.models.ReviewRequest
import ru.infoschool.models.ReviewControlRequest
import ru.infoschool.models.UpdateAssignmentDeadlineRequest
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.HomeworkActionException
import ru.infoschool.storage.StorageService

fun Route.curatorRoutes(
    homeworkService: HomeworkService,
    storage: StorageService,
) {
    requireRole(Role.CURATOR) {
        route("/curator") {

            get("/assignments") {
                call.respond(homeworkService.assignmentsOfCurator(call.userPrincipal().userId))
            }

            get("/assignments/{id}/submissions") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(id)
                if (owner == null || owner.second != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому куратору"))
                    return@get
                }
                call.respond(homeworkService.submissionsOfAssignment(id))
            }

            get("/assignments/{id}/control") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (homeworkService.assignmentOwner(assignmentId)?.second != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому куратору"))
                }
                val session = homeworkService.latestControlSession(assignmentId, includeExpectedAnswer = true)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольных задач пока нет"))
                call.respond(session)
            }

            get("/controls/{id}") {
                val sessionId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val assignmentId = homeworkService.controlAssignmentId(sessionId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольная работа не найдена"))
                if (homeworkService.assignmentOwner(assignmentId)?.second != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к контрольной работе"))
                }
                call.respond(homeworkService.controlSession(sessionId, includeExpectedAnswer = true)!!)
            }

            post("/controls/{id}/review") {
                val sessionId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val request = call.receive<ReviewControlRequest>()
                if (homeworkService.reviewControl(sessionId, call.userPrincipal().userId, request)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.Conflict, ErrorResponse("Проверьте статус, комментарий и доступ к работе"))
                }
            }

            put("/assignments/{id}/deadline") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(id)
                if (owner == null || owner.second != call.userPrincipal().userId) {
                    return@put call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому куратору"))
                }
                val request = call.receive<UpdateAssignmentDeadlineRequest>()
                val dueDate = request.dueDate?.let {
                    runCatching { java.time.LocalDateTime.parse(it) }.getOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректная дата"))
                }
                try {
                    homeworkService.updateAssignmentDeadline(id, call.userPrincipal().userId, dueDate)
                    call.respond(HttpStatusCode.NoContent)
                } catch (error: HomeworkActionException) {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse(error.message))
                }
            }

            /** Детали решения: ответы ученика, результаты автопроверки, эталонные ответы. */
            get("/submissions/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val assignmentId = homeworkService.submissionAssignmentId(id)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Решение не найдено"))
                val owner = homeworkService.assignmentOwner(assignmentId)
                if (owner == null || owner.second != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к этому решению"))
                    return@get
                }
                call.respond(homeworkService.submissionDetails(id, includeCorrect = true)!!)
            }

            get("/submissions/{id}/file") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val submission = homeworkService.submissionFileKey(id)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Решение не найдено"))
                val owner = homeworkService.assignmentOwner(submission.first)
                if (owner == null || owner.second != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к этому решению"))
                    return@get
                }
                val url = storage.presignedGetUrl(storage.submissionsBucket, submission.second)
                call.respond(FileLinkDto(url, storage.presignTtlSeconds))
            }

            post("/submissions/{id}/review") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val req = call.receive<ReviewRequest>()
                if (runCatching { SubmissionStatus.valueOf(req.status.uppercase()) }.isFailure) {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестный статус: ${req.status}"))
                    return@post
                }
                if (req.grade != null && req.grade < 0) {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse("Оценка не может быть отрицательной"))
                    return@post
                }
                req.questionReviews.forEach { qr ->
                    if (qr.curatorScore != null && qr.curatorScore < 0) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("Баллы за вопрос не могут быть отрицательными"))
                        return@post
                    }
                }
                if (homeworkService.review(id, call.userPrincipal().userId, req)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.BadRequest, ErrorResponse("Проверьте доступ, баллы и список вопросов. Для статуса «Оценено» нужны оценки всех открытых вопросов; итог рассчитывается сервером."))
                }
            }
        }
    }
}
