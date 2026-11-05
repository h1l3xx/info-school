package ru.infoschool

import kotlinx.coroutines.runBlocking
import ru.infoschool.config.JwtConfig
import ru.infoschool.config.RateLimitConfig
import ru.infoschool.db.Role
import ru.infoschool.redis.RedisService
import ru.infoschool.security.ApiThrottle
import ru.infoschool.security.JwtService
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApiRateLimitIdentityTest {
    private fun jwtService(ttlMinutes: Long = 30) = JwtService(
        JwtConfig("test-secret-for-api-limiter", "test-issuer", "test-audience", "test-realm", ttlMinutes, 14)
    )

    @Test
    fun `only a verified JWT selects a user budget`() {
        val jwt = jwtService()
        val token = jwt.issueAccessToken(42, Role.STUDENT)
        assertEquals(42, ApiThrottle.authenticatedUserId("Bearer $token", jwt))
        assertNull(ApiThrottle.authenticatedUserId(null, jwt))
        assertNull(ApiThrottle.authenticatedUserId("Bearer ${token}modified", jwt))
        assertNull(ApiThrottle.authenticatedUserId("Bearer ${"x".repeat(4097)}", jwt))
    }

    @Test
    fun `expired JWT stays in the anonymous IP budget`() {
        val jwt = jwtService(ttlMinutes = -1)
        val expired = jwt.issueAccessToken(42, Role.STUDENT)
        assertNull(ApiThrottle.authenticatedUserId("Bearer $expired", jwt))
    }

    @Test
    fun `one user cannot consume classmates shared IP budget`() = runBlocking {
        val uri = System.getenv("AUTH_TEST_REDIS_URI") ?: return@runBlocking
        val redis = RedisService(uri)
        try {
            val jwt = jwtService()
            val throttle = ApiThrottle(redis, jwt, RateLimitConfig(10, 120, 2, 5))
            val ip = "192.0.2.1-${UUID.randomUUID()}"
            val baseId = (UUID.randomUUID().mostSignificantBits and 0x0000_ffff_ffff_ffffL) + 1_000_000_000L
            fun bearer(userId: Long) = "Bearer ${jwt.issueAccessToken(userId, Role.STUDENT)}"

            val first = bearer(baseId)
            assertEquals(0, throttle.retryAfterMs(first, ip))
            assertEquals(0, throttle.retryAfterMs(first, ip))
            kotlin.test.assertTrue(throttle.retryAfterMs(first, ip) > 0)

            val second = bearer(baseId + 1)
            assertEquals(0, throttle.retryAfterMs(second, ip))
            assertEquals(0, throttle.retryAfterMs(second, ip))
            // The rejected request from user 1 did not consume the fifth IP slot.
            assertEquals(0, throttle.retryAfterMs(bearer(baseId + 2), ip))
            kotlin.test.assertTrue(throttle.retryAfterMs(bearer(baseId + 3), ip) > 0)

            assertEquals(0, throttle.retryAfterMs(null, ip))
            assertEquals(0, throttle.retryAfterMs(null, ip))
            kotlin.test.assertTrue(throttle.retryAfterMs(null, ip) > 0)
        } finally {
            redis.close()
        }
    }
}
