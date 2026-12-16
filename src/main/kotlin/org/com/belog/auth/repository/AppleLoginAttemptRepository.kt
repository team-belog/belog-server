package org.com.belog.auth.repository

import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.domain.AppleLoginAttempt
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.global.error.BusinessException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.sql.Timestamp
import java.time.Clock
import java.time.Duration
import java.util.Base64

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AppleLoginAttemptRepository(
    private val jdbcClient: JdbcClient,
    private val clock: Clock,
) {
    private val random = SecureRandom()

    fun create(platform: AppleLoginPlatform): AppleLoginAttempt {
        val now = clock.instant()
        val attempt = AppleLoginAttempt(id = randomToken(), nonce = randomToken())
        jdbcClient
            .sql("DELETE FROM apple_login_attempts WHERE expires_at <= :now")
            .param("now", Timestamp.from(now))
            .update()
        jdbcClient
            .sql(
                """
                INSERT INTO apple_login_attempts (id, platform, nonce, expires_at)
                VALUES (:id, :platform, :nonce, :expiresAt)
                """.trimIndent(),
            ).param("id", attempt.id)
            .param("platform", platform.name)
            .param("nonce", attempt.nonce)
            .param("expiresAt", Timestamp.from(now.plus(ATTEMPT_TTL)))
            .update()
        return attempt
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    fun consume(
        id: String,
        platform: AppleLoginPlatform,
    ): String {
        if (!ATTEMPT_ID_PATTERN.matches(id)) {
            throw BusinessException(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT)
        }
        val nonce =
            jdbcClient
                .sql("SELECT nonce FROM apple_login_attempts WHERE id = :id AND platform = :platform")
                .param("id", id)
                .param("platform", platform.name)
                .query(String::class.java)
                .optional()
                .orElseThrow { BusinessException(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT) }

        val consumed =
            jdbcClient
                .sql(
                    "DELETE FROM apple_login_attempts WHERE id = :id AND platform = :platform AND expires_at > :now",
                ).param("id", id)
                .param("platform", platform.name)
                .param("now", Timestamp.from(clock.instant()))
                .update()
        if (consumed != 1) {
            throw BusinessException(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT)
        }
        return nonce
    }

    private fun randomToken(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    companion object {
        private val ATTEMPT_TTL = Duration.ofMinutes(5)
        private val ATTEMPT_ID_PATTERN = Regex("[A-Za-z0-9_-]{43}")
    }
}
