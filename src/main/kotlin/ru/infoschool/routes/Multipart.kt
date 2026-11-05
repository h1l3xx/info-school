package ru.infoschool.routes

import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.request.receiveMultipart
import io.ktor.server.routing.RoutingCall
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

class UploadedFile(
    val fileName: String,
    val contentType: String?,
    val size: Long,
    private val tempFile: Path,
) : Closeable {
    fun stream(): InputStream = Files.newInputStream(tempFile)

    override fun close() {
        Files.deleteIfExists(tempFile)
    }
}

class MultipartResult(
    val file: UploadedFile?,
    val fields: Map<String, String>,
) : Closeable {
    override fun close() {
        file?.close()
    }
}

class MultipartResultWithFiles(
    val files: Map<String, UploadedFile>,
    val fields: Map<String, String>,
) : Closeable {
    override fun close() {
        files.values.forEach(UploadedFile::close)
    }
}

private const val UPLOAD_BUFFER_SIZE = 64 * 1024
private val DEFAULT_UPLOAD_TEMP_DIRECTORY: Path = Path.of(System.getProperty("java.io.tmpdir"))

/**
 * Сохраняет файл на диск небольшими блоками, чтобы размер загрузки не влиял на heap JVM.
 * Размер дополнительно проверяется при чтении потока и не зависит от деталей multipart-парсера.
 */
private suspend fun PartData.FileItem.toUploadedFile(maxSizeBytes: Long, tempDirectory: Path): UploadedFile =
    withContext(Dispatchers.IO) {
        val tempFile = Files.createTempFile(tempDirectory, "infoschool-upload-", ".tmp")
        try {
            val size = provider().toInputStream().use { input ->
                Files.newOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(UPLOAD_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxSizeBytes) throw PayloadTooLargeException(maxSizeBytes)
                        output.write(buffer, 0, read)
                    }
                    total
                }
            }
            UploadedFile(
                fileName = originalFileName ?: "file",
                contentType = contentType?.toString()?.substringBefore(';'),
                size = size,
                tempFile = tempFile,
            )
        } catch (cause: Throwable) {
            try {
                Files.deleteIfExists(tempFile)
            } catch (cleanupFailure: Throwable) {
                cause.addSuppressed(cleanupFailure)
            }
            throw cause
        }
    }

/** Ktor 3.1.2 сообщает о превышении formFieldLimit обычным IOException. */
internal fun Throwable.isMultipartLimitExceeded(): Boolean =
    this is IOException && message?.startsWith("Multipart content length exceeds limit") == true

private fun Throwable.normalizeMultipartLimitException(maxSizeBytes: Long): Throwable {
    if (!isMultipartLimitExceeded()) return this
    return PayloadTooLargeException(maxSizeBytes).also { it.initCause(this) }
}

/** Читает multipart-запрос: один файл + текстовые поля. Размер ограничивается вызывающей стороной. */
suspend fun RoutingCall.readMultipart(
    maxSizeBytes: Long,
    maxRequestBytes: Long = maxSizeBytes,
    tempDirectory: Path = DEFAULT_UPLOAD_TEMP_DIRECTORY,
): MultipartResult {
    var file: UploadedFile? = null
    val fields = mutableMapOf<String, String>()
    val multipart = receiveMultipart(formFieldLimit = maxRequestBytes)
    try {
        multipart.forEachPart { part ->
            try {
                when (part) {
                    is PartData.FileItem -> {
                        if (file == null) file = part.toUploadedFile(maxSizeBytes, tempDirectory)
                    }
                    is PartData.FormItem -> fields[part.name ?: ""] = part.value
                    else -> Unit
                }
            } finally {
                part.dispose()
            }
        }
    } catch (originalCause: Throwable) {
        val cause = originalCause.normalizeMultipartLimitException(maxSizeBytes)
        try {
            file?.close()
        } catch (cleanupFailure: Throwable) {
            cause.addSuppressed(cleanupFailure)
        }
        throw cause
    }
    return MultipartResult(file, fields)
}

/** Читает multipart-запрос: несколько файлов + текстовые поля. Размер ограничивается вызывающей стороной. */
suspend fun RoutingCall.readMultipartWithFiles(maxSizeBytes: Long): MultipartResultWithFiles {
    val files = mutableMapOf<String, UploadedFile>()
    val fields = mutableMapOf<String, String>()
    val multipart = receiveMultipart(formFieldLimit = maxSizeBytes)
    try {
        multipart.forEachPart { part ->
            try {
                when (part) {
                    is PartData.FileItem -> {
                        val name = part.name ?: "file"
                        files.put(name, part.toUploadedFile(maxSizeBytes, DEFAULT_UPLOAD_TEMP_DIRECTORY))?.close()
                    }
                    is PartData.FormItem -> fields[part.name ?: ""] = part.value
                    else -> Unit
                }
            } finally {
                part.dispose()
            }
        }
    } catch (originalCause: Throwable) {
        val cause = originalCause.normalizeMultipartLimitException(maxSizeBytes)
        files.values.forEach { file ->
            try {
                file.close()
            } catch (cleanupFailure: Throwable) {
                cause.addSuppressed(cleanupFailure)
            }
        }
        throw cause
    }
    return MultipartResultWithFiles(files, fields)
}
