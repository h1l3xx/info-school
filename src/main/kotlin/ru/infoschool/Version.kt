package ru.infoschool

import io.ktor.http.HttpHeaders
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/** Image metadata, independent of database availability. */
fun Route.versionRoute(
    version: String = System.getenv("APP_VERSION") ?: "dev",
    revision: String = System.getenv("APP_REVISION") ?: "local",
) {
    get("/version") {
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(mapOf("version" to version, "revision" to revision))
    }
}
