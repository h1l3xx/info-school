package ru.infoschool.redis

import io.lettuce.core.RedisClient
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

    // ---------- Rate limiting (fixed window) ----------

    /** Возвращает true, если лимит превышен. */
    suspend fun isRateLimited(key: String, limit: Long, window: Duration): Boolean {
        val redisKey = "rate:$key"
        val count = commands.incr(redisKey) ?: return false
        if (count == 1L) {
            commands.expire(redisKey, window)
        }
        return count > limit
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
