package ru.infoschool.storage

import io.minio.BucketExistsArgs
import io.minio.GetPresignedObjectUrlArgs
import io.minio.MakeBucketArgs
import io.minio.MinioClient
import io.minio.PutObjectArgs
import io.minio.RemoveObjectArgs
import io.minio.http.Method
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.infoschool.config.S3Config
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

interface HomeworkStorage {
    val submissionsBucket: String
    val homeworksBucket: String
    suspend fun presignedGetUrl(bucket: String, key: String): String
}

class StorageService(private val config: S3Config) : HomeworkStorage {

    private val client: MinioClient = MinioClient.builder()
        .endpoint(config.endpoint)
        .region(config.region)
        .credentials(config.accessKey, config.secretKey)
        .build()
    private val downloadClient: MinioClient = MinioClient.builder()
        .endpoint(config.endpoint)
        .region(config.region)
        .credentials(config.readAccessKey, config.readSecretKey)
        .build()
    // Separate bounded client: readiness must not shorten timeouts of large uploads.
    private val readinessClient = MinioClient.builder().endpoint(config.endpoint)
        .region(config.region)
        .credentials(config.accessKey, config.secretKey).build().apply { setTimeout(1_000, 1_000, 1_000) }

    suspend fun isReady(): Boolean = withContext(Dispatchers.IO) {
        readinessClient.bucketExists(BucketExistsArgs.builder().bucket(config.bucketSubmissions).build())
    }

    val lecturesBucket get() = config.bucketLectures
    override val submissionsBucket get() = config.bucketSubmissions
    override val homeworksBucket get() = config.bucketHomeworks
    val presignTtlSeconds get() = config.presignTtlMinutes * 60

    fun ensureBuckets() {
        for (bucket in listOf(config.bucketLectures, config.bucketSubmissions, config.bucketHomeworks)) {
            val exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())
            if (!exists) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build())
            }
        }
    }

    suspend fun upload(
        bucket: String,
        originalFileName: String,
        contentType: String,
        stream: InputStream,
        sizeBytes: Long,
    ): String = withContext(Dispatchers.IO) {
        val key = "${UUID.randomUUID()}/${originalFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
        stream.use { input ->
            client.putObject(
                PutObjectArgs.builder()
                    .bucket(bucket)
                    .`object`(key)
                    .contentType(contentType)
                    .stream(input, sizeBytes, -1)
                    .build()
            )
        }
        key
    }

    /**
     * Backend не проксирует файлы: выдаётся временная presigned-ссылка,
     * а данные отдаются напрямую Nginx + S3-хранилище.
     *
     * Подпись формируется для внутреннего endpoint (Host: minio:9000), затем префикс
     * заменяется на публичный (например, https://example.com/s3). Nginx при
     * проксировании возвращает заголовок Host обратно — подпись остаётся валидной.
     */
    override suspend fun presignedGetUrl(bucket: String, key: String): String = withContext(Dispatchers.IO) {
        val url = downloadClient.getPresignedObjectUrl(
            GetPresignedObjectUrlArgs.builder()
                .method(Method.GET)
                .bucket(bucket)
                .`object`(key)
                .expiry(config.presignTtlMinutes.toInt(), TimeUnit.MINUTES)
                .build()
        )
        url.replaceFirst(config.endpoint.trimEnd('/'), config.publicEndpoint.trimEnd('/'))
    }

    suspend fun delete(bucket: String, key: String) = withContext(Dispatchers.IO) {
        client.removeObject(RemoveObjectArgs.builder().bucket(bucket).`object`(key).build())
    }
}

/** Валидация загружаемых файлов: допустимые типы и размер. */
object FileValidation {
    fun checkSolutionVideo(fileName: String, contentType: String?, sizeBytes: Long, maxSizeMb: Long): String? {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val expectedType = when (extension) {
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            else -> return "Видеоразбор должен быть в формате MP4 или WebM"
        }
        return check(contentType, sizeBytes, setOf(expectedType), maxSizeMb)
    }

    val lectureTypes = setOf(
        "video/mp4", "video/webm", "application/pdf",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "image/png", "image/jpeg",
    )
    private val documentAttachmentTypes = mapOf(
        // Excel: книги, шаблоны, надстройки и текстовые таблицы.
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xlsm" to "application/vnd.ms-excel.sheet.macroEnabled.12",
        "xlsb" to "application/vnd.ms-excel.sheet.binary.macroEnabled.12",
        "xlt" to "application/vnd.ms-excel.template",
        "xltx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
        "xltm" to "application/vnd.ms-excel.template.macroEnabled.12",
        "xla" to "application/vnd.ms-excel",
        "xlam" to "application/vnd.ms-excel.addin.macroEnabled.12",
        "csv" to "text/csv",
        "tsv" to "text/tab-separated-values",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        // Word: документы и шаблоны, включая форматы с макросами.
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "docm" to "application/vnd.ms-word.document.macroEnabled.12",
        "dot" to "application/msword",
        "dotx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
        "dotm" to "application/vnd.ms-word.template.macroEnabled.12",
        "rtf" to "application/rtf",
        "odt" to "application/vnd.oasis.opendocument.text",
        "txt" to "text/plain",
        "py" to "text/plain",
    )
    private val existingHomeworkAttachmentTypes = lectureTypes + setOf("image/webp", "image/gif")
    val homeworkAttachmentTypes = existingHomeworkAttachmentTypes + documentAttachmentTypes.values

    /** Для Office браузер может прислать пустой или общий MIME; расширение задаёт тип в хранилище. */
    fun homeworkAttachmentContentType(fileName: String, reportedType: String?): String? {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return documentAttachmentTypes[extension]
            ?: reportedType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                ?.takeIf { it in existingHomeworkAttachmentTypes }
    }

    fun checkHomeworkAttachment(fileName: String, reportedType: String?, sizeBytes: Long, maxSizeMb: Long): String? {
        val contentType = homeworkAttachmentContentType(fileName, reportedType)
            ?: return "Недопустимый формат файла: $fileName"
        return check(contentType, sizeBytes, homeworkAttachmentTypes, maxSizeMb)
    }

    val submissionTypes = setOf(
        "application/pdf", "application/zip", "application/x-zip-compressed",
        "image/png", "image/jpeg", "text/plain",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )
    val submissionImageTypes = setOf(
        "image/png", "image/jpeg", "image/webp", "image/gif",
    )
    private val submissionFileTypes = mapOf(
        "py" to "text/plain", "txt" to "text/plain",
        "csv" to "text/csv", "tsv" to "text/tab-separated-values",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odt" to "application/vnd.oasis.opendocument.text",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "pdf" to "application/pdf", "zip" to "application/zip",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )
    private val submissionImageExtensions = mapOf(
        "png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg",
        "webp" to "image/webp", "gif" to "image/gif",
    )

    fun submissionAttachmentContentType(fileName: String, reportedType: String?): String? {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        submissionImageExtensions[extension]?.let { expected ->
            return expected.takeIf { reportedType?.substringBefore(';')?.lowercase(Locale.ROOT) == expected }
        }
        return submissionFileTypes[extension]
    }

    fun checkSubmissionAttachment(fileName: String, reportedType: String?, sizeBytes: Long, maxSizeMb: Long): String? {
        val contentType = submissionAttachmentContentType(fileName, reportedType)
            ?: return "Недопустимый формат файла: $fileName"
        if (sizeBytes <= 0) return "Файл пустой"
        return check(contentType, sizeBytes, submissionImageTypes + submissionFileTypes.values, maxSizeMb)
    }

    fun check(contentType: String?, sizeBytes: Long, allowed: Set<String>, maxSizeMb: Long): String? {
        if (contentType == null || contentType !in allowed) {
            return "Недопустимый тип файла: $contentType"
        }
        if (sizeBytes > maxSizeMb * 1024 * 1024) {
            return "Файл превышает максимальный размер $maxSizeMb МБ"
        }
        return null
    }

    /** MIME приходит от браузера, поэтому для изображений дополнительно проверяем сигнатуру файла. */
    fun checkImageSignature(contentType: String?, input: InputStream): String? {
        val header = input.use { it.readNBytes(12) }
        val valid = when (contentType) {
            "image/png" -> header.startsWithBytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            "image/jpeg" -> header.startsWithBytes(0xFF, 0xD8, 0xFF)
            "image/gif" -> header.decodeToString().startsWith("GIF87a") || header.decodeToString().startsWith("GIF89a")
            "image/webp" -> header.startsWithBytes(0x52, 0x49, 0x46, 0x46) &&
                header.drop(8).take(4).toByteArray().startsWithBytes(0x57, 0x45, 0x42, 0x50)
            else -> false
        }
        return if (valid) null else "Содержимое файла не соответствует формату изображения"
    }

    private fun ByteArray.startsWithBytes(vararg bytes: Int): Boolean =
        size >= bytes.size && bytes.indices.all { this[it].toInt() and 0xFF == bytes[it] }
}
