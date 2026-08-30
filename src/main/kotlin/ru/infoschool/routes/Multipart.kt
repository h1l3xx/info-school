package ru.infoschool.routes

import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.routing.RoutingCall
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream

class UploadedFile(
    val fileName: String,
    val contentType: String?,
    val bytes: ByteArray,
) {
    val size: Long get() = bytes.size.toLong()
    fun stream(): InputStream = ByteArrayInputStream(bytes)
}

class MultipartResult(
    val file: UploadedFile?,
    val fields: Map<String, String>,
)

class MultipartResultWithFiles(
    val files: Map<String, UploadedFile>,
    val fields: Map<String, String>,
)

/** Читает multipart-запрос: один файл + текстовые поля. Размер ограничивается вызывающей стороной. */
suspend fun RoutingCall.readMultipart(maxSizeBytes: Long): MultipartResult {
    var file: UploadedFile? = null
    val fields = mutableMapOf<String, String>()
    val multipart = receiveMultipart(formFieldLimit = maxSizeBytes)
    multipart.forEachPart { part ->
        when (part) {
            is PartData.FileItem -> {
                if (file == null) {
                    val bytes = part.provider().toInputStream().readBytes()
                    file = UploadedFile(
                        fileName = part.originalFileName ?: "file",
                        contentType = part.contentType?.toString()?.substringBefore(';'),
                        bytes = bytes,
                    )
                }
            }
            is PartData.FormItem -> fields[part.name ?: ""] = part.value
            else -> Unit
        }
        part.dispose()
    }
    return MultipartResult(file, fields)
}

/** Читает multipart-запрос: несколько файлов + текстовые поля. Размер ограничивается вызывающей стороной. */
suspend fun RoutingCall.readMultipartWithFiles(maxSizeBytes: Long): MultipartResultWithFiles {
    val files = mutableMapOf<String, UploadedFile>()
    val fields = mutableMapOf<String, String>()
    val multipart = receiveMultipart(formFieldLimit = maxSizeBytes)
    multipart.forEachPart { part ->
        when (part) {
            is PartData.FileItem -> {
                val name = part.name ?: "file"
                val bytes = part.provider().toInputStream().readBytes()
                files[name] = UploadedFile(
                    fileName = part.originalFileName ?: "file",
                    contentType = part.contentType?.toString()?.substringBefore(';'),
                    bytes = bytes,
                )
            }
            is PartData.FormItem -> fields[part.name ?: ""] = part.value
            else -> Unit
        }
        part.dispose()
    }
    return MultipartResultWithFiles(files, fields)
}
