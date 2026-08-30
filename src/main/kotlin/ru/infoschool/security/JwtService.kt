package ru.infoschool.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import ru.infoschool.config.JwtConfig
import ru.infoschool.db.Role
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class JwtService(private val config: JwtConfig) {
    private val algorithm = Algorithm.HMAC256(config.secret)

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(config.issuer)
        .withAudience(config.audience)
        .build()

    fun issueAccessToken(userId: Long, role: Role): String =
        JWT.create()
            .withIssuer(config.issuer)
            .withAudience(config.audience)
            .withSubject(userId.toString())
            .withClaim("role", role.name)
            .withExpiresAt(Instant.now().plus(config.accessTtlMinutes, ChronoUnit.MINUTES))
            .sign(algorithm)

    /** Refresh-токен — случайный идентификатор, состояние хранится в Redis. */
    fun newRefreshToken(): String = UUID.randomUUID().toString()
}
