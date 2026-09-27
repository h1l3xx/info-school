package ru.infoschool.security

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext
import ru.infoschool.db.Role
import ru.infoschool.models.ErrorResponse

data class UserPrincipal(val userId: Long, val role: Role)

fun ApplicationCall.userPrincipal(): UserPrincipal {
    val jwt = principal<JWTPrincipal>() ?: error("No JWT principal")
    return UserPrincipal(
        userId = jwt.subject!!.toLong(),
        role = Role.valueOf(jwt.payload.getClaim("role").asString()),
    )
}

class RoleAuthorizationConfig {
    var roles: Set<Role> = emptySet()
}

/** RBAC: после аутентификации проверяет, что роль из JWT входит в список разрешённых. */
val RoleAuthorization = createRouteScopedPlugin("RoleAuthorization", ::RoleAuthorizationConfig) {
    val allowed = pluginConfig.roles
    on(AuthenticationChecked) { call ->
        val roleName = call.principal<JWTPrincipal>()?.payload?.getClaim("role")?.asString()
        val role = roleName?.let { name -> runCatching { Role.valueOf(name) }.getOrNull() }
        if (roleName == null) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Требуется авторизация"))
        } else if (role == null || role !in allowed) {
            call.respond(HttpStatusCode.Forbidden, ErrorResponse("Недостаточно прав"))
        }
    }
}

/**
 * Ограничивает вложенные маршруты перечисленными ролями.
 * Использование: authenticate("jwt") { requireRole(Role.ADMIN) { ... } }
 */
fun Route.requireRole(vararg roles: Role, build: Route.() -> Unit): Route {
    val route = createChild(object : RouteSelector() {
        // Stable, transparent selector: don't put object identity hashes in metric labels.
        override fun toString() = ""
        override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int) =
            RouteSelectorEvaluation.Transparent
    })
    route.install(RoleAuthorization) { this.roles = roles.toSet() }
    route.build()
    return route
}
