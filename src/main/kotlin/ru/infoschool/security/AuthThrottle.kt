package ru.infoschool.security

import ru.infoschool.redis.RedisService
import java.time.Duration
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HMAC keys keep raw email addresses out of Redis while retaining an account-wide counter. */
class AuthThrottleKeys(secret: String) {
    private val hmacKey = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")

    fun forLogin(email: String, ip: String): AuthThrottle.LoginKeys {
        val normalizedEmail = email.trim().lowercase(Locale.ROOT)
        return AuthThrottle.LoginKeys(fingerprint("$normalizedEmail\u0000$ip"), fingerprint(normalizedEmail))
    }

    private fun fingerprint(value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(hmacKey)
        return mac.doFinal(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

/** Shared Redis limits for authentication endpoints and failed password attempts. */
class AuthThrottle(
    private val redis: RedisService,
    secret: String,
    private val loginPerMinute: Long,
    private val refreshPerMinute: Long,
) {
    private val keys = AuthThrottleKeys(secret)

    data class LoginKeys(val pair: String, val account: String)

    fun loginKeys(email: String, ip: String): LoginKeys = keys.forLogin(email, ip)

    suspend fun checkLoginRequest(ip: String): Long =
        redis.rateLimitRetryAfter("login:$ip", loginPerMinute, Duration.ofMinutes(1))

    suspend fun checkInvalidRefreshRequest(ip: String): Long =
        redis.rateLimitRetryAfter("refresh:$ip", refreshPerMinute, Duration.ofMinutes(1))

    suspend fun checkLoginCooldown(keys: LoginKeys): Long = redis.loginCooldown(keys.pair, keys.account)

    suspend fun recordLoginFailure(keys: LoginKeys): Long = redis.recordLoginFailure(keys.pair, keys.account)

    suspend fun clearLoginFailures(keys: LoginKeys) = redis.clearLoginFailures(keys.pair, keys.account)
}
