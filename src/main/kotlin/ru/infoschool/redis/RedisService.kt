package ru.infoschool.redis

import io.lettuce.core.RedisClient
import io.lettuce.core.ScriptOutputType
import io.lettuce.core.SetArgs
import io.lettuce.core.api.coroutines
import io.lettuce.core.api.coroutines.RedisCoroutinesCommands
import java.time.Duration

@OptIn(io.lettuce.core.ExperimentalLettuceCoroutinesApi::class)
class RedisService(uri: String) {
    private val client: RedisClient = RedisClient.create(uri).apply { setDefaultTimeout(Duration.ofSeconds(2)) }
    private val connection = client.connect()
    private val commands: RedisCoroutinesCommands<String, String> = connection.coroutines()

    suspend fun isReady(): Boolean = commands.ping() == "PONG"

    // ---------- Сессии (refresh-токены) ----------

    suspend fun storeRefreshToken(token: String, userId: Long, ttl: Duration) {
        commands.set("session:$token", userId.toString(), SetArgs.Builder.ex(ttl))
    }

    suspend fun getUserIdByRefreshToken(token: String): Long? =
        commands.get("session:$token")?.toLongOrNull()

    suspend fun revokeRefreshToken(token: String) {
        commands.del("session:$token")
    }

    // ---------- Rate limiting ----------

    private val rateLimitScript = """
        local count = redis.call('INCR', KEYS[1])
        local ttl = redis.call('PTTL', KEYS[1])
        if ttl < 0 then
            redis.call('PEXPIRE', KEYS[1], ARGV[2])
            ttl = tonumber(ARGV[2])
        end
        if count > tonumber(ARGV[1]) then return ttl end
        return 0
    """.trimIndent()

    /** Returns milliseconds until the request budget resets, or zero when allowed. */
    suspend fun rateLimitRetryAfter(key: String, limit: Long, window: Duration): Long =
        commands.eval<Long>(
            rateLimitScript,
            ScriptOutputType.INTEGER,
            arrayOf("rate:$key"),
            limit.toString(), window.toMillis().toString(),
        ) ?: error("Redis did not return a rate-limit result")

    /** Возвращает true, если лимит превышен. */
    suspend fun isRateLimited(key: String, limit: Long, window: Duration): Boolean =
        rateLimitRetryAfter(key, limit, window) > 0

    private val loginFailureScript = """
        local function increment(key)
            local count = redis.call('INCR', key)
            if redis.call('PTTL', key) < 0 then redis.call('PEXPIRE', key, ARGV[1]) end
            return count
        end
        local function cooldown(count, threshold, initial, maximum)
            if count < threshold then return 0 end
            local delay = initial
            for i = threshold + 1, math.min(count, threshold + 10) do
                delay = math.min(delay * 2, maximum)
            end
            return delay
        end
        local pairCount = increment(KEYS[1])
        local accountCount = increment(KEYS[3])
        local pairDelay = cooldown(pairCount, 5, 15000, 900000)
        local accountDelay = cooldown(accountCount, 20, 60000, 900000)
        if pairDelay > 0 then redis.call('PSETEX', KEYS[2], pairDelay, '1') end
        if accountDelay > 0 then redis.call('PSETEX', KEYS[4], accountDelay, '1') end
        return math.max(pairDelay, accountDelay)
    """.trimIndent()

    /** Returns the active login cooldown in milliseconds (zero means the login may be checked). */
    suspend fun loginCooldown(pairKey: String, accountKey: String): Long = maxOf(
        commands.pttl("auth:cooldown:pair:$pairKey") ?: -1,
        commands.pttl("auth:cooldown:account:$accountKey") ?: -1,
        0,
    )

    /** Increments both failure counters atomically and starts any applicable cooldown. */
    suspend fun recordLoginFailure(pairKey: String, accountKey: String): Long =
        commands.eval<Long>(
            loginFailureScript,
            ScriptOutputType.INTEGER,
            arrayOf(
                "auth:failures:pair:$pairKey", "auth:cooldown:pair:$pairKey",
                "auth:failures:account:$accountKey", "auth:cooldown:account:$accountKey",
            ),
            Duration.ofHours(24).toMillis().toString(),
        ) ?: error("Redis did not return a login-failure result")

    suspend fun clearLoginFailures(pairKey: String, accountKey: String) {
        commands.del(
            "auth:failures:pair:$pairKey", "auth:cooldown:pair:$pairKey",
            "auth:failures:account:$accountKey", "auth:cooldown:account:$accountKey",
        )
    }

    // ---------- Кэш ----------

    suspend fun cacheGet(key: String): String? = commands.get("cache:$key")

    suspend fun cacheSet(key: String, value: String, ttl: Duration) {
        commands.set("cache:$key", value, SetArgs.Builder.ex(ttl))
    }

    suspend fun cacheEvict(key: String) {
        commands.del("cache:$key")
    }

    fun close() {
        connection.close()
        client.shutdown()
    }
}
