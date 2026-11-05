package ru.infoschool.security

import ru.infoschool.config.RateLimitConfig
import ru.infoschool.redis.RedisService
import java.time.Duration

/** Separate verified users behind one IP without letting one user exhaust the shared budget. */
class ApiThrottle(
    private val redis: RedisService,
    private val jwtService: JwtService,
    private val config: RateLimitConfig,
) {
    suspend fun retryAfterMs(authorization: String?, ip: String): Long {
        val userId = authenticatedUserId(authorization, jwtService)
        val window = Duration.ofMinutes(1)
        if (userId == null) {
            return redis.rateLimitRetryAfter("api:anonymous:$ip", config.apiPerMinute, window)
        }

        val userRetryAfter = redis.rateLimitRetryAfter("api:authenticated:user:$userId", config.apiPerMinute, window)
        if (userRetryAfter > 0) return userRetryAfter
        return redis.rateLimitRetryAfter("api:authenticated:ip:$ip", config.authenticatedApiPerIpMinute, window)
    }

    companion object {
        /** Invalid, expired and oversized tokens remain in the anonymous IP budget. */
        internal fun authenticatedUserId(authorization: String?, jwtService: JwtService): Long? {
            val token = authorization
                ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)
                ?.takeIf { it.length in 1..4096 }
                ?: return null
            return runCatching { jwtService.verifier.verify(token).subject.toLongOrNull() }.getOrNull()
        }
    }
}
