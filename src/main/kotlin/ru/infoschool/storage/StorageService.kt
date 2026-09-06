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
import java.util.UUID
import java.util.concurrent.TimeUnit

class StorageService(private val config: S3Config) {

    private val client: MinioClient = MinioClient.builder()
        .endpoint(config.endpoint)
        .credentials(config.accessKey, config.secretKey)
        .build()

    val lecturesBucket get() = config.bucketLectures
    val submissionsBucket get() = config.bucketSubmissions
    val homeworksBucket get() = config.bucketHomeworks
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
     * а данные отдаются напрямую Nginx + MinIO.
     *
     * Подпись формируется для внутреннего endpoint (Host: minio:9000), затем префикс
     * заменяется на публичный (например, https://example.com/s3). Nginx при
     * проксировании возвращает заголовок Host обратно — подпись остаётся валидной.
     */
    suspend fun presignedGetUrl(bucket: String, key: String): String = withContext(Dispatchers.IO) {
        val url = client.getPresignedObjectUrl(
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
    val lectureTypes = setOf(
        "video/mp4", "video/webm", "application/pdf",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "image/png", "image/jpeg",
    )
    val homeworkAttachmentTypes = lectureTypes + setOf("image/webp", "image/gif")
    val submissionTypes = setOf(
        "application/pdf", "application/zip", "application/x-zip-compressed",
        "image/png", "image/jpeg", "text/plain",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )

    fun check(contentType: String?, sizeBytes: Long, allowed: Set<String>, maxSizeMb: Long): String? {
        if (contentType == null || contentType !in allowed) {
            return "Недопустимый тип файла: $contentType"
        }
        if (sizeBytes > maxSizeMb * 1024 * 1024) {
            return "Файл превышает максимальный размер $maxSizeMb МБ"
        }
        return null
    }
}
