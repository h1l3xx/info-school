package ru.infoschool.routes

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import ru.infoschool.config.AppConfig
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.FileLinkDto
import ru.infoschool.models.SaveDraftRequest
import ru.infoschool.models.SubmitAnswersRequest
import ru.infoschool.models.SubmitControlRequest
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.CourseService
import ru.infoschool.services.HomeworkActionError
import ru.infoschool.services.HomeworkActionException
import ru.infoschool.services.HomeworkService
import ru.infoschool.storage.FileValidation
import ru.infoschool.services.StatsService
import ru.infoschool.storage.StorageService
import java.nio.file.Path

fun Route.studentRoutes(
    config: AppConfig,
    courseService: CourseService,
    homeworkService: HomeworkService,
    statsService: StatsService,
    storage: StorageService,
) {
    val studentUploadTempDirectory = Path.of(
        System.getenv("STUDENT_UPLOAD_TEMP_DIR") ?: System.getProperty("java.io.tmpdir")
    )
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
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                    return@get
                }
                val details = homeworkService.homeworkDetailsForAssignment(assignmentId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Задание не найдено"))
                call.respond(details)
            }

            get("/assignments/{id}/solution-video") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                val video = homeworkService.solutionVideoForAssignment(assignmentId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Разбор пока недоступен"))
                call.respond(video)
            }

            get("/assignments/{id}/control") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                val session = homeworkService.latestControlSession(assignmentId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольные задачи пока не выданы"))
                call.respond(session)
            }

            post("/controls/{id}/submit") {
                val sessionId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val assignmentId = homeworkService.controlAssignmentId(sessionId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольная работа не найдена"))
                if (homeworkService.assignmentOwner(assignmentId, activeOnly = true)?.first != call.userPrincipal().userId) {
                    return@post call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к контрольной работе"))
                }
                val request = call.receive<SubmitControlRequest>()
                if (homeworkService.submitControl(sessionId, request)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.Conflict, ErrorResponse("Добавьте ответ или файл к каждой контрольной задаче либо обновите страницу"))
                }
            }

            post("/controls/{id}/questions/{questionId}/attachments") {
                val sessionId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val questionId = call.parameters["questionId"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id задачи"))
                val assignmentId = homeworkService.controlAssignmentId(sessionId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольная работа не найдена"))
                if (homeworkService.assignmentOwner(assignmentId, activeOnly = true)?.first != call.userPrincipal().userId) {
                    return@post call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к контрольной работе"))
                }
                val maxBytes = minOf(config.upload.maxSubmissionSizeMb, 10L) * 1024 * 1024
                val multipart = call.readMultipart(maxBytes, maxBytes + 1024 * 1024, studentUploadTempDirectory)
                try {
                    val file = multipart.file
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Файл не передан"))
                    val contentType = FileValidation.submissionAttachmentContentType(file.fileName, file.contentType)
                    FileValidation.checkSubmissionAttachment(file.fileName, file.contentType, file.size, 10L)
                        ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    if (contentType in FileValidation.submissionImageTypes) {
                        FileValidation.checkImageSignature(contentType, file.stream())
                            ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    }
                    val key = storage.upload(storage.submissionsBucket, file.fileName, contentType!!, file.stream(), file.size)
                    try {
                        call.respond(HttpStatusCode.Created, homeworkService.addControlAttachment(sessionId, questionId, key, file.fileName, contentType, file.size))
                    } catch (error: HomeworkActionException) {
                        storage.delete(storage.submissionsBucket, key)
                        call.respondHomeworkError(error)
                    }
                } finally {
                    multipart.close()
                }
            }

            delete("/controls/{id}/attachments/{attachmentId}") {
                val sessionId = call.parameters["id"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val attachmentId = call.parameters["attachmentId"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id файла"))
                val assignmentId = homeworkService.controlAssignmentId(sessionId)
                    ?: return@delete call.respond(HttpStatusCode.NotFound, ErrorResponse("Контрольная работа не найдена"))
                if (homeworkService.assignmentOwner(assignmentId, activeOnly = true)?.first != call.userPrincipal().userId) {
                    return@delete call.respond(HttpStatusCode.Forbidden, ErrorResponse("Нет доступа к контрольной работе"))
                }
                val key = homeworkService.removeControlAttachment(sessionId, attachmentId)
                    ?: return@delete call.respond(HttpStatusCode.NotFound, ErrorResponse("Файл не найден"))
                storage.delete(storage.submissionsBucket, key)
                call.respond(HttpStatusCode.NoContent)
            }

            get("/assignments/{id}/attempt/availability") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                call.respond(homeworkService.attemptAvailability(assignmentId))
            }

            post("/assignments/{id}/attempt/start") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@post call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                try {
                    call.respond(HttpStatusCode.Created, homeworkService.startAttempt(assignmentId))
                } catch (error: HomeworkActionException) {
                    call.respondHomeworkError(error)
                }
            }

            get("/assignments/{id}/draft") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                val draft = homeworkService.currentAttempt(assignmentId)
                if (draft == null) call.respond(HttpStatusCode.NoContent) else call.respond(draft)
            }

            put("/assignments/{id}/draft") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@put call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                try {
                    call.respond(homeworkService.saveDraft(assignmentId, call.receive<SaveDraftRequest>()))
                } catch (error: HomeworkActionException) {
                    call.respondHomeworkError(error)
                }
            }

            post("/assignments/{id}/questions/{questionId}/attachments") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val questionId = call.parameters["questionId"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id вопроса"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@post call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                try {
                    homeworkService.checkDraftAttachmentAllowed(assignmentId, questionId)
                } catch (error: HomeworkActionException) {
                    return@post call.respondHomeworkError(error)
                }
                val maxImageSizeMb = minOf(config.upload.maxSubmissionSizeMb, 10L)
                val maxBytes = maxImageSizeMb * 1024 * 1024
                // Multipart framing needs a little headroom, but not an unlimited body.
                if (call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()?.let { it > maxBytes + 1024 * 1024 } == true) {
                    return@post call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("Файл превышает допустимый размер"))
                }
                val multipart = call.readMultipart(maxBytes, maxBytes + 1024 * 1024, studentUploadTempDirectory)
                try {
                    val file = multipart.file
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Файл не передан"))
                    val contentType = FileValidation.submissionAttachmentContentType(file.fileName, file.contentType)
                    FileValidation.checkSubmissionAttachment(file.fileName, file.contentType, file.size, maxImageSizeMb)
                        ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    if (contentType in FileValidation.submissionImageTypes) {
                        FileValidation.checkImageSignature(contentType, file.stream())
                            ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    }
                    val key = storage.upload(
                        storage.submissionsBucket,
                        file.fileName,
                        contentType!!,
                        file.stream(),
                        file.size,
                    )
                    try {
                        call.respond(
                            HttpStatusCode.Created,
                            homeworkService.addDraftAttachment(
                                assignmentId,
                                questionId,
                                key,
                                file.fileName,
                                contentType,
                                file.size,
                            ),
                        )
                    } catch (error: HomeworkActionException) {
                        storage.delete(storage.submissionsBucket, key)
                        call.respondHomeworkError(error)
                    }
                } finally {
                    multipart.close()
                }
            }

            delete("/assignments/{id}/attachments/{attachmentId}") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val attachmentId = call.parameters["attachmentId"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id файла"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    return@delete call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                }
                val key = try {
                    homeworkService.removeDraftAttachment(assignmentId, attachmentId)
                } catch (error: HomeworkActionException) {
                    return@delete call.respondHomeworkError(error)
                } ?: return@delete call.respond(HttpStatusCode.NotFound, ErrorResponse("Файл не найден"))
                storage.delete(storage.submissionsBucket, key)
                call.respond(HttpStatusCode.NoContent)
            }

            /**
             * Отправка решения: JSON с ответами на вопросы.
             * Закрытые вопросы проверяются автоматически, открытые — куратором.
             */
            post("/assignments/{id}/submissions") {
                val assignmentId = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
                if (owner == null || owner.first != call.userPrincipal().userId) {
                    call.respond(HttpStatusCode.Forbidden, ErrorResponse("Задание не назначено этому ученику"))
                    return@post
                }
                val req = call.receive<SubmitAnswersRequest>()
                try {
                    val result = homeworkService.submitAnswers(assignmentId, req.answers, req.comment)
                    call.respond(HttpStatusCode.Created, result)
                } catch (error: HomeworkActionException) {
                    call.respondHomeworkError(error)
                }
            }

            get("/assignments/{id}/submissions") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val owner = homeworkService.assignmentOwner(id, activeOnly = true)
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
                val owner = homeworkService.assignmentOwner(assignmentId, activeOnly = true)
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

private suspend fun RoutingCall.respondHomeworkError(error: HomeworkActionException) {
    val status = when (error.reason) {
        HomeworkActionError.NOT_FOUND -> HttpStatusCode.NotFound
        HomeworkActionError.REVISION_CONFLICT,
        HomeworkActionError.DEADLINE_PASSED,
        HomeworkActionError.ATTEMPT_LIMIT,
        HomeworkActionError.TIMER_EXPIRED,
        HomeworkActionError.ATTEMPT_NOT_STARTED,
        HomeworkActionError.ATTEMPT_ALREADY_PENDING,
        HomeworkActionError.ATTACHMENT_LIMIT -> HttpStatusCode.Conflict
        HomeworkActionError.INVALID_PAYLOAD -> HttpStatusCode.BadRequest
    }
    respond(status, ErrorResponse(error.message))
}
