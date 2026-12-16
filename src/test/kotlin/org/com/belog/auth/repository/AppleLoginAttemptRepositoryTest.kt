package org.com.belog.auth.repository

import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import org.com.belog.auth.code.AuthErrorCode
import org.com.belog.auth.domain.AppleLoginPlatform
import org.com.belog.global.error.BusinessException
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.sql.Timestamp
import java.time.Instant
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest(properties = ["spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"])
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AppleLoginAttemptRepositoryTest {
    @Autowired
    private lateinit var attemptRepository: AppleLoginAttemptRepository

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Test
    fun `다른 플랫폼의 요청은 로그인 시도를 소비할 수 없다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.WEB)

        val exception =
            assertFailsWith<BusinessException> { attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS) }

        assertEquals(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT, exception.errorCode)
        assertEquals(attempt.nonce, attemptRepository.consume(attempt.id, AppleLoginPlatform.WEB))
    }

    @Test
    fun `만료된 로그인 시도는 거부하고 새 시도를 만들 때 정리한다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.IOS)
        jdbcClient
            .sql("UPDATE apple_login_attempts SET expires_at = :expiresAt WHERE id = :id")
            .param("expiresAt", Timestamp.from(Instant.now().minusSeconds(1)))
            .param("id", attempt.id)
            .update()

        val exception =
            assertFailsWith<BusinessException> { attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS) }
        attemptRepository.create(AppleLoginPlatform.IOS)

        assertEquals(AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT, exception.errorCode)
        assertEquals(
            0,
            jdbcClient
                .sql("SELECT COUNT(*) FROM apple_login_attempts WHERE id = :id")
                .param("id", attempt.id)
                .query(Int::class.javaObjectType)
                .single(),
        )
    }

    @Test
    fun `동시에 같은 시도를 사용하면 한 요청만 nonce를 받는다`() {
        val attempt = attemptRepository.create(AppleLoginPlatform.IOS)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        try {
            val calls =
                List(2) {
                    executor.submit<Any> {
                        start.await()
                        try {
                            attemptRepository.consume(attempt.id, AppleLoginPlatform.IOS)
                        } catch (exception: BusinessException) {
                            exception.errorCode
                        }
                    }
                }
            start.countDown()

            assertEquals(
                setOf<Any>(attempt.nonce, AuthErrorCode.INVALID_APPLE_LOGIN_ATTEMPT),
                calls.map { it.get(10, TimeUnit.SECONDS) }.toSet(),
            )
        } finally {
            executor.shutdownNow()
        }
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmField
        val mysql = MySQLContainer("mysql:8.4")

        @JvmStatic
        @DynamicPropertySource
        fun appleProperties(registry: DynamicPropertyRegistry) {
            val key = ECKeyGenerator(Curve.P_256).generate().toECPrivateKey()
            registry.add("auth.apple.enabled") { true }
            registry.add("auth.apple.ios-client-id") { "example.belog.ios" }
            registry.add("auth.apple.web-client-id") { "example.belog.web" }
            registry.add("auth.apple.web-redirect-uri") { "https://api.example.com/api/v1/auth/apple/web/callback" }
            registry.add("auth.apple.team-id") { "test-team" }
            registry.add("auth.apple.key-id") { "test-key" }
            registry.add("auth.apple.private-key-base64") { Base64.getEncoder().encodeToString(key.encoded) }
        }
    }
}
