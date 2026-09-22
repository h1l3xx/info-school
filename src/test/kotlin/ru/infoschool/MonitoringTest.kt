package ru.infoschool

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

class MonitoringTest {
    @Test
    fun `collects request latency without concrete URL labels`() = testApplication {
        application {
            val registry = configureMonitoring()
            routing {
                get("/items/{id}") { call.respondText("ok") }
                get("/metrics") { call.respondText(registry.scrape()) }
            }
        }

        client.get("/items/123").also { assertContains(it.bodyAsText(), "ok") }
        val metrics = client.get("/metrics").bodyAsText()
        assertContains(metrics, "ktor_http_server_requests")
        assertFalse(metrics.contains("address="))
        assertFalse(metrics.contains("/items/123"))
    }
}
