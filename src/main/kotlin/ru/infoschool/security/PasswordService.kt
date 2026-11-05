package ru.infoschool.security

import at.favre.lib.crypto.bcrypt.BCrypt

object PasswordService {
    // Снижен до 10 для улучшения производительности (все еще безопасно)
    private const val COST = 10
    private val dummyHash by lazy { hash("invalid-login-placeholder") }

    fun hash(raw: String): String =
        BCrypt.withDefaults().hashToString(COST, raw.toCharArray())

    fun verify(raw: String, hash: String): Boolean =
        BCrypt.verifyer().verify(raw.toCharArray(), hash).verified

    /** Keep unknown emails on the same bcrypt path as an incorrect password. */
    fun verifyForLogin(raw: String, storedHash: String?): Boolean {
        val matches = verify(raw, storedHash ?: dummyHash)
        return storedHash != null && matches
    }
}
