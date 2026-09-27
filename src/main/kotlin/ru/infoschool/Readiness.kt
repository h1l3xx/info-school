package ru.infoschool

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** Checks are read-only and have transport-level timeouts as well as this deadline.
 * No hostnames, credentials or exception messages are exposed by this public endpoint. */
fun Route.readinessRoute(checks: Map<String, suspend () -> Boolean>) {
    get("/ready") {
        val results = coroutineScope {
            checks.mapValues { (_, check) ->
                async { withTimeoutOrNull(3_000) { runCatching { check() }.getOrDefault(false) } ?: false }
            }.mapValues { (_, result) -> result.await() }
        }
        call.respond(
            if (results.values.all { it }) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable,
            mapOf("status" to if (results.values.all { it }) "ready" else "unavailable"),
        )
    }
}
