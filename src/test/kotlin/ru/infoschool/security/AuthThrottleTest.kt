package ru.infoschool.security

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import ru.infoschool.redis.RedisService
import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthThrottleTest {
    @Test
    fun `unknown and wrong passwords both fail login verification`() {
        val storedHash = PasswordService.hash("correct-password")
        assertTrue(PasswordService.verifyForLogin("correct-password", storedHash))
        assertFalse(PasswordService.verifyForLogin("wrong-password", storedHash))
        assertFalse(PasswordService.verifyForLogin("wrong-password", null))
    }

    @Test
    fun `login keys normalize email and separate clients without exposing email`() {
        // No Redis connection is needed for key generation.
        val keyFactory = AuthThrottleKeys("test-secret")
        val first = keyFactory.forLogin(" Student@Example.COM ", "192.0.2.1")
        val sameAccount = keyFactory.forLogin("student@example.com", "192.0.2.2")
        assertEquals(first.account, sameAccount.account)
        assertNotEquals(first.pair, sameAccount.pair)
        assertTrue("student" !in first.account)
    }

    @Test
    fun `request budgets and escalating cooldowns are enforced by Redis`() = runBlocking {
        val uri = System.getenv("AUTH_TEST_REDIS_URI") ?: return@runBlocking
        val redis = RedisService(uri)
        val marker = UUID.randomUUID().toString()
        val throttle = AuthThrottle(redis, "integration-test-secret", 2, 3)
        val email = "$marker@example.invalid"
        val ip = "192.0.2.1-$marker"
        val keys = throttle.loginKeys(email, ip)
        val otherPairs = mutableListOf<AuthThrottle.LoginKeys>()
        try {
            assertEquals(0, throttle.checkLoginRequest(ip))
            assertEquals(0, throttle.checkLoginRequest(ip))
            assertTrue(throttle.checkLoginRequest(ip) > 0)
            val concurrent = coroutineScope {
                (1..20).map { async { redis.rateLimitRetryAfter("concurrent:$marker", 5, Duration.ofMinutes(1)) } }.awaitAll()
            }
            assertEquals(5, concurrent.count { it == 0L })
            repeat(3) { assertEquals(0, throttle.checkInvalidRefreshRequest(ip)) }
            assertTrue(throttle.checkInvalidRefreshRequest(ip) > 0)

            repeat(4) { assertEquals(0, throttle.recordLoginFailure(keys)) }
            val firstCooldown = throttle.recordLoginFailure(keys)
            assertEquals(15_000, firstCooldown)
            assertEquals(30_000, throttle.recordLoginFailure(keys))
            assertTrue(throttle.checkLoginCooldown(keys) > 0)

            // A different IP is unaffected by the per-client cooldown.
            val otherIp = throttle.loginKeys(email, "192.0.2.2-$marker")
            assertEquals(0, throttle.checkLoginCooldown(otherIp))
            otherPairs += otherIp

            // Failures from many IPs still trigger the account-wide protection.
            repeat(14) { index ->
                val distributed = throttle.loginKeys(email, "198.51.100.$index-$marker")
                otherPairs += distributed
                val delay = throttle.recordLoginFailure(distributed)
                if (index < 13) assertEquals(0, delay) else assertEquals(60_000, delay)
            }
            assertTrue(throttle.checkLoginCooldown(otherIp) > 0)

            throttle.clearLoginFailures(keys)
            assertEquals(0, throttle.checkLoginCooldown(keys))
            assertEquals(0, throttle.recordLoginFailure(keys))
        } finally {
            throttle.clearLoginFailures(keys)
            otherPairs.forEach { throttle.clearLoginFailures(it) }
            redis.close()
        }
    }
}
