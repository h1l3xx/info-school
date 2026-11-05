package ru.infoschool.routes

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
import kotlinx.serialization.json.Json
import ru.infoschool.config.AppConfig
import ru.infoschool.db.ExamKind
import ru.infoschool.db.Role
import ru.infoschool.db.TaskDifficulty
import ru.infoschool.models.BankAttemptRequest
import ru.infoschool.models.BankTaskRequest
import ru.infoschool.models.ErrorResponse
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.TaskBankService
import ru.infoschool.storage.FileValidation
import ru.infoschool.storage.StorageService

private data class BankFilters(
    val exam: ExamKind?, val number: Int?, val difficulty: TaskDifficulty?, val topicId: Long?,
    val page: Int, val size: Int,
)

private fun RoutingCall.bankFilters(): BankFilters? {
    val examValue = request.queryParameters["exam"]
    val exam = examValue?.let { runCatching { ExamKind.valueOf(it.uppercase()) }.getOrNull() }
    if (examValue != null && exam == null) return null
    val difficultyValue = request.queryParameters["difficulty"]
    val difficulty = difficultyValue?.let { runCatching { TaskDifficulty.valueOf(it.uppercase()) }.getOrNull() }
    if (difficultyValue != null && difficulty == null) return null
    val numberValue = request.queryParameters["taskNumber"]
    val number = numberValue?.toIntOrNull()
    if (numberValue != null && (number == null || number !in 1..27)) return null
    val topicValue = request.queryParameters["topicId"]
    val topicId = topicValue?.toLongOrNull()
    if (topicValue != null && topicId == null) return null
    val pageValue = request.queryParameters["page"]
    val page = pageValue?.toIntOrNull() ?: 1
    if (page < 1 || page > 100_000) return null
    return BankFilters(exam, number, difficulty, topicId, page, 50)
}

fun Route.taskBankRoutes(config: AppConfig, service: TaskBankService, storage: StorageService) {
    requireRole(Role.ADMIN) {
        route("/admin/task-bank") {
            get("/control-options") {
                call.respond(service.controlOptions(call.request.queryParameters["q"].orEmpty()))
            }
            get {
                val filters = call.bankFilters()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректные фильтры"))
                call.respond(service.adminPage(filters.exam, filters.number, filters.difficulty, filters.topicId, filters.page, filters.size))
            }
            get("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                call.respond(service.adminTask(id) ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Задача не найдена")))
            }
            post {
                val maxMb = minOf(config.upload.maxLectureSizeMb, 50L)
                val multipart = call.readMultipartWithFiles(maxMb * 1024 * 1024)
                try {
                    val data = multipart.fields["data"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Поле 'data' не передано"))
                    val request = runCatching { Json.decodeFromString<BankTaskRequest>(data) }.getOrNull()
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат задачи"))
                    service.validate(request)?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    val file = multipart.files["file"]
                    if (multipart.files.keys.any { it != "file" }) return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестное поле файла"))
                    file?.let {
                        FileValidation.checkHomeworkAttachment(it.fileName, it.contentType, it.size, maxMb)
                            ?.let { error -> return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(error)) }
                    }
                    val id = try { service.create(request, call.userPrincipal().userId) }
                        catch (error: IllegalArgumentException) { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(error.message ?: "Ошибка")) }
                    if (file != null) {
                        val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                        val key = storage.upload(storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size)
                        service.attachFile(id, key, contentType, file.size)
                    }
                    call.respond(HttpStatusCode.Created, service.adminTask(id)!!)
                } finally {
                    multipart.close()
                }
            }
            put("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val maxMb = minOf(config.upload.maxLectureSizeMb, 50L)
                val multipart = call.readMultipartWithFiles(maxMb * 1024 * 1024)
                try {
                    val data = multipart.fields["data"]
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Поле 'data' не передано"))
                    val request = runCatching { Json.decodeFromString<BankTaskRequest>(data) }.getOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат задачи"))
                    service.validate(request)?.let { return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                    val file = multipart.files["file"]
                    if (multipart.files.keys.any { it != "file" }) return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестное поле файла"))
                    file?.let {
                        FileValidation.checkHomeworkAttachment(it.fileName, it.contentType, it.size, maxMb)
                            ?.let { error -> return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse(error)) }
                    }
                    val updated = try { service.update(id, request) }
                        catch (error: IllegalArgumentException) { return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse(error.message ?: "Ошибка")) }
                    if (!updated) return@put call.respond(HttpStatusCode.NotFound, ErrorResponse("Задача не найдена"))
                    if (file != null) {
                        val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                        val key = storage.upload(storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size)
                        service.attachFile(id, key, contentType, file.size)
                    }
                    call.respond(service.adminTask(id)!!)
                } finally {
                    multipart.close()
                }
            }
            delete("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                if (service.archive(id)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, ErrorResponse("Задача не найдена"))
            }
        }
    }

    requireRole(Role.STUDENT) {
        route("/student/task-bank") {
            get {
                val filters = call.bankFilters()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректные фильтры"))
                call.respond(service.studentPage(call.userPrincipal().userId, filters.exam, filters.number, filters.difficulty, filters.topicId, filters.page, filters.size))
            }
            get("/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                call.respond(service.task(id, call.userPrincipal().userId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Задача не найдена")))
            }
            post("/{id}/attempts") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val request = call.receive<BankAttemptRequest>()
                val attempt = try { service.submit(id, call.userPrincipal().userId, request.answer) }
                    catch (error: IllegalArgumentException) { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(error.message ?: "Ошибка")) }
                call.respond(HttpStatusCode.Created, attempt
                    ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Задача не найдена")))
            }
        }
    }
}
