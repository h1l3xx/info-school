package ru.infoschool.routes

import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.io.IOException
import java.nio.file.NoSuchFileException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MultipartTest {

    @Test
    fun `multipart overhead does not reduce allowed file size`() = testApplication {
        application {
            routing {
                post("/upload") {
                    call.readMultipart(maxSizeBytes = 4, maxRequestBytes = 1024).use {
                        call.respondText(it.file?.size.toString())
                    }
                }
            }
        }

        val response = client.submitFormWithBinaryData(
            url = "/upload",
            formData = formData {
                append("file", "data".encodeToByteArray(), Headers.build {
                    append(HttpHeaders.ContentType, "image/png")
                    append(HttpHeaders.ContentDisposition, "filename=answer.png")
                })
            },
        )

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("4", response.bodyAsText())
    }

    @Test
    fun `file is read from disk and deleted after request`() = testApplication {
        lateinit var uploadedFile: UploadedFile
        application {
            routing {
                post("/upload") {
                    val multipart = call.readMultipart(maxSizeBytes = 1024)
                    try {
                        uploadedFile = multipart.file!!
                        val content = uploadedFile.stream().use { it.readBytes().decodeToString() }
                        call.respondText("${multipart.fields["title"]}:$content:${uploadedFile.size}")
                    } finally {
                        multipart.close()
                    }
                }
            }
        }

        val response = client.submitFormWithBinaryData(
            url = "/upload",
            formData = formData {
                append("title", "Документ")
                append(
                    "file",
                    "content".encodeToByteArray(),
                    Headers.build {
                        append(HttpHeaders.ContentType, "text/plain")
                        append(HttpHeaders.ContentDisposition, "filename=lecture.txt")
                    },
                )
            },
        )

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("Документ:content:7", response.bodyAsText())
        assertFailsWith<NoSuchFileException> { uploadedFile.stream() }
    }

    @Test
    fun `file over configured limit returns payload too large`() = testApplication {
        application {
            install(StatusPages) {
                exception<PayloadTooLargeException> { call, _ ->
                    call.respondText("too large", status = HttpStatusCode.PayloadTooLarge)
                }
                exception<IOException> { call, cause ->
                    if (cause.isMultipartLimitExceeded()) {
                        call.respondText("too large", status = HttpStatusCode.PayloadTooLarge)
                    } else {
                        throw cause
                    }
                }
            }
            routing {
                post("/upload") {
                    call.readMultipart(maxSizeBytes = 4).use {
                        call.respondText("unexpected")
                    }
                }
            }
        }

        val response = client.submitFormWithBinaryData(
            url = "/upload",
            formData = formData {
                append(
                    "file",
                    "content".encodeToByteArray(),
                    Headers.build {
                        append(HttpHeaders.ContentType, "text/plain")
                        append(HttpHeaders.ContentDisposition, "filename=lecture.txt")
                    },
                )
            },
        )

        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
        assertEquals("too large", response.bodyAsText())
    }
}
