package ru.infoschool

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadinessTest {
    @Test
    fun ready_requires_every_dependency() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            install(ContentNegotiation) { json() }
            routing { readinessRoute(mapOf("db" to { true }, "redis" to { true }, "s3" to { true })) }
        }
        val response = client.get("/ready")
        assertEquals(HttpStatusCode.OK, response.status)
        assertContains(response.bodyAsText(), "ready")
    }

    @Test
    fun dependency_failure_does_not_leak_exception_details() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            install(ContentNegotiation) { json() }
            routing { readinessRoute(mapOf("db" to { error("secret-connection-string") }, "redis" to { true })) }
        }
        val response = client.get("/ready")
        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertFalse(response.bodyAsText().contains("secret"))
    }

    @Test
    fun false_dependency_result_returns_503() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            install(ContentNegotiation) { json() }
            routing { readinessRoute(mapOf("s3" to { false })) }
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/ready").status)
    }

    @Test
    fun slow_dependency_is_bounded_by_the_deadline() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            install(ContentNegotiation) { json() }
            routing { readinessRoute(mapOf("db" to { delay(10_000); true })) }
        }
        val start = System.nanoTime()
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/ready").status)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 6_000)
    }
}
