package ru.infoschool.config

import io.ktor.server.config.ApplicationConfig

data class JwtConfig(
    val secret: String,
    val issuer: String,
    val audience: String,
    val realm: String,
    val accessTtlMinutes: Long,
    val refreshTtlDays: Long,
)

data class DatabaseConfig(
    val url: String,
    val user: String,
    val password: String,
    val maxPoolSize: Int,
)

data class S3Config(
    val endpoint: String,
    val region: String,
    val publicEndpoint: String,
    val accessKey: String,
    val secretKey: String,
    val readAccessKey: String,
    val readSecretKey: String,
    val bucketLectures: String,
    val bucketSubmissions: String,
    val bucketHomeworks: String,
    val presignTtlMinutes: Long,
)

data class UploadConfig(
    val maxLectureSizeMb: Long,
    val maxSubmissionSizeMb: Long,
)

data class RateLimitConfig(
    val loginPerMinute: Long,
    val refreshPerMinute: Long,
    val apiPerMinute: Long,
    val authenticatedApiPerIpMinute: Long,
)

data class AdminSeedConfig(
    val email: String,
    val password: String,
)

data class AppConfig(
    val jwt: JwtConfig,
    val database: DatabaseConfig,
    val redisUri: String,
    val s3: S3Config,
    val upload: UploadConfig,
    val rateLimit: RateLimitConfig,
    val adminSeed: AdminSeedConfig,
) {
    companion object {
        fun from(config: ApplicationConfig): AppConfig {
            val app = config.config("app")
            val jwt = app.config("jwt")
            val db = app.config("database")
            val s3 = app.config("s3")
            val upload = app.config("upload")
            val rate = app.config("rateLimit")
            val admin = app.config("admin")
            return AppConfig(
                jwt = JwtConfig(
                    secret = jwt.property("secret").getString(),
                    issuer = jwt.property("issuer").getString(),
                    audience = jwt.property("audience").getString(),
                    realm = jwt.property("realm").getString(),
                    accessTtlMinutes = jwt.property("accessTtlMinutes").getString().toLong(),
                    refreshTtlDays = jwt.property("refreshTtlDays").getString().toLong(),
                ),
                database = DatabaseConfig(
                    url = db.property("url").getString(),
                    user = db.property("user").getString(),
                    password = db.property("password").getString(),
                    maxPoolSize = db.property("maxPoolSize").getString().toInt(),
                ),
                redisUri = app.property("redis.uri").getString(),
                s3 = S3Config(
                    endpoint = s3.property("endpoint").getString(),
                    region = s3.property("region").getString(),
                    publicEndpoint = s3.property("publicEndpoint").getString(),
                    accessKey = s3.property("accessKey").getString(),
                    secretKey = s3.property("secretKey").getString(),
                    readAccessKey = s3.property("readAccessKey").getString(),
                    readSecretKey = s3.property("readSecretKey").getString(),
                    bucketLectures = s3.property("bucketLectures").getString(),
                    bucketSubmissions = s3.property("bucketSubmissions").getString(),
                    bucketHomeworks = s3.property("bucketHomeworks").getString(),
                    presignTtlMinutes = s3.property("presignTtlMinutes").getString().toLong(),
                ),
                upload = UploadConfig(
                    maxLectureSizeMb = upload.property("maxLectureSizeMb").getString().toLong(),
                    maxSubmissionSizeMb = upload.property("maxSubmissionSizeMb").getString().toLong(),
                ),
                rateLimit = RateLimitConfig(
                    loginPerMinute = rate.property("loginPerMinute").getString().toLong(),
                    refreshPerMinute = rate.property("refreshPerMinute").getString().toLong(),
                    apiPerMinute = rate.property("apiPerMinute").getString().toLong(),
                    authenticatedApiPerIpMinute = rate.property("authenticatedApiPerIpMinute").getString().toLong(),
                ),
                adminSeed = AdminSeedConfig(
                    email = admin.property("email").getString(),
                    password = admin.property("password").getString(),
                ),
            )
        }
    }
}
