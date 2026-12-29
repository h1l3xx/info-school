package ru.infoschool

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import ru.infoschool.config.AppConfig
import ru.infoschool.db.DatabaseFactory
import ru.infoschool.models.ErrorResponse
import ru.infoschool.redis.RedisService
import ru.infoschool.routes.adminRoutes
import ru.infoschool.routes.authRoutes
import ru.infoschool.routes.commonRoutes
import ru.infoschool.routes.curatorRoutes
import ru.infoschool.routes.isMultipartLimitExceeded
import ru.infoschool.routes.parentRoutes
import ru.infoschool.routes.statisticsRoutes
import ru.infoschool.routes.studentRoutes
import ru.infoschool.routes.taskBankRoutes
import ru.infoschool.routes.topicRoutes
import ru.infoschool.security.JwtService
import ru.infoschool.security.ApiThrottle
import ru.infoschool.services.CourseService
import ru.infoschool.services.HomeworkService
import ru.infoschool.services.TaskBankService
import ru.infoschool.services.StatisticsService
import ru.infoschool.services.StatsService
import ru.infoschool.services.TopicService
import ru.infoschool.services.UserService
import ru.infoschool.storage.StorageService
import java.io.IOException

fun main(args: Array<String>) = EngineMain.main(args)

fun Application.module() {
    val log = LoggerFactory.getLogger("Application")
    val config = AppConfig.from(environment.config)

    // ---------- Инфраструктура ----------
    DatabaseFactory.init(config.database)
    val redis = RedisService(config.redisUri)
    val storage = StorageService(config.s3)
    runCatching { storage.ensureBuckets() }
        .onFailure { log.warn("Не удалось создать S3-бакеты (MinIO недоступен?): ${it.message}") }

    // ---------- Сервисы ----------
    val jwtService = JwtService(config.jwt)
    val userService = UserService()
    val courseService = CourseService(redis)
    val topicService = TopicService()
    val statisticsService = StatisticsService(topicService)
    val homeworkService = HomeworkService(storage)
    val taskBankService = TaskBankService(storage)
    val statsService = StatsService()

    // Таймер пробника авторитетен на сервере и срабатывает даже при закрытой вкладке.
    val expiredDraftJob = launch {
        while (isActive) {
            delay(15_000)
            runCatching { homeworkService.finalizeExpiredDrafts() }
                .onFailure { log.error("Не удалось завершить просроченные попытки", it) }
        }
    }

    runCatching {
        kotlinx.coroutines.runBlocking { userService.seedAdmin(config.adminSeed.email, config.adminSeed.password) }
    }.onFailure { log.warn("Не удалось создать администратора: ${it.message}") }

    // ---------- Плагины ----------
    install(DefaultHeaders)
    install(CallLogging)
    val metricsRegistry = configureMonitoring()
    install(XForwardedHeaders) // реальный IP клиента приходит от Nginx
    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        })
    }
    install(CORS) {
        anyHost() // в проде трафик идёт через Nginx с того же origin; сузить при необходимости
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
    }
    install(StatusPages) {
        exception<PayloadTooLargeException> { call, _ ->
            call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("Файл превышает допустимый размер"))
        }
        exception<IOException> { call, cause ->
            if (cause.isMultipartLimitExceeded()) {
                call.respond(HttpStatusCode.PayloadTooLarge, ErrorResponse("Файл превышает допустимый размер"))
            } else {
                LoggerFactory.getLogger("StatusPages").error("Ошибка ввода-вывода", cause)
                call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Внутренняя ошибка сервера"))
            }
        }
        exception<kotlinx.serialization.SerializationException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректное тело запроса: ${cause.message}"))
        }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Некорректный запрос"))
        }
        exception<Throwable> { call, cause ->
            LoggerFactory.getLogger("StatusPages").error("Необработанная ошибка", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Внутренняя ошибка сервера"))
        }
    }
    install(Authentication) {
        jwt("jwt") {
            realm = config.jwt.realm
            verifier(jwtService.verifier)
            validate { credential ->
                if (credential.subject != null) JWTPrincipal(credential.payload) else null
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Токен отсутствует или недействителен"))
            }
        }
    }

    val apiThrottle = ApiThrottle(redis, jwtService, config.rateLimit)
    // Для проверенного JWT лимит по пользователю; отдельный высокий IP-порог
    // защищает сервер, не блокируя целый класс за общим NAT.
    install(createApplicationPlugin("ApiRateLimiter") {
        onCall { call ->
            if (call.request.path().startsWith("/api/")) {
                val ip = call.request.origin.remoteHost
                val retryAfter = apiThrottle.retryAfterMs(call.request.headers[HttpHeaders.Authorization], ip)
                if (retryAfter > 0) {
                    call.response.header(HttpHeaders.RetryAfter, ((retryAfter + 999) / 1000).toString())
                    call.respond(HttpStatusCode.TooManyRequests, ErrorResponse("Превышен лимит запросов"))
                }
            }
        }
    })

    // ---------- Маршруты ----------
    routing {
        versionRoute()
        // Internal container network only: Nginx does not proxy /metrics.
        get("/metrics") {
            call.respondText(metricsRegistry.scrape())
        }
        get("/health") {
            call.respond(mapOf("status" to "ok"))
        }
        readinessRoute(mapOf(
            "postgres" to { DatabaseFactory.isReady() },
            "redis" to { redis.isReady() },
            "storage" to { storage.isReady() },
        ))
        route("/api") {
            authRoutes(config, jwtService, redis, userService)
            authenticate("jwt") {
                commonRoutes(courseService, homeworkService, userService)
                topicRoutes(topicService)
                statisticsRoutes(statisticsService, userService)
                adminRoutes(config, userService, courseService, homeworkService, statsService, storage)
                curatorRoutes(homeworkService, storage)
                studentRoutes(config, courseService, homeworkService, statsService, storage)
                taskBankRoutes(config, taskBankService, storage)
                parentRoutes(userService, homeworkService, statsService)
            }
        }
    }

    monitor.subscribe(io.ktor.server.application.ApplicationStopped) {
        expiredDraftJob.cancel()
        redis.close()
        DatabaseFactory.close()
    }
}
