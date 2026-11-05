package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import ru.infoschool.config.AppConfig
import ru.infoschool.db.QuestionType
import ru.infoschool.db.Role
import ru.infoschool.models.AssignHomeworkRequest
import ru.infoschool.models.CourseRequest
import ru.infoschool.models.CreateUserRequest
import ru.infoschool.models.EnrollRequest
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.HomeworkRequest
import ru.infoschool.models.QuestionRequest
import ru.infoschool.models.AssignCuratorRequest
import ru.infoschool.models.BulkAssignHomeworkRequest
import ru.infoschool.models.LinkParentRequest
import ru.infoschool.models.UpdateUserRequest
import ru.infoschool.security.requireRole
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.CourseService
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.HomeworkActionException
import ru.infoschool.services.StatsService
import ru.infoschool.services.UserService
import ru.infoschool.storage.FileValidation
import ru.infoschool.storage.StorageService

private fun validateAnalog(question: QuestionRequest, hasAnalogFile: Boolean, allowLegacyBlank: Boolean = false): String? = when (question.analogSource.uppercase()) {
    "MANUAL" -> when {
        (question.analogText.isBlank() && !allowLegacyBlank) || question.analogText.length > 20_000 -> "Добавьте контрольный аналог к каждому вопросу (до 20 000 символов)"
        question.analogExpectedAnswer.length > 2_000 -> "Эталон контрольного аналога слишком длинный"
        else -> null
    }
    "BANK_TASK" -> when {
        question.analogBankTaskId == null || question.analogBankTaskId <= 0 -> "Выберите задачу РНО из закрытого банка"
        hasAnalogFile -> "Файл задачи из банка прикрепляется в самом банке"
        else -> null
    }
    else -> "Неизвестный источник контрольного аналога"
}

fun Route.adminRoutes(
    config: AppConfig,
    userService: UserService,
    courseService: CourseService,
    homeworkService: HomeworkService,
    statsService: StatsService,
    storage: StorageService,
) {
    requireRole(Role.ADMIN) {
        route("/admin") {

            // ---------- Пользователи ----------
            route("/users") {
                get {
                    val role = call.request.queryParameters["role"]
                        ?.let { runCatching { Role.valueOf(it.uppercase()) }.getOrNull() }
                    call.respond(userService.list(role))
                }
                post {
                    val req = call.receive<CreateUserRequest>()
                    if (req.targetScore != null && req.targetScore !in 0..100) {
                        return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Цель ЕГЭ должна быть от 0 до 100"))
                    }
                    if (runCatching { Role.valueOf(req.role.uppercase()) }.isFailure) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестная роль: ${req.role}"))
                        return@post
                    }
                    if (req.password.length < 8) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("Пароль должен быть не короче 8 символов"))
                        return@post
                    }
                    if (userService.findByEmail(req.email.lowercase().trim()) != null) {
                        call.respond(HttpStatusCode.Conflict, ErrorResponse("Email уже зарегистрирован"))
                        return@post
                    }
                    val user = userService.create(req)
                    // Если создается студент и указан куратор, привязываем
                    if (req.role.uppercase() == "STUDENT" && req.curatorId != null) {
                        userService.assignCurator(user.id, req.curatorId)
                    }
                    call.respond(HttpStatusCode.Created, user)
                }
                put("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    val req = call.receive<UpdateUserRequest>()
                    if (req.targetScore != null && req.targetScore !in 0..100) {
                        return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Цель ЕГЭ должна быть от 0 до 100"))
                    }
                    if (userService.update(id, req)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Пользователь не найден"))
                }
                put("/{id}/deactivate") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (userService.deactivate(id)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Пользователь не найден"))
                }
                delete("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (userService.delete(id)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Пользователь не найден"))
                }
            }

            // ---------- Связь родитель — ученик ----------
            post("/parent-links") {
                val req = call.receive<LinkParentRequest>()
                if (userService.linkParent(req.parentId, req.studentId)) call.respond(HttpStatusCode.Created)
                else call.respond(HttpStatusCode.BadRequest, ErrorResponse("Родитель или ученик не найдены / роли не совпадают"))
            }
            delete("/parent-links") {
                val req = call.receive<LinkParentRequest>()
                if (userService.unlinkParent(req.parentId, req.studentId)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, ErrorResponse("Связь не найдена"))
            }

            post("/assign-curator") {
                val req = call.receive<AssignCuratorRequest>()
                if (userService.assignCurator(req.studentId, req.curatorId)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.BadRequest, ErrorResponse("Не удалось назначить куратора"))
            }

            delete("/curator-assignments") {
                val req = call.receive<AssignCuratorRequest>()
                if (userService.unassignCurator(req.studentId, req.curatorId)) call.respond(HttpStatusCode.NoContent)
                else call.respond(HttpStatusCode.NotFound, ErrorResponse("Связь не найдена"))
            }

            // ---------- Курсы ----------
            route("/courses") {
                post {
                    val req = call.receive<CourseRequest>()
                    call.respond(HttpStatusCode.Created, courseService.createCourse(req, call.userPrincipal().userId))
                }
                put("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    val req = call.receive<CourseRequest>()
                    if (courseService.updateCourse(id, req)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
                }
                delete("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (courseService.deleteCourse(id)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
                }
                post("/{id}/enrollments") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    val req = call.receive<EnrollRequest>()
                    if (courseService.getCourse(id) == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
                        return@post
                    }
                    if (userService.findById(req.studentId)?.role != Role.STUDENT.name) {
                        return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Ученик не найден"))
                    }
                    courseService.enroll(id, req.studentId)
                    call.respond(HttpStatusCode.Created)
                }

                delete("/{id}/enrollments/{studentId}") {
                    val courseId = call.parameters["id"]?.toLongOrNull()
                        ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id курса"))
                    val studentId = call.parameters["studentId"]?.toLongOrNull()
                        ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id ученика"))
                    if (courseService.unenroll(courseId, studentId)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не записан на этот курс"))
                }

                get("/{id}/students") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (courseService.getCourse(id) == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
                        return@get
                    }
                    call.respond(courseService.studentsOfCourse(id))
                }

                get("/{id}/lectures") {
                    val courseId = call.parameters["id"]?.toLongOrNull()
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    call.respond(courseService.lecturesOfCourse(courseId))
                }

                // Загрузка лекции (multipart: file + title + description)
                post("/{id}/lectures") {
                    val courseId = call.parameters["id"]?.toLongOrNull()
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (courseService.getCourse(courseId) == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("Курс не найден"))
                        return@post
                    }
                    val maxBytes = config.upload.maxLectureSizeMb * 1024 * 1024
                    val multipart = call.readMultipart(maxBytes)
                    try {
                        val file = multipart.file
                            ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Файл не передан"))

                        FileValidation.check(file.contentType, file.size, FileValidation.lectureTypes, config.upload.maxLectureSizeMb)
                            ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }

                        val key = storage.upload(
                            storage.lecturesBucket, file.fileName, file.contentType!!, file.stream(), file.size,
                        )
                        val lecture = courseService.addLecture(
                            courseId = courseId,
                            title = multipart.fields["title"] ?: file.fileName,
                            description = multipart.fields["description"] ?: "",
                            fileKey = key,
                            contentType = file.contentType,
                            sizeBytes = file.size,
                        )
                        call.respond(HttpStatusCode.Created, lecture)
                    } finally {
                        multipart.close()
                    }
                }
            }

            delete("/lectures/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val fileKey = courseService.deleteLecture(id)
                if (fileKey == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Лекция не найдена"))
                } else {
                    storage.delete(storage.lecturesBucket, fileKey)
                    call.respond(HttpStatusCode.NoContent)
                }
            }

            // ---------- Домашние задания ----------
            route("/homeworks") {
                post {
                    val maxBytes = config.upload.maxLectureSizeMb * 1024 * 1024
                    val multipart = call.readMultipartWithFiles(maxBytes)
                    try {
                        // Парсим JSON с данными домашнего задания
                        val reqJson = multipart.fields["data"]
                            ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Поле 'data' не передано"))
                        val req = try {
                            kotlinx.serialization.json.Json.decodeFromString<HomeworkRequest>(reqJson)
                        } catch (e: Exception) {
                            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат данных"))
                        }

                        // Валидация даты срока сдачи
                        if (req.dueDate != null) {
                            val dueDate = runCatching { java.time.LocalDateTime.parse(req.dueDate) }.getOrNull()
                            if (dueDate == null) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат даты"))
                            }
                            if (dueDate.isBefore(java.time.LocalDateTime.now())) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Срок сдачи не может быть в прошлом"))
                            }
                        }
                        if (req.title.isBlank()) {
                            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Название не может быть пустым"))
                        }
                        if (req.questions.isEmpty()) {
                            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Добавьте хотя бы один вопрос"))
                        }
                        if (req.maxAttempts != null && req.maxAttempts < 1) {
                            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Количество попыток должно быть положительным"))
                        }
                        if (req.durationMinutes != null && req.durationMinutes !in 1..1440) {
                            return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Таймер должен быть от 1 до 1440 минут"))
                        }
                        for ((index, q) in req.questions.withIndex()) {
                            if (q.text.isBlank() || q.points < 1) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Укажите текст вопроса и положительное число баллов"))
                            }
                            validateAnalog(q, multipart.files.containsKey("analog_file_$index"))?.let {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it))
                            }
                            if (q.solutionStartSeconds != null && q.solutionStartSeconds < 0) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Тайм-код не может быть отрицательным"))
                            }
                            val type = runCatching { QuestionType.valueOf(q.type.uppercase()) }.getOrNull()
                                ?: return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестный тип вопроса: ${q.type}"))
                            if (type == QuestionType.SINGLE_CHOICE) {
                                if (q.options.size < 2) {
                                    return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Вопрос с выбором должен иметь минимум 2 варианта"))
                                }
                                val idx = q.correctAnswer.toIntOrNull()
                                if (idx == null || idx !in q.options.indices) {
                                    return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный индекс правильного варианта"))
                                }
                            }
                            if (type == QuestionType.MULTIPLE_CHOICE) {
                                if (q.options.size < 2) {
                                    return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Вопрос с множественным выбором должен иметь минимум 2 варианта"))
                                }
                                val indices = q.correctAnswer.split(",").map { it.trim() }
                                if (indices.isEmpty() || indices.any { it.toIntOrNull() == null || it.toInt() !in q.options.indices }) {
                                    return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректные индексы правильных вариантов (должны быть через запятую, например: 0,2,3)"))
                                }
                            }
                            if (type == QuestionType.TEXT_AUTO && q.correctAnswer.isBlank()) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Для автопроверяемого вопроса нужен эталонный ответ"))
                            }
                        }

                        multipart.files.forEach { (field, file) ->
                            val validation = if (field == "solution_video") {
                                FileValidation.checkSolutionVideo(file.fileName, file.contentType, file.size, config.upload.maxLectureSizeMb)
                            } else {
                                FileValidation.checkHomeworkAttachment(file.fileName, file.contentType, file.size, config.upload.maxLectureSizeMb)
                            }
                            validation
                                ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                        }

                        // Создаем домашнее задание без файлов
                        val homework = try { homeworkService.createHomework(req, call.userPrincipal().userId) }
                            catch (error: HomeworkActionException) {
                                return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(error.message))
                            }

                        // Получаем ID вопросов в порядке их создания
                        val questions = homeworkService.homeworkQuestionsFull(homework.id)

                        // Прикрепляем файлы к вопросам
                        questions.forEachIndexed { index, question ->
                            val fileKey = "file_$index"
                            val file = multipart.files[fileKey]
                            if (file != null) {
                                val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                                FileValidation.checkHomeworkAttachment(file.fileName, file.contentType, file.size, config.upload.maxLectureSizeMb)
                                    ?.let { return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                                val key = storage.upload(
                                    storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                                )
                                homeworkService.attachFileToQuestion(question.id, key, contentType, file.size)
                            }
                            multipart.files["analog_file_$index"]?.let { file ->
                                val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                                val key = storage.upload(
                                    storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                                )
                                homeworkService.attachFileToAnalogQuestion(question.id, key, contentType, file.size)
                            }
                        }

                        multipart.files["solution_video"]?.let { file ->
                            val contentType = requireNotNull(file.contentType)
                            val key = storage.upload(
                                storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                            )
                            homeworkService.attachSolutionVideo(homework.id, homework.revision, key, contentType, file.size)
                        }

                        call.respond(HttpStatusCode.Created, homework)
                    } finally {
                        multipart.close()
                    }
                }
                put("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    val maxBytes = config.upload.maxLectureSizeMb * 1024 * 1024
                    val multipart = call.readMultipartWithFiles(maxBytes)
                    try {
                        val reqJson = multipart.fields["data"]
                            ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Поле 'data' не передано"))
                        val req = try {
                            kotlinx.serialization.json.Json.decodeFromString<HomeworkRequest>(reqJson)
                        } catch (_: Exception) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат данных"))
                        }
                        val existing = homeworkService.getHomework(id)
                            ?: return@put call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                        if (existing.courseId != req.courseId) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Нельзя перенести ДЗ в другой курс"))
                        }
                        if (req.title.isBlank() || req.questions.isEmpty()) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Укажите название и добавьте хотя бы один вопрос"))
                        }
                        if (req.dueDate != null && runCatching { java.time.LocalDateTime.parse(req.dueDate) }.isFailure) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный формат даты"))
                        }
                        if (req.maxAttempts != null && req.maxAttempts < 1) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Количество попыток должно быть положительным"))
                        }
                        if (req.durationMinutes != null && req.durationMinutes !in 1..1440) {
                            return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Таймер должен быть от 1 до 1440 минут"))
                        }
                        for ((index, q) in req.questions.withIndex()) {
                            if (q.text.isBlank() || q.points < 1) {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Укажите текст вопроса и положительное число баллов"))
                            }
                            validateAnalog(q, multipart.files.containsKey("analog_file_$index"), allowLegacyBlank = q.id != null)?.let {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse(it))
                            }
                            if (q.solutionStartSeconds != null && q.solutionStartSeconds < 0) {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Тайм-код не может быть отрицательным"))
                            }
                            val type = runCatching { QuestionType.valueOf(q.type.uppercase()) }.getOrNull()
                                ?: return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Неизвестный тип вопроса: ${q.type}"))
                            if ((type == QuestionType.SINGLE_CHOICE || type == QuestionType.MULTIPLE_CHOICE) && q.options.size < 2) {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("У вопроса с выбором должно быть минимум 2 варианта"))
                            }
                            if (type == QuestionType.SINGLE_CHOICE && q.correctAnswer.toIntOrNull() !in q.options.indices) {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный правильный вариант"))
                            }
                            if (type == QuestionType.MULTIPLE_CHOICE) {
                                val parts = q.correctAnswer.split(",").map { it.trim() }
                                if (parts.isEmpty() || parts.any { it.toIntOrNull() == null || it.toInt() !in q.options.indices }) {
                                    return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректные правильные варианты"))
                                }
                            }
                            if (type == QuestionType.TEXT_AUTO && q.correctAnswer.isBlank()) {
                                return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse("Для автопроверяемого вопроса нужен эталон"))
                            }
                        }
                        multipart.files.forEach { (field, file) ->
                            val validation = if (field == "solution_video") {
                                FileValidation.checkSolutionVideo(file.fileName, file.contentType, file.size, config.upload.maxLectureSizeMb)
                            } else {
                                FileValidation.checkHomeworkAttachment(file.fileName, file.contentType, file.size, config.upload.maxLectureSizeMb)
                            }
                            validation
                                ?.let { return@put call.respond(HttpStatusCode.BadRequest, ErrorResponse(it)) }
                        }

                        val homework = try {
                            homeworkService.updateHomework(id, req, call.userPrincipal().userId)
                        } catch (error: HomeworkActionException) {
                            return@put call.respond(
                                if (error.reason == ru.infoschool.services.HomeworkActionError.INVALID_PAYLOAD) HttpStatusCode.BadRequest else HttpStatusCode.Conflict,
                                ErrorResponse(error.message),
                            )
                        } ?: return@put call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                        val questions = homeworkService.homeworkQuestionsFull(id)
                        questions.forEachIndexed { index, question ->
                            multipart.files["file_$index"]?.let { file ->
                                val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                                val key = storage.upload(
                                    storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                                )
                                homeworkService.attachFileToQuestion(question.id, key, contentType, file.size)
                            }
                            multipart.files["analog_file_$index"]?.let { file ->
                                val contentType = FileValidation.homeworkAttachmentContentType(file.fileName, file.contentType)!!
                                val key = storage.upload(
                                    storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                                )
                                homeworkService.attachFileToAnalogQuestion(question.id, key, contentType, file.size)
                            }
                        }
                        multipart.files["solution_video"]?.let { file ->
                            val contentType = requireNotNull(file.contentType)
                            val key = storage.upload(
                                storage.homeworksBucket, file.fileName, contentType, file.stream(), file.size,
                            )
                            homeworkService.attachSolutionVideo(homework.id, homework.revision, key, contentType, file.size)
                        }
                        call.respond(homework)
                    } finally {
                        multipart.close()
                    }
                }
                get("/{id}/solution-video") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    val homework = homeworkService.getHomework(id)
                        ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                    val video = homeworkService.solutionVideoForRevision(id, homework.revision)
                        ?: return@get call.respond(HttpStatusCode.NotFound, ErrorResponse("Видеоразбор не добавлен"))
                    call.respond(video)
                }
                get("/{id}/questions") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    call.respond(homeworkService.homeworkQuestionsFull(id))
                }
                delete("/{id}") {
                    val id = call.parameters["id"]?.toLongOrNull()
                        ?: return@delete call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                    if (homeworkService.deleteHomework(id)) call.respond(HttpStatusCode.NoContent)
                    else call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                }
                post("/assign") {
                    val req = call.receive<AssignHomeworkRequest>()
                    val homework = homeworkService.getHomework(req.homeworkId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                    val student = userService.findById(req.studentId)
                    val curator = userService.findById(req.curatorId)
                    if (student?.role != Role.STUDENT.name || curator?.role != Role.CURATOR.name) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("Ученик или куратор не найдены / роли не совпадают"))
                        return@post
                    }
                    if (!courseService.isEnrolled(homework.courseId, req.studentId)) {
                        return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse("Ученик не записан на курс"))
                    }
                    val id = homeworkService.assign(req.homeworkId, req.studentId, req.curatorId)
                    if (id == null) call.respond(HttpStatusCode.Conflict, ErrorResponse("Задание уже назначено этому ученику"))
                    else call.respond(HttpStatusCode.Created, mapOf("assignmentId" to id))
                }
                post("/bulk-assign") {
                    val req = call.receive<BulkAssignHomeworkRequest>()
                    val homework = homeworkService.getHomework(req.homeworkId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, ErrorResponse("Домашнее задание не найдено"))
                    var successCount = 0
                    var skipCount = 0
                    for (assignment in req.assignments) {
                        val student = userService.findById(assignment.studentId)
                        val curator = userService.findById(assignment.curatorId)
                        if (student?.role != Role.STUDENT.name || curator?.role != Role.CURATOR.name) {
                            skipCount++
                            continue
                        }
                        if (!courseService.isEnrolled(homework.courseId, assignment.studentId)) {
                            skipCount++
                            continue
                        }
                        val id = homeworkService.assign(req.homeworkId, assignment.studentId, assignment.curatorId)
                        if (id != null) successCount++ else skipCount++
                    }
                    call.respond(HttpStatusCode.Created, mapOf("success" to successCount, "skipped" to skipCount))
                }
            }

            // ---------- Карточка ученика ----------
            get("/students/{id}/detail") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val student = userService.findById(id)
                if (student == null || student.role != Role.STUDENT.name) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не найден"))
                    return@get
                }
                val parents = userService.parentsOf(id)
                val curators = userService.curatorsOf(id)
                val courses = courseService.coursesOfStudent(id)
                val stats = statsService.studentStats(id)
                val assignments = homeworkService.assignmentsOfStudent(id)
                
                if (stats == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Статистика не найдена"))
                    return@get
                }
                
                call.respond(ru.infoschool.models.StudentDetailDto(
                    student = student,
                    parents = parents,
                    curators = curators,
                    courses = courses,
                    stats = stats,
                    recentAssignments = assignments,
                ))
            }

            // ---------- Карточка куратора ----------
            get("/curators/{id}/detail") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val curator = userService.findById(id)
                if (curator == null || curator.role != Role.CURATOR.name) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Куратор не найден"))
                    return@get
                }
                val students = userService.studentsOf(id)
                val assignments = homeworkService.assignmentsOfCurator(id)
                val pending = assignments.count { it.status == "SUBMITTED" || it.status == "IN_REVIEW" }
                val graded = assignments.count { it.status == "GRADED" }
                
                call.respond(ru.infoschool.models.CuratorDetailDto(
                    curator = curator,
                    students = students,
                    assignedHomeworks = assignments.size.toLong(),
                    pendingSubmissions = pending.toLong(),
                    gradedSubmissions = graded.toLong(),
                    recentAssignments = assignments.take(15),
                ))
            }

            // ---------- Карточка родителя ----------
            get("/parents/{id}/detail") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val parent = userService.findById(id)
                if (parent == null || parent.role != Role.PARENT.name) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Родитель не найден"))
                    return@get
                }
                val children = userService.childrenOf(id)
                val childrenStats = children.mapNotNull { child ->
                    statsService.studentStats(child.id)?.let { stats ->
                        ru.infoschool.models.ParentChildStats(student = child, stats = stats)
                    }
                }
                
                call.respond(ru.infoschool.models.ParentDetailDto(
                    parent = parent,
                    children = childrenStats,
                ))
            }

            // ---------- Статистика ----------
            get("/stats") {
                call.respond(statsService.systemStats())
            }
            get("/stats/students/{id}") {
                val id = call.parameters["id"]?.toLongOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный id"))
                val stats = statsService.studentStats(id)
                if (stats == null) call.respond(HttpStatusCode.NotFound, ErrorResponse("Ученик не найден"))
                else call.respond(stats)
            }
        }
    }
}
