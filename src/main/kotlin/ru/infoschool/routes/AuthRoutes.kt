package ru.infoschool.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import ru.infoschool.config.AppConfig
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse
import ru.infoschool.models.LoginRequest
import ru.infoschool.models.RefreshRequest
import ru.infoschool.models.TokenResponse
import ru.infoschool.redis.RedisService
import ru.infoschool.security.JwtService
import ru.infoschool.security.PasswordService
import ru.infoschool.security.userPrincipal
import ru.infoschool.services.UserService
import java.time.Duration

fun Route.authRoutes(
    config: AppConfig,
    jwtService: JwtService,
    redis: RedisService,
    userService: UserService,
) {
    route("/auth") {
        post("/login") {
            val ip = call.request.origin.remoteHost
            if (redis.isRateLimited("login:$ip", config.rateLimit.loginPerMinute, Duration.ofMinutes(1))) {
                call.respond(HttpStatusCode.TooManyRequests, ErrorResponse("Слишком много попыток входа, попробуйте позже"))
                return@post
            }

            val req = call.receive<LoginRequest>()
            val found = userService.findByEmail(req.email.lowercase().trim())
            if (found == null || !PasswordService.verify(req.password, found.second)) {
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Неверный email или пароль"))
                return@post
            }
            val (user, _) = found
            if (!user.active) {
                call.respond(HttpStatusCode.Forbidden, ErrorResponse("Учётная запись отключена"))
                return@post
            }

            val access = jwtService.issueAccessToken(user.id, Role.valueOf(user.role))
            val refresh = jwtService.newRefreshToken()
            redis.storeRefreshToken(refresh, user.id, Duration.ofDays(config.jwt.refreshTtlDays))
            call.respond(TokenResponse(access, refresh))
        }

        post("/refresh") {
            val req = call.receive<RefreshRequest>()
            val userId = redis.getUserIdByRefreshToken(req.refreshToken)
            if (userId == null) {
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Недействительный refresh-токен"))
                return@post
            }
            val user = userService.findById(userId)
            if (user == null || !user.active) {
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Пользователь не найден или отключён"))
                return@post
            }
            // Ротация refresh-токена
            redis.revokeRefreshToken(req.refreshToken)
            val access = jwtService.issueAccessToken(user.id, Role.valueOf(user.role))
            val refresh = jwtService.newRefreshToken()
            redis.storeRefreshToken(refresh, user.id, Duration.ofDays(config.jwt.refreshTtlDays))
            call.respond(TokenResponse(access, refresh))
        }

        post("/logout") {
            val req = call.receive<RefreshRequest>()
            redis.revokeRefreshToken(req.refreshToken)
            call.respond(HttpStatusCode.NoContent)
        }

        authenticate("jwt") {
            get("/me") {
                val principal = call.userPrincipal()
                val user = userService.findById(principal.userId)
                if (user == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorResponse("Пользователь не найден"))
                } else {
                    call.respond(user)
                }
            }
        }
    }
}
